<?php

namespace App\Domain\Cultivation;

use App\Domain\Harvest\QualityGradeCatalog;
use App\Domain\Identity\GreenhouseAccess;
use App\Models\User;
use Illuminate\Support\Facades\DB;

/**
 * Ringkasan panen per musim kebun: Layak/Cacat kg per member greenhouse and variety from active harvest rows.
 * A row's quality is its own `quality`, else its grade name when that is a QualityGradeCatalog name; anything else is unknown.
 */
final class FarmSeasonHarvestSummary
{
    public function __construct(private GreenhouseAccess $access) {}

    public function build(User $actor, string $farmSeasonId): array
    {
        $this->access->manager($actor);
        DB::table('farm_seasons')->where('id', $farmSeasonId)->exists() || abort(404, 'Data tidak ditemukan.');
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.farm_season_id', $farmSeasonId)
            ->orderBy('greenhouses.name')->orderBy('seasons.id')->get(['seasons.id', 'seasons.greenhouse_id', 'seasons.status', 'greenhouses.name']);
        $seasonIds = $members->pluck('id')->all() ?: [''];
        $groups = DB::table('planting_groups')->join('varieties', 'varieties.id', '=', 'planting_groups.variety_id')->whereIn('planting_groups.season_id', $seasonIds)
            ->orderBy('planting_groups.sowing_date')->orderBy('varieties.name')->get(['planting_groups.season_id', 'planting_groups.sowing_date', 'varieties.name'])->groupBy('season_id');
        $items = DB::table('harvest_items as item')->join('harvests as harvest', 'harvest.id', '=', 'item.harvest_id')
            ->join('planting_groups as grp', 'grp.id', '=', 'harvest.planting_group_id')->join('varieties as variety', 'variety.id', '=', 'grp.variety_id')
            ->whereIn('grp.season_id', $seasonIds)->where('harvest.record_state', 'active')->where('item.active', true)
            ->get(['grp.season_id', 'variety.name as variety', 'item.quality', 'item.grade_name', 'item.weight_kg', 'item.sold_weight_kg', 'item.fruit_count'])->groupBy('season_id');

        $totals = ['saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '0.000000', 'fruit_count' => null];
        $greenhouses = [];
        foreach ($members as $member) {
            $gh = ['greenhouse_id' => $member->greenhouse_id, 'name' => $member->name,
                'sowing_dates' => ($groups[$member->id] ?? collect())->pluck('sowing_date')->filter()->unique()->sort()->values()->all(),
                'status' => $member->status, 'saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '0.000000', 'unsold_saleable_kg' => '0.000000',
                // Cacat is sold too (Perorangan), so its rest is unsold stock as well (QA 10 Dec 2026, P2-3).
                'unsold_defective_kg' => '0.000000'];
            $varieties = [];
            foreach (($groups[$member->id] ?? collect())->pluck('name')->unique()->sort() as $name) {
                $varieties[$name] = ['name' => $name, 'saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '0.000000', 'fruit_count' => null];
            }
            foreach ($items[$member->id] ?? [] as $item) {
                $quality = self::quality($item);
                $kg = (string) $item->weight_kg;
                $varieties[$item->variety] ??= ['name' => $item->variety, 'saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '0.000000', 'fruit_count' => null];
                $totals[$quality.'_kg'] = bcadd($totals[$quality.'_kg'], $kg, 6);
                if ($item->fruit_count !== null) {
                    $totals['fruit_count'] = ($totals['fruit_count'] ?? 0) + (int) $item->fruit_count;
                    $varieties[$item->variety]['fruit_count'] = ($varieties[$item->variety]['fruit_count'] ?? 0) + (int) $item->fruit_count;
                }
                // Rows from before quality was recorded stay on their greenhouse and variety as unknown kg (Fase 5, 2 Dec 2026).
                $gh[$quality.'_kg'] = bcadd($gh[$quality.'_kg'], $kg, 6);
                $varieties[$item->variety][$quality.'_kg'] = bcadd($varieties[$item->variety][$quality.'_kg'], $kg, 6);
                if ($quality === 'saleable' || $quality === 'defective') {
                    $gh['unsold_'.$quality.'_kg'] = bcadd($gh['unsold_'.$quality.'_kg'], bcsub($kg, (string) $item->sold_weight_kg, 6), 6);
                }
            }
            ksort($varieties);
            $greenhouses[] = [...$gh, 'varieties' => array_values($varieties)];
        }

        return ['totals' => $totals, 'greenhouses' => $greenhouses];
    }

    private static function quality(object $item): string
    {
        if (in_array($item->quality, ['saleable', 'defective'], true)) {
            return $item->quality;
        }
        foreach (QualityGradeCatalog::NAMES as $quality => $name) {
            if (strcasecmp(trim((string) $item->grade_name), $name) === 0) {
                return $quality;
            }
        }

        return 'unknown';
    }
}
