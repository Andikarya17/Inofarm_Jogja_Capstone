<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/*
 * Belanja dari lembar biaya: a payment may copy a line of the farm season's standard cost sheet instead of an expense
 * category, and its allocation is created automatically (origin 'auto'). Additive; the category columns only become
 * nullable and keep their foreign key, old rows stay as they are.
 */
return new class extends Migration
{
    public function up(): void
    {
        if (! Schema::hasColumn('expenses', 'cost_line_id')) {
            Schema::table('expenses', function (Blueprint $t) {
                $t->uuid('cost_line_id')->nullable();
                $t->string('cost_line_name', 150)->nullable();
                $t->string('cost_class', 2)->nullable();
                $t->uuid('farm_season_id')->nullable();
                $t->uuid('entry_batch_id')->nullable();
                $t->foreign('cost_line_id')->references('id')->on('season_cost_lines')->restrictOnDelete();
                $t->foreign('farm_season_id')->references('id')->on('farm_seasons')->restrictOnDelete();
                $t->index('entry_batch_id', 'expense_batch');
            });
        }
        if ($this->notNull('expenses', 'category_id') || $this->notNull('expenses', 'category_name') || $this->notNull('expenses', 'category_version')) {
            Schema::table('expenses', function (Blueprint $t) {
                $t->uuid('category_id')->nullable()->change();
                $t->string('category_name', 120)->nullable()->change();
                $t->unsignedInteger('category_version')->nullable()->change();
            });
        }
        if (! $this->hasCheck('expense_source_shape')) {
            DB::statement("ALTER TABLE expenses ADD CONSTRAINT expense_source_shape CHECK ((category_id IS NOT NULL AND cost_line_name IS NULL) OR (category_id IS NULL AND cost_line_name IS NOT NULL AND cost_class IN ('FC','VC') AND farm_season_id IS NOT NULL AND payment_kind = 'operating'))");
        }

        if (! Schema::hasColumn('cost_allocations', 'origin')) {
            Schema::table('cost_allocations', fn (Blueprint $t) => $t->string('origin', 10)->default('manual'));
        }
        if (! $this->hasCheck('cost_allocation_origin')) {
            DB::statement("ALTER TABLE cost_allocations ADD CONSTRAINT cost_allocation_origin CHECK (origin IN ('manual','auto'))");
        }
    }

    public function down(): void
    {
        if (DB::table('expenses')->whereNotNull('cost_line_name')->exists()) {
            throw new RuntimeException('Migration 27 tidak bisa dibatalkan: sudah ada pembayaran dari lembar biaya. Pulihkan dari cadangan.');
        }
        if ($this->hasCheck('cost_allocation_origin')) {
            DB::statement('ALTER TABLE cost_allocations DROP CHECK cost_allocation_origin');
        }
        if (Schema::hasColumn('cost_allocations', 'origin')) {
            Schema::table('cost_allocations', fn (Blueprint $t) => $t->dropColumn('origin'));
        }
        if ($this->hasCheck('expense_source_shape')) {
            DB::statement('ALTER TABLE expenses DROP CHECK expense_source_shape');
        }
        if (Schema::hasColumn('expenses', 'cost_line_id')) {
            Schema::table('expenses', function (Blueprint $t) {
                $t->dropForeign(['cost_line_id']);
                $t->dropForeign(['farm_season_id']);
                $t->dropIndex('expense_batch');
            });
            Schema::table('expenses', fn (Blueprint $t) => $t->dropColumn(['cost_line_id', 'cost_line_name', 'cost_class', 'farm_season_id', 'entry_batch_id']));
        }
        Schema::table('expenses', function (Blueprint $t) {
            $t->uuid('category_id')->nullable(false)->change();
            $t->string('category_name', 120)->nullable(false)->change();
            $t->unsignedInteger('category_version')->nullable(false)->change();
        });
    }

    private function notNull(string $table, string $column): bool
    {
        return DB::table('information_schema.COLUMNS')->where('TABLE_SCHEMA', DB::getDatabaseName())->where('TABLE_NAME', $table)
            ->where('COLUMN_NAME', $column)->value('IS_NULLABLE') === 'NO';
    }

    private function hasCheck(string $name): bool
    {
        return DB::table('information_schema.CHECK_CONSTRAINTS')->where('CONSTRAINT_SCHEMA', DB::getDatabaseName())
            ->where('CONSTRAINT_NAME', $name)->exists();
    }
};
