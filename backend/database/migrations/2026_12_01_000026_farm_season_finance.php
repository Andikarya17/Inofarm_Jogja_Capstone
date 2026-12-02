<?php

use App\Domain\Finance\FarmSeasonFinanceMigration;
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/*
 * Musim kebun Fase 2: the standard cost sheet and sales belong to a farm season, a sale may span greenhouses (each line
 * names its greenhouse), farm-level feed rows have no greenhouse, and closing a farm season keeps a frozen copy.
 * Additive only; existing columns only become nullable and keep their foreign keys and indexes.
 */
return new class extends Migration
{
    public function up(): void
    {
        FarmSeasonFinanceMigration::assertEverySeasonHasFarmSeason();

        // Each DDL step is guarded so a re-run after a failed backfill (and a data fix) continues where it stopped.
        if (! Schema::hasColumn('season_cost_sheets', 'farm_season_id')) {
            Schema::table('season_cost_sheets', function (Blueprint $t) {
                $t->uuid('farm_season_id')->nullable()->unique();
                $t->foreign('farm_season_id')->references('id')->on('farm_seasons')->restrictOnDelete();
            });
        }
        if ($this->notNull('season_cost_sheets', 'sequence')) {
            Schema::table('season_cost_sheets', fn (Blueprint $t) => $t->unsignedInteger('sequence')->nullable()->change());
        }

        if (! Schema::hasColumn('sales', 'farm_season_id')) {
            Schema::table('sales', function (Blueprint $t) {
                $t->uuid('farm_season_id')->nullable();
                $t->foreign('farm_season_id')->references('id')->on('farm_seasons')->restrictOnDelete();
                $t->index(['farm_season_id', 'paid_at']);
            });
        }
        foreach (['greenhouse_id', 'season_id'] as $column) {
            if ($this->notNull('sales', $column)) {
                Schema::table('sales', fn (Blueprint $t) => $t->uuid($column)->nullable()->change());
            }
        }

        if (! Schema::hasColumn('sale_lines', 'greenhouse_id')) {
            Schema::table('sale_lines', function (Blueprint $t) {
                $t->uuid('greenhouse_id')->nullable();
                $t->foreign('greenhouse_id')->references('id')->on('greenhouses')->restrictOnDelete();
                $t->index(['greenhouse_id', 'active']);
            });
        }

        if ($this->notNull('change_feed', 'greenhouse_id')) {
            Schema::table('change_feed', fn (Blueprint $t) => $t->uuid('greenhouse_id')->nullable()->change());
        }

        // Frozen copy of a farm season at each close; never updated or deleted by code.
        if (! Schema::hasTable('farm_season_archives')) {
            Schema::create('farm_season_archives', function (Blueprint $t) {
                $t->uuid('id')->primary();
                $t->uuid('farm_season_id');
                $t->foreign('farm_season_id')->references('id')->on('farm_seasons')->restrictOnDelete();
                $t->unsignedInteger('closed_version');
                $t->json('snapshot');
                $t->char('snapshot_hash', 64);
                $t->foreignId('closed_by')->constrained('users')->restrictOnDelete();
                $t->timestamp('closed_at', 6);
                $t->unique(['farm_season_id', 'closed_version']);
            });
        }

        FarmSeasonFinanceMigration::backfill();
    }

    private function notNull(string $table, string $column): bool
    {
        return DB::table('information_schema.COLUMNS')->where('TABLE_SCHEMA', DB::getDatabaseName())->where('TABLE_NAME', $table)
            ->where('COLUMN_NAME', $column)->value('IS_NULLABLE') === 'NO';
    }

    public function down(): void
    {
        throw new LogicException('Farm season finance history requires a reviewed recovery plan, not automatic removal.');
    }
};
