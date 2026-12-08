<?php

namespace Tests\Feature;

use Carbon\Carbon;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceSeasonDepreciationTest extends FinanceTestCase
{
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
        if ($this->manager !== null) {
            $this->asUser($this->manager);
        }
    }

    private ?\App\Models\User $manager = null;

    private function manager(): \App\Models\User
    {
        return $this->manager ??= $this->account();
    }

    /** Active greenhouses with the given names; returns name => id. */
    private function greenhouses(array $names): array
    {
        $this->asUser($this->manager());
        $gh = [];
        foreach ($names as $name) {
            $gh[$name] = $this->createMaster('greenhouses', ['name' => $name])['id'];
        }

        return $gh;
    }

    private function farm(array $greenhouseIds, string $startDate, string $name = 'Musim Aset'): string
    {
        return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => $startDate, 'notes' => null, 'greenhouse_ids' => array_values($greenhouseIds)]))->assertCreated()->json('data.id');
    }

    private function farmVersion(string $farmId): int
    {
        return (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');
    }

    private function close(string $farmId): array
    {
        $op = $this->operation('farm_season', ['notes' => null], 'close', $farmId, $this->farmVersion($farmId));
        $this->postJson('/api/v2/farm-seasons/'.$farmId.'/close', $op)->assertOk();

        return $op;
    }

    private function reopen(string $farmId): void
    {
        $this->postJson('/api/v2/farm-seasons/'.$farmId.'/reopen', $this->operation('farm_season', ['reason' => 'Koreksi'], 'reopen', $farmId, $this->farmVersion($farmId)))->assertOk();
    }

    /** Buys an asset of 1,000,000 with residual 200,000 over two years (400,000 a year); returns its id. */
    private function buy(string $greenhouseId, string $date, string $cost = '1000000', string $residual = '200000'): string
    {
        $op = $this->operation('asset', ['greenhouse_id' => $greenhouseId, 'name' => 'Mesin diesel', 'cost' => $cost, 'residual' => $residual,
            'life_years' => 2, 'paid_at' => $date.'T08:00:00+07:00', 'notes' => '']);
        $this->postJson('/api/v2/assets', $op)->assertCreated();

        return $op['entity_id'];
    }

    private function member(string $farmId, string $greenhouseId): object
    {
        return DB::table('seasons')->where('farm_season_id', $farmId)->where('greenhouse_id', $greenhouseId)->sole();
    }

    private function autoRows(): \Illuminate\Support\Collection
    {
        return DB::table('depreciation_allocations')->where('origin', 'auto')->orderBy('period_start')->get();
    }

    public function test_close_creates_quarter_depreciation_per_asset_per_greenhouse(): void
    {
        $this->at('2026-01-05 08:00');
        $gh = $this->greenhouses(['A', 'B']);
        $assets = ['A' => $this->buy($gh['A'], '2026-01-05'), 'B' => $this->buy($gh['B'], '2026-01-05')];
        $farm = $this->farm($gh, '2026-01-10');
        $this->at('2026-04-01 10:00');

        $op = $this->close($farm);

        foreach ($gh as $name => $id) {
            $season = $this->member($farm, $id);
            $rows = DB::table('depreciation_allocations')->where('asset_id', $assets[$name])->get();
            $this->assertCount(1, $rows);
            $row = $rows[0];
            $this->assertSame('auto', $row->origin);
            $this->assertSame('active', $row->record_state);
            $this->assertSame('100000.00', $row->amount);
            $this->assertSame('400000.00', $row->year_budget);
            $this->assertSame('2026-01-10', $row->period_start);
            $this->assertSame('2026-04-01', $row->period_end);
            $this->assertSame($season->id, $row->season_id);
            $this->assertSame($season->id, $row->usage_reference);
            $this->assertSame('Otomatis: tutup '.$season->name, $row->allocation_basis);
            $this->assertSame($id, $row->greenhouse_id);
            $audit = DB::table('audit_logs')->where('entity_type', 'depreciation_allocation')->where('entity_id', $row->id)->sole();
            $this->assertSame($op['operation_id'], $audit->operation_id);
            $feed = DB::table('change_feed')->where('entity_type', 'depreciation_allocation')->where('entity_id', $row->id)->sole();
            $this->assertSame('manager', $feed->audience);
            $this->assertSame($id, $feed->greenhouse_id);
        }
    }

    public function test_asset_bought_after_close_date_is_skipped(): void
    {
        $this->at('2026-01-05 08:00');
        $gh = $this->greenhouses(['A']);
        $farm = $this->farm($gh, '2026-01-05');
        $this->at('2026-04-01 10:00');
        $this->buy($gh['A'], '2026-04-01');
        // Recorded on the closing day with a later purchase date is impossible (not after today), so move the date forward.
        DB::table('assets')->update(['in_service_date' => '2026-04-02']);

        $this->close($farm);

        $this->assertCount(0, DB::table('depreciation_allocations')->get());
    }

    public function test_reopen_cancels_and_reclose_reactivates_same_row(): void
    {
        $this->at('2026-01-05 08:00');
        $gh = $this->greenhouses(['A']);
        $this->buy($gh['A'], '2026-01-05');
        $farm = $this->farm($gh, '2026-01-10');
        $this->at('2026-04-01 10:00');
        $this->close($farm);

        $this->reopen($farm);
        $this->assertSame(['cancelled'], $this->autoRows()->pluck('record_state')->all());
        $this->at('2026-05-01 10:00');
        $this->close($farm);

        $rows = $this->autoRows();
        $this->assertCount(1, $rows);
        $this->assertSame('active', $rows[0]->record_state);
        $this->assertEquals(3, $rows[0]->version);
        $this->assertSame('2026-05-01', $rows[0]->period_end);
        $this->assertSame('100000.00', $rows[0]->amount);
    }

    public function test_manual_allocation_for_same_season_is_skipped(): void
    {
        $this->at('2026-01-05 08:00');
        $ctx = $this->context($this->manager());
        $asset = $this->buy($ctx['gh']['id'], '2026-01-05');
        $this->postJson('/api/v2/depreciation-allocations', $this->operation('depreciation_allocation', ['asset_id' => $asset,
            'season_id' => $ctx['season']['id'], 'usage_reference' => (string) Str::uuid(), 'usage_year' => 1, 'period_start' => '2026-01-05',
            'period_end' => '2026-02-01', 'amount' => '350000', 'allocation_basis' => 'Alokasi manual sintetis']))->assertCreated();
        $this->at('2026-03-01 10:00');
        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $this->operation('seasons', ['reason' => 'Selesai'], 'close', $ctx['season']['id'], 1))->assertOk();

        $this->assertCount(0, $this->autoRows());

        // The next season of the same year only gets what is left of the year budget.
        $next = $this->createMaster('seasons', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Musim kedua', 'start_date' => '2026-03-05', 'end_date' => null]);
        $this->at('2026-06-01 10:00');
        $this->postJson('/api/v2/seasons/'.$next['id'].'/close', $this->operation('seasons', ['reason' => 'Selesai'], 'close', $next['id'], 1))->assertOk();
        $rows = $this->autoRows();
        $this->assertCount(1, $rows);
        $this->assertSame('50000.00', $rows[0]->amount);
        $this->assertSame($next['id'], $rows[0]->season_id);
    }

    public function test_inactive_member_still_depreciates_on_close(): void
    {
        $this->at('2026-01-05 08:00');
        $gh = $this->greenhouses(['A', 'B']);
        $asset = $this->buy($gh['B'], '2026-01-05');
        $farm = $this->farm($gh, '2026-01-10');
        DB::table('greenhouses')->where('id', $gh['B'])->update(['active' => false]);
        $this->at('2026-04-01 10:00');

        $this->close($farm);

        $rows = DB::table('depreciation_allocations')->where('asset_id', $asset)->where('record_state', 'active')->get();
        $this->assertCount(1, $rows);
        $this->assertSame('100000.00', $rows[0]->amount);
    }

    public function test_total_never_exceeds_depreciable_value(): void
    {
        $this->at('2026-01-01 08:00');
        $gh = $this->greenhouses(['A']);
        $asset = $this->buy($gh['A'], '2026-01-01');
        $seasons = [
            ['2026-01-10', '2026-03-01'], ['2026-03-05', '2026-06-01'], ['2026-06-05', '2026-09-01'],
            ['2027-01-05', '2027-02-01'], ['2027-02-05', '2027-04-01'], ['2027-04-05', '2027-06-01'], ['2027-06-05', '2027-08-01'], ['2027-08-05', '2027-10-01'],
            ['2028-01-05', '2028-03-01'],
        ];
        foreach ($seasons as $i => [$start, $close]) {
            $this->at($start.' 08:00');
            $farm = $this->farm($gh, $start, 'Musim '.($i + 1));
            $this->at($close.' 10:00');
            $this->close($farm);
        }

        $rows = DB::table('depreciation_allocations')->where('asset_id', $asset)->where('record_state', 'active')->get();
        $this->assertLessThanOrEqual(0, bccomp((string) $rows->sum('amount'), '800000', 2));
        $this->assertSame('300000.00', number_format((float) $rows->where('usage_year', 1)->sum('amount'), 2, '.', ''));
        $this->assertCount(3, $rows->where('usage_year', 1));
        $this->assertSame('400000.00', number_format((float) $rows->where('usage_year', 2)->sum('amount'), 2, '.', ''));
        $this->assertCount(4, $rows->where('usage_year', 2));
        $this->assertCount(0, $rows->where('period_start', '>=', '2028-01-01'));
    }

    public function test_legacy_single_greenhouse_close_also_depreciates(): void
    {
        $this->at('2026-01-05 08:00');
        $ctx = $this->context($this->manager());
        $asset = $this->buy($ctx['gh']['id'], '2026-01-05');
        $this->at('2026-03-01 10:00');

        $op = $this->operation('seasons', ['reason' => 'Selesai'], 'close', $ctx['season']['id'], 1);
        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $op)->assertOk();

        $rows = $this->autoRows();
        $this->assertCount(1, $rows);
        $this->assertSame($asset, $rows[0]->asset_id);
        $this->assertSame('100000.00', $rows[0]->amount);
        $this->assertSame('Otomatis: tutup Musim sintetis', $rows[0]->allocation_basis);
        $this->assertSame($op['operation_id'], DB::table('audit_logs')->where('entity_id', $rows[0]->id)->value('operation_id'));

        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/reopen', $this->operation('seasons', ['reason' => 'Koreksi'], 'reopen', $ctx['season']['id'], 2))->assertOk();
        $this->assertSame('cancelled', $this->autoRows()[0]->record_state);
    }

    /** Ids, names, versions and timestamps differ between the two farms; every number must not. */
    private function numbers(mixed $value): mixed
    {
        if (! is_array($value)) {
            return $value;
        }
        $out = [];
        foreach ($value as $key => $item) {
            if (is_string($key) && preg_match('/(^id$|_id$|_ids$|name|version|_at$|_by$|hash|notes|recorded|sequence)/', $key)) {
                continue;
            }
            $out[$key] = $this->numbers($item);
        }

        return $out;
    }

    public function test_finance_numbers_unchanged(): void
    {
        $this->at('2026-01-05 08:00');
        $gh = $this->greenhouses(['A1', 'B1', 'A2', 'B2']);
        $this->buy($gh['A1'], '2026-01-05');
        $with = $this->farm(['A1' => $gh['A1'], 'B1' => $gh['B1']], '2026-01-10', 'Musim X');
        $without = $this->farm(['A2' => $gh['A2'], 'B2' => $gh['B2']], '2026-01-10', 'Musim Y');
        $this->at('2026-04-01 10:00');
        $this->close($with);
        $this->close($without);
        $this->assertCount(1, $this->autoRows());

        foreach ([$with, $without] as $farm) {
            $read[$farm] = [
                'overview' => $this->numbers($this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farm)->assertOk()->json('data')),
                'sheet' => $this->numbers($this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm)->assertOk()->json('data.0')),
                // Uang keluar nyata (Fase 3) shows the depreciation on purpose; every official number must not move.
                'archive' => $this->numbers(array_diff_key(json_decode((string) DB::table('farm_season_archives')->where('farm_season_id', $farm)->value('snapshot'), true), ['spending' => 1])),
            ];
        }
        $this->assertNotEmpty($read[$with]['overview']);
        $this->assertSame($read[$without], $read[$with]);
    }
}
