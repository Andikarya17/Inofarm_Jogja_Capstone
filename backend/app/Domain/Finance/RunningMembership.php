<?php

namespace App\Domain\Finance;

use Illuminate\Support\Facades\DB;

/** A greenhouse's membership in a running farm season: its open `seasons` row inside an open farm season. */
final class RunningMembership
{
    /**
     * With $lock the farm season row is locked before the member season row, the order FarmSeasonService uses to
     * close and reopen, and both statuses are checked again under the lock.
     */
    public static function forGreenhouse(string $greenhouseId, bool $lock = false): ?object
    {
        $row = DB::table('seasons')->join('farm_seasons', 'farm_seasons.id', '=', 'seasons.farm_season_id')
            ->where('seasons.greenhouse_id', $greenhouseId)->where('seasons.status', 'open')->where('farm_seasons.status', 'open')
            ->orderBy('seasons.id')
            ->select('seasons.id', 'seasons.greenhouse_id', 'seasons.farm_season_id', 'seasons.name', 'seasons.version', 'seasons.status')
            ->first();
        if (! $lock || $row === null) {
            return $row;
        }
        [$farm, $seasons] = self::lock($row->farm_season_id, [$row->id]);
        $season = $seasons[0] ?? null;
        if ($farm?->status !== 'open' || $season === null || $season->status !== 'open' || $season->greenhouse_id !== $greenhouseId) {
            return null;
        }

        return (object) ['id' => $season->id, 'greenhouse_id' => $season->greenhouse_id, 'farm_season_id' => $season->farm_season_id,
            'name' => $season->name, 'version' => $season->version, 'status' => $season->status];
    }

    /**
     * Locks the farm season row, then its member seasons (all of them, or only $seasonIds) in id order.
     *
     * @return array{0: ?object, 1: list<object>}
     */
    public static function lock(string $farmSeasonId, ?array $seasonIds = null): array
    {
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->lockForUpdate()->first();
        $query = DB::table('seasons')->where('farm_season_id', $farmSeasonId)->orderBy('id')->lockForUpdate();
        if ($seasonIds !== null) {
            $query->whereIn('id', $seasonIds);
        }

        return [$farm, $query->get()->all()];
    }

    /** The greenhouse's most recent membership (highest sequence), open or not, or null when it never joined a farm season. */
    public static function latest(string $greenhouseId): ?object
    {
        return DB::table('seasons')->join('farm_seasons', 'farm_seasons.id', '=', 'seasons.farm_season_id')
            ->where('seasons.greenhouse_id', $greenhouseId)->orderByDesc('seasons.sequence')->orderByDesc('seasons.id')
            ->select('seasons.id', 'seasons.status', 'farm_seasons.status as farm_status')->first();
    }

    /**
     * Active greenhouses whose member season is open, ordered by name then id with PHP strcmp so the order (and the
     * greenhouse that takes the leftover cents of a split) does not depend on the MySQL collation.
     *
     * The read takes no lock and is still current: MutationLedger::run locks sync_state FOR UPDATE before any consistent
     * read, so this REPEATABLE READ transaction's snapshot starts after every committed operation, and every writer of
     * memberships, season status or greenhouse activity goes through that ledger.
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
