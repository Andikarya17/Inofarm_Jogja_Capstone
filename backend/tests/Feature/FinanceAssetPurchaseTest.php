<?php

namespace Tests\Feature;

use Illuminate\Database\QueryException;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Tests\FinanceTestCase;

class FinanceAssetPurchaseTest extends FinanceTestCase
{
    public function test_migration_28_shapes_and_defaults(): void
    {
        $this->assertTrue(Schema::hasColumn('expenses', 'asset_purchase'));
        $this->assertTrue(Schema::hasColumn('assets', 'entry_batch_id'));
        $this->assertTrue(Schema::hasColumn('assets', 'origin'));
        $this->assertTrue(Schema::hasColumn('depreciation_allocations', 'origin'));

        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Aset sintetis']);
        $payment = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'],
            'amount' => '100.00', 'paid_at' => '2026-10-01T08:00:00+07:00', 'payment_kind' => 'asset_acquisition', 'notes' => 'Fixture']);
        $this->postJson('/api/v2/expenses', $payment)->assertCreated();
        $asset = $this->operation('asset', ['expense_id' => $payment['entity_id'], 'name' => 'Pompa sintetis', 'cost' => '100.00',
            'residual' => '0.00', 'life_years' => 3, 'in_service_date' => '2026-01-01', 'usage_basis' => 'Pemakaian manual sintetis']);
        $this->postJson('/api/v2/assets', $asset)->assertCreated();

        $this->assertEquals(0, DB::table('expenses')->where('id', $payment['entity_id'])->value('asset_purchase'));
        $this->assertSame('manual', DB::table('assets')->where('id', $asset['entity_id'])->value('origin'));
        $this->assertNull(DB::table('assets')->where('id', $asset['entity_id'])->value('entry_batch_id'));

        $rejects = [
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null]),
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null, 'asset_purchase' => 1, 'payment_kind' => 'operating']),
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['asset_purchase' => 1]),
            fn () => DB::table('assets')->where('id', $asset['entity_id'])->update(['origin' => 'x']),
        ];
        foreach ($rejects as $i => $reject) {
            try {
                $reject();
                $this->fail("CHECK harus menolak perubahan #$i");
            } catch (QueryException $e) {
                $this->assertStringContainsString('check', strtolower($e->getMessage()));
            }
        }
        DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null, 'asset_purchase' => 1]);
        $this->assertEquals(1, DB::table('expenses')->where('id', $payment['entity_id'])->value('asset_purchase'));
    }
}
