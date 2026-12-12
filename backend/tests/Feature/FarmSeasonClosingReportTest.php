<?php

namespace Tests\Feature;

use App\Domain\Contracts\CanonicalJson;
use App\Domain\Cultivation\FarmSeasonArchive;
use App\Domain\Cultivation\FarmSeasonReportPdf;
use Carbon\Carbon;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Fase 3: the frozen copy written at close carries `spending` (uang keluar nyata), and the season report reads it. */
class FarmSeasonClosingReportTest extends FinanceTestCase
{
    private ?\App\Models\User $manager = null;

    protected function tearDown(): void
    {
        Carbon::setTestNow();
        CarbonImmutable::setTestNow();
        parent::tearDown();
    }

    private function at(string $wib): void
    {
        $now = CarbonImmutable::parse($wib, 'Asia/Jakarta');
        Carbon::setTestNow($now);
        CarbonImmutable::setTestNow($now);
        // Tokens expire a day after they are made; travelling in time needs a fresh one.
        $this->asUser($this->manager ??= $this->account());
    }

    private function greenhouses(array $names): array
    {
        $gh = [];
        foreach ($names as $name) {
            $gh[$name] = $this->createMaster('greenhouses', ['name' => $name])['id'];
        }

        return $gh;
    }

    private function farm(array $greenhouseIds, string $name = 'Musim Aset', string $start = '2026-01-10'): string
    {
        return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => array_values($greenhouseIds)]))->assertCreated()->json('data.id');
    }

    private function farmAction(string $farmId, string $action, array $payload): void
    {
        $this->postJson('/api/v2/farm-seasons/'.$farmId.'/'.$action, $this->operation('farm_season', $payload, $action, $farmId,
            (int) DB::table('farm_seasons')->where('id', $farmId)->value('version')))->assertOk();
    }

    /** Asset of 1,000,000 with residual 200,000 over two years. */
    private function buy(string $greenhouseId, string $paidAt): string
    {
        $op = $this->operation('asset', ['greenhouse_id' => $greenhouseId, 'name' => 'Mesin diesel', 'cost' => '1000000', 'residual' => '200000',
            'life_years' => 2, 'paid_at' => $paidAt, 'notes' => '']);
        $this->postJson('/api/v2/assets', $op)->assertCreated();

        return $op['entity_id'];
    }

    private function lineId(string $farmId, string $name): string
    {
        return collect($this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0.lines'))->firstWhere('name', $name)['id'];
    }

    /** Semua GH spend on a sheet line: the amount is shared between the greenhouses. */
    private function spendAll(array $gh, string $farmId, string $line, string $amount): void
    {
        $ids = array_values($gh);
        $op = $this->operation('expense', ['greenhouse_id' => $ids[0], 'cost_line_id' => $this->lineId($farmId, $line), 'amount' => $amount,
            'paid_at' => '2026-03-01T10:00:00+07:00', 'notes' => '', 'entry_batch_id' => (string) Str::uuid()]);
        $op['payload']['split'] = array_map(fn ($id) => ['greenhouse_id' => $id, 'expense_id' => $id === $ids[0] ? $op['entity_id'] : (string) Str::uuid()], $ids);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
    }

    private function spendTyped(string $greenhouseId, string $name, string $class, string $amount): string
    {
        $op = $this->operation('expense', ['greenhouse_id' => $greenhouseId, 'cost_line_name' => $name, 'cost_class' => $class, 'amount' => $amount,
            'paid_at' => '2026-03-01T10:00:00+07:00', 'notes' => '']);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();

        return $op['entity_id'];
    }

    /** MySQL JSON reorders keys; compare with keys sorted, values still strict. */
    private function sorted(mixed $value): mixed
    {
        if (! is_array($value)) {
            return $value;
        }
        if (! array_is_list($value)) {
            ksort($value);
        }

        return array_map($this->sorted(...), $value);
    }

    private function assertSameData(array $expected, array $actual): void
    {
        $this->assertSame($this->sorted($expected), $this->sorted($actual));
    }

    private function archives(string $farmId): array
    {
        return DB::table('farm_season_archives')->where('farm_season_id', $farmId)->orderBy('closed_version')->get()
            ->map(fn ($a) => [...(array) $a, 'snapshot' => json_decode($a->snapshot, true)])->all();
    }

    /** GH1 and GH2, an asset in each on the start day, Nutrisi AB Mix 450.000 over Semua GH and Lainnya FC 50.000 in GH1. */
    private function seeded(): array
    {
        $this->at('2026-01-10 08:00');
        $gh = $this->greenhouses(['GH1', 'GH2']);
        $farm = $this->farm($gh);
        foreach ($gh as $id) {
            $this->buy($id, '2026-01-10T08:00:00+07:00');
        }
        $this->at('2026-04-01 09:00');

        return ['gh' => $gh, 'farm' => $farm];
    }

    public function test_closing_writes_spending_with_this_close_depreciation(): void
    {
        $f = $this->seeded();
        $tcBefore = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$f['farm'])->assertOk()->json('data.selected.cost_sheet.farm.tc');
        $this->spendAll($f['gh'], $f['farm'], 'Nutrisi AB Mix', '450000');
        $this->spendTyped($f['gh']['GH1'], 'Lainnya', 'FC', '50000');
        $this->at('2026-04-01 10:00');

        $this->farmAction($f['farm'], 'close', ['notes' => 'Selesai']);

        $snapshot = $this->archives($f['farm'])[0]['snapshot'];
        $spending = $snapshot['spending'];
        $this->assertSameData([['name' => 'Lainnya', 'cost_class' => 'FC', 'amount' => '50000.00'], ['name' => 'Nutrisi AB Mix', 'cost_class' => 'VC', 'amount' => '450000.00']],
            $spending['lines']);
        $booked = (string) DB::table('depreciation_allocations')->where('record_state', 'active')->sum('amount');
        $this->assertSame('200000.00', $booked);
        $this->assertSameData(['spend' => '500000.00', 'depreciation' => '200000.00', 'assets_bought' => '2000000.00'], $spending['totals']);
        $this->assertSameData([
            ['greenhouse_id' => $f['gh']['GH1'], 'name' => 'GH1', 'spend' => '275000.00', 'depreciation' => '100000.00', 'assets_bought' => '1000000.00'],
            ['greenhouse_id' => $f['gh']['GH2'], 'name' => 'GH2', 'spend' => '225000.00', 'depreciation' => '100000.00', 'assets_bought' => '1000000.00'],
        ], $spending['greenhouses']);
        $this->assertSame($tcBefore, $snapshot['finance']['cost_sheet']['farm']['tc']);
    }

    public function test_spending_counts_inactive_member_and_ignores_cancelled_and_other_season(): void
    {
        $f = $this->seeded();
        $this->at('2026-01-10 08:00');
        $other = $this->farm($this->greenhouses(['GH3']), 'Musim Lain');
        $this->at('2026-04-01 09:00');
        $this->spendTyped(DB::table('seasons')->where('farm_season_id', $other)->value('greenhouse_id'), 'Plastik mulsa', 'FC', '70000');
        $this->spendTyped($f['gh']['GH2'], 'Tali', 'VC', '30000');
        $cancelled = $this->spendTyped($f['gh']['GH1'], 'Tali', 'VC', '999000');
        $this->postJson('/api/v2/expenses/'.$cancelled.'/cancel', $this->operation('expense', ['reason' => 'Salah catat'], 'cancel', $cancelled, 1))->assertOk();
        DB::table('greenhouses')->where('id', $f['gh']['GH2'])->update(['active' => false]);
        $this->at('2026-04-01 10:00');

        $this->farmAction($f['farm'], 'close', ['notes' => null]);

        $spending = $this->archives($f['farm'])[0]['snapshot']['spending'];
        $this->assertSameData([['name' => 'Tali', 'cost_class' => 'VC', 'amount' => '30000.00']], $spending['lines']);
        $this->assertSame(['GH1', 'GH2'], array_column($spending['greenhouses'], 'name'));
        $this->assertSame(['0.00', '30000.00'], array_column($spending['greenhouses'], 'spend'));
        $this->assertSame('200000.00', $spending['totals']['depreciation']);
    }

    public function test_reopen_and_close_again_writes_second_copy_without_double_depreciation(): void
    {
        $f = $this->seeded();
        $this->at('2026-04-01 10:00');
        $this->farmAction($f['farm'], 'close', ['notes' => null]);
        $first = $this->archives($f['farm'])[0];
        $this->farmAction($f['farm'], 'reopen', ['reason' => 'Koreksi']);

        $this->farmAction($f['farm'], 'close', ['notes' => null]);

        [$one, $two] = $this->archives($f['farm']);
        $this->assertSame('200000.00', $two['snapshot']['spending']['totals']['depreciation']);
        $this->assertSame($one['snapshot']['spending']['totals'], $two['snapshot']['spending']['totals']);
        $this->assertSame($first['snapshot_hash'], $one['snapshot_hash']);
        $this->assertSame($one['snapshot_hash'], CanonicalJson::hash($one['snapshot']));
        $this->assertSame(2, $this->getJson('/api/v2/farm-season-archives/'.$two['id'])->assertOk()->json('data.copy_number'));
        $this->assertStringContainsString('Salinan ke-2', (new FarmSeasonReportPdf)->html(app(FarmSeasonArchive::class)->show($this->manager, $two['id'])));
    }

    public function test_legacy_close_copy_has_spending(): void
    {
        $this->at('2026-01-05 08:00');
        $ctx = $this->context($this->manager);
        $farm = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $this->assertNotNull($farm);
        $this->buy($ctx['gh']['id'], '2026-01-05T08:00:00+07:00');
        $this->at('2026-03-01 10:00');

        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $this->operation('seasons', ['reason' => 'Selesai'], 'close', $ctx['season']['id'], 1))->assertOk();

        $spending = $this->archives($farm)[0]['snapshot']['spending'];
        $booked = DB::table('depreciation_allocations')->where('origin', 'auto')->where('record_state', 'active')->sole();
        $this->assertSame($booked->amount, $spending['totals']['depreciation']);
        $this->assertSame(1, bccomp($spending['totals']['depreciation'], '0', 2));
    }

    public function test_spending_without_any_money_is_zero_not_missing(): void
    {
        $this->at('2026-01-10 08:00');
        $gh = $this->greenhouses(['GH1']);
        $farm = $this->farm($gh);
        $this->at('2026-02-01 10:00');

        $this->farmAction($farm, 'close', ['notes' => null]);

        $this->assertSameData(['lines' => [],
            'greenhouses' => [['greenhouse_id' => $gh['GH1'], 'name' => 'GH1', 'spend' => '0.00', 'depreciation' => '0.00', 'assets_bought' => '0.00']],
            'totals' => ['spend' => '0.00', 'depreciation' => '0.00', 'assets_bought' => '0.00']], $this->archives($farm)[0]['snapshot']['spending']);
    }

    public function test_asset_paid_early_on_start_day_wib_counts(): void
    {
        $this->at('2026-01-10 08:00');
        $gh = $this->greenhouses(['GH1']);
        $this->buy($gh['GH1'], '2026-01-09T23:30:00+07:00');
        $this->buy($gh['GH1'], '2026-01-10T06:00:00+07:00');
        $farm = $this->farm($gh);
        $this->at('2026-04-01 10:00');

        $this->farmAction($farm, 'close', ['notes' => null]);

        $this->assertSame('1000000.00', $this->archives($farm)[0]['snapshot']['spending']['totals']['assets_bought']);
    }

    /** Every sheet line at 100.000, so TC per GH is 700.000 and TC kebun for two greenhouses 1.400.000. */
    private function fillSheet(string $farmId): void
    {
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0');
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => '100000.00'], $sheet['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();
    }

    /** The seeded farm closed with spend and a filled sheet; returns the archive as `show` gives it. */
    private function closedReport(): array
    {
        $f = $this->seeded();
        $this->fillSheet($f['farm']);
        $this->spendAll($f['gh'], $f['farm'], 'Nutrisi AB Mix', '450000');
        $this->at('2026-04-01 10:00');
        $this->farmAction($f['farm'], 'close', ['notes' => 'Panen selesai']);

        return app(FarmSeasonArchive::class)->show($this->manager, $this->archives($f['farm'])[0]['id']);
    }

    public function test_archive_pdf_downloads_from_snapshot(): void
    {
        $archive = $this->closedReport();

        $response = $this->get('/api/v2/farm-season-archives/'.$archive['id'].'/pdf')->assertOk()->assertHeader('Content-Type', 'application/pdf');

        $body = $response->getContent();
        $this->assertStringStartsWith('%PDF', $body);
        $this->assertSame(hash('sha256', $body), $response->headers->get('X-Content-SHA256'));
        $this->assertSame((string) strlen($body), $response->headers->get('Content-Length'));
        $this->assertSame('attachment; filename="inofarm-laporan-musim-aset-v'.$archive['closed_version'].'.pdf"', $response->headers->get('Content-Disposition'));
        $this->assertStringContainsString('no-store', $response->headers->get('Cache-Control'));
        $this->get('/api/v2/farm-season-archives/'.Str::uuid().'/pdf')->assertNotFound();
        $this->asUser($this->account('worker'));
        $this->get('/api/v2/farm-season-archives/'.$archive['id'].'/pdf')->assertForbidden();
    }

    public function test_report_html_has_costs_sales_and_no_ratio_words(): void
    {
        $archive = $this->closedReport();

        $html = (new FarmSeasonReportPdf)->html($archive);

        foreach (['Laporan musim Musim Aset', 'Biaya musim', 'TC kebun', 'Rp 1.050.000', 'VC (belanja)', 'Penjualan', 'Panen', 'Uang keluar nyata',
            'Pembanding saja. Angka resmi musim memakai biaya standar di atas.', 'Rp 450.000', 'Panen selesai', 'Salinan ke-1',
            'hash '.substr($archive['snapshot_hash'], 0, 8)] as $text) {
            $this->assertStringContainsString($text, $html);
        }
        foreach (['Laba', 'R/C', 'B/C', 'BEP', 'Penerimaan', '>TR<'] as $text) {
            $this->assertStringNotContainsString($text, $html);
        }
        unset($archive['snapshot']['spending']);
        $this->assertStringNotContainsString('Uang keluar nyata', (new FarmSeasonReportPdf)->html($archive));
    }

    public function test_report_html_escapes_text_and_survives_empty_sheet(): void
    {
        $archive = $this->closedReport();
        $archive['snapshot']['farm_season']['name'] = '<b>Musim & "1"</b>';
        $archive['snapshot']['finance']['cost_sheet']['farm']['tc'] = null;

        $html = (new FarmSeasonReportPdf)->html($archive);

        $this->assertStringNotContainsString('<b>Musim', $html);
        $this->assertStringContainsString('&lt;b&gt;Musim &amp; &quot;1&quot;&lt;/b&gt;', $html);
        $this->assertStringContainsString('Belum diisi', $html);
        $this->assertStringStartsWith('%PDF', (new FarmSeasonReportPdf)->pdf($archive));
    }

    public function test_harvest_without_quality_is_not_printed_under_cacat(): void
    {
        $archive = $this->closedReport();
        $archive['snapshot']['harvest']['totals']['unknown_kg'] = '2.500000';

        $html = (new FarmSeasonReportPdf)->html($archive);

        // Kg whose quality was never recorded is neither Layak nor Cacat; it gets its own column, not the Cacat one.
        $this->assertStringContainsString('<th class="n">Kualitas tidak tercatat</th>', $html);
        $this->assertStringContainsString('<td class="n">2,5 kg</td></tr></table>', $html);
    }
}
