<?php

namespace Tests\Feature;

use App\Domain\Cultivation\FarmSeasonMigration;
use App\Domain\Finance\FarmSeasonFinanceMigration;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Musim kebun Fase 5 Task 1: the read-only preflight before migrations 25 and 26, and the compare after them. */
class FarmSeasonPreflightTest extends FinanceTestCase
{
    private string $dir;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().DIRECTORY_SEPARATOR.'farm-season-preflight-'.Str::uuid();
    }

    protected function tearDown(): void
    {
        foreach (glob($this->dir.DIRECTORY_SEPARATOR.'*') ?: [] as $file) {
            @unlink($file);
        }
        @rmdir($this->dir);
        parent::tearDown();
    }

    /** One season (next number) in [$gh] with one group, a 100 kg Layak harvest and one paid sale; returns [season id, sale id]. */
    private function seasonWithSale(string $gh, string $variety, string $day, string $kg, string $price): array
    {
        $season = $this->createMaster('seasons', ['greenhouse_id' => $gh, 'name' => 'Musim pertama', 'start_date' => '2026-10-01', 'end_date' => null]);
        $group = $this->createMaster('planting_groups', ['season_id' => $season['id'], 'variety_id' => $variety,
            'name' => 'Kelompok', 'population' => 100, 'sowing_date' => '2026-10-01', 'transplant_date' => '2026-10-10']);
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
     * GH A and GH B, each with season number 1 and one sale, and sheet 1 filled; then the farm-season columns are emptied
     * and farm_seasons removed, as on a database before migrations 25 and 26. Returns [GH A id, GH A sale id].
     */
    private function legacyFixture(): array
    {
        $this->asUser($this->account());
        $out = [];
        foreach (['GH A' => ['33.333', '30001'], 'GH B' => ['7.777', '41000.5']] as $name => [$kg, $price]) {
            $gh = $this->createMaster('greenhouses', ['name' => $name])['id'];
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Golden '.$name])['id'];
            [, $sale] = $this->seasonWithSale($gh, $variety, '2026-10-20', $kg, $price);
            $out[$name] = [$gh, $sale];
        }
        $this->standardCosts('1500000.00', '2750000.00', 1);
        DB::table('season_cost_sheets')->update(['farm_season_id' => null]);
        DB::table('sales')->update(['farm_season_id' => null]);
        DB::table('sale_lines')->update(['greenhouse_id' => null]);
        DB::table('seasons')->update(['farm_season_id' => null]);
        DB::table('farm_seasons')->delete();

        return $out['GH A'];
    }

    private function backfill(): void
    {
        FarmSeasonMigration::backfill();
        FarmSeasonFinanceMigration::backfill();
    }

    private function preflight(): string
    {
        $path = $this->dir.DIRECTORY_SEPARATOR.'preflight.json';
        $this->artisan('inofarm:farm-season-preflight', ['--out' => $path])->assertExitCode(0);
        $this->assertFileExists($path);

        return $path;
    }

    /** Row count of every table plus the money columns that matter, to prove nothing was written. */
    private function checksum(): array
    {
        $tables = collect(DB::select('SELECT TABLE_NAME AS t FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = ?', [DB::getDatabaseName(), 'BASE TABLE']))
            ->pluck('t')->sort()->values();

        return ['rows' => $tables->mapWithKeys(fn ($t) => [$t => DB::table($t)->count()])->all(),
            'sales' => (string) DB::table('sales')->sum('total_amount'), 'cost_lines' => (string) DB::table('season_cost_lines')->sum('amount'),
            'seasons' => DB::table('seasons')->orderBy('id')->pluck('farm_season_id', 'id')->all()];
    }

    public function test_preflight_reports_sequences_and_writes_nothing(): void
    {
        $this->legacyFixture();
        $before = $this->checksum();

        $report = json_decode(file_get_contents($this->preflight()), true, flags: JSON_THROW_ON_ERROR);

        $this->assertEquals($before, $this->checksum());
        $this->assertSame(DB::getDatabaseName(), $report['database']);
        $this->assertSame([], $report['pending_migrations']);
        $this->assertSame([], $report['open_conflicts']);
        $this->assertCount(1, $report['sequences']);
        $one = $report['sequences'][0];
        $this->assertSame(1, $one['sequence']);
        $this->assertSame(['GH A', 'GH B'], array_column($one['greenhouses'], 'name'));
        $this->assertSame([true, true], array_column($one['greenhouses'], 'active'));
        // 33.333 x 30001 = 1000023.33 and 7.777 x 41000.5 = 318860.89, each sale rounded once.
        $this->assertSame('1318884.22', $one['sales_amount']);
        $this->assertSame(2, $one['sales_count']);
        $this->assertSame('200.000000', $one['harvest_saleable_kg']);
        $this->assertSame('0.000000', $one['harvest_defective_kg']);
        $this->assertSame('4250000.00', $one['cost_sheet_tc']);
        $this->assertSame(2, $report['counts']['sales']);
    }

    public function test_preflight_lists_open_conflicts(): void
    {
        [$ghA] = $this->legacyFixture();
        DB::table('seasons')->insert(['id' => (string) Str::uuid(), 'greenhouse_id' => $ghA, 'name' => 'Musim ganda', 'start_date' => '2026-11-01',
            'status' => 'open', 'sequence' => 2, 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
        $path = $this->dir.DIRECTORY_SEPARATOR.'preflight.json';

        // A greenhouse with two open seasons would stop migration 25, so the preflight fails and names it.
        $this->artisan('inofarm:farm-season-preflight', ['--out' => $path])->assertExitCode(1);

        $report = json_decode(file_get_contents($path), true, flags: JSON_THROW_ON_ERROR);
        $this->assertSame(['GH A'], array_column($report['open_conflicts'], 'name'));
        $this->assertSame(['Musim ganda', 'Musim pertama'], collect($report['open_conflicts'][0]['seasons'])->pluck('name')->sort()->values()->all());
    }

    public function test_compare_detects_equal_totals_after_backfill(): void
    {
        $this->legacyFixture();
        $path = $this->preflight();
        $this->backfill();

        $this->artisan('inofarm:farm-season-preflight', ['--compare' => $path])
            ->expectsOutputToContain('Musim 1: SAMA')->assertExitCode(0);
    }

    public function test_compare_fails_on_changed_total(): void
    {
        [, $sale] = $this->legacyFixture();
        $path = $this->preflight();
        $this->backfill();
        DB::table('sales')->where('id', $sale)->update(['total_amount' => '1000024.33']);

        $this->artisan('inofarm:farm-season-preflight', ['--compare' => $path])
            ->expectsOutputToContain('Musim 1: BEDA')->assertExitCode(1);
    }

    public function test_preflight_counts_sales_without_lines(): void
    {
        [, $sale] = $this->legacyFixture();
        // A sale from before migration 24 has items only.
        DB::table('sale_items')->where('sale_id', $sale)->update(['sale_line_id' => null]);
        DB::table('sale_lines')->where('sale_id', $sale)->delete();

        $report = json_decode(file_get_contents($path = $this->preflight()), true, flags: JSON_THROW_ON_ERROR);
        $this->assertSame('1318884.22', $report['sequences'][0]['sales_amount']);
        $this->assertSame(1, $report['counts']['sale_lines']);

        $this->backfill();
        $this->artisan('inofarm:farm-season-preflight', ['--compare' => $path])
            ->expectsOutputToContain('Musim 1: SAMA')->assertExitCode(0);
    }

    public function test_preflight_reports_pending_migrations(): void
    {
        $this->legacyFixture();
        DB::table('migrations')->where('migration', '2026_12_01_000026_farm_season_finance')->delete();

        $report = json_decode(file_get_contents($this->preflight()), true, flags: JSON_THROW_ON_ERROR);

        $this->assertSame(['2026_12_01_000026_farm_season_finance'], $report['pending_migrations']);
    }
}
