<?php

namespace Tests\Feature;

use App\Domain\Contracts\CanonicalJson;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;
use ZipArchive;

/** Musim kebun Fase 2: close-check and the frozen copy written at every close. */
class FarmSeasonArchiveTest extends FinanceTestCase
{
    private string $farmId;

    /** @var array<string, array{gh: string, season: string}> */
    private array $gh = [];

    /** @var array<string, array{group: string, item: string}> keyed "gh1" */
    private array $groups = [];

    private array $temp = [];

    protected function tearDown(): void
    {
        foreach ($this->temp as $file) {
            @unlink($file);
        }
        parent::tearDown();
    }

    /** Farm season "Musim Akhir 2026" with GH 1 and GH 2, one Golden group each. */
    private function fixture(): void
    {
        $this->asUser($this->account());
        $ids = [];
        foreach (['gh1' => 'GH 1', 'gh2' => 'GH 2'] as $key => $name) {
            $ids[$key] = $this->createMaster('greenhouses', ['name' => $name])['id'];
        }
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'notes' => 'Catatan musim', 'greenhouse_ids' => array_values($ids)]))->assertCreated()->json('data');
        $this->farmId = $farm['id'];
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        foreach ($ids as $key => $id) {
            $this->gh[$key] = ['gh' => $id, 'season' => $seasons[$id]];
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $id, 'name' => 'Golden'])['id'];
            $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$id], 'variety_id' => $variety,
                'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
            $this->groups[$key] = ['group' => $group['id'], 'item' => ''];
        }
    }

    private function harvest(string $key, string $kg, string $quality = 'saleable'): void
    {
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $this->groups[$key]['group'], 'occurred_at' => '2026-11-20T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => $item, 'quality' => $quality, 'fruit_count' => 10, 'weight_kg' => $kg]]]))->assertCreated();
        $this->groups[$key]['item'] = $item;
    }

    private function line(string $key, string $kg, string $price): array
    {
        return ['id' => (string) Str::uuid(), 'planting_group_id' => $this->groups[$key]['group'],
            'grade_id' => DB::table('harvest_items')->where('id', $this->groups[$key]['item'])->value('grade_id'),
            'quantity_kg' => $kg, 'fruit_count' => null, 'price_per_kg' => $price, 'buyer_grade' => null];
    }

    private function salePayload(array $lines): array
    {
        return ['farm_season_id' => $this->farmId, 'paid_at' => '2026-11-20T10:00:00+07:00', 'payment_status' => 'paid',
            'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines];
    }

    /** Harvests 20 kg in each greenhouse and sells GH1 10 kg x 20.000 + GH2 10 kg x 25.000 (Rp 450.000). */
    private function sale(): array
    {
        $this->harvest('gh1', '20');
        $this->harvest('gh2', '20');
        $op = $this->operation('sale', $this->salePayload([$this->line('gh1', '10', '20000'), $this->line('gh2', '10', '25000')]));
        $this->postJson('/api/v2/sales', $op)->assertCreated();

        return $op;
    }

    private function version(): int
    {
        return (int) DB::table('farm_seasons')->where('id', $this->farmId)->value('version');
    }

    private function close(?string $notes = 'Musim selesai'): array
    {
        return $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/close', $this->operation('farm_season', ['notes' => $notes], 'close', $this->farmId, $this->version()))
            ->assertOk()->json('data');
    }

    private function reopen(): void
    {
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/reopen', $this->operation('farm_season', ['reason' => 'Koreksi penjualan'], 'reopen', $this->farmId, $this->version()))
            ->assertOk();
    }

    /** @return array<string,string> entry name => xml */
    private function unzip(string $bytes): array
    {
        $path = tempnam(sys_get_temp_dir(), 'xlsx');
        $this->temp[] = $path;
        file_put_contents($path, $bytes);
        $zip = new ZipArchive;
        $this->assertTrue($zip->open($path) === true);
        $entries = [];
        for ($i = 0; $i < $zip->numFiles; $i++) {
            $entries[$zip->getNameIndex($i)] = $zip->getFromIndex($i);
        }
        $zip->close();

        return $entries;
    }

    private function unpaidSale(): array
    {
        $this->harvest('gh1', '20');
        $op = $this->operation('sale', [...$this->salePayload([$this->line('gh1', '1', '30000')]),
            'payment_status' => 'unpaid', 'payment_method' => 'qris', 'down_payment' => '12000']);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        return $op;
    }

    public function test_close_check_lists_unpaid_sales(): void
    {
        $this->fixture();
        $unpaid = $this->unpaidSale();
        $this->postJson('/api/v2/sales', $this->operation('sale', $this->salePayload([$this->line('gh1', '1', '30000')])))->assertCreated();
        $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/close-check')->assertOk()->assertJsonPath('data.unpaid_sales', [
            ['sale_id' => $unpaid['entity_id'], 'customer_name' => 'Toko Sari', 'paid_at' => '2026-11-20T03:00:00.000000Z',
                'total_amount' => '30000.00', 'down_payment' => '12000.00'],
        ]);
    }

    public function test_close_refused_while_sale_unpaid(): void
    {
        $this->fixture();
        $this->unpaidSale();
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/close', $this->operation('farm_season', ['notes' => 'Tutup'], 'close', $this->farmId, $this->version()))
            ->assertUnprocessable()->assertJsonPath('code', 'unpaid_sales')
            ->assertJsonPath('message', 'Masih ada 1 penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu.')
            ->assertJsonPath('reasons', [['kind' => 'unpaid_sales', 'count' => 1]]);
        $this->assertDatabaseHas('farm_seasons', ['id' => $this->farmId, 'status' => 'open']);
        $this->assertDatabaseCount('farm_season_archives', 0);
    }

    public function test_close_succeeds_after_settlement(): void
    {
        $this->fixture();
        $sale = $this->unpaidSale();
        $this->patchJson('/api/v2/sales/'.$sale['entity_id'], $this->operation('sale', [...$sale['payload'], 'payment_status' => 'paid',
            'settled_at' => '2026-11-25T10:00:00+07:00', 'payment_method' => 'transfer'], 'update', $sale['entity_id'], 1))->assertOk();
        $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/close-check')->assertOk()->assertJsonPath('data.unpaid_sales', []);
        $this->close();
        $archive = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->sole();
        $snapshot = json_decode($archive->snapshot, true);
        $this->assertSame($sale['entity_id'], $snapshot['sales'][0]['sale_id']);
        $this->assertSame('30000.00', $snapshot['finance']['sales']['amount']);
        $this->assertArrayNotHasKey('unpaid_sales', $snapshot['warnings']);
        $this->assertSame($archive->snapshot_hash, CanonicalJson::hash($snapshot));
    }

    public function test_legacy_close_refused_while_sale_unpaid(): void
    {
        $ctx = $this->context($this->account());
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $ctx['group']['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '1']]]))->assertCreated();
        $this->postJson('/api/v2/sales', $this->operation('sale', ['season_id' => $ctx['season']['id'], 'paid_at' => '2026-11-20T13:00:00+07:00',
            'payment_status' => 'unpaid', 'customer_name' => 'Pembeli', 'notes' => '', 'items' => [['id' => (string) Str::uuid(), 'harvest_item_id' => $item,
                'quantity_kg' => '1', 'price_per_kg' => '30000']]]))->assertCreated();
        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $this->operation('seasons', ['reason' => 'Tutup'], 'close', $ctx['season']['id'], 1))
            ->assertUnprocessable()->assertJsonPath('code', 'unpaid_sales');
        $this->assertDatabaseHas('seasons', ['id' => $ctx['season']['id'], 'status' => 'open']);
        $this->assertDatabaseCount('farm_season_archives', 0);
    }
    public function test_close_check_lists_unfinished_and_unsold(): void
    {
        $this->fixture();
        $this->harvest('gh1', '20');
        $this->postJson('/api/v2/sales', $this->operation('sale', $this->salePayload([$this->line('gh1', '5', '20000')])))->assertCreated();
        // GH 1's group is finished; GH 2's group has no harvest_completion yet.
        DB::table('planting_groups')->where('id', $this->groups['gh1']['group'])->update(['harvest_completion' => json_encode(['reason' => null, 'at' => '2026-11-21T00:00:00.000Z', 'by' => null, 'by_name' => 'Akun sintetis'])]);
        $gh1 = $this->gh['gh1']['gh'];
        $this->postJson('/api/v2/greenhouses/'.$gh1.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $this->groups['gh1']['group'], 'reason' => 'Review sintetis'], 'designate_period', $gh1,
            (int) DB::table('greenhouses')->where('id', $gh1)->value('version')))->assertOk();
        $counts = fn () => [DB::table('season_cost_sheets')->count(), DB::table('audit_logs')->count(), DB::table('change_feed')->count(), $this->version()];
        $before = $counts();

        $data = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/close-check')->assertOk()->json('data');

        $this->assertSame([['greenhouse_id' => $this->gh['gh2']['gh'], 'name' => 'GH 2', 'open_groups' => 1]], $data['unfinished_greenhouses']);
        $this->assertSame([['greenhouse_id' => $gh1, 'name' => 'GH 1', 'saleable_kg' => '15.000000', 'defective_kg' => '0.000000']], $data['unsold']);
        $this->assertSame([['greenhouse_id' => $gh1, 'name' => 'GH 1']], $data['running_periods']);
        $this->assertSame($before, $counts());
        $this->getJson('/api/v2/farm-seasons/'.Str::uuid().'/close-check')->assertNotFound();
    }

    public function test_unsold_counts_cacat_in_close_check_archive_and_pdf(): void
    {
        // QA 10 Dec 2026 (P2-3): Cacat is sold too, so its rest is unsold stock; GH 2 has only Cacat left.
        $this->fixture();
        $this->harvest('gh1', '20');
        $this->harvest('gh1', '3', 'defective');
        $this->harvest('gh2', '6', 'defective');
        $expected = [['greenhouse_id' => $this->gh['gh1']['gh'], 'name' => 'GH 1', 'saleable_kg' => '20.000000', 'defective_kg' => '3.000000'],
            ['greenhouse_id' => $this->gh['gh2']['gh'], 'name' => 'GH 2', 'saleable_kg' => '0.000000', 'defective_kg' => '6.000000']];

        $this->assertSame($expected, $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/close-check')->assertOk()->json('data.unsold'));
        $summary = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertOk()->json('data.greenhouses');
        $this->assertSame(['3.000000', '6.000000'], array_column($summary, 'unsold_defective_kg'));

        $this->close();
        $archive = app(\App\Domain\Cultivation\FarmSeasonArchive::class)->show($this->account(), DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->value('id'));
        $this->assertEquals($expected, $archive['snapshot']['warnings']['unsold']);
        $html = (new \App\Domain\Cultivation\FarmSeasonReportPdf)->html($archive);
        $this->assertStringContainsString('GH 1 · 23 kg buah belum terjual (Layak 20 kg, Cacat 3 kg)', $html);
        $this->assertStringContainsString('GH 2 · 6 kg buah belum terjual (Layak 0 kg, Cacat 6 kg)', $html);

        // A copy from before 10 Dec 2026 has no Cacat figure: its line stays as it was printed.
        $archive['snapshot']['warnings']['unsold'] = [['greenhouse_id' => $this->gh['gh1']['gh'], 'name' => 'GH 1', 'saleable_kg' => '20.000000']];
        $html = (new \App\Domain\Cultivation\FarmSeasonReportPdf)->html($archive);
        $this->assertStringContainsString('GH 1 · 20 kg buah belum terjual</p>', $html);
    }

    public function test_greenhouse_page_keeps_harvest_of_closed_season(): void
    {
        // QA 10 Dec 2026 (P2-2): after the close the greenhouse page said "Belum ada panen" for a greenhouse that had harvested.
        $this->fixture();
        $this->harvest('gh1', '20');
        $this->harvest('gh1', '3', 'defective');
        $this->close();

        $harvest = $this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh1']['gh'])->assertOk()->json('detail.harvest');
        $this->assertSame(['records' => 2, 'weight_kg' => '23.000000', 'fruit_count' => 20, 'season_name' => 'Musim Akhir 2026'], $harvest);
        $this->assertNull($this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()->json('detail.harvest'));
    }

    public function test_close_writes_one_archive_with_matching_hash(): void
    {
        $this->fixture();
        $this->sale();

        $closed = $this->close();

        $rows = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->get();
        $this->assertCount(1, $rows);
        $row = $rows[0];
        $this->assertSame($closed['version'], (int) $row->closed_version);
        $snapshot = json_decode($row->snapshot, true);
        $this->assertSame($row->snapshot_hash, CanonicalJson::hash($snapshot));
        $this->assertEqualsCanonicalizing(['farm_season', 'greenhouses', 'harvest', 'finance', 'sales', 'activities', 'warnings', 'close_notes', 'spending'], array_keys($snapshot));
        $this->assertEquals(['id' => $this->farmId, 'name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'closed_at' => $closed['closed_at'],
            'closed_by_name' => 'Akun sintetis', 'notes' => 'Catatan musim'], $snapshot['farm_season']);
        $this->assertSame('Musim selesai', $snapshot['close_notes']);
        $this->assertSame('450000.00', $snapshot['finance']['sales']['amount']);
        $this->assertFalse($snapshot['finance']['date_range']['running']);
        $this->assertSame('40.000000', $snapshot['harvest']['totals']['saleable_kg']);
        $this->assertEquals(['variety_name' => 'Golden', 'sowing_date' => '2026-10-21', 'population' => 100], $snapshot['greenhouses'][0]['groups'][0]);
        $this->assertSame([], $snapshot['activities']);
        $this->assertSame(['GH 1', 'GH 2'], array_column($snapshot['greenhouses'], 'name'));
        $this->assertCount(2, $snapshot['sales']);
        $this->assertSame(2, count($snapshot['warnings']['unsold']));
        $this->assertSame(2, count($snapshot['warnings']['unfinished_greenhouses']));
        // Taken before the members closed: the warnings still show what was open.
        $this->assertSame('open', $snapshot['harvest']['greenhouses'][0]['status']);

        $list = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/archives')->assertOk()->json('data');
        $this->assertSame([['id' => $row->id, 'closed_version' => $closed['version'], 'closed_at' => $closed['closed_at'],
            'closed_by_name' => 'Akun sintetis', 'snapshot_hash' => $row->snapshot_hash]], $list);
        $detail = $this->getJson('/api/v2/farm-season-archives/'.$row->id)->assertOk()->json('data');
        $this->assertSame(1, $detail['copy_number']);
        $this->assertSame(['id', 'farm_season_id', 'closed_version', 'copy_number', 'closed_at', 'snapshot_hash', 'snapshot'], array_keys($detail));
        $this->assertSame($row->snapshot_hash, CanonicalJson::hash($detail['snapshot']));
        $this->getJson('/api/v2/farm-season-archives/'.Str::uuid())->assertNotFound();
        $this->assertSame('farm_season_archive', DB::table('entity_identities')->where('entity_id', $row->id)->value('entity_type'));
    }

    public function test_legacy_close_writes_an_archive(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');

        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $this->operation('seasons', ['reason' => 'Musim selesai'], 'close', $ctx['season']['id'], 1))->assertOk();

        $row = DB::table('farm_season_archives')->where('farm_season_id', $farmId)->sole();
        $this->assertSame(2, (int) $row->closed_version);
        $this->assertSame($manager->id, (int) $row->closed_by);
        $snapshot = json_decode($row->snapshot, true);
        $this->assertSame($row->snapshot_hash, CanonicalJson::hash($snapshot));
        $this->assertSame('Musim selesai', $snapshot['close_notes']);
        $this->assertSame(DB::table('farm_seasons')->where('id', $farmId)->value('closed_at'),
            \Carbon\CarbonImmutable::parse($row->closed_at)->format('Y-m-d H:i:s.u'));
    }

    public function test_archive_is_unchanged_after_reopen_and_correction(): void
    {
        $this->fixture();
        $op = $this->sale();
        $this->close();
        $first = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->sole();

        $this->reopen();
        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', [...$this->salePayload([$this->line('gh1', '10', '30000'), $this->line('gh2', '10', '25000')]),
            'reason' => 'Harga salah'], 'update', $op['entity_id'], 1))->assertOk();
        $this->close('Tutup lagi');

        $rows = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->orderBy('closed_version')->get();
        $this->assertCount(2, $rows);
        $this->assertSame($first->snapshot_hash, $rows[0]->snapshot_hash);
        $this->assertSame($first->snapshot, $rows[0]->snapshot);
        $this->assertSame($first->closed_at, $rows[0]->closed_at);
        $this->assertSame('450000.00', json_decode($rows[0]->snapshot, true)['finance']['sales']['amount']);
        $second = json_decode($rows[1]->snapshot, true);
        $this->assertSame('550000.00', $second['finance']['sales']['amount']);
        $this->assertSame('Tutup lagi', $second['close_notes']);
        $this->assertSame($rows[1]->snapshot_hash, CanonicalJson::hash($second));
        $this->assertNotSame($rows[0]->snapshot_hash, $rows[1]->snapshot_hash);
        $this->assertSame([(int) $rows[1]->closed_version, (int) $rows[0]->closed_version],
            array_column($this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/archives')->assertOk()->json('data'), 'closed_version'));
    }

    public function test_archive_xlsx_reads_only_the_snapshot(): void
    {
        $this->fixture();
        $this->sale();
        $this->close();
        $archive = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->sole();
        // Live data changes behind the archive's back.
        DB::table('sales')->update(['total_amount' => '999999.00']);
        DB::table('sale_lines')->update(['exact_amount' => '777777.000000', 'variety_name' => 'Berubah']);
        DB::table('harvest_items')->update(['weight_kg' => '99.000000']);
        DB::table('farm_seasons')->where('id', $this->farmId)->update(['name' => 'Nama baru']);

        $response = $this->get('/api/v2/farm-season-archives/'.$archive->id.'/xlsx')->assertOk();

        $bytes = $response->getContent();
        $this->assertSame(hash('sha256', $bytes), $response->headers->get('X-Content-SHA256'));
        $this->assertStringContainsString('spreadsheetml.sheet', $response->headers->get('Content-Type'));
        $files = $this->unzip($bytes);
        $workbook = $files['xl/workbook.xml'];
        foreach (['Ringkasan per GH', 'Panen per varietas', 'Daftar penjualan'] as $name) {
            $this->assertStringContainsString('name="'.$name.'"', $workbook);
        }
        $all = $files['xl/worksheets/sheet1.xml'].$files['xl/worksheets/sheet2.xml'].$files['xl/worksheets/sheet3.xml'];
        $this->assertStringContainsString('Musim Akhir 2026', $all);
        $this->assertStringNotContainsString('Nama baru', $all);
        $this->assertStringNotContainsString('Berubah', $all);
        $this->assertStringNotContainsString('999999', $all);
        $this->assertStringNotContainsString('777777', $all);
        $this->assertStringNotContainsString('<v>99</v>', $all);
        $this->assertStringContainsString('<v>450000</v>', $files['xl/worksheets/sheet1.xml']);
        $this->assertStringContainsString('<v>200000</v>', $files['xl/worksheets/sheet3.xml']);
        $this->assertStringContainsString('<v>250000</v>', $files['xl/worksheets/sheet3.xml']);
        $this->assertStringContainsString('<v>450000</v>', $files['xl/worksheets/sheet3.xml']);
        $this->assertStringContainsString('<v>20</v>', $files['xl/worksheets/sheet2.xml']);
        $this->assertStringContainsString('Golden', $files['xl/worksheets/sheet2.xml']);
        $this->get('/api/v2/farm-season-archives/'.Str::uuid().'/xlsx')->assertNotFound();
    }

    public function test_worker_cannot_read_archives(): void
    {
        $this->fixture();
        $this->close();
        $archive = DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->value('id');
        $this->asUser($this->account('worker'));

        $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/close-check')->assertForbidden();
        $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/archives')->assertForbidden();
        $this->getJson('/api/v2/farm-season-archives/'.$archive)->assertForbidden();
        $this->getJson('/api/v2/farm-season-archives/'.$archive.'/xlsx')->assertForbidden();
    }
}
