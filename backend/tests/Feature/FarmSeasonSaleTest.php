<?php

namespace Tests\Feature;

use App\Domain\Finance\SaleShares;
use App\Domain\Sync\ChangeCursor;
use App\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Musim kebun Fase 2: one sale per farm season, lines from several member greenhouses, stored atomically. */
class FarmSeasonSaleTest extends FinanceTestCase
{
    private string $farmId;

    /** @var array<string, array{gh: string, season: string, group: string, grade: string, item: string}> keyed gh1, gh2 */
    private array $gh = [];

    /** Farm season with GH1 and GH2, each with a "Golden" group and one Layak harvest (GH1 9,5 kg; GH2 14,2 kg). */
    private function fixture(): void
    {
        $this->asUser($this->account());
        $gh1 = $this->createMaster('greenhouses', ['name' => 'GH 1']);
        $gh2 = $this->createMaster('greenhouses', ['name' => 'GH 2']);
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim 1', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$gh1['id'], $gh2['id']]]))->assertCreated()->json('data');
        $this->farmId = $farm['id'];
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        foreach (['gh1' => [$gh1['id'], '9.5'], 'gh2' => [$gh2['id'], '14.2']] as $key => [$ghId, $kg]) {
            $this->gh[$key] = ['gh' => $ghId, 'season' => $seasons[$ghId], ...$this->golden($ghId, $seasons[$ghId], $kg)];
        }
    }

    /** Creates a "Golden" group in the season with one Layak harvest; returns group, grade and harvest item ids. */
    private function golden(string $ghId, string $seasonId, string $kg): array
    {
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $ghId, 'name' => 'Golden']);
        $group = $this->createMaster('planting_groups', ['season_id' => $seasonId, 'variety_id' => $variety['id'],
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00', 'notes' => '',
            'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => $kg]]]))->assertCreated();

        return ['group' => $group['id'], 'grade' => DB::table('harvest_items')->where('id', $item)->value('grade_id'), 'item' => $item];
    }

    private function line(string $key, string $kg, string $price = '30000'): array
    {
        return ['id' => (string) Str::uuid(), 'planting_group_id' => $this->gh[$key]['group'], 'grade_id' => $this->gh[$key]['grade'],
            'quantity_kg' => $kg, 'fruit_count' => null, 'price_per_kg' => $price, 'buyer_grade' => null];
    }

    private function payload(array $lines, array $target = []): array
    {
        return [...($target ?: ['farm_season_id' => $this->farmId]), 'paid_at' => now('Asia/Jakarta')->startOfDay()->format('Y-m-d\TH:i:sP'),
            'payment_status' => 'paid', 'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines];
    }

    private function sale(array $lines, array $target = []): array
    {
        return $this->operation('sale', $this->payload($lines, $target));
    }

    private function sold(string $key): string
    {
        return (string) DB::table('harvest_items')->where('id', $this->gh[$key]['item'])->value('sold_weight_kg');
    }

    public function test_one_sale_takes_stock_from_two_greenhouses(): void
    {
        $this->fixture();
        $feed = DB::table('change_feed')->max('sequence');

        $data = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]))->assertCreated()->json('data');

        $this->assertNull($data['greenhouse_id']);
        $this->assertNull($data['season_id']);
        $this->assertSame($this->farmId, $data['farm_season_id']);
        $this->assertSame('Musim 1', $data['farm_season_name']);
        $this->assertSame('Musim 1', $data['season_name']);
        $this->assertSame(['8.000000', '10.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
        $this->assertEqualsCanonicalizing([$this->gh['gh1']['gh'], $this->gh['gh2']['gh']], array_column($data['lines'], 'greenhouse_id'));
        $this->assertEqualsCanonicalizing(['GH 1', 'GH 2'], array_column($data['lines'], 'greenhouse_name'));
        $this->assertSame(2, DB::table('sale_lines')->where('sale_id', $data['id'])->whereNotNull('greenhouse_id')->count());
        $this->assertSame('540000.00', $data['total_amount']);
        // Balance feed goes to the greenhouse of each harvest item; the cross-GH sale itself gets one farm row for managers.
        $this->assertSame(1, DB::table('change_feed')->where('sequence', '>', $feed)->where('entity_type', 'harvest_balance')->where('entity_id', $this->gh['gh1']['item'])->where('greenhouse_id', $this->gh['gh1']['gh'])->count());
        $this->assertSame(1, DB::table('change_feed')->where('sequence', '>', $feed)->where('entity_type', 'harvest_balance')->where('entity_id', $this->gh['gh2']['item'])->where('greenhouse_id', $this->gh['gh2']['gh'])->count());
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'sale')->where('entity_id', $data['id'])->whereNull('greenhouse_id')->where('audience', 'manager')->count());

        // Manager reads the cross-GH sale through list (also filtered by farm season and by either greenhouse) and detail.
        $this->getJson('/api/v2/sales/'.$data['id'])->assertOk()->assertJsonPath('farm_season_id', $this->farmId);
        $this->assertContains($data['id'], array_column($this->getJson('/api/v2/sales')->assertOk()->json('data'), 'id'));
        $this->assertSame([$data['id']], array_column($this->getJson('/api/v2/sales?farm_season_id='.$this->farmId)->assertOk()->json('data'), 'id'));
        $this->assertSame([], $this->getJson('/api/v2/sales?farm_season_id='.Str::uuid())->assertOk()->json('data'));
        $this->assertSame([$data['id']], array_column($this->getJson('/api/v2/sales?greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()->json('data'), 'id'));
        $this->assertSame([$data['id']], array_column($this->getJson('/api/v2/sales?season_id='.$this->gh['gh1']['season'])->assertOk()->json('data'), 'id'));
        $this->getJson('/api/v2/sales/'.$data['id'].'/audit')->assertOk();

        // Workers keep having no finance access.
        $this->asUser($this->account('worker'))->getJson('/api/v2/sales/'.$data['id'])->assertForbidden();
    }

    public function test_short_stock_in_one_greenhouse_rejects_the_whole_sale(): void
    {
        $this->fixture();
        $short = $this->line('gh2', '20');

        $response = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $short]))->assertStatus(422)->assertJsonPath('code', 'harvest_exceeded');

        $this->assertSame([$short['id']], array_column($response->json('reasons'), 'line_id'));
        $this->assertSame('14.200000', $response->json('reasons.0.available_kg'));
        $this->assertSame(['0.000000', '0.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
        $this->assertSame(0, DB::table('sales')->count());
        $this->assertSame(0, DB::table('sale_lines')->count());
        $this->assertSame(0, DB::table('sale_items')->count());
    }

    public function test_single_greenhouse_sale_keeps_greenhouse_and_season(): void
    {
        $this->fixture();

        $data = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8')]))->assertCreated()->json('data');

        $this->assertSame($this->gh['gh1']['gh'], $data['greenhouse_id']);
        $this->assertSame($this->gh['gh1']['season'], $data['season_id']);
        $this->assertSame($this->farmId, $data['farm_season_id']);
        $this->assertSame('Musim 1', $data['season_name']);
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'sale')->where('entity_id', $data['id'])->where('greenhouse_id', $this->gh['gh1']['gh'])->count());
    }

    public function test_line_from_a_greenhouse_outside_the_season_is_rejected(): void
    {
        $this->fixture();
        $gh3 = $this->createMaster('greenhouses', ['name' => 'GH 3']);
        $other = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim lain', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$gh3['id']]]))->assertCreated()->json('data');
        $this->gh['gh3'] = ['gh' => $gh3['id'], 'season' => $other['members'][0]['season_id'], ...$this->golden($gh3['id'], $other['members'][0]['season_id'], '5')];

        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1'), $this->line('gh3', '1')]))
            ->assertStatus(422)->assertJsonPath('message', 'Baris berasal dari greenhouse yang bukan anggota musim ini.');

        $this->assertSame(0, DB::table('sales')->count());
        $this->assertSame('0.000000', $this->sold('gh1'));
    }

    public function test_correction_moves_a_line_to_another_greenhouse(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8')]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        $feed = DB::table('change_feed')->max('sequence');

        $data = $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', [...$this->payload([$this->line('gh2', '8')]), 'reason' => 'Salah greenhouse'],
            'update', $op['entity_id'], 1))->assertOk()->json('data');

        $this->assertSame(['0.000000', '8.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
        $this->assertSame($this->gh['gh2']['gh'], $data['greenhouse_id']);
        $this->assertSame($this->gh['gh2']['season'], $data['season_id']);
        $balances = DB::table('change_feed')->where('sequence', '>', $feed)->where('entity_type', 'harvest_balance')->get();
        $this->assertEqualsCanonicalizing([$this->gh['gh1']['gh'], $this->gh['gh2']['gh']], $balances->pluck('greenhouse_id')->all());
        $this->assertSame($this->gh['gh1']['item'], $balances->firstWhere('greenhouse_id', $this->gh['gh1']['gh'])->entity_id);

        // Spanning both greenhouses again empties the sale's greenhouse; the farm season cannot change.
        $data = $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh1', '1'), $this->line('gh2', '8')]),
            'update', $op['entity_id'], 2))->assertOk()->json('data');
        $this->assertNull($data['greenhouse_id']);
        $this->assertSame(['1.000000', '8.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh1', '1')], ['farm_season_id' => (string) Str::uuid()]),
            'update', $op['entity_id'], 3))->assertStatus(422)->assertJsonPath('message', 'Musim penjualan tidak dapat dipindah.');
        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh1', '1')], ['season_id' => $this->gh['gh1']['season']]),
            'update', $op['entity_id'], 3))->assertStatus(422)->assertJsonPath('message', 'Musim penjualan tidak dapat dipindah.');
    }

    public function test_cancel_releases_stock_in_both_greenhouses(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]);
        $feed = DB::table('change_feed')->max('sequence');
        $this->postJson('/api/v2/sales', $op)->assertCreated();

        $data = $this->postJson('/api/v2/sales/'.$op['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Batal'], 'cancel', $op['entity_id'], 1))->assertOk()->json('data');

        $this->assertSame('cancelled', $data['record_state']);
        $this->assertSame(['0.000000', '0.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
        $this->assertSame(2, DB::table('change_feed')->where('sequence', '>', $feed)->where('entity_type', 'harvest_balance')->where('entity_id', $this->gh['gh1']['item'])->where('greenhouse_id', $this->gh['gh1']['gh'])->count());
        $this->assertSame(2, DB::table('change_feed')->where('sequence', '>', $feed)->where('entity_type', 'harvest_balance')->where('entity_id', $this->gh['gh2']['item'])->where('greenhouse_id', $this->gh['gh2']['gh'])->count());
    }

    public function test_closed_member_rejects_new_sale(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8'), $this->line('gh2', '1')]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        $version = (int) DB::table('farm_seasons')->where('id', $this->farmId)->value('version');
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/close', $this->operation('farm_season', ['notes' => null], 'close', $this->farmId, $version))->assertOk();

        // season_closed keeps the existing DomainFailure status (409), as for a one-greenhouse season.
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1')]))->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->postJson('/api/v2/sales/'.$op['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Batal'], 'cancel', $op['entity_id'], 1))
            ->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->assertSame(['8.000000', '1.000000'], [$this->sold('gh1'), $this->sold('gh2')]);
    }

    public function test_one_closed_member_in_an_open_farm_season_rejects_the_whole_sale(): void
    {
        $this->fixture();
        // The API closes members only together with the farm season; a separately closed member can still come from older data.
        DB::table('seasons')->where('id', $this->gh['gh2']['season'])->update(['status' => 'closed']);

        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1'), $this->line('gh2', '1')]))->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->assertSame(0, DB::table('sales')->count());
        $this->assertSame('0.000000', $this->sold('gh1'));
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1')]))->assertCreated();
    }

    public function test_line_from_an_inactive_greenhouse_rejects_the_whole_sale(): void
    {
        $this->fixture();
        DB::table('greenhouses')->where('id', $this->gh['gh2']['gh'])->update(['active' => false]);

        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1'), $this->line('gh2', '1')]))
            ->assertStatus(422)->assertJsonPath('message', 'Greenhouse tidak aktif.');
        $this->assertSame(0, DB::table('sales')->count());
        $this->assertSame('0.000000', $this->sold('gh1'));
    }

    public function test_legacy_season_payload_behaves_as_before(): void
    {
        $this->fixture();

        $data = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8')], ['season_id' => $this->gh['gh1']['season']]))->assertCreated()->json('data');

        $this->assertSame($this->gh['gh1']['gh'], $data['greenhouse_id']);
        $this->assertSame($this->gh['gh1']['season'], $data['season_id']);
        $this->assertSame($this->farmId, $data['farm_season_id']);
        $this->assertSame($this->farmId, DB::table('sales')->where('id', $data['id'])->value('farm_season_id'));
        $this->assertSame($this->gh['gh1']['gh'], DB::table('sale_lines')->where('sale_id', $data['id'])->value('greenhouse_id'));
        // A legacy payload still names one greenhouse season, so another member's line keeps the old refusal.
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh2', '1')], ['season_id' => $this->gh['gh1']['season']]))
            ->assertStatus(422)->assertJsonPath('message', 'Seluruh baris harus berasal dari kelompok tanam di musim penjualan yang sama.');
        // Exactly one of farm_season_id and season_id.
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1')], ['season_id' => $this->gh['gh1']['season'], 'farm_season_id' => $this->farmId]))->assertStatus(422);
        $this->postJson('/api/v2/sales', $this->operation('sale', array_diff_key($this->payload([$this->line('gh1', '1')]), ['farm_season_id' => true])))->assertStatus(422);
    }

    public function test_farm_season_sales_amount_includes_cross_greenhouse_sales(): void
    {
        $this->fixture();
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]))->assertCreated();
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '1')]))->assertCreated();
        $cancelled = $this->sale([$this->line('gh2', '1')]);
        $this->postJson('/api/v2/sales', $cancelled)->assertCreated();
        $this->postJson('/api/v2/sales/'.$cancelled['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Batal'], 'cancel', $cancelled['entity_id'], 1))->assertOk();

        $this->assertSame('570000.00', $this->getJson('/api/v2/farm-seasons/'.$this->farmId)->assertOk()->json('data.sales_amount'));
    }

    public function test_sale_shares_split_lines_by_greenhouse_and_member_season(): void
    {
        $this->fixture();
        // 0.333 kg x 10001 = 3330.333 and 0.333 kg x 10001 again: each GH rounds once (3330.33), the sale total rounds the sum (6660.67).
        $sale = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '0.333', '10001'), $this->line('gh2', '0.333', '10001')]))->assertCreated()->json('data');
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '2', '1000')]))->assertCreated();

        $this->assertSame('6660.67', $sale['total_amount']);
        $byGh = SaleShares::byGreenhouse(DB::table('sales')->where('farm_season_id', $this->farmId)->where('record_state', 'active'));
        $this->assertSame(['amount' => '5330.33', 'kg' => '2.333000', 'count' => 2], $byGh[$this->gh['gh1']['gh']]);
        $this->assertSame(['amount' => '3330.33', 'kg' => '0.333000', 'count' => 1], $byGh[$this->gh['gh2']['gh']]);
        $bySeason = SaleShares::bySeason([$sale['id']]);
        $this->assertSame(['amount' => '3330.33', 'kg' => '0.333000'], $bySeason[$this->gh['gh1']['season']]);
        $this->assertSame(['amount' => '3330.33', 'kg' => '0.333000'], $bySeason[$this->gh['gh2']['season']]);
    }

    /** One cross-greenhouse sale: GH1 Rp 200.000 and GH2 Rp 250.000. */
    private function crossSale(): array
    {
        return $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8', '25000'), $this->line('gh2', '10', '25000')]))->assertCreated()->json('data');
    }

    public function test_home_cash_counts_cross_greenhouse_sale_once(): void
    {
        $this->fixture();
        $this->crossSale();

        $this->getJson('/api/v2/manager-home')->assertOk()->assertJsonPath('cash.receipts.amount', '450000.00')->assertJsonPath('cash.receipts.records', 1);
        $this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh1']['gh'])->assertOk()
            ->assertJsonPath('cash.receipts.amount', '200000.00')->assertJsonPath('cash.receipts.records', 1);
        $this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()->assertJsonPath('cash.receipts.amount', '250000.00');
    }

    public function test_cash_flow_by_greenhouse_uses_line_shares(): void
    {
        $this->fixture();
        $this->crossSale();
        $month = now('Asia/Jakarta')->format('Y-m');
        $url = '/api/v2/reports/cash-flow?from='.$month.'&until='.$month;

        $this->getJson($url.'&greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()->assertJsonPath('data.totals.receipts', '250000.00');
        $this->getJson($url.'&greenhouse_id='.$this->gh['gh1']['gh'])->assertOk()->assertJsonPath('data.totals.receipts', '200000.00');
        // All greenhouses add the shares; here they equal the sale total.
        $this->getJson($url)->assertOk()->assertJsonPath('data.totals.receipts', '450000.00');
        $income = '/api/v2/reports/income?granularity=month&from='.$month.'-01&until='.now('Asia/Jakarta')->endOfMonth()->format('Y-m-d');
        $this->getJson($income)->assertOk()->assertJsonPath('data.totals.receipts', '450000.00');
        $this->getJson($income.'&greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()
            ->assertJsonPath('data.totals.receipts', '250000.00')->assertJsonPath('data.totals.weight_kg', '10.000000');
    }

    public function test_season_report_of_member_includes_its_share(): void
    {
        $this->fixture();
        $this->crossSale();
        $input = fn (string $key) => ['season_id' => $this->gh[$key]['season'], 'coverage' => ['costs' => 'complete', 'sales' => 'complete'],
            'known_pending_count' => 0, 'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis.'];

        $second = $this->postJson('/api/v2/season-reports/preview', $input('gh2'))->assertOk()->json();
        $this->assertSame('250000.00', $second['metrics']['TR']['value']);
        $this->assertSame('10.000000', $second['metrics']['Q']['value']);
        $first = $this->postJson('/api/v2/season-reports/preview', $input('gh1'))->assertOk()->json();
        $this->assertSame('200000.00', $first['metrics']['TR']['value']);
    }

    public function test_one_greenhouse_cash_rounds_per_sale_and_matches_cash_flow(): void
    {
        $this->fixture();
        // Each sale is 0.001 kg x 100005 = 100.005 exact, stored as 100.01; rounding per sale keeps Beranda, cash flow and total_amount equal.
        foreach ([1, 2] as $_) {
            $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '0.001', '100005')]))->assertCreated()->assertJsonPath('data.total_amount', '100.01');
        }
        $month = now('Asia/Jakarta')->format('Y-m');
        $gh = $this->gh['gh1']['gh'];

        $this->getJson('/api/v2/manager-home?greenhouse_id='.$gh)->assertOk()->assertJsonPath('cash.receipts.amount', '200.02');
        $this->getJson('/api/v2/reports/cash-flow?from='.$month.'&until='.$month.'&greenhouse_id='.$gh)->assertOk()->assertJsonPath('data.totals.receipts', '200.02');
        $this->assertSame('200.02', (string) DB::table('sales')->where('farm_season_id', $this->farmId)->sum('total_amount'));
    }

    public function test_cross_greenhouse_shares_may_differ_from_total_by_one_cent(): void
    {
        $this->fixture();
        // Exact lines 100.005 + 100.005 = 200.010 (total 200.01); each GH rounds its share once to 100.01, so the shares add up to 200.02.
        $sale = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '0.001', '100005'), $this->line('gh2', '0.001', '100005')]))->assertCreated()->json('data');
        $this->assertSame('200.01', $sale['total_amount']);

        $this->getJson('/api/v2/manager-home')->assertOk()->assertJsonPath('cash.receipts.amount', '200.01');
        $this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh1']['gh'])->assertOk()->assertJsonPath('cash.receipts.amount', '100.01');
        $this->getJson('/api/v2/manager-home?greenhouse_id='.$this->gh['gh2']['gh'])->assertOk()->assertJsonPath('cash.receipts.amount', '100.01');
    }

    public function test_correcting_a_cross_greenhouse_sale_changes_member_report_sources(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8', '25000'), $this->line('gh2', '10', '25000')]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        $input = ['season_id' => $this->gh['gh2']['season'], 'coverage' => ['costs' => 'complete', 'sales' => 'complete'],
            'known_pending_count' => 0, 'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis.'];
        $before = $this->postJson('/api/v2/season-reports/preview', $input)->assertOk()->json();
        $sale = collect($this->getJson('/api/v2/season-reports/preview/sources?'.http_build_query(['season_id' => $input['season_id'], 'sources_hash' => $before['sources_hash']]))
            ->assertOk()->json('data'))->firstWhere('kind', 'sale');
        $this->assertSame('Penjualan lintas greenhouse; hanya bagian baris musim ini yang dihitung.', $sale['reason']);

        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', [...$this->payload([$this->line('gh1', '8', '25000'), $this->line('gh2', '4', '25000')]), 'reason' => 'Koreksi berat'],
            'update', $op['entity_id'], 1))->assertOk();

        $after = $this->postJson('/api/v2/season-reports/preview', $input)->assertOk()->json();
        $this->assertNotSame($before['sources_hash'], $after['sources_hash']);
        $this->assertSame('100000.00', $after['metrics']['TR']['value']);
        $this->getJson('/api/v2/season-reports/preview/sources?'.http_build_query(['season_id' => $input['season_id'], 'sources_hash' => $before['sources_hash']]))->assertConflict();
    }

    /** Pulls the whole feed for the current token, page by page; returns the rows and the final cursor. */
    private function pull(string $query = '', ?string $cursor = null): array
    {
        $rows = [];
        do {
            $page = $this->getJson('/api/v2/sync/changes?'.http_build_query(array_filter(['limit' => 100, 'cursor' => $cursor])).$query)->assertOk()->json();
            $rows = [...$rows, ...$page['data']];
            $cursor = $page['next_cursor'];
        } while ($page['has_more']);

        return [$rows, $cursor];
    }

    /** Scope key of a cursor, read from its signed body. */
    private function cursorScope(string $cursor): string
    {
        return json_decode(base64_decode(strtr(explode('.', $cursor)[0], '-_', '+/')), true)['scope'];
    }

    public function test_manager_pulls_cross_greenhouse_sale_and_worker_does_not(): void
    {
        $this->fixture();
        $sale = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]))->assertCreated()->json('data');

        [$rows] = $this->pull('&farm_rows=1');
        $farm = array_values(array_filter($rows, fn ($row) => $row['entity_type'] === 'sale' && $row['entity_id'] === $sale['id']));
        $this->assertCount(1, $farm);
        $this->assertNull($farm[0]['greenhouse_id']);
        $this->assertSame($this->farmId, $farm[0]['data']['farm_season_id']);
        $this->assertFalse($farm[0]['tombstone']);

        // Workers never get farm rows, even when they send the flag (ignored for them like measurement_review_status for managers).
        $this->asUser($this->account('worker'));
        foreach (['&activity_reviews=1', '&activity_reviews=1&measurement_review_status=1&harvest_reviews=1&farm_rows=1', '&farm_rows=1', ''] as $flags) {
            [$rows] = $this->pull($flags);
            $this->assertNotEmpty($rows);
            $this->assertSame([], array_values(array_filter($rows, fn ($row) => $row['entity_type'] === 'sale' || $row['greenhouse_id'] === null)));
        }
    }

    public function test_manager_without_farm_rows_flag_keeps_old_feed_and_scope(): void
    {
        $this->fixture();
        $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]))->assertCreated();
        $manager = $this->account();
        $this->asUser($manager);
        $ids = DB::table('greenhouses')->orderBy('id')->pluck('id')->all();

        [$rows, $cursor] = $this->pull('&activity_reviews=1&harvest_reviews=1');
        $this->assertNotEmpty($rows);
        $this->assertSame([], array_values(array_filter($rows, fn ($row) => $row['greenhouse_id'] === null)));
        $this->assertSame(hash('sha256', 'manager|'.implode(',', $ids).'|activity_reviews|harvest_reviews'), $this->cursorScope($cursor));

        [, $cursor] = $this->pull('&activity_reviews=1&harvest_reviews=1&farm_rows=1');
        $this->assertSame(hash('sha256', 'manager|'.implode(',', $ids).'|activity_reviews|harvest_reviews|farm'), $this->cursorScope($cursor));
        $this->getJson('/api/v2/sync/changes?farm_rows=2')->assertUnprocessable();
    }

    public function test_every_sale_revision_publishes_one_greenhouse_or_farm_row(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8')]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        [, $cursor] = $this->pull('&farm_rows=1');

        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh1', '1'), $this->line('gh2', '8')]),
            'update', $op['entity_id'], 1))->assertOk();

        // The cursor taken before the correction delivers revision 2 as a farm row, so Android's cached copy of the sale moves to it.
        [$rows] = $this->pull('&farm_rows=1', $cursor);
        $sales = array_values(array_filter($rows, fn ($row) => $row['entity_type'] === 'sale'));
        $this->assertSame([[2, null]], array_map(fn ($row) => [$row['version'], $row['greenhouse_id']], $sales));

        // Back to one greenhouse, across again, then cancelled: each revision has exactly one feed row.
        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh2', '3')]), 'update', $op['entity_id'], 2))->assertOk();
        $this->patchJson('/api/v2/sales/'.$op['entity_id'], $this->operation('sale', $this->payload([$this->line('gh1', '1'), $this->line('gh2', '2')]), 'update', $op['entity_id'], 3))->assertOk();
        $this->postJson('/api/v2/sales/'.$op['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Batal'], 'cancel', $op['entity_id'], 4))->assertOk();
        $feed = DB::table('change_feed')->where('entity_type', 'sale')->where('entity_id', $op['entity_id'])->orderBy('sequence')->get();
        $this->assertSame([[1, $this->gh['gh1']['gh'], 0], [2, null, 0], [3, $this->gh['gh2']['gh'], 0], [4, null, 0], [5, null, 1]],
            $feed->map(fn ($row) => [(int) $row->version, $row->greenhouse_id, (int) $row->tombstone])->all());
        $this->assertSame(['manager'], $feed->pluck('audience')->unique()->values()->all());
        [$rows] = $this->pull('&farm_rows=1');
        $last = collect($rows)->where('entity_type', 'sale')->where('entity_id', $op['entity_id'])->last();
        $this->assertSame([5, null, true], [$last['version'], $last['greenhouse_id'], $last['tombstone']]);
    }

    public function test_manager_cursor_from_before_farm_rows_replays_once_and_worker_cursor_does_not(): void
    {
        $this->fixture();
        $sale = $this->postJson('/api/v2/sales', $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]))->assertCreated()->json('data');
        $epoch = DB::table('sync_state')->where('id', 1)->value('epoch');
        $max = (int) DB::table('change_feed')->max('sequence');
        // Cursors issued without the farm flag: scope key without the farm marker.
        $old = fn (User $actor, array $scope) => app(ChangeCursor::class)->encode($actor, $epoch, $max, null,
            hash('sha256', $actor->role.'|'.implode(',', $scope).'|activity_reviews'));

        $manager = $this->account();
        $this->asUser($manager);
        $ids = DB::table('greenhouses')->orderBy('id')->pluck('id')->all();
        [$rows] = $this->pull('&activity_reviews=1', $old($manager, $ids));
        $this->assertSame([], $rows);
        [$rows, $cursor] = $this->pull('&activity_reviews=1&farm_rows=1', $old($manager, $ids));
        $this->assertContains($sale['id'], array_column(array_filter($rows, fn ($row) => $row['greenhouse_id'] === null), 'entity_id'));
        [$rows] = $this->pull('&activity_reviews=1&farm_rows=1', $cursor);
        $this->assertSame([], $rows);

        $worker = $this->account('worker');
        $this->asUser($worker);
        [$rows] = $this->pull('&activity_reviews=1&farm_rows=1', $old($worker, DB::table('greenhouses')->where('active', true)->orderBy('id')->pluck('id')->all()));
        $this->assertSame([], $rows);
    }

    /** Puts the server on a new epoch, as a restore does, so old operations can only be reconciled. */
    private function newEpoch(): string
    {
        $epoch = (string) Str::uuid();
        DB::table('sync_state')->where('id', 1)->update(['epoch' => $epoch]);

        return $epoch;
    }

    public function test_reconcile_finds_receipt_of_cross_greenhouse_sale(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]);
        $receipt = $this->postJson('/api/v2/sales', $op)->assertCreated()->json();
        $epoch = $this->newEpoch();

        $result = $this->postJson('/api/v2/sync/reconcile', ['sync_epoch' => $epoch, 'operation' => $op])->assertOk()->assertJsonPath('state', 'receipt_found')->json();

        $this->assertSame($receipt['data']['id'], $result['receipt']['data']['id']);
        $this->assertNull($result['receipt']['data']['greenhouse_id']);
        $this->asUser($this->account('worker'))->postJson('/api/v2/sync/reconcile', ['sync_epoch' => $epoch, 'operation' => $op])->assertForbidden();
    }

    public function test_reconcile_of_missing_cross_greenhouse_sale_asks_for_manual_review(): void
    {
        $this->fixture();
        $op = $this->sale([$this->line('gh1', '8'), $this->line('gh2', '10')]);
        $this->postJson('/api/v2/sales', $op)->assertCreated();
        $epoch = $this->newEpoch();

        // Sale row exists, receipt of this operation does not (e.g. a later correction lost in the restore).
        $lost = [...$op, 'operation_id' => (string) Str::uuid(), 'action' => 'update', 'base_version' => 1];
        $this->postJson('/api/v2/sync/reconcile', ['sync_epoch' => $epoch, 'operation' => $lost])->assertOk()->assertJsonPath('state', 'manual_review')->assertJsonPath('receipt', null);

        // Neither the sale nor the receipt exists; the payload's farm season places it.
        $gone = [...$op, 'operation_id' => (string) Str::uuid(), 'entity_id' => (string) Str::uuid()];
        $this->postJson('/api/v2/sync/reconcile', ['sync_epoch' => $epoch, 'operation' => $gone])->assertOk()->assertJsonPath('state', 'manual_review');

        $unknown = [...$gone, 'operation_id' => (string) Str::uuid(), 'payload' => [...$gone['payload'], 'farm_season_id' => (string) Str::uuid()]];
        $this->postJson('/api/v2/sync/reconcile', ['sync_epoch' => $epoch, 'operation' => $unknown])->assertNotFound();
    }
}
