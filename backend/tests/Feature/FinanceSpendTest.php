<?php

namespace Tests\Feature;

use App\Domain\Sync\MutationLedger;
use Illuminate\Database\QueryException;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceSpendTest extends FinanceTestCase
{
    public function test_migration_27_shapes_expenses_and_allocations(): void
    {
        foreach (['cost_line_id', 'cost_line_name', 'cost_class', 'farm_season_id', 'entry_batch_id'] as $c) {
            $this->assertTrue(Schema::hasColumn('expenses', $c), $c);
        }
        $this->assertTrue(Schema::hasColumn('cost_allocations', 'origin'));
        $nullable = collect(DB::select("SELECT COLUMN_NAME, IS_NULLABLE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME IN ('category_id','category_name','category_version')"))->pluck('IS_NULLABLE')->unique()->all();
        $this->assertSame(['YES'], $nullable);
        $this->assertSame('manual', DB::selectOne("SELECT COLUMN_DEFAULT d FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cost_allocations' AND COLUMN_NAME = 'origin'")->d);

        $name = DB::selectOne("SELECT CHARACTER_MAXIMUM_LENGTH l FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'category_name'");
        $this->assertEquals(150, $name->l);
        $this->assertSame('int unsigned', strtolower(DB::selectOne("SELECT COLUMN_TYPE t FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'category_version'")->t));

        $fks = collect(DB::select("SELECT COLUMN_NAME c, REFERENCED_TABLE_NAME t FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND REFERENCED_TABLE_NAME IS NOT NULL"))->pluck('t', 'c');
        $this->assertSame('expense_categories', $fks['category_id']);
        $this->assertSame('season_cost_lines', $fks['cost_line_id']);
        $this->assertSame('farm_seasons', $fks['farm_season_id']);

        $checks = collect(DB::select("SELECT CONSTRAINT_NAME n FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()"))->pluck('n');
        $this->assertTrue($checks->contains('expense_source_shape'));
        $this->assertTrue($checks->contains('cost_allocation_origin'));
    }

    public function test_ledger_writes_extra_audits_with_the_same_operation(): void
    {
        $manager = $this->account();
        $operation = $this->operation('expense', ['notes' => 'Pembayaran sintetis']);
        $companionId = (string) Str::uuid();

        app(MutationLedger::class)->run($manager, $operation, fn () => null, fn () => [
            'greenhouse_id' => null, 'before' => null,
            'after' => ['id' => $operation['entity_id'], 'version' => 1],
            'audits' => [['entity_type' => 'cost_allocation', 'entity_id' => $companionId, 'action' => 'create',
                'before' => null, 'after' => ['id' => $companionId, 'version' => 1]]],
        ]);

        $rows = DB::table('audit_logs')->where('operation_id', $operation['operation_id'])->orderBy('id')->get();
        $this->assertCount(2, $rows);
        $this->assertSame('expense', $rows[0]->entity_type);
        $this->assertSame('cost_allocation', $rows[1]->entity_type);
        $this->assertSame($companionId, $rows[1]->entity_id);
        $this->assertEquals(1, $rows[1]->version);
        $this->assertSame($rows[0]->actor_id, $rows[1]->actor_id);
        $this->assertEquals($rows[0]->server_at, $rows[1]->server_at);
        $this->assertSame($companionId, json_decode($rows[1]->changes, true)['after']['id']);
    }

    public function test_migration_27_checks_reject_bad_rows(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Kategori sintetis']);
        $expense = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'], 'amount' => '100',
            'paid_at' => '2026-10-29T00:30:00+07:00', 'payment_kind' => 'operating', 'notes' => 'Pembayaran sintetis']);
        $this->postJson('/api/v2/expenses', $expense)->assertCreated();
        $allocation = $this->operation('cost_allocation', ['expense_id' => $expense['entity_id'], 'season_id' => $ctx['season']['id'], 'amount' => '60',
            'cost_class' => 'VC', 'allocation_basis' => 'Nominal sintetis']);
        $this->postJson('/api/v2/cost-allocations', $allocation)->assertCreated();

        try {
            DB::table('expenses')->where('id', $expense['entity_id'])->update(['cost_line_name' => 'Baris sintetis']);
            $this->fail('expense_source_shape harus menolak kategori dan baris biaya sekaligus');
        } catch (QueryException $e) {
            $this->assertStringContainsString('expense_source_shape', $e->getMessage());
        }
        try {
            DB::table('cost_allocations')->where('id', $allocation['entity_id'])->update(['origin' => 'other']);
            $this->fail('cost_allocation_origin harus menolak nilai lain');
        } catch (QueryException $e) {
            $this->assertStringContainsString('cost_allocation_origin', $e->getMessage());
        }
    }
}
