<?php

namespace Tests\Feature;

use App\Domain\Finance\FarmFeasibility;
use App\Domain\Finance\InvestmentEvaluation;
use App\Models\User;
use Carbon\Carbon;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Fase 4 (KF-11): kelayakan kebun is computed from recorded assets, paid sales and farm season cost sheets. */
class FarmFeasibilityTest extends FinanceTestCase
{
    /**
     * TC per greenhouse 4.000.000, of which Biaya penyusutan 500.000. Since revisi 11 Des 2026 the VC lines of the sheet do not
     * count; season() records the same VC (1.000.000 per greenhouse) as spend, so the hand calculation stays.
     */
    private const SHEET = ['Biaya penyusutan' => '500000.00', 'Sewa tanah' => '1000000.00', 'Tenaga kerja' => '1500000.00',
        'Cocopeat/rockwool' => '300000.00', 'Nutrisi AB Mix' => '400000.00', 'Nutrisi tambahan dan pestisida' => '100000.00', 'Benih' => '200000.00'];

    private ?User $manager = null;

    /** @var array<string, string> greenhouse name => id */
    private array $gh = [];

    /** @var array<string, string> greenhouse name => "Golden" variety id */
    private array $variety = [];

    private string $pompa;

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

    private function greenhouses(): void
    {
        $this->at('2025-01-05 08:00');
        foreach (['GH1', 'GH2'] as $name) {
            $this->gh[$name] = $this->createMaster('greenhouses', ['name' => $name])['id'];
            $this->variety[$name] = $this->createMaster('varieties', ['greenhouse_id' => $this->gh[$name], 'name' => 'Golden'])['id'];
        }
    }

    /** A farm season of GH1 and GH2 with the filled sheet and 100 kg Layak harvested in each greenhouse. */
    private function season(string $name, string $start): array
    {
        $this->at($start.' 08:00');
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => array_values($this->gh)]))->assertCreated()->json('data');
        $this->fillSheet($farm['id'], self::SHEET);
        $vc = bcadd('0', (string) array_sum(array_map('floatval', array_intersect_key(self::SHEET, array_flip(['Cocopeat/rockwool', 'Nutrisi AB Mix',
            'Nutrisi tambahan dan pestisida', 'Benih'])))), 2);
        $benih = collect($this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk()->json('data.0.lines'))->firstWhere('name', 'Benih')['id'];
        foreach ($this->gh as $id) {
            $this->postJson('/api/v2/expenses', $this->operation('expense', ['greenhouse_id' => $id, 'cost_line_id' => $benih,
                'paid_at' => $start.'T08:00:00+07:00', 'amount' => $vc, 'notes' => '']))->assertCreated();
        }
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        $stock = [];
        foreach ($this->gh as $gh => $id) {
            $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$id], 'variety_id' => $this->variety[$gh],
                'name' => 'Golden', 'population' => 100, 'sowing_date' => $start, 'transplant_date' => $start])['id'];
            $item = (string) Str::uuid();
            $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group, 'occurred_at' => $start.'T07:00:00+07:00',
                'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '100']]]))->assertCreated();
            $stock[$gh] = ['group' => $group, 'grade' => DB::table('harvest_items')->where('id', $item)->value('grade_id')];
        }

        return ['id' => $farm['id'], 'stock' => $stock];
    }

    private function fillSheet(string $farmId, array $amounts): void
    {
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0');
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => array_key_exists($line['name'], $amounts) ? $amounts[$line['name']] : $line['amount']], $sheet['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();
    }

    /** One paid sale of 1 kg per greenhouse at [$price], so a one-greenhouse sale totals [$price]. */
    private function sale(array $season, string $paidAt, string $price, array $greenhouses = ['GH1']): string
    {
        $this->at(CarbonImmutable::parse($paidAt)->addMinute()->toIso8601String());
        $lines = array_map(fn ($gh) => ['id' => (string) Str::uuid(), 'planting_group_id' => $season['stock'][$gh]['group'],
            'grade_id' => $season['stock'][$gh]['grade'], 'quantity_kg' => '1', 'fruit_count' => null, 'price_per_kg' => $price, 'buyer_grade' => null], $greenhouses);
        $op = $this->operation('sale', ['farm_season_id' => $season['id'], 'paid_at' => $paidAt, 'payment_status' => 'paid',
            'customer_type' => 'retail', 'customer_name' => 'Toko', 'notes' => '', 'lines' => $lines]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();

        return $op['entity_id'];
    }

    private function buy(string $greenhouse, string $name, string $cost, string $paidAt): string
    {
        $this->at(CarbonImmutable::parse($paidAt)->addMinute()->toIso8601String());
        $op = $this->operation('asset', ['greenhouse_id' => $this->gh[$greenhouse], 'name' => $name, 'cost' => $cost, 'residual' => '0',
            'life_years' => 5, 'paid_at' => $paidAt, 'notes' => '']);
        $this->postJson('/api/v2/assets', $op)->assertCreated();

        return $op['entity_id'];
    }

    private function cancel(string $resource, string $type, string $id): void
    {
        $this->postJson('/api/v2/'.$resource.'/'.$id.'/cancel', $this->operation($type, ['reason' => 'Salah catat'], 'cancel', $id, 1))->assertOk();
    }

    private function close(array $season, string $wib): void
    {
        $this->at($wib);
        $this->postJson('/api/v2/farm-seasons/'.$season['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $season['id'],
            (int) DB::table('farm_seasons')->where('id', $season['id'])->value('version')))->assertOk();
    }

    /** The spec's example farm; the callbacks add records while a season is still open. */
    private function example(?callable $inOne = null, ?callable $inTwo = null, bool $closeTwo = true): array
    {
        $this->greenhouses();
        $this->pompa = $this->buy('GH1', 'Pompa', '10000000', '2025-01-10T08:00:00+07:00');
        $one = $this->season('Musim 1', '2025-02-01');
        $this->sale($one, '2025-04-10T09:00:00+07:00', '9000000');
        $inOne && $inOne($one);
        $this->close($one, '2025-06-01 10:00');
        $two = $this->season('Musim 2', '2026-02-01');
        $this->buy('GH2', 'Selang', '2000000', '2026-03-01T08:00:00+07:00');
        $this->sale($two, '2026-04-10T09:00:00+07:00', '12000000');
        $inTwo && $inTwo($two);
        if ($closeTwo) {
            $this->close($two, '2026-06-01 10:00');
        }

        return [$one, $two];
    }

    private function build(?string $base = '2025-01-01', int $years = 3, ?string $rate = '6', ?string $projection = '5000000'): array
    {
        return app(FarmFeasibility::class)->build($this->manager, $base, $years, $rate, $projection, CarbonImmutable::parse('2027-03-01', 'Asia/Jakarta'));
    }

    public function test_example_farm_matches_hand_calculation(): void
    {
        [$one] = $this->example();

        $report = $this->build();

        $this->assertSame([true, '2025-01-01', 3, '6', '5000000.00', '2027-03-01', InvestmentEvaluation::VERSION], [$report['has_data'], $report['base_date'],
            $report['horizon_years'], $report['rate_percent'], $report['projection'], $report['today'], $report['formula_version']]);
        $this->assertSame(['amount' => '10000000.00', 'assets' => [['id' => $this->pompa, 'name' => 'Pompa', 'greenhouse_name' => 'GH1',
            'in_service_date' => '2025-01-10', 'cost' => '10000000.00']]], $report['initial']);
        $this->assertSame(['year' => 1, 'period_start' => '2025-01-01', 'period_end' => '2025-12-31', 'kind' => 'actual', 'amount' => '2000000.00',
            'sales' => '9000000.00', 'standard_cost' => '7000000.00', 'asset_purchases' => '0.00',
            'farm_seasons' => [['id' => $one['id'], 'name' => 'Musim 1']], 'reasons' => []], $report['years'][0]);
        $two = $report['years'][1];
        $this->assertSame(['actual', '12000000.00', '7000000.00', '2000000.00', '3000000.00'],
            [$two['kind'], $two['sales'], $two['standard_cost'], $two['asset_purchases'], $two['amount']]);
        $three = $report['years'][2];
        $this->assertSame(['projection', '2027-01-01', '2027-12-31', '5000000.00', []],
            [$three['kind'], $three['period_start'], $three['period_end'], $three['amount'], $three['reasons']]);

        $metrics = $report['metrics'];
        $this->assertSame('-1245121.81', $metrics['NPV']['value']);
        $this->assertSame(0, bccomp($metrics['IRR']['value'], '0', 6));
        $this->assertSame(0, bccomp($metrics['PP']['value'], '3', 2));
        $this->assertNull($metrics['DPP']['value']);
        $this->assertSame(InvestmentEvaluation::calculate('10000000.00', ['2000000.00', '3000000.00', '5000000.00'], '0.06000000', 'interpolation', true), $metrics);
    }

    public function test_empty_rate_and_projection_leave_indicators_unavailable(): void
    {
        $this->example();

        $noRate = $this->build(rate: null);
        $this->assertNull($noRate['rate_percent']);
        $this->assertNull($noRate['metrics']['NPV']['value']);
        $this->assertContains('Diskonto belum dipilih.', $noRate['metrics']['NPV']['reasons']);
        $this->assertNull($noRate['metrics']['DPP']['value']);
        $this->assertNotNull($noRate['metrics']['IRR']['value']);
        $this->assertNotNull($noRate['metrics']['PP']['value']);

        $noProjection = $this->build(projection: null);
        $this->assertNull($noProjection['projection']);
        $this->assertNull($noProjection['years'][2]['amount']);
        $this->assertSame(['Perkiraan kas per tahun belum diisi.'], $noProjection['years'][2]['reasons']);
        $this->assertSame(['0.00', '0.00', '0.00'], [$noProjection['years'][2]['sales'], $noProjection['years'][2]['standard_cost'], $noProjection['years'][2]['asset_purchases']]);
        $this->assertNull($noProjection['metrics']['NPV']['value']);
    }

    public function test_incomplete_cost_sheet_makes_that_year_unknown(): void
    {
        $this->example(inTwo: fn ($two) => $this->fillSheet($two['id'], ['Sewa tanah' => null]));

        $report = $this->build();

        $two = $report['years'][1];
        $this->assertSame([null, null, ['Lembar biaya Musim 2 belum lengkap.']], [$two['amount'], $two['standard_cost'], $two['reasons']]);
        $this->assertSame(['12000000.00', '2000000.00'], [$two['sales'], $two['asset_purchases']]);
        $this->assertSame('2000000.00', $report['years'][0]['amount']);
        $this->assertNull($report['metrics']['NPV']['value']);
    }

    public function test_sale_late_on_31_december_wib_counts_in_that_year(): void
    {
        $this->greenhouses();
        $one = $this->season('Musim 1', '2025-02-01');
        $this->sale($one, '2025-12-31T23:30:00+07:00', '100000');
        $this->sale($one, '2026-01-01T00:10:00+07:00', '20000');

        $report = $this->build();

        $this->assertSame(['100000.00', '20000.00'], [$report['years'][0]['sales'], $report['years'][1]['sales']]);
    }

    public function test_cancelled_records_do_not_count(): void
    {
        $this->example(
            inOne: function ($one) {
                $this->cancel('sales', 'sale', $this->sale($one, '2025-04-11T09:00:00+07:00', '500000'));
                $this->cancel('assets', 'asset', $this->buy('GH1', 'Batal tahun 1', '3000000', '2025-04-13T08:00:00+07:00'));
            },
            inTwo: fn () => $this->cancel('assets', 'asset', $this->buy('GH1', 'Batal tahun 2', '4000000', '2026-04-13T08:00:00+07:00')),
        );

        $report = $this->build();

        $this->assertSame('10000000.00', $report['initial']['amount']);
        $this->assertCount(1, $report['initial']['assets']);
        $this->assertSame(['9000000.00', '12000000.00'], [$report['years'][0]['sales'], $report['years'][1]['sales']]);
        $this->assertSame('2000000.00', $report['years'][1]['asset_purchases']);
    }

    public function test_running_season_counts_active_greenhouses_only(): void
    {
        [, $two] = $this->example(inTwo: function ($two) {
            $this->sale($two, '2026-04-11T09:00:00+07:00', '1000000', ['GH2']);
            $this->sale($two, '2026-04-12T09:00:00+07:00', '250000', ['GH1', 'GH2']);
        }, closeTwo: false);
        DB::table('greenhouses')->where('id', $this->gh['GH2'])->update(['active' => false]);
        $this->at('2027-03-01 09:00');

        $year = $this->build()['years'][1];

        $this->assertSame('3500000.00', $year['standard_cost']);
        // K1: the GH2-only sale is left out, the cross-greenhouse sale counts in full, exactly as Keuangan shows it.
        $this->assertSame('12500000.00', $year['sales']);
        $this->assertSame($year['sales'], $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$two['id'])->assertOk()->json('data.selected.sales.amount'));

        $this->close($two, '2027-03-01 10:00');
        $closed = $this->build()['years'][1];
        $this->assertSame(['13500000.00', '7000000.00'], [$closed['sales'], $closed['standard_cost']]);
    }

    public function test_default_base_date_is_earliest_farm_season_and_no_data_is_has_data_false(): void
    {
        $this->greenhouses();
        $this->buy('GH1', 'Pompa', '10000000', '2025-01-10T08:00:00+07:00');

        $empty = $this->build(base: null);

        $this->assertFalse($empty['has_data']);
        $this->assertNull($empty['base_date']);
        $this->assertSame(['amount' => '0.00', 'assets' => []], $empty['initial']);
        $this->assertSame([], $empty['years']);
        $this->assertNull($empty['metrics']);

        $one = $this->season('Musim 1', '2025-02-01');
        $this->close($one, '2025-06-01 10:00');
        $this->season('Musim 2', '2026-02-01');

        $report = $this->build(base: null);
        $this->assertTrue($report['has_data']);
        $this->assertSame('2025-02-01', $report['base_date']);
    }

    public function test_leap_day_base_date_does_not_overflow(): void
    {
        $this->greenhouses();

        $years = $this->build(base: '2024-02-29', years: 2)['years'];

        $this->assertSame(['2024-02-29', '2025-02-27'], [$years[0]['period_start'], $years[0]['period_end']]);
        $this->assertSame(['2025-02-28', '2026-02-27'], [$years[1]['period_start'], $years[1]['period_end']]);
        $this->assertSame(['actual', '0.00'], [$years[1]['kind'], $years[1]['amount']]);
    }

    public function test_http_validation_and_access(): void
    {
        $this->example();
        $this->at('2027-03-01 10:00');
        $url = '/api/v2/reports/farm-feasibility';
        $query = ['base_date' => '2025-01-01', 'horizon_years' => 3, 'rate_percent' => '6', 'projection' => '5000000'];

        $data = $this->getJson($url.'?'.http_build_query($query))->assertOk()->json('data');
        $this->assertSame(['10000000.00', '-1245121.81', '2027-03-01'], [$data['initial']['amount'], $data['metrics']['NPV']['value'], $data['today']]);
        // No parameters: base date from the earliest farm season, five years, no rate and no projection.
        $default = $this->getJson($url)->assertOk()->json('data');
        $this->assertSame(['2025-02-01', 5, null, null], [$default['base_date'], $default['horizon_years'], $default['rate_percent'], $default['projection']]);
        foreach ([['rate_percent' => '101'], ['rate_percent' => '100.5'], ['rate_percent' => '6,5'], ['projection' => 'abc'],
            ['horizon_years' => 31], ['base_date' => '01-01-2025'], ['base_date' => '9999-12-31']] as $bad) {
            $this->getJson($url.'?'.http_build_query([...$query, ...$bad]))->assertUnprocessable();
        }
        $this->getJson($url.'?'.http_build_query([...$query, 'rate_percent' => '100', 'projection' => '-1500000']))->assertOk()
            ->assertJsonPath('data.projection', '-1500000.00');

        $this->asUser($this->account('worker'));
        $this->getJson($url)->assertForbidden();
        $this->app['auth']->forgetGuards();
        $this->flushHeaders()->getJson($url)->assertUnauthorized();
    }
}
