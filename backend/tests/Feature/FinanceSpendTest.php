<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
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

        $fks = collect(DB::select("SELECT COLUMN_NAME c, REFERENCED_TABLE_NAME t FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND REFERENCED_TABLE_NAME IS NOT NULL"))->pluck('t', 'c');
        $this->assertSame('expense_categories', $fks['category_id']);
        $this->assertSame('season_cost_lines', $fks['cost_line_id']);
        $this->assertSame('farm_seasons', $fks['farm_season_id']);

        $checks = collect(DB::select("SELECT CONSTRAINT_NAME n FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()"))->pluck('n');
        $this->assertTrue($checks->contains('expense_source_shape'));
        $this->assertTrue($checks->contains('cost_allocation_origin'));
    }
}
