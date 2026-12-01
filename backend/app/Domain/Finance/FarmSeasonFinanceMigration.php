<?php

namespace App\Domain\Finance;

use Illuminate\Support\Facades\DB;
use RuntimeException;

/** Data step of migration 26, kept here so tests can run it against existing rows. Safe to run again. */
final class FarmSeasonFinanceMigration
{
    /** Read-only; migration 26 calls it before any DDL so a refusal leaves the schema untouched. */
    public static function assertEverySeasonHasFarmSeason(): void
    {
        $missing = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->whereNull('seasons.farm_season_id')->orderBy('greenhouses.name')->distinct()->pluck('greenhouses.name')->all();
        if ($missing !== []) {
            throw new RuntimeException('Backfill keuangan musim kebun berhenti: musim di '.implode(', ', $missing).' belum masuk musim kebun. Jalankan migration 25 dulu.');
        }
    }

    public static function backfill(): void
    {
        self::assertEverySeasonHasFarmSeason();

        DB::transaction(function () {
            self::sheets();
            // Legacy sales name one greenhouse season; cross-greenhouse sales (season_id null) already carry their farm season.
            DB::table('sales')->join('seasons', 'seasons.id', '=', 'sales.season_id')->whereNull('sales.farm_season_id')
                ->update(['sales.farm_season_id' => DB::raw('seasons.farm_season_id')]);
            DB::table('sale_lines')->join('planting_groups', 'planting_groups.id', '=', 'sale_lines.planting_group_id')
                ->join('seasons', 'seasons.id', '=', 'planting_groups.season_id')->whereNull('sale_lines.greenhouse_id')
                ->update(['sale_lines.greenhouse_id' => DB::raw('seasons.greenhouse_id')]);
        });
    }

    /**
     * Sheet n goes to the farm season of the earliest created membership numbered n (then by seasons.id). Other farm
     * seasons get their sheet on first read. A target that already holds a sheet keeps it and the old sheet stays unlinked.
     */
    private static function sheets(): void
    {
        $sheets = DB::table('season_cost_sheets')->whereNull('farm_season_id')->whereNotNull('sequence')->orderBy('sequence')->lockForUpdate()->get(['id', 'sequence']);
        foreach ($sheets as $sheet) {
            $farm = DB::table('seasons')->where('sequence', $sheet->sequence)->whereNotNull('farm_season_id')
                ->orderBy('created_at')->orderBy('id')->value('farm_season_id');
            if ($farm === null || DB::table('season_cost_sheets')->where('farm_season_id', $farm)->exists()) {
                continue;
            }
            DB::table('season_cost_sheets')->where('id', $sheet->id)->update(['farm_season_id' => $farm]);
        }
    }
}
