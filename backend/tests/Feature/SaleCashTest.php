<?php

namespace Tests\Feature;

use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class SaleCashTest extends FinanceTestCase
{
    private User $manager;
    private array $greenhouses = [];

    private function at(string $time): void
    {
        $this->travelTo(CarbonImmutable::parse($time, 'Asia/Jakarta'));
        $this->asUser($this->manager);
    }

    private function sale(?string $deposit = '12000', bool $paid = false, int $members = 1, string $date = '2026-10-30'): array
    {
        $this->manager = $this->account();
        $this->at($date.' 12:00:00');
        $this->greenhouses = array_map(fn ($n) => $this->createMaster('greenhouses', ['name' => 'GH '.$n]), range(1, $members));
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season', ['name' => 'Musim uji kas', 'start_date' => '2026-10-01',
            'notes' => null, 'greenhouse_ids' => array_column($this->greenhouses, 'id')]))->assertCreated()->json('data');
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        $lines = [];
        foreach ($this->greenhouses as $gh) {
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh['id'], 'name' => 'Golden']);
            $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$gh['id']], 'variety_id' => $variety['id'], 'name' => 'Golden',
                'population' => 100, 'sowing_date' => '2026-10-01', 'transplant_date' => '2026-10-10']);
            $item = (string) Str::uuid();
            $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => $date.'T08:00:00+07:00',
                'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '5']]]))->assertCreated();
            $lines[] = ['id' => (string) Str::uuid(), 'planting_group_id' => $group['id'], 'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
                'quantity_kg' => '1', 'price_per_kg' => $members === 1 ? '30000' : '15000'];
        }
        $op = $this->operation('sale', ['farm_season_id' => $farm['id'], 'paid_at' => $date.'T09:00:00+07:00', 'payment_status' => $paid ? 'paid' : 'unpaid',
            'payment_method' => 'qris', 'customer_name' => 'Pembeli', 'notes' => '', 'lines' => $lines]);
        if ($deposit !== null) {
            $op['payload']['down_payment'] = $deposit;
        }
        $this->postJson('/api/v2/sales', $op)->assertCreated()->assertJsonPath('data.total_amount', '30000.00');
        unset($op['payload']['down_payment']);
        return $op;
    }

    private function settle(array $sale, string $date, int $version = 1): void
    {
        $this->at($date.' 12:00:00');
        $this->patchJson('/api/v2/sales/'.$sale['entity_id'], $this->operation('sale', [...$sale['payload'], 'payment_status' => 'paid',
            'settled_at' => $date.'T10:00:00+07:00', 'payment_method' => 'transfer'], 'update', $sale['entity_id'], $version))->assertOk();
    }

    private function receipts(string $until = '2026-11'): array
    {
        return array_column($this->getJson('/api/v2/reports/cash-flow?from=2026-10&until='.$until)->assertOk()->json('data.months'), 'receipts');
    }

    public function test_cash_flow_splits_deposit_and_settlement_by_month(): void
    {
        $sale = $this->sale();
        $this->assertSame(['12000.00', '0.00'], $this->receipts());
        $this->settle($sale, '2026-11-05');
        $this->assertSame(['12000.00', '18000.00'], $this->receipts());
    }

    public function test_manager_home_cash_month_counts_deposit(): void
    {
        $sale = $this->sale();
        $this->at('2026-10-31 12:00:00');
        $this->getJson('/api/v2/manager-home')->assertOk()->assertJsonPath('cash.receipts.amount', '12000.00')->assertJsonPath('cash.receipts.records', 1);
        $this->settle($sale, '2026-11-05');
        $this->at('2026-11-20 12:00:00');
        $this->getJson('/api/v2/manager-home')->assertOk()->assertJsonPath('cash.receipts.amount', '18000.00')->assertJsonPath('cash.receipts.records', 1);
    }

    public function test_paid_sale_without_deposit_counts_on_transaction_date(): void
    {
        $this->sale(null, true);
        $this->assertSame(['30000.00', '0.00'], $this->receipts());
    }

    public function test_unpaid_sale_without_deposit_counts_on_settlement_date(): void
    {
        $sale = $this->sale(null);
        $this->assertSame(['0.00', '0.00'], $this->receipts());
        $this->settle($sale, '2026-11-05');
        $this->assertSame(['0.00', '30000.00'], $this->receipts());
    }

    public function test_unsettle_and_resettle_keeps_deposit_month(): void
    {
        $sale = $this->sale();
        $this->settle($sale, '2026-11-05');
        $this->patchJson('/api/v2/sales/'.$sale['entity_id'], $this->operation('sale', [...$sale['payload'], 'payment_status' => 'unpaid'], 'update', $sale['entity_id'], 2))->assertOk();
        $this->assertSame(['12000.00', '0.00'], $this->receipts());
        $this->settle($sale, '2026-12-02', 3);
        $this->assertSame(['12000.00', '0.00', '18000.00'], $this->receipts('2026-12'));
    }

    public function test_cancelled_sale_with_deposit_has_no_cash(): void
    {
        $sale = $this->sale();
        $this->postJson('/api/v2/sales/'.$sale['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Batal'], 'cancel', $sale['entity_id'], 1))->assertOk();
        $this->assertSame(['0.00', '0.00'], $this->receipts());
    }

    public function test_cross_greenhouse_deposit_shares_sum_to_farm(): void
    {
        $sale = $this->sale('10000.01', false, 2);
        $url = '/api/v2/manager-home';
        $this->getJson($url)->assertOk()->assertJsonPath('cash.receipts.amount', '10000.01');
        foreach ($this->greenhouses as $gh) {
            $this->getJson($url.'?greenhouse_id='.$gh['id'])->assertOk()->assertJsonPath('cash.receipts.amount', '5000.01');
        }
        $this->settle($sale, '2026-11-05');
        $this->getJson($url)->assertOk()->assertJsonPath('cash.receipts.amount', '19999.99');
        foreach ($this->greenhouses as $gh) {
            $this->getJson($url.'?greenhouse_id='.$gh['id'])->assertOk()->assertJsonPath('cash.receipts.amount', '10000.00');
        }
        $this->assertSame(['10000.02', '20000.00'], $this->receipts());
    }

    public function test_feasibility_year_uses_cash_dates(): void
    {
        $sale = $this->sale('12000', false, 1, '2026-12-15');
        $this->settle($sale, '2027-01-05');
        $this->getJson('/api/v2/reports/farm-feasibility?base_date=2026-01-01&horizon_years=2')->assertOk()
            ->assertJsonPath('data.years.0.sales', '12000.00')->assertJsonPath('data.years.1.sales', '18000.00');
    }
}
