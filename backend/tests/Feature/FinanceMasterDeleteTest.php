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

    /** A farm season of the named greenhouses, made the way the wizard does: each greenhouse gets spray materials and an assignment. */
    private function farmOf(array $names): array
    {
        $this->asUser($this->account());
        $ids = array_map(fn ($name) => $this->createMaster('greenhouses', ['name' => $name])['id'], $names);
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Hapus', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => $ids]))->assertCreated()->json('data');

        return [$ids, $farm, array_column($farm['members'], 'season_id', 'greenhouse_id')];
    }

    private function greenhouseRow(string $id): array
    {
        return (array) DB::table('greenhouses')->where('id', $id)->first();
    }

    private function deactivate(string $id): void
    {
        $gh = $this->greenhouseRow($id);
        $this->patchJson('/api/v2/greenhouses/'.$id, $this->operation('greenhouses',
            ['name' => $gh['name'], 'active' => false, 'reason' => null], 'update', $id, (int) $gh['version']))->assertOk();
    }

    private function deleteGreenhouse(string $id)
    {
        return $this->postJson('/api/v2/greenhouses/'.$id.'/delete',
            $this->operation('greenhouses', [], 'delete', $id, (int) $this->greenhouseRow($id)['version']));
    }

    private function closeFarm(string $farmId): void
    {
        $this->postJson('/api/v2/farm-seasons/'.$farmId.'/close', $this->operation('farm_season', ['notes' => null], 'close', $farmId,
            (int) DB::table('farm_seasons')->where('id', $farmId)->value('version')))->assertOk();
    }

    public function test_active_greenhouse_cannot_be_deleted(): void
    {
        [[$a]] = $this->farmOf(['GH A', 'GH B']);

        $this->deleteGreenhouse($a)->assertUnprocessable()->assertJsonPath('message', 'Nonaktifkan greenhouse dulu sebelum menghapus.');
        $this->assertDatabaseHas('greenhouses', ['id' => $a]);
    }

    public function test_inactive_empty_greenhouse_with_running_group_deletes_cascade(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['GH A', 'GH B']);
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $b, 'name' => 'Golden']);
        $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$b], 'variety_id' => $variety['id'],
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => null]);
        $this->postJson('/api/v2/greenhouses/'.$b.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $group['id'], 'reason' => null], 'designate_period', $b, (int) $this->greenhouseRow($b)['version']))->assertOk();
        $worker = $this->account('worker');
        $this->createMaster('greenhouse_assignments', ['greenhouse_id' => $b, 'user_id' => $worker->public_id,
            'effective_from' => now()->subDay()->format('Y-m-d\TH:i:sP'), 'effective_until' => null]);
        $this->assertSame(10, DB::table('materials')->where('greenhouse_id', $b)->count());
        // The API refuses to deactivate a greenhouse with a running period; older data still has such rows.
        DB::table('greenhouses')->where('id', $b)->update(['active' => false]);

        $this->deleteGreenhouse($b)->assertOk()->assertJsonPath('data.deleted', true)->assertJsonPath('data.id', $b);

        foreach (['seasons', 'materials', 'varieties', 'greenhouse_assignments', 'change_feed'] as $table) {
            $this->assertSame(0, DB::table($table)->where('greenhouse_id', $b)->count(), $table);
        }
        $this->assertDatabaseMissing('planting_groups', ['id' => $group['id']]);
        $this->assertDatabaseMissing('greenhouses', ['id' => $b]);
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $b]);
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $group['id']]);
        $this->assertSame([$a], DB::table('seasons')->where('farm_season_id', $farm['id'])->pluck('greenhouse_id')->all());
        $audit = DB::table('audit_logs')->where('entity_id', $b)->where('action', 'delete')->first();
        $before = json_decode($audit->changes, true)['before'];
        $this->assertSame([['id' => $farm['id'], 'name' => 'Musim Hapus']], $before['farm_seasons']);
        $this->assertSame(1, $before['deleted_rows']['planting_groups']);
        $this->assertSame(10, $before['deleted_rows']['materials']);
        $this->assertSame(10, DB::table('materials')->where('greenhouse_id', $a)->count());
    }

    public function test_deleting_member_greenhouse_republishes_its_farm_season(): void
    {
        [[$a, $b], $farm] = $this->farmOf(['GH A', 'GH B']);
        $this->deactivate($b);

        $this->deleteGreenhouse($b)->assertOk();

        $this->assertSame($farm['version'] + 1, (int) DB::table('farm_seasons')->where('id', $farm['id'])->value('version'));
        $row = DB::table('change_feed')->whereNull('greenhouse_id')->where('entity_type', 'farm_season')->where('entity_id', $farm['id'])->first();
        $this->assertNotNull($row);
        $this->assertSame('manager', $row->audience);
        $this->assertSame(0, (int) $row->tombstone);
        $this->assertSame([$a], array_column(json_decode($row->body, true)['members'], 'greenhouse_id'));
        $pulled = collect($this->getJson('/api/v2/sync/changes?farm_rows=1&limit=100')->assertOk()->json('data'))
            ->where('entity_type', 'farm_season')->where('entity_id', $farm['id'])->last();
        $this->assertSame($farm['version'] + 1, $pulled['version']);
        $this->assertSame([$a], array_column($pulled['data']['members'], 'greenhouse_id'));
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'farm_season')->where('entity_id', $farm['id'])->where('action', 'farm_delete')->count());
    }

    public function test_farm_season_audit_before_still_names_the_deleted_greenhouse(): void
    {
        [[$a, $b], $farm] = $this->farmOf(['GH A', 'GH B']);
        $this->deactivate($b);

        $this->deleteGreenhouse($b)->assertOk();

        $changes = json_decode(DB::table('audit_logs')->where('entity_type', 'farm_season')->where('entity_id', $farm['id'])
            ->where('action', 'farm_delete')->value('changes'), true);
        $this->assertEqualsCanonicalizing([$a, $b], array_column($changes['before']['members'], 'greenhouse_id'));
        $this->assertSame([$a], array_column($changes['after']['members'], 'greenhouse_id'));
        $this->assertSame($farm['version'], $changes['before']['version']);
    }

    public function test_last_member_of_farm_season_cannot_be_deleted(): void
    {
        [[$a]] = $this->farmOf(['GH tunggal']);
        $this->deactivate($a);

        $this->deleteGreenhouse($a)->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'last_member_of_farm_season', 'count' => 1]]);
        $this->assertDatabaseHas('greenhouses', ['id' => $a]);
    }

    public function test_member_of_closed_farm_season_cannot_be_deleted(): void
    {
        [[$a, $b], $farm] = $this->farmOf(['GH A', 'GH B']);
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk()->json('data.0');
        $seen = [];
        $lines = array_map(function ($line) use (&$seen) {
            $first = ! isset($seen[$line['cost_class']]);
            $seen[$line['cost_class']] = true;

            return ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'], 'is_required' => $line['is_required'],
                'amount' => $first ? ($line['cost_class'] === 'FC' ? '1000000.00' : '2000000.00') : '0.00'];
        }, $sheet['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();
        $this->closeFarm($farm['id']);
        $this->deactivate($b);
        $tc = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farm['id'])->assertOk()->json('data.selected.cost_sheet.farm.tc');
        // Revisi 11 Des 2026: FC 1.000.000 per GH from the sheet, no VC spend, both members of the closed season.
        $this->assertSame('2000000.00', $tc());

        $this->deleteGreenhouse($b)->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'member_of_closed_farm_season', 'count' => 1]]);
        $this->assertSame('2000000.00', $tc());

        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/reopen', $this->operation('farm_season', [], 'reopen', $farm['id'],
            (int) DB::table('farm_seasons')->where('id', $farm['id'])->value('version')))->assertOk();
        $this->deleteGreenhouse($b)->assertConflict()->assertJsonPath('reasons.0.kind', 'member_of_closed_farm_season');
        $this->assertDatabaseHas('greenhouses', ['id' => $b]);
    }

    public function test_member_of_legacy_closed_farm_season_without_archive_cannot_be_deleted(): void
    {
        // Migration 25 turned legacy closed seasons into closed farm seasons without a frozen copy.
        [[$a, $b], $farm] = $this->farmOf(['GH A', 'GH B']);
        DB::table('farm_seasons')->where('id', $farm['id'])->update(['status' => 'closed']);
        DB::table('seasons')->where('farm_season_id', $farm['id'])->update(['status' => 'closed']);
        $this->deactivate($b);

        $this->deleteGreenhouse($b)->assertConflict()->assertJsonPath('reasons', [['kind' => 'member_of_closed_farm_season', 'count' => 1]]);
        $this->assertDatabaseHas('greenhouses', ['id' => $b]);
    }

    public function test_greenhouse_with_activity_is_in_use(): void
    {
        [$ctx] = $this->usedMaterial();
        $this->createMaster('greenhouses', ['name' => 'GH lain']);
        $other = DB::table('greenhouses')->where('name', 'GH lain')->value('id');
        $this->postJson('/api/v2/farm-seasons/'.DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id').'/members',
            $this->operation('farm_season', ['greenhouse_ids' => [$other]], 'add_members',
                DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id'),
                (int) DB::table('farm_seasons')->value('version')))->assertOk();
        $this->deactivate($ctx['gh']['id']);

        $this->deleteGreenhouse($ctx['gh']['id'])->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons.0', ['kind' => 'activities', 'count' => 1]);
    }

    public function test_greenhouse_with_line_in_cross_greenhouse_sale_is_in_use(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['GH A', 'GH B']);
        $lines = [];
        foreach ([$a, $b] as $gh) {
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Golden']);
            $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$gh], 'variety_id' => $variety['id'],
                'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
            $item = (string) Str::uuid();
            $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00',
                'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '20']]]))->assertCreated();
            $lines[] = ['id' => (string) Str::uuid(), 'planting_group_id' => $group['id'], 'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
                'quantity_kg' => '5', 'fruit_count' => null, 'price_per_kg' => '20000', 'buyer_grade' => null];
        }
        $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $farm['id'], 'paid_at' => '2026-11-20T10:00:00+07:00',
            'payment_status' => 'paid', 'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines]))->assertCreated();
        $this->deactivate($b);

        $reasons = $this->deleteGreenhouse($b)->assertConflict()->assertJsonPath('code', 'in_use')->json('reasons');
        $this->assertContains('sale_lines', array_column($reasons, 'kind'));
        $this->assertContains('harvests', array_column($reasons, 'kind'));
    }

    public function test_deleted_greenhouse_leaves_feed_scope(): void
    {
        [[$a, $b]] = $this->farmOf(['GH A', 'GH B']);
        $this->deactivate($b);
        $before = $this->getJson('/api/v2/sync/changes?farm_rows=1&limit=100')->assertOk()->json();
        $this->assertContains($b, array_column($before['scope'], 'id'));

        $this->deleteGreenhouse($b)->assertOk();

        $after = $this->getJson('/api/v2/sync/changes?farm_rows=1&limit=100&cursor='.urlencode($before['next_cursor']))->assertOk()->json();
        $this->assertNotContains($b, array_column($after['scope'], 'id'));
        $this->assertNotContains($b, array_column($after['data'], 'greenhouse_id'));
        // The scope changed, so the old cursor replays the feed from the start: GH A's rows come back.
        $this->assertContains($a, array_column($after['data'], 'greenhouse_id'));
    }

    public function test_group_with_activity_is_in_use(): void
    {
        [$ctx] = $this->usedMaterial();

        $this->remove('planting-groups', 'planting_groups', $ctx['group'])->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons.0', ['kind' => 'activities', 'count' => 1]);
    }
}
