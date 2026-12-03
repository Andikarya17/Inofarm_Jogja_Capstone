<?php

namespace App\Domain\Cultivation;

use App\Domain\Contracts\DomainFailure;
use App\Models\User;
use Illuminate\Support\Facades\DB;

/**
 * Permanent delete of master data no record has ever used (2 Dec 2026, approach C). Cancelled records still count as
 * use: history keeps showing them. Everything else stays "Nonaktifkan".
 */
final class MasterDeletion
{
    /** Rows that keep a master alive: [referencing table, column]. */
    private const REFERENCES = [
        'planting_groups' => [['activities', 'planting_group_id'], ['harvests', 'planting_group_id'], ['sale_lines', 'planting_group_id']],
        'varieties' => [['planting_groups', 'variety_id']],
        'materials' => [['activity_materials', 'material_id']],
        'units' => [['activity_materials', 'unit_id']],
        'grades' => [['harvest_items', 'grade_id'], ['sale_lines', 'grade_id']],
        'expense_categories' => [['expenses', 'category_id']],
        'schedules' => [['activities', 'schedule_id']],
        'targets' => [],
        'greenhouse_assignments' => [],
    ];

    /** @return list<array{kind:string,count:int}> empty when the row may be deleted */
    public function references(string $table, string $id): array
    {
        $reasons = [];
        foreach (self::REFERENCES[$table] ?? abort(404) as [$source, $column]) {
            $count = DB::table($source)->where($column, $id)->count();
            if ($count > 0) {
                $reasons[] = ['kind' => $source, 'count' => $count];
            }
        }
        if ($table === 'planting_groups') {
            $running = DB::table('greenhouses')->where('running_group_id', $id)->count();
            if ($running > 0) {
                $reasons[] = ['kind' => 'running_group', 'count' => $running];
            }
        }

        return $reasons;
    }

    /**
     * What keeps a greenhouse alive. Empty planting groups and empty memberships are not references; they go with it.
     * A greenhouse may not leave a farm season empty, nor leave one that was closed: a closed season counts every
     * member (3 Dec 2026), so its numbers must stay equal to its frozen copy.
     *
     * @return list<array{kind:string,count:int}>
     */
    public function greenhouseReferences(string $id): array
    {
        $seasons = DB::table('seasons')->where('greenhouse_id', $id)->pluck('id')->all();
        $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
        $counts = [
            'activities' => DB::table('activities')->where(fn ($q) => $q->whereIn('season_id', $seasons)->orWhereIn('planting_group_id', $groups))->count(),
            'harvests' => DB::table('harvests')->whereIn('planting_group_id', $groups)->count(),
            'sales' => DB::table('sales')->where(fn ($q) => $q->where('greenhouse_id', $id)->orWhereIn('season_id', $seasons))->count(),
            'sale_lines' => DB::table('sale_lines')->where(fn ($q) => $q->where('greenhouse_id', $id)->orWhereIn('planting_group_id', $groups))->count(),
            'expenses' => DB::table('expenses')->where('greenhouse_id', $id)->count(),
            'cost_allocations' => DB::table('cost_allocations')->whereIn('season_id', $seasons)->count(),
            'assets' => DB::table('assets')->where('greenhouse_id', $id)->count(),
            'depreciation_allocations' => DB::table('depreciation_allocations')->where(fn ($q) => $q->where('greenhouse_id', $id)->orWhereIn('season_id', $seasons))->count(),
            'report_snapshots' => DB::table('report_snapshots')->where(fn ($q) => $q->where('greenhouse_id', $id)->orWhereIn('season_id', $seasons))->count(),
            'investment_scenarios' => DB::table('investment_scenarios')->where('greenhouse_id', $id)->count(),
            'record_attachments' => DB::table('record_attachments')->where('greenhouse_id', $id)->count(),
        ];
        $farms = DB::table('seasons')->where('greenhouse_id', $id)->whereNotNull('farm_season_id')->distinct()->pluck('farm_season_id');
        $counts['last_member_of_farm_season'] = $farms->filter(fn ($farm) => DB::table('seasons')->where('farm_season_id', $farm)->count() === 1)->count();
        // Closed now or ever (a frozen copy), or closed before farm seasons existed (migration 25 made those without a copy).
        $counts['member_of_closed_farm_season'] = DB::table('farm_seasons')->whereIn('id', $farms)->where(fn ($q) => $q->where('status', 'closed')
            ->orWhereExists(fn ($e) => $e->from('farm_season_archives')->whereColumn('farm_season_archives.farm_season_id', 'farm_seasons.id')))->count();

        return array_values(array_map(fn ($kind) => ['kind' => $kind, 'count' => $counts[$kind]],
            array_keys(array_filter($counts, fn ($count) => $count > 0))));
    }

    /**
     * Deletes an inactive, unused greenhouse with everything that only belonged to it, in foreign key order.
     *
     * @return array{deleted_rows: array<string,int>, farm_seasons: list<array{id:string,name:string}>, feed: list<array>}
     */
    public function deleteGreenhouse(User $current, array $op, string $id): array
    {
        DB::table('greenhouses')->where('id', $id)->update(['running_group_id' => null]);
        $seasons = DB::table('seasons')->where('greenhouse_id', $id)->pluck('id')->all();
        $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
        $rows = [];
        foreach (['schedules', 'targets'] as $table) {
            $rows[$table] = DB::table($table)->whereIn('planting_group_id', $groups)->delete();
        }
        $rows['planting_groups'] = DB::table('planting_groups')->whereIn('id', $groups)->delete();
        $rows['seasons'] = count($seasons);
        $farm = app(FarmSeasonService::class)->dropGreenhouseMemberships($current, $op, $id);
        foreach (['materials', 'units', 'varieties', 'grades', 'expense_categories', 'greenhouse_assignments', 'change_feed'] as $table) {
            $rows[$table] = DB::table($table)->where('greenhouse_id', $id)->delete();
        }
        DB::table('greenhouses')->where('id', $id)->delete();

        return ['deleted_rows' => $rows, 'farm_seasons' => $farm['farm_seasons'], 'feed' => $farm['feed']];
    }

    public function assertUnused(string $table, string $id): void
    {
        $reasons = $this->references($table, $id);
        if ($reasons !== []) {
            throw new DomainFailure('in_use', 'Data ini sudah dipakai catatan lain. Nonaktifkan saja.', 409, reasons: $reasons);
        }
    }

    /**
     * Deletes the row and what belongs only to it (a planting group's schedules and targets).
     *
     * @return list<array{table:string,row:object}> rows deleted alongside, for their tombstones
     */
    public function delete(string $table, string $id): array
    {
        $alongside = [];
        if ($table === 'planting_groups') {
            foreach (['schedules', 'targets'] as $child) {
                foreach (DB::table($child)->where('planting_group_id', $id)->lockForUpdate()->get() as $row) {
                    $alongside[] = ['table' => $child, 'row' => $row];
                }
                DB::table($child)->where('planting_group_id', $id)->delete();
            }
        }
        DB::table($table)->where('id', $id)->delete();

        return $alongside;
    }
}
