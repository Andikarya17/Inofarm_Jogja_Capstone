<?php

use App\Domain\Cultivation\FarmSeasonMigration;
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/*
 * User decision 30 Nov 2026: a season belongs to the whole farm and greenhouses join it. Every existing seasons row becomes
 * a membership of a farm season (grouped by season number). Additive only.
 */
return new class extends Migration
{
    public function up(): void
    {
        FarmSeasonMigration::assertOneOpenSeasonPerGreenhouse();

        // Each DDL step is guarded so a re-run after a failed backfill (and a data fix) continues where it stopped.
        if (! Schema::hasTable('farm_seasons')) {
            Schema::create('farm_seasons', function (Blueprint $t) {
                $t->uuid('id')->primary();
                $t->string('name', 150);
                $t->string('name_key', 150)->unique();
                $t->date('start_date');
                $t->text('notes')->nullable();
                $t->string('status', 20)->default('open');
                $t->timestamp('closed_at', 6)->nullable();
                $t->foreignId('closed_by')->nullable()->constrained('users')->restrictOnDelete();
                $t->unsignedInteger('version')->default(1);
                $t->timestamps(6);
            });
        }
        if (! DB::table('information_schema.CHECK_CONSTRAINTS')->where('CONSTRAINT_SCHEMA', DB::getDatabaseName())
            ->where('CONSTRAINT_NAME', 'farm_season_values')->exists()) {
            DB::statement("ALTER TABLE farm_seasons ADD CONSTRAINT farm_season_values CHECK (status IN ('open','closed'))");
        }

        if (! Schema::hasColumn('seasons', 'farm_season_id')) {
            Schema::table('seasons', function (Blueprint $t) {
                $t->uuid('farm_season_id')->nullable();
                $t->foreign('farm_season_id')->references('id')->on('farm_seasons')->restrictOnDelete();
                $t->index('farm_season_id');
            });
        }

        FarmSeasonMigration::backfill();
    }

    public function down(): void
    {
        throw new LogicException('Farm season history requires a reviewed recovery plan, not automatic removal.');
    }
};
