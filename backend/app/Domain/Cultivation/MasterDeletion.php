<?php

namespace App\Domain\Cultivation;

use App\Domain\Contracts\DomainFailure;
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
