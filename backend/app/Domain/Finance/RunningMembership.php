<?php

namespace App\Domain\Finance;

use Illuminate\Support\Facades\DB;

/** A greenhouse's membership in a running farm season: its open `seasons` row inside an open farm season. */
final class RunningMembership
{
    public static function forGreenhouse(string $greenhouseId, bool $lock = false): ?object
    {
        $query = DB::table('seasons')->join('farm_seasons', 'farm_seasons.id', '=', 'seasons.farm_season_id')
            ->where('seasons.greenhouse_id', $greenhouseId)->where('seasons.status', 'open')->where('farm_seasons.status', 'open')
            ->orderBy('seasons.id')
            ->select('seasons.id', 'seasons.greenhouse_id', 'seasons.farm_season_id', 'seasons.name', 'seasons.version', 'seasons.status');
        if ($lock) {
            $query->lockForUpdate();
        }

        return $query->first();
    }

    /**
     * Active greenhouses whose member season is open, ordered by name then id with PHP strcmp so the order (and the
     * greenhouse that takes the leftover cents of a split) does not depend on the MySQL collation.
     *
     * @return list<object{greenhouse_id: string, name: string, season_id: string}>
     */
    public static function activeMembers(string $farmSeasonId): array
    {
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('seasons.farm_season_id', $farmSeasonId)->where('seasons.status', 'open')->where('greenhouses.active', true)
            ->get(['seasons.greenhouse_id', 'greenhouses.name', 'seasons.id as season_id'])->all();
        usort($members, fn ($a, $b) => strcmp($a->name, $b->name) ?: strcmp($a->greenhouse_id, $b->greenhouse_id));

        return $members;
    }
}
