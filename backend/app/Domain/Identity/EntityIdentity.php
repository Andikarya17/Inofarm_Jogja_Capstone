<?php

namespace App\Domain\Identity;

use App\Domain\Contracts\DomainFailure;
use Illuminate\Database\Query\Builder;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/** UUIDs are global across v2 records, users, inline children and live balance identities. */
final class EntityIdentity
{
    public const SOURCES = [
        'users' => ['users', 'public_id'], 'greenhouses' => ['greenhouses', 'id'],
        'greenhouse_assignments' => ['greenhouse_assignments', 'id'], 'varieties' => ['varieties', 'id'],
        'units' => ['units', 'id'], 'materials' => ['materials', 'id'], 'grades' => ['grades', 'id'],
        'expense_categories' => ['expense_categories', 'id'], 'seasons' => ['seasons', 'id'],
        'planting_groups' => ['planting_groups', 'id'], 'schedules' => ['schedules', 'id'], 'targets' => ['targets', 'id'],
        'activity' => ['activities', 'id'], 'harvest' => ['harvests', 'id'], 'harvest_item' => ['harvest_items', 'id'],
        'activity_review' => ['activity_reviews', 'id'],
        'harvest_review' => ['harvest_reviews', 'id'],
        'expense' => ['expenses', 'id'], 'expense_balance' => ['expenses', 'balance_id'], 'cost_allocation' => ['cost_allocations', 'id'],
        'sale' => ['sales', 'id'], 'sale_item' => ['sale_items', 'id'], 'sale_line' => ['sale_lines', 'id'],
        'asset' => ['assets', 'id'], 'depreciation_allocation' => ['depreciation_allocations', 'id'],
        'investment_scenario' => ['investment_scenarios', 'id'],
        'investment_report' => ['report_snapshots', 'id', ['kind' => 'investment_report']],
        'season_report' => ['report_snapshots', 'id', ['kind' => 'season_report']],
        'activity_attachment' => ['record_attachments', 'id', ['owner_type' => 'activity']],
        'harvest_attachment' => ['record_attachments', 'id', ['owner_type' => 'harvest']],
        'expense_attachment' => ['record_attachments', 'id', ['owner_type' => 'expense']],
        'backup_run' => ['backup_runs', 'id'], 'restore_run' => ['restore_runs', 'id'],
        'season_cost_sheet' => ['season_cost_sheets', 'id'], 'season_cost_line' => ['season_cost_lines', 'id'],
        'farm_season' => ['farm_seasons', 'id'], 'farm_season_archive' => ['farm_season_archives', 'id'],
        'customer' => ['customers', 'id'], 'consumer_price' => ['consumer_prices', 'id'],
    ];

    /** Includes historical root IDs even if an external writer removed a physical row. */
    public static function entries(array $sources = self::SOURCES, ?string $id = null): Builder
    {
        $union = null;
        foreach ($sources as $kind => $source) {
            [$table, $column] = $source;
            // A table a later migration creates has no rows yet; migration 25 claims identities before 26 runs.
            if (! self::tableExists($table)) {
                continue;
            }
            $part = DB::table($table)->select($column.' as entity_id')->selectRaw('? as entity_type', [$kind])->whereNotNull($column)
                ->when($id !== null, fn ($q) => $q->where($column, $id));
            foreach ($source[2] ?? [] as $field => $value) {
                $part->where($field, $value);
            }
            $union = $union === null ? $part : $union->unionAll($part);
        }
        $history = DB::table('audit_logs')->select('entity_id', 'entity_type')->whereIn('entity_type', array_keys($sources))
            ->when($id !== null, fn ($q) => $q->where('entity_id', $id));

        return DB::query()->fromSub($union->unionAll($history), 'identity_sources')->select('entity_id', 'entity_type')->distinct();
    }

    /** @var array<string, true> tables seen to exist; a missing table is asked again, since a migration may create it later */
    private static array $existing = [];

    private static function tableExists(string $table): bool
    {
        if (! isset(self::$existing[$table]) && Schema::hasTable($table)) {
            self::$existing[$table] = true;
        }

        return isset(self::$existing[$table]);
    }

    /** Caller owns sync_state row1 FOR UPDATE; reservation rolls back with its mutation. */
    public function claim(string $kind, string $id): void
    {
        if (DB::transactionLevel() < 1 || ! isset(self::SOURCES[$kind]) || ! preg_match('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/D', $id)) {
            throw new \LogicException('Identity claim requires a known kind, canonical UUID and authorized transaction.');
        }
        if (DB::table('entity_identities')->where('entity_id', $id)->exists() || self::entries(id: $id)->exists()) {
            // Never disclose the colliding type, owner, greenhouse or financial data.
            throw new DomainFailure('entity_exists', 'Identitas catatan sudah digunakan. Tinjau catatan dan antrean sebelum membuat identitas baru.');
        }
        DB::table('entity_identities')->insert(['entity_id' => $id, 'entity_type' => $kind]);
    }
}
