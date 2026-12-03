<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/**
 * Managers may permanently delete master data that no record uses (2 Dec 2026 decision, approach C).
 * Anything still referenced, cancelled records included, is refused with 409 in_use and per-table counts.
 */
class FinanceMasterDeleteTest extends FinanceTestCase
{
    private function remove(string $path, string $type, array $row, ?int $version = null)
    {
        return $this->postJson('/api/v2/'.$path.'/'.$row['id'].'/delete',
            $this->operation($type, [], 'delete', $row['id'], $version ?? $row['version']));
    }

    private function sprayWith(array $ctx, array $material, array $unit): array
    {
        return ['season_id' => $ctx['season']['id'], 'planting_group_id' => $ctx['group']['id'], 'entry_batch_id' => (string) Str::uuid(),
            'schedule_id' => null, 'activity_type' => 'spray', 'occurred_at' => '2026-11-17T08:00:00+07:00', 'age_basis' => 'hst', 'age_day' => 30,
            'spray_date' => '2026-11-17', 'spray_period' => 'morning', 'manual_ec' => null, 'manual_ppm' => null, 'manual_ph' => null,
            'observations' => null, 'actual_stage' => null, 'work_state' => 'completed', 'skipped_reason' => null, 'notes' => '',
            'materials' => [['material_id' => $material['id'], 'unit_id' => $unit['id'], 'quantity' => '15']]];
    }

    private function usedMaterial(): array
    {
        $ctx = $this->context($this->account());
        $material = $this->createMaster('materials', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Dithane uji', 'dimension' => 'mass']);
        $unit = $this->createMaster('units', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'gram uji', 'dimension' => 'mass']);
        $activity = $this->postJson('/api/v2/activities', $this->operation('activity', $this->sprayWith($ctx, $material, $unit)))->assertCreated()->json('data');

        return [$ctx, $material, $unit, $activity];
    }

    public function test_unused_material_is_deleted_with_tombstone_and_audit(): void
    {
        $ctx = $this->context($this->account());
        $material = $this->createMaster('materials', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Salah ketik', 'dimension' => 'mass']);

        $this->remove('materials', 'materials', $material)->assertOk()
            ->assertJsonPath('data.deleted', true)->assertJsonPath('data.id', $material['id'])->assertJsonPath('version', 2);

        $this->assertDatabaseMissing('materials', ['id' => $material['id']]);
        $feed = DB::table('change_feed')->where('entity_id', $material['id'])->orderByDesc('sequence')->first();
        $this->assertSame(1, (int) $feed->tombstone);
        $this->assertSame($ctx['gh']['id'], $feed->greenhouse_id);
        $this->assertSame('delete', DB::table('audit_logs')->where('entity_id', $material['id'])->orderByDesc('id')->value('action'));
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $material['id']]);
        $this->getJson('/api/v2/materials/'.$material['id'])->assertNotFound();
    }

    public function test_used_material_is_in_use(): void
    {
        [, $material, $unit] = $this->usedMaterial();

        $this->remove('materials', 'materials', $material)->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'activity_materials', 'count' => 1]]);
        $this->remove('units', 'units', $unit)->assertConflict()->assertJsonPath('reasons', [['kind' => 'activity_materials', 'count' => 1]]);
        $this->assertDatabaseHas('materials', ['id' => $material['id']]);
    }

    public function test_material_used_by_cancelled_activity_is_still_in_use(): void
    {
        [, $material, , $activity] = $this->usedMaterial();
        $this->postJson('/api/v2/activities/'.$activity['id'].'/cancel',
            $this->operation('activity', ['reason' => 'Batal uji'], 'cancel', $activity['id'], $activity['version']))->assertOk();

        $this->remove('materials', 'materials', $material)->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons.0.kind', 'activity_materials');
    }

    public function test_delete_with_stale_version_is_conflict(): void
    {
        $ctx = $this->context($this->account());
        $material = $this->createMaster('materials', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Diubah orang lain', 'dimension' => 'mass']);
        $this->patchJson('/api/v2/materials/'.$material['id'], $this->operation('materials',
            ['name' => 'Nama baru', 'dimension' => 'mass', 'active' => true], 'update', $material['id'], 1))->assertOk();

        $this->remove('materials', 'materials', $material, 1)->assertConflict()->assertJsonPath('code', 'version_conflict')
            ->assertJsonPath('current_version', 2);
        $this->remove('materials', 'materials', $material, 2)->assertOk();
        // A second phone deleting the same row later finds nothing to delete.
        $this->remove('materials', 'materials', $material, 2)->assertNotFound();
    }

    public function test_worker_cannot_delete(): void
    {
        $ctx = $this->context($this->account());
        $material = $this->createMaster('materials', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Milik pengelola', 'dimension' => 'mass']);

        $this->asUser($this->account('worker'));
        $this->remove('materials', 'materials', $material)->assertForbidden();
        $this->assertDatabaseHas('materials', ['id' => $material['id']]);
    }

    public function test_seasons_has_no_delete_route(): void
    {
        $ctx = $this->context($this->account());

        $this->remove('seasons', 'seasons', $ctx['season'])->assertNotFound();
        $this->assertDatabaseHas('seasons', ['id' => $ctx['season']['id']]);
    }

    public function test_empty_planting_group_is_deleted_with_its_schedules_and_targets(): void
    {
        $ctx = $this->context($this->account());
        $schedule = $this->createMaster('schedules', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'spray',
            'planned_at' => '2026-10-29T08:00:00+07:00', 'notes' => 'Jadwal uji']);
        $target = $this->createMaster('targets', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'measurement',
            'parameter' => 'manual_ec', 'unit' => 'mS/cm', 'target_value' => '2.0', 'minimum' => null, 'maximum' => null, 'tolerance' => '0.2',
            'effective_from' => '2026-10-01T00:00:00+07:00', 'effective_until' => null]);

        $this->remove('planting-groups', 'planting_groups', $ctx['group'])->assertOk()->assertJsonPath('data.deleted', true);

        $this->assertDatabaseMissing('planting_groups', ['id' => $ctx['group']['id']]);
        $this->assertDatabaseMissing('schedules', ['id' => $schedule['id']]);
        $this->assertDatabaseMissing('targets', ['id' => $target['id']]);
        foreach ([$schedule['id'], $target['id']] as $id) {
            $this->assertSame(1, (int) DB::table('change_feed')->where('entity_id', $id)->orderByDesc('sequence')->value('tombstone'));
        }
    }

    public function test_unused_schedule_and_target_are_deleted_but_used_schedule_is_in_use(): void
    {
        $ctx = $this->context($this->account());
        $schedule = $this->createMaster('schedules', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'spray',
            'planned_at' => '2026-10-29T08:00:00+07:00', 'notes' => 'Dipakai']);
        $material = $this->createMaster('materials', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Bahan jadwal', 'dimension' => 'mass']);
        $unit = $this->createMaster('units', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'gram jadwal', 'dimension' => 'mass']);
        $this->postJson('/api/v2/activities', $this->operation('activity', ['schedule_id' => $schedule['id']] + $this->sprayWith($ctx, $material, $unit)))->assertCreated();

        $this->remove('schedules', 'schedules', $schedule)->assertConflict()->assertJsonPath('reasons', [['kind' => 'activities', 'count' => 1]]);

        $spare = $this->createMaster('schedules', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'spray',
            'planned_at' => '2026-10-30T08:00:00+07:00', 'notes' => 'Salah']);
        $this->remove('schedules', 'schedules', $spare)->assertOk()->assertJsonPath('data.deleted', true);
        $this->assertDatabaseMissing('schedules', ['id' => $spare['id']]);
    }

    public function test_group_with_activity_is_in_use(): void
    {
        [$ctx] = $this->usedMaterial();

        $this->remove('planting-groups', 'planting_groups', $ctx['group'])->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons.0', ['kind' => 'activities', 'count' => 1]);
    }
}
