<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceCustomerTest extends FinanceTestCase
{
    private function import(array $rows, bool $dryRun = false)
    {
        return $this->postJson('/api/v2/customers/import', ['dry_run' => $dryRun, 'type' => 'consumer', 'rows' => $rows]);
    }

    private function saleWithBuyer(array $ctx, array $customer): array
    {
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $ctx['group']['id'], 'occurred_at' => '2026-10-29T12:00:00+07:00', 'notes' => '',
            'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '100']]]))->assertCreated();
        $op = $this->operation('sale', ['season_id' => $ctx['season']['id'], 'paid_at' => '2026-11-05T09:00:00+07:00', 'payment_status' => 'paid',
            'customer_name' => '', 'notes' => '', 'customer' => $customer,
            'items' => [['id' => (string) Str::uuid(), 'harvest_item_id' => $item, 'quantity_kg' => '3.2', 'price_per_kg' => '30000']]]);

        return $this->postJson('/api/v2/sales', $op)->assertCreated()->json('data');
    }

    public function test_import_dedupes_whatsapp_formats(): void
    {
        $this->context($this->account());
        $result = $this->import([['row' => 2, 'name' => 'Pembeli A', 'whatsapp' => '0812-3456 7890'],
            ['row' => 3, 'name' => 'Pembeli A lagi', 'whatsapp' => '+62 812 3456 7890'], ['row' => 4, 'name' => 'Pembeli A ketiga', 'whatsapp' => '6281234567890']])
            ->assertOk()->json();

        $this->assertSame(['created' => 1, 'existing' => 2, 'invalid' => 0], $result['summary']);
        $this->assertSame(['created', 'existing', 'existing'], array_column($result['rows'], 'status'));
        $this->assertSame('6281234567890', DB::table('customers')->value('whatsapp'));
    }

    public function test_import_dry_run_writes_nothing(): void
    {
        $this->context($this->account());
        $this->import([['row' => 2, 'name' => 'Pembeli A', 'whatsapp' => '081234567890']], true)->assertOk()->assertJsonPath('summary.created', 1);
        $this->assertSame(0, DB::table('customers')->count());
    }

    public function test_import_blank_name_invalid(): void
    {
        $this->context($this->account());
        $result = $this->import([['row' => 2, 'name' => ' ', 'whatsapp' => '081234567890']])->assertOk()->json();
        $this->assertSame('invalid', $result['rows'][0]['status']);
        $this->assertSame(0, DB::table('customers')->count());
    }

    public function test_import_without_number_creates_customer(): void
    {
        $this->context($this->account());
        $this->import([['row' => 2, 'name' => 'Tanpa nomor', 'whatsapp' => null], ['row' => 3, 'name' => 'Nomor rusak', 'whatsapp' => '0812-34']])
            ->assertOk()->assertJsonPath('summary.created', 1)->assertJsonPath('summary.invalid', 1);
    }

    public function test_sale_creates_new_customer_inline(): void
    {
        $ctx = $this->context($this->account());
        $id = (string) Str::uuid();
        $sale = $this->saleWithBuyer($ctx, ['id' => $id, 'type' => 'consumer', 'name' => 'Pembeli baru', 'whatsapp' => '0812 1111 2222']);

        $this->assertSame($id, $sale['customer_id']);
        $this->assertSame('consumer', $sale['customer_type']);
        $this->assertSame('Pembeli baru', $sale['customer_name']);
        $this->assertSame('6281211112222', DB::table('customers')->where('id', $id)->value('whatsapp'));
    }

    public function test_sale_reuses_existing_customer(): void
    {
        $ctx = $this->context($this->account());
        $existing = $this->import([['row' => 2, 'name' => 'Pembeli lama', 'whatsapp' => '081233334444']])->json('rows.0.customer_id');
        $sale = $this->saleWithBuyer($ctx, ['id' => $existing, 'type' => 'consumer', 'name' => 'Nama dari HP', 'whatsapp' => null]);

        $this->assertSame($existing, $sale['customer_id']);
        $this->assertSame('Pembeli lama', $sale['customer_name']);
        $this->assertSame(1, DB::table('customers')->count());
    }

    public function test_customer_search_by_name_and_digits(): void
    {
        $ctx = $this->context($this->account());
        $this->import([['row' => 2, 'name' => 'Bu Sari', 'whatsapp' => '081233334444'], ['row' => 3, 'name' => 'Pak Joko', 'whatsapp' => '081255556666']]);
        $this->saleWithBuyer($ctx, ['id' => $this->getJson('/api/v2/customers?q=sari')->json('data.0.id'), 'type' => 'consumer', 'name' => 'x', 'whatsapp' => null]);

        $byName = $this->getJson('/api/v2/customers?type=consumer&q=sari')->assertOk()->json('data');
        $this->assertSame(['Bu Sari'], array_column($byName, 'name'));
        $this->assertSame(1, $byName[0]['purchase_count']);
        $this->assertSame('3.200000', $byName[0]['total_kg']);
        $this->assertSame(['Pak Joko'], array_column($this->getJson('/api/v2/customers?q=5555')->json('data'), 'name'));
    }

    public function test_sale_corrected_to_no_buyer_clears_link(): void
    {
        $ctx = $this->context($this->account());
        $sale = $this->saleWithBuyer($ctx, ['id' => (string) Str::uuid(), 'type' => 'partner', 'name' => 'Mitra sintetis', 'whatsapp' => null]);
        $items = array_map(fn ($item) => ['id' => $item['id'], 'harvest_item_id' => $item['harvest_item_id'], 'quantity_kg' => $item['quantity_kg'],
            'price_per_kg' => $item['price_per_kg']], $sale['items']);
        $op = $this->operation('sale', ['season_id' => $ctx['season']['id'], 'paid_at' => '2026-11-05T09:00:00+07:00', 'payment_status' => 'paid',
            'customer_name' => '', 'notes' => '', 'reason' => 'Pembeli salah', 'customer_type' => null, 'customer' => null, 'items' => $items], 'update', $sale['id'], $sale['version']);

        $saved = $this->patchJson('/api/v2/sales/'.$sale['id'], $op)->assertOk()->json('data');
        $this->assertNull($saved['customer_id']);
        $this->assertNull($saved['customer_type']);
    }

    public function test_import_retry_with_row_ids_does_not_duplicate(): void
    {
        $this->context($this->account());
        $rows = [['row' => 2, 'name' => 'Tanpa nomor', 'whatsapp' => null, 'id' => (string) Str::uuid()],
            ['row' => 3, 'name' => 'Dengan nomor', 'whatsapp' => '081277778888', 'id' => (string) Str::uuid()]];
        $this->import($rows)->assertOk()->assertJsonPath('summary.created', 2);

        $retry = $this->import($rows)->assertOk()->json();
        $this->assertSame(['created' => 0, 'existing' => 2, 'invalid' => 0], $retry['summary']);
        $this->assertSame($rows[0]['id'], $retry['rows'][0]['customer_id']);
        $this->assertSame(2, DB::table('customers')->count());
    }

    public function test_worker_cannot_read_customers(): void
    {
        $this->context($this->account());
        $this->asUser($this->account('worker'));
        $this->getJson('/api/v2/customers')->assertForbidden();
        $this->import([['row' => 2, 'name' => 'x', 'whatsapp' => null]])->assertForbidden();
    }

    private function onlyCustomer(): array
    {
        $this->import([['row' => 2, 'name' => 'Pembeli salah', 'whatsapp' => '081234567890']])->assertOk();

        return $this->getJson('/api/v2/customers')->assertOk()->json('data.0');
    }

    private function editCustomer(array $customer, array $payload)
    {
        return $this->patchJson('/api/v2/customers/'.$customer['id'], $this->operation('customer', $payload + ['name' => $customer['name'],
            'whatsapp' => $customer['whatsapp'], 'type' => $customer['type'], 'record_state' => 'active'], 'update', $customer['id'], $customer['version']));
    }

    private function deleteCustomer(array $customer)
    {
        return $this->postJson('/api/v2/customers/'.$customer['id'].'/delete', $this->operation('customer', [], 'delete', $customer['id'], $customer['version']));
    }

    public function test_customer_can_be_renamed_and_deactivated(): void
    {
        $this->context($this->account());
        $customer = $this->onlyCustomer();

        $renamed = $this->editCustomer($customer, ['name' => 'Bu Sari', 'whatsapp' => '0812 9999 0000', 'type' => 'retail'])->assertOk()
            ->assertJsonPath('data.name', 'Bu Sari')->assertJsonPath('data.whatsapp', '6281299990000')->assertJsonPath('data.type', 'retail')
            ->assertJsonPath('data.version', 2)->json('data');
        $this->editCustomer($renamed, ['record_state' => 'cancelled'])->assertOk()->assertJsonPath('data.record_state', 'cancelled');
        $this->editCustomer($renamed, ['name' => 'Versi lama'])->assertConflict()->assertJsonPath('code', 'version_conflict');

        $this->assertSame(['create', 'update', 'update'], DB::table('audit_logs')->where('entity_id', $customer['id'])->orderBy('id')->pluck('action')->all());
    }

    public function test_inactive_customer_hidden_from_default_search(): void
    {
        $this->context($this->account());
        $customer = $this->onlyCustomer();
        $this->editCustomer($customer, ['record_state' => 'cancelled'])->assertOk();

        $this->getJson('/api/v2/customers')->assertOk()->assertJsonCount(0, 'data');
        $this->getJson('/api/v2/customers?include_inactive=1')->assertOk()->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.record_state', 'cancelled');
    }

    public function test_customer_with_sale_cannot_be_deleted(): void
    {
        $ctx = $this->context($this->account());
        $id = (string) Str::uuid();
        $this->saleWithBuyer($ctx, ['id' => $id, 'type' => 'consumer', 'name' => 'Pembeli setia', 'whatsapp' => null]);
        $customer = $this->getJson('/api/v2/customers/'.$id)->assertOk()->json('data');

        $this->deleteCustomer($customer)->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'sales', 'count' => 1]]);
        $this->assertDatabaseHas('customers', ['id' => $id]);
    }

    public function test_unused_customer_deleted(): void
    {
        $this->context($this->account());
        $customer = $this->onlyCustomer();

        $this->deleteCustomer($customer)->assertOk()->assertJsonPath('data.deleted', true)->assertJsonPath('data.id', $customer['id']);

        $this->assertDatabaseMissing('customers', ['id' => $customer['id']]);
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $customer['id']]);
        $this->assertSame('delete', DB::table('audit_logs')->where('entity_id', $customer['id'])->orderByDesc('id')->value('action'));
        $this->getJson('/api/v2/customers/'.$customer['id'])->assertNotFound();
    }

    public function test_worker_cannot_edit_or_delete_customer(): void
    {
        $this->context($this->account());
        $customer = $this->onlyCustomer();

        $this->asUser($this->account('worker'));
        $this->editCustomer($customer, ['name' => 'Diubah pekerja'])->assertForbidden();
        $this->deleteCustomer($customer)->assertForbidden();
    }
}
