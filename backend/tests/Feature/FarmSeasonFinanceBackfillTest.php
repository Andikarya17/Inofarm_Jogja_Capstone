<?php

namespace Tests\Feature;

use App\Domain\Cultivation\FarmSeasonMigration;
use App\Domain\Finance\FarmSeasonFinanceMigration;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Migration 26: cost sheets, sales and sale lines learn their farm season and greenhouse from the season-number grouping. */
class FarmSeasonFinanceBackfillTest extends FinanceTestCase
{
    /** Creates a greenhouse season (next number), group, one harvest and one sale; returns [season id, sale id]. */
    private function seasonWithSale(string $gh, string $variety, string $name, string $day, string $kg, string $price): array
    {
        $season = $this->createMaster('seasons', ['greenhouse_id' => $gh, 'name' => $name, 'start_date' => '2026-10-01', 'end_date' => null]);
        $group = $this->createMaster('planting_groups', ['season_id' => $season['id'], 'variety_id' => $variety,
            'name' => 'Kelompok '.$name, 'population' => 100, 'sowing_date' => '2026-10-01', 'transplant_date' => '2026-10-10']);
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => $day.'T12:00:00+07:00', 'notes' => '',
            'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '100']]]))->assertCreated();
        $grade = DB::table('harvest_items')->where('id', $item)->value('grade_id');
        $sale = $this->postJson('/api/v2/sales', $this->operation('sale', ['season_id' => $season['id'], 'paid_at' => $day.'T15:00:00+07:00',
            'payment_status' => 'paid', 'customer_name' => '', 'notes' => '', 'lines' => [['id' => (string) Str::uuid(), 'planting_group_id' => $group['id'],
                'grade_id' => $grade, 'quantity_kg' => $kg, 'fruit_count' => null, 'price_per_kg' => $price, 'buyer_grade' => null]]]))
            ->assertCreated()->json('data');

        return [$season['id'], $sale['id']];
    }

    /**
     * Two greenhouses, each with season number 1 (closed) and 2 (open), every season with one sale. Farm seasons are rebuilt
     * by the Fase 1 backfill into "Musim 1" and "Musim 2", and the Fase 2 columns are emptied as before migration 26.
     */
    private function fixture(): array
    {
        $this->asUser($this->account());
        $ghs = [];
        $amounts = ['GH A' => [['33.333', '30001'], ['12.5', '27000']], 'GH B' => [['7.777', '41000.5'], ['20', '25000']]];
        foreach ($amounts as $name => [[$kg, $price]]) {
            $gh = $this->createMaster('greenhouses', ['name' => $name])['id'];
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Varietas '.$name])['id'];
            [$season, $sale] = $this->seasonWithSale($gh, $variety, 'Musim pertama', '2026-10-20', $kg, $price);
            $ghs[$name] = ['id' => $gh, 'variety' => $variety, 'seasons' => [$season], 'sales' => [$sale]];
        }
        // Sheet 1 is filled while season 1 is open; a closed member locks it.
        $this->standardCosts('1500000.00', '2750000.00', 1);
        foreach ($amounts as $name => [, [$kg, $price]]) {
            DB::table('seasons')->where('id', $ghs[$name]['seasons'][0])->update(['status' => 'closed']);
            [$season, $sale] = $this->seasonWithSale($ghs[$name]['id'], $ghs[$name]['variety'], 'Musim kedua', '2026-11-20', $kg, $price);
            $ghs[$name]['seasons'][] = $season;
            $ghs[$name]['sales'][] = $sale;
        }
        $this->getJson('/api/v2/season-cost-sheets?sequence=2')->assertOk();

        $this->emptyFinanceColumns();
        DB::table('seasons')->update(['farm_season_id' => null]);
        DB::table('farm_seasons')->delete();
        FarmSeasonMigration::backfill();

        return $ghs;
    }

    private function emptyFinanceColumns(): void
    {
        DB::table('season_cost_sheets')->update(['farm_season_id' => null]);
        DB::table('sales')->update(['farm_season_id' => null]);
        DB::table('sale_lines')->update(['greenhouse_id' => null]);
    }

    private function farmSeasonId(string $name): string
    {
        return DB::table('farm_seasons')->where('name', $name)->value('id');
    }

    public function test_sheet_of_number_n_moves_to_the_farm_season_made_from_number_n(): void
    {
        $this->fixture();
        $musim1Id = $this->farmSeasonId('Musim 1');
        $musim2Id = $this->farmSeasonId('Musim 2');

        FarmSeasonFinanceMigration::backfill();

        $this->assertSame($musim1Id, DB::table('season_cost_sheets')->where('sequence', 1)->value('farm_season_id'));
        $this->assertSame($musim2Id, DB::table('season_cost_sheets')->where('sequence', 2)->value('farm_season_id'));
        // The filled lines stay with the sheet.
        $sheet1 = DB::table('season_cost_sheets')->where('sequence', 1)->value('id');
        $this->assertSame(0, bccomp('4250000.00', (string) DB::table('season_cost_lines')->where('sheet_id', $sheet1)->where('active', true)->sum('amount'), 2));
    }

    public function test_sheet_goes_to_the_farm_season_with_the_earliest_created_membership_of_that_number(): void
    {
        $this->fixture();
        $musim1Id = $this->farmSeasonId('Musim 1');
        // A later farm season that also holds a membership numbered 1 does not take the sheet.
        $later = (string) Str::uuid();
        DB::table('farm_seasons')->insert(['id' => $later, 'name' => 'Musim baru', 'name_key' => 'musim baru', 'start_date' => '2026-11-25',
            'status' => 'closed', 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
        $gh = $this->createMaster('greenhouses', ['name' => 'GH C'])['id'];
        DB::table('seasons')->insert(['id' => (string) Str::uuid(), 'greenhouse_id' => $gh, 'farm_season_id' => $later, 'name' => 'Musim baru',
            'start_date' => '2026-11-25', 'status' => 'closed', 'sequence' => 1, 'version' => 1, 'created_at' => now()->addMinute(), 'updated_at' => now()]);

        FarmSeasonFinanceMigration::backfill();

        $this->assertSame($musim1Id, DB::table('season_cost_sheets')->where('sequence', 1)->value('farm_season_id'));
        $this->assertSame(0, DB::table('season_cost_sheets')->where('farm_season_id', $later)->count());
    }

    public function test_sales_and_lines_get_farm_season_and_greenhouse(): void
    {
        $ghs = $this->fixture();
        $musim1Id = $this->farmSeasonId('Musim 1');
        $saleId = $ghs['GH A']['sales'][0];
        $ghA = $ghs['GH A']['id'];

        FarmSeasonFinanceMigration::backfill();

        $this->assertSame($musim1Id, DB::table('sales')->where('id', $saleId)->value('farm_season_id'));
        $this->assertSame($ghA, DB::table('sale_lines')->where('sale_id', $saleId)->value('greenhouse_id'));
        $this->assertSame($ghs['GH B']['id'], DB::table('sale_lines')->where('sale_id', $ghs['GH B']['sales'][1])->value('greenhouse_id'));
        $this->assertSame(0, DB::table('sales')->whereNull('farm_season_id')->count());
        $this->assertSame(0, DB::table('sale_lines')->whereNull('greenhouse_id')->count());
        // Legacy columns keep their values.
        $this->assertSame($ghA, DB::table('sales')->where('id', $saleId)->value('greenhouse_id'));
        $this->assertSame($ghs['GH A']['seasons'][0], DB::table('sales')->where('id', $saleId)->value('season_id'));
    }

    public function test_totals_per_number_equal_totals_per_farm_season(): void
    {
        $this->fixture();
        $before = DB::table('sales')->join('seasons', 'seasons.id', '=', 'sales.season_id')->where('sales.record_state', 'active')
            ->groupBy('seasons.sequence')->selectRaw('seasons.sequence AS n, SUM(sales.total_amount) AS total, COUNT(*) AS sales')
            ->get()->mapWithKeys(fn ($r) => [(int) $r->n => [(string) $r->total, (int) $r->sales]])->all();

        FarmSeasonFinanceMigration::backfill();

        $after = DB::table('sales')->join('farm_seasons', 'farm_seasons.id', '=', 'sales.farm_season_id')->where('sales.record_state', 'active')
            ->groupBy('farm_seasons.name')->selectRaw('farm_seasons.name AS name, SUM(sales.total_amount) AS total, COUNT(*) AS sales')
            ->get()->mapWithKeys(fn ($r) => [(int) str_replace('Musim ', '', $r->name) => [(string) $r->total, (int) $r->sales]])->all();
        ksort($before);
        ksort($after);

        // 33.333 x 30001 + 7.777 x 41000.5 and 12.5 x 27000 + 20 x 25000, each sale rounded HALF_UP once.
        $this->assertSame([1 => ['1318884.22', 2], 2 => ['837500.00', 2]], $before);
        $this->assertSame($before, $after);
    }

    public function test_backfill_runs_twice_without_changes(): void
    {
        $this->fixture();
        FarmSeasonFinanceMigration::backfill();
        $snapshot = fn () => [
            DB::table('season_cost_sheets')->orderBy('id')->get(['id', 'farm_season_id', 'sequence', 'version', 'updated_at'])->toArray(),
            DB::table('sales')->orderBy('id')->get(['id', 'farm_season_id', 'greenhouse_id', 'season_id', 'version', 'updated_at'])->toArray(),
            DB::table('sale_lines')->orderBy('id')->get(['id', 'greenhouse_id', 'updated_at'])->toArray(),
            DB::table('change_feed')->count(), DB::table('audit_logs')->count(),
        ];
        $first = $snapshot();

        FarmSeasonFinanceMigration::backfill();

        $this->assertEquals($first, $snapshot());
    }

    public function test_backfill_stops_when_a_season_has_no_farm_season(): void
    {
        $ghs = $this->fixture();
        DB::table('seasons')->where('id', $ghs['GH B']['seasons'][0])->update(['farm_season_id' => null]);

        $this->expectException(\RuntimeException::class);
        $this->expectExceptionMessage('belum masuk musim kebun');
        try {
            FarmSeasonFinanceMigration::backfill();
        } finally {
            $this->assertSame(4, DB::table('sales')->whereNull('farm_season_id')->count());
        }
    }

    /**
     * GH A, GH B and GH C each with season number 1, rebuilt into "Musim 1" by both backfills; GH A sells Rp 200.000. GH C is then
     * deactivated like "GH UJI AUDIT" and sells Rp 150.000 only when asked. Sheet 1 is Rp 4.250.000 per GH. Returns the farm season id.
     */
    private function inactiveMemberFixture(bool $inactiveSells): string
    {
        $this->asUser($this->account());
        $ids = [];
        foreach (['GH A', 'GH B', 'GH C'] as $name) {
            $gh = $this->createMaster('greenhouses', ['name' => $name])['id'];
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Varietas '.$name])['id'];
            match (true) {
                $name === 'GH A' => $this->seasonWithSale($gh, $variety, 'Musim pertama', '2026-10-20', '10', '20000'),
                $name === 'GH C' && $inactiveSells => $this->seasonWithSale($gh, $variety, 'Musim pertama', '2026-10-21', '5', '30000'),
                default => $this->createMaster('seasons', ['greenhouse_id' => $gh, 'name' => 'Musim pertama', 'start_date' => '2026-10-01', 'end_date' => null]),
            };
            $ids[$name] = $gh;
        }
        $this->standardCosts('1500000.00', '2750000.00', 1);
        $this->emptyFinanceColumns();
        DB::table('seasons')->update(['farm_season_id' => null]);
        DB::table('farm_seasons')->delete();
        FarmSeasonMigration::backfill();
        FarmSeasonFinanceMigration::backfill();
        DB::table('greenhouses')->where('id', $ids['GH C'])->update(['active' => false]);

        return $this->farmSeasonId('Musim 1');
    }

    /** Owner ruling 1 Dec 2026: farm-season finance counts active greenhouses only, so `?sequence=1` and `?farm_season_id=` agree. */
    private function assertSameAsNumberView(string $farmId): void
    {
        $old = $this->getJson('/api/v2/reports/season-overview?sequence=1')->assertOk()->json('data');
        $new = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farmId)->assertOk()->json('data');
        $o = $old['selected'];
        $n = $new['selected'];

        $this->assertSame('8500000.00', $o['cost_sheet']['farm']['tc']);
        // Revisi 11 Des 2026: the farm season takes VC from spend (none here), the number view keeps the sheet's VC; FC agrees.
        $this->assertSame(['fc' => '3000000.00', 'vc' => '0.00', 'tc' => '3000000.00'], $n['cost_sheet']['farm']);
        $this->assertSame($o['cost_sheet']['farm']['fc'], $n['cost_sheet']['farm']['fc']);
        $this->assertSame('200000.00', $o['sales']['amount']);
        foreach (['amount', 'kg', 'count', 'by_type'] as $key) {
            $this->assertSame($o['sales'][$key], $n['sales'][$key], "sales.$key");
        }
        $this->assertSame(array_column($o['weekly'], 'amount'), array_column($n['weekly'], 'amount'));
        $this->assertSame(['GH A', 'GH B'], array_column($o['by_greenhouse'], 'name'));
        $this->assertSame(array_column($o['by_greenhouse'], 'name'), array_column($n['by_greenhouse'], 'name'));
        $this->assertSame(array_column($o['by_greenhouse'], 'amount'), array_column($n['by_greenhouse'], 'amount'));
        $sequence = collect($old['sequences'])->firstWhere('sequence', 1);
        $farm = collect($new['farm_seasons'])->firstWhere('id', $farmId);
        foreach (['greenhouse_count', 'fc', 'sales_amount', 'sales_kg'] as $key) {
            $this->assertSame($sequence[$key], $farm[$key], "list.$key");
        }
        $this->assertSame(2, $farm['greenhouse_count']);
        $this->assertSame(2, $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0.greenhouse_count'));
        $this->assertSame(2, $this->getJson('/api/v2/season-cost-sheets?sequence=1')->assertOk()->json('data.0.greenhouse_count'));

        // The inactive greenhouse stays a member on the farm season page; only its money is left out.
        $page = $this->getJson('/api/v2/farm-seasons/'.$farmId)->assertOk()->json('data');
        $this->assertSame(['GH A', 'GH B', 'GH C'], array_column($page['members'], 'greenhouse_name'));
        $this->assertSame('200000.00', $page['sales_amount']);
        $summary = fn (string $query) => $this->get('/api/v2/reports/season-export?'.$query.'&parts=summary')->assertOk()->getContent();
        foreach (['sequence=1', 'farm_season_id='.$farmId] as $query) {
            $bytes = $summary($query);
            $path = tempnam(sys_get_temp_dir(), 'xlsx');
            file_put_contents($path, $bytes);
            $zip = new \ZipArchive;
            $this->assertTrue($zip->open($path) === true);
            $sheet = $zip->getFromName('xl/worksheets/sheet1.xml');
            $zip->close();
            @unlink($path);
            $this->assertStringContainsString('2 GH', $sheet, $query);
            $this->assertStringNotContainsString('GH C', $sheet, $query);
        }
    }

    public function test_inactive_member_without_sales_is_left_out_like_the_number_view(): void
    {
        $this->assertSameAsNumberView($this->inactiveMemberFixture(false));
    }

    public function test_inactive_member_with_a_sale_is_left_out_like_the_number_view(): void
    {
        $farmId = $this->inactiveMemberFixture(true);
        $this->assertSame(2, DB::table('sales')->where('farm_season_id', $farmId)->count());

        $this->assertSameAsNumberView($farmId);
    }

    public function test_nullable_columns_keep_their_foreign_keys_and_indexes(): void
    {
        $columns = fn (string $table, string $column) => DB::table('information_schema.COLUMNS')->where('TABLE_SCHEMA', DB::getDatabaseName())
            ->where('TABLE_NAME', $table)->where('COLUMN_NAME', $column)->value('IS_NULLABLE');
        $foreignKey = fn (string $table, string $column, string $target) => DB::table('information_schema.KEY_COLUMN_USAGE')
            ->where('TABLE_SCHEMA', DB::getDatabaseName())->where('TABLE_NAME', $table)->where('COLUMN_NAME', $column)
            ->where('REFERENCED_TABLE_NAME', $target)->exists();
        $indexed = fn (string $table, string $column, int $position) => DB::table('information_schema.STATISTICS')
            ->where('TABLE_SCHEMA', DB::getDatabaseName())->where('TABLE_NAME', $table)->where('COLUMN_NAME', $column)->where('SEQ_IN_INDEX', $position)->exists();

        foreach ([['sales', 'greenhouse_id', 'greenhouses'], ['sales', 'season_id', 'seasons'], ['change_feed', 'greenhouse_id', 'greenhouses'],
            ['sales', 'farm_season_id', 'farm_seasons'], ['sale_lines', 'greenhouse_id', 'greenhouses'], ['season_cost_sheets', 'farm_season_id', 'farm_seasons'],
            ['farm_season_archives', 'farm_season_id', 'farm_seasons'], ['farm_season_archives', 'closed_by', 'users']] as [$table, $column, $target]) {
            $this->assertTrue($foreignKey($table, $column, $target), "$table.$column FK");
        }
        foreach ([['sales', 'greenhouse_id'], ['sales', 'season_id'], ['change_feed', 'greenhouse_id'], ['season_cost_sheets', 'sequence'],
            ['sales', 'farm_season_id'], ['sale_lines', 'greenhouse_id'], ['season_cost_sheets', 'farm_season_id']] as [$table, $column]) {
            $this->assertSame('YES', $columns($table, $column), "$table.$column nullable");
        }
        $this->assertSame('NO', $columns('farm_season_archives', 'snapshot_hash'));
        // sale_scope_date and change_feed (greenhouse_id, sequence) still lead with greenhouse_id.
        $this->assertTrue($indexed('sales', 'greenhouse_id', 1));
        $this->assertTrue($indexed('change_feed', 'greenhouse_id', 1));
        $this->assertTrue($indexed('sales', 'paid_at', 2));
        $this->assertTrue($indexed('sale_lines', 'active', 2));
        $unique = fn (string $table, string $column) => DB::table('information_schema.STATISTICS')->where('TABLE_SCHEMA', DB::getDatabaseName())
            ->where('TABLE_NAME', $table)->where('COLUMN_NAME', $column)->where('NON_UNIQUE', 0)->exists();
        $this->assertTrue($unique('season_cost_sheets', 'sequence'));
        $this->assertTrue($unique('season_cost_sheets', 'farm_season_id'));
        $this->assertTrue($unique('farm_season_archives', 'closed_version'));
    }
}
