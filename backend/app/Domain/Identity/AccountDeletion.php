<?php

namespace App\Domain\Identity;

use App\Models\User;
use Illuminate\Support\Facades\DB;

/**
 * An account made by mistake may be deleted until it has acted once. Any trace as an actor (audit, receipts,
 * recorded_by, reviews, created_by, closed_by) keeps it; deactivating is the only way out then.
 */
final class AccountDeletion
{
    /** Columns that name a user as the one who did something. greenhouse_assignments.user_id is not one: it goes with the account. */
    private const ACTOR_COLUMNS = [
        ['audit_logs', 'actor_id'], ['sync_operations', 'actor_id'], ['backup_runs', 'actor_id'],
        ['activities', 'recorded_by'], ['harvests', 'recorded_by'], ['expenses', 'recorded_by'], ['cost_allocations', 'recorded_by'],
        ['assets', 'recorded_by'], ['depreciation_allocations', 'recorded_by'], ['sales', 'recorded_by'], ['investment_scenarios', 'recorded_by'],
        ['record_attachments', 'recorded_by'], ['report_snapshots', 'recorded_by'],
        ['activity_reviews', 'reviewer_id'], ['harvest_reviews', 'reviewer_id'],
        ['greenhouses', 'created_by'], ['greenhouse_assignments', 'created_by'], ['config_versions', 'created_by'],
        ['phase_versions', 'created_by'], ['shift_versions', 'created_by'], ['farm_seasons', 'closed_by'], ['farm_season_archives', 'closed_by'],
    ];

    /** @return list<array{kind:string,count:int}> */
    public function history(User $user): array
    {
        $reasons = [];
        foreach (self::ACTOR_COLUMNS as [$table, $column]) {
            $count = DB::table($table)->where($column, $user->id)->count();
            if ($count > 0) {
                $reasons[] = ['kind' => $table, 'count' => $count];
            }
        }

        return $reasons;
    }

    public function lastActiveManager(User $user): bool
    {
        return $user->role === 'manager' && $user->active
            && ! User::where('role', 'manager')->where('active', true)->whereKeyNot($user->id)->exists();
    }

    /**
     * Which of these accounts an active manager may delete, in one query for the whole list. The actor counts as another
     * active manager, so nobody else here can be the last one.
     *
     * @param  list<int>  $userIds
     * @return array<int, true> keyed by user id
     */
    public function deletable(array $userIds, User $actor): array
    {
        $query = User::whereIn('id', $userIds)->whereKeyNot($actor->id);
        foreach (self::ACTOR_COLUMNS as [$table, $column]) {
            $query->whereNotExists(fn ($trace) => $trace->selectRaw('1')->from($table)->whereColumn("$table.$column", 'users.id'));
        }

        return $query->pluck('id')->mapWithKeys(fn ($id) => [$id => true])->all();
    }
}
