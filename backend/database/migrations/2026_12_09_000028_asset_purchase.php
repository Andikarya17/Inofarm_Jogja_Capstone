<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/*
 * Beli aset: an asset payment recorded through "Catat aset" carries no expense category (asset_purchase = 1), assets
 * bought that way and depreciation made when a season closes are marked origin 'auto'. Additive; old rows keep
 * asset_purchase = 0 and origin 'manual'.
 */
return new class extends Migration
{
    private const SHAPE = "(category_id IS NOT NULL AND cost_line_name IS NULL AND asset_purchase = 0)"
        ." OR (category_id IS NULL AND cost_line_name IS NOT NULL AND cost_class IN ('FC','VC') AND farm_season_id IS NOT NULL AND payment_kind = 'operating' AND asset_purchase = 0)"
        ." OR (category_id IS NULL AND cost_line_name IS NULL AND payment_kind = 'asset_acquisition' AND asset_purchase = 1)";

    private const SHAPE_27 = "(category_id IS NOT NULL AND cost_line_name IS NULL) OR (category_id IS NULL AND cost_line_name IS NOT NULL AND cost_class IN ('FC','VC') AND farm_season_id IS NOT NULL AND payment_kind = 'operating')";

    public function up(): void
    {
        if (! Schema::hasColumn('expenses', 'asset_purchase')) {
            Schema::table('expenses', fn (Blueprint $t) => $t->boolean('asset_purchase')->default(false));
        }
        if ($this->hasCheck('expense_source_shape') && ! $this->checkMentions('expense_source_shape', 'asset_purchase')) {
            DB::statement('ALTER TABLE expenses DROP CHECK expense_source_shape');
        }
        if (! $this->hasCheck('expense_source_shape')) {
            DB::statement('ALTER TABLE expenses ADD CONSTRAINT expense_source_shape CHECK ('.self::SHAPE.')');
        }

        if (! Schema::hasColumn('assets', 'entry_batch_id')) {
            Schema::table('assets', function (Blueprint $t) {
                $t->uuid('entry_batch_id')->nullable();
                $t->index('entry_batch_id', 'asset_batch');
            });
        }
        if (! Schema::hasColumn('assets', 'origin')) {
            Schema::table('assets', fn (Blueprint $t) => $t->string('origin', 10)->default('manual'));
        }
        if (! $this->hasCheck('asset_origin')) {
            DB::statement("ALTER TABLE assets ADD CONSTRAINT asset_origin CHECK (origin IN ('manual','auto'))");
        }
        if (! Schema::hasColumn('depreciation_allocations', 'origin')) {
            Schema::table('depreciation_allocations', fn (Blueprint $t) => $t->string('origin', 10)->default('manual'));
        }
        if (! $this->hasCheck('depreciation_origin')) {
            DB::statement("ALTER TABLE depreciation_allocations ADD CONSTRAINT depreciation_origin CHECK (origin IN ('manual','auto'))");
        }
    }

    public function down(): void
    {
        if (DB::table('expenses')->where('asset_purchase', 1)->exists()
            || DB::table('assets')->where('origin', 'auto')->exists()
            || DB::table('depreciation_allocations')->where('origin', 'auto')->exists()) {
            throw new RuntimeException('Migration 28 tidak bisa dibatalkan: sudah ada aset dari Catat aset atau penyusutan otomatis. Pulihkan dari cadangan.');
        }
        foreach (['depreciation_allocations' => 'depreciation_origin', 'assets' => 'asset_origin'] as $table => $check) {
            if ($this->hasCheck($check)) {
                DB::statement("ALTER TABLE $table DROP CHECK $check");
            }
            if (Schema::hasColumn($table, 'origin')) {
                Schema::table($table, fn (Blueprint $t) => $t->dropColumn('origin'));
            }
        }
        if (Schema::hasColumn('assets', 'entry_batch_id')) {
            Schema::table('assets', function (Blueprint $t) {
                $t->dropIndex('asset_batch');
                $t->dropColumn('entry_batch_id');
            });
        }
        if ($this->hasCheck('expense_source_shape')) {
            DB::statement('ALTER TABLE expenses DROP CHECK expense_source_shape');
        }
        if (Schema::hasColumn('expenses', 'asset_purchase')) {
            Schema::table('expenses', fn (Blueprint $t) => $t->dropColumn('asset_purchase'));
        }
        DB::statement('ALTER TABLE expenses ADD CONSTRAINT expense_source_shape CHECK ('.self::SHAPE_27.')');
    }

    private function hasCheck(string $name): bool
    {
        return DB::table('information_schema.CHECK_CONSTRAINTS')->where('CONSTRAINT_SCHEMA', DB::getDatabaseName())
            ->where('CONSTRAINT_NAME', $name)->exists();
    }

    private function checkMentions(string $name, string $needle): bool
    {
        $clause = (string) DB::table('information_schema.CHECK_CONSTRAINTS')->where('CONSTRAINT_SCHEMA', DB::getDatabaseName())
            ->where('CONSTRAINT_NAME', $name)->value('CHECK_CLAUSE');

        return str_contains($clause, $needle);
    }
};
