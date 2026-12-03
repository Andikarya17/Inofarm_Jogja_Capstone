<?php

namespace Tests\Feature;

use App\Domain\Contracts\CanonicalJson;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FarmSeasonTest extends FinanceTestCase
{
    private function gh(string $name): array
    {
        return $this->createMaster('greenhouses', ['name' => $name]);
    }

    private function farm(array $ghIds, string $name = 'Musim Akhir 2026', string $start = '2026-10-20'): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => $ghIds]));
    }

    public function test_manager_creates_a_farm_season_with_two_greenhouses(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');

        $data = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');

        $this->assertSame('Musim Akhir 2026', $data['name']);
        $this->assertSame('open', $data['status']);
        $this->assertCount(2, $data['members']);
        $this->assertSame('Musim Akhir 2026', DB::table('seasons')->where('greenhouse_id', $a['id'])->value('name'));
        $this->assertSame('2026-10-20', DB::table('seasons')->where('greenhouse_id', $b['id'])->value('start_date'));
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $a['id'])->count());
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->count());
    }

    public function test_greenhouse_already_in_an_open_season_is_rejected(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$a['id']])->assertCreated();

        $this->farm([$a['id'], $b['id']], 'Musim lain')->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
        $this->assertSame(0, DB::table('seasons')->where('greenhouse_id', $b['id'])->count());
    }

    public function test_name_is_unique_ignoring_case_and_spaces(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$a['id']], 'Musim Akhir 2026 ')->assertCreated();

        $this->farm([$b['id']], 'musim  akhir 2026')->assertStatus(422)->assertJsonPath('code', 'farm_season_name_taken');
    }

    public function test_inactive_greenhouse_cannot_join(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        DB::table('greenhouses')->where('id', $a['id'])->update(['active' => false]);

        $this->farm([$a['id']])->assertStatus(422);
        $this->assertSame(0, DB::table('farm_seasons')->count());
        $this->assertSame(0, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());
    }

    public function test_replayed_operation_returns_the_same_receipt(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $op = $this->operation('farm_season', ['name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$a['id']]]);

        $first = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();
        $second = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();

        $this->assertSame(CanonicalJson::hash($first), CanonicalJson::hash($second));
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());
    }

    public function test_worker_cannot_create_but_sees_the_new_membership(): void
    {
        $worker = $this->account('worker');
        $this->asUser($this->account());
        $a = $this->gh('GH A');

        $this->asUser($worker)->farm([$a['id']])->assertForbidden();
        $this->asUser($worker)->getJson('/api/v2/farm-seasons')->assertForbidden();

        $this->asUser($this->account());
        $this->farm([$a['id']])->assertCreated();

        $feed = $this->asUser($worker)->getJson('/api/v2/sync/changes?activity_reviews=1&limit=100')->assertOk()->json('data');
        $season = collect($feed)->firstWhere('entity_type', 'seasons');
        $this->assertNotNull($season);
        $this->assertSame('Musim Akhir 2026', $season['data']['farm_season_name']);
        $this->assertSame('open', $season['data']['status']);
    }

    public function test_list_orders_newest_start_date_first(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$a['id']], 'Musim lama', '2026-06-01')->assertCreated();
        $this->farm([$b['id']], 'Musim baru', '2026-10-20')->assertCreated();

        $list = $this->getJson('/api/v2/farm-seasons')->assertOk()->json('data');

        $this->assertSame('2026-10-20', $list[0]['start_date']);
        $this->assertSame('0.00', $list[0]['sales_amount']);
        $this->assertSame('0.000000', $list[0]['members'][0]['harvested_kg']);
    }

    private function patchFarm(string $id, array $payload, int $version = 1): \Illuminate\Testing\TestResponse
    {
        return $this->patchJson('/api/v2/farm-seasons/'.$id, $this->operation('farm_season', $payload, 'update', $id, $version));
    }

    private function addMembers(string $id, array $ghIds, int $version): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons/'.$id.'/members', $this->operation('farm_season', ['greenhouse_ids' => $ghIds], 'add_members', $id, $version));
    }

    private function removeMember(string $id, string $ghId, int $version): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons/'.$id.'/members/'.$ghId.'/remove', $this->operation('farm_season', [], 'remove_member', $id, $version));
    }

    public function test_rename_updates_every_member_season(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');

        $data = $this->patchFarm($farm['id'], ['name' => 'Musim Akhir 2026 revisi', 'start_date' => '2026-10-18', 'notes' => 'Catatan'])->assertOk()->json('data');

        $this->assertSame(2, $data['version']);
        $this->assertSame('Musim Akhir 2026 revisi', DB::table('seasons')->where('greenhouse_id', $a['id'])->value('name'));
        $this->assertSame('2026-10-18', DB::table('seasons')->where('greenhouse_id', $b['id'])->value('start_date'));
        $this->assertSame(2, (int) DB::table('seasons')->where('greenhouse_id', $b['id'])->value('version'));
        $this->assertSame(2, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $a['id'])->count());
        $this->assertSame(2, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->count());
    }

    public function test_add_greenhouse_later(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');

        $data = $this->addMembers($farm['id'], [$b['id']], 1)->assertOk()->json('data');

        $this->assertCount(2, $data['members']);
        $row = DB::table('seasons')->where('greenhouse_id', $b['id'])->first();
        $this->assertSame($farm['id'], $row->farm_season_id);
        $this->assertSame('open', $row->status);
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->count());
    }

    public function test_remove_unused_member(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');

        $data = $this->removeMember($farm['id'], $b['id'], 1)->assertOk()->json('data');

        $this->assertCount(1, $data['members']);
        $this->assertSame(0, DB::table('seasons')->where('greenhouse_id', $b['id'])->count());
        $this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->where('tombstone', 1)->count());
    }

    public function test_member_with_planting_group_cannot_be_removed(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        $seasonA = DB::table('seasons')->where('greenhouse_id', $a['id'])->value('id');
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $a['id'], 'name' => 'Varietas sintetis']);
        $this->createMaster('planting_groups', ['season_id' => $seasonA, 'variety_id' => $variety['id'],
            'name' => 'Kelompok sintetis', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);

        $this->removeMember($farm['id'], $a['id'], 1)->assertStatus(422)->assertJsonPath('code', 'member_has_records');
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());
    }

    public function test_last_member_cannot_be_removed(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');

        $this->removeMember($farm['id'], $a['id'], 1)->assertStatus(422)->assertJsonPath('code', 'last_member');
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());
    }

    public function test_member_with_report_snapshot_cannot_be_removed(): void
    {
        $user = $this->account();
        $this->asUser($user);
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        DB::table('report_snapshots')->insert(['id' => (string) Str::uuid(), 'kind' => 'season_report', 'greenhouse_id' => $a['id'],
            'season_id' => DB::table('seasons')->where('greenhouse_id', $a['id'])->value('id'), 'recorded_by' => $user->id, 'version' => 1,
            'snapshot_hash' => str_repeat('a', 64), 'sources_hash' => str_repeat('b', 64), 'source_count' => 0, 'content' => '{}', 'created_at' => now()]);

        $this->removeMember($farm['id'], $a['id'], 1)->assertStatus(422)->assertJsonPath('code', 'member_has_records');
    }

    public function test_tombstone_body_version_matches_entry_version_and_uppercase_route_id_works(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');

        $this->removeMember($farm['id'], strtoupper($b['id']), 1)->assertOk();

        $row = DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->where('tombstone', 1)->first();
        $this->assertSame(2, (int) $row->version);
        $this->assertSame(2, json_decode($row->body, true)['version']);
    }

    public function test_closed_season_rejects_add_and_remove(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $c = $this->gh('GH C');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        DB::table('farm_seasons')->where('id', $farm['id'])->update(['status' => 'closed']);

        $this->addMembers($farm['id'], [$c['id']], 1)->assertStatus(422)->assertJsonPath('code', 'farm_season_closed');
        $this->removeMember($farm['id'], $b['id'], 1)->assertStatus(422)->assertJsonPath('code', 'farm_season_closed');
    }

    public function test_rename_checks_name_against_other_seasons_but_allows_own_name(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $first = $this->farm([$a['id']], 'Musim satu')->assertCreated()->json('data');
        $this->farm([$b['id']], 'Musim dua')->assertCreated();

        $this->patchFarm($first['id'], ['name' => ' MUSIM  dua', 'start_date' => '2026-10-20', 'notes' => null])
            ->assertStatus(422)->assertJsonPath('code', 'farm_season_name_taken');
        $this->patchFarm($first['id'], ['name' => 'MUSIM SATU', 'start_date' => '2026-10-20', 'notes' => null])
            ->assertOk()->assertJsonPath('data.name', 'MUSIM SATU');
    }

    public function test_add_greenhouse_from_another_open_season_is_rejected(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $first = $this->farm([$a['id']], 'Musim satu')->assertCreated()->json('data');
        $this->farm([$b['id']], 'Musim dua')->assertCreated();

        $this->addMembers($first['id'], [$b['id']], 1)->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
    }

    public function test_worker_cannot_change_a_farm_season(): void
    {
        $worker = $this->account('worker');
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');

        $this->asUser($worker);
        $this->patchFarm($farm['id'], ['name' => 'Nama baru', 'start_date' => '2026-10-20', 'notes' => null])->assertForbidden();
        $this->addMembers($farm['id'], [$a['id']], 1)->assertForbidden();
        $this->removeMember($farm['id'], $b['id'], 1)->assertForbidden();
    }

    public function test_closed_season_cannot_be_renamed(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');
        DB::table('farm_seasons')->where('id', $farm['id'])->update(['status' => 'closed']);

        $this->patchFarm($farm['id'], ['name' => 'Nama baru', 'start_date' => '2026-10-20', 'notes' => null])
            ->assertStatus(422)->assertJsonPath('code', 'farm_season_closed');
    }

    public function test_sales_amount_counts_only_active_paid_sales_and_harvest_kg_is_summed(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');
        $seasonId = $farm['members'][0]['season_id'];
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $a['id'], 'name' => 'Varietas sintetis']);
        $group = $this->createMaster('planting_groups', ['season_id' => $seasonId, 'variety_id' => $variety['id'],
            'name' => 'Kelompok sintetis', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
        $grade = $this->createMaster('grades', ['greenhouse_id' => $a['id'], 'name' => 'Grade sintetis']);
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-10-30T08:00:00+07:00',
            'notes' => 'Panen sintetis', 'items' => [['id' => $item, 'grade_id' => $grade['id'], 'fruit_count' => 3, 'weight_kg' => '5']]]))->assertCreated();
        $sale = fn (string $kg) => $this->operation('sale', ['season_id' => $seasonId, 'paid_at' => '2026-10-30T09:00:00+07:00', 'payment_status' => 'paid',
            'customer_name' => '', 'notes' => 'Lunas sintetis', 'items' => [['id' => (string) Str::uuid(), 'harvest_item_id' => $item, 'quantity_kg' => $kg, 'price_per_kg' => '10000']]]);
        $this->postJson('/api/v2/sales', $sale('2'))->assertCreated();
        $cancelled = $sale('1');
        $this->postJson('/api/v2/sales', $cancelled)->assertCreated();
        $this->postJson('/api/v2/sales/'.$cancelled['entity_id'].'/cancel', $this->operation('sale', ['reason' => 'Salah catat sintetis'], 'cancel', $cancelled['entity_id'], 1))->assertOk();

        $data = $this->getJson('/api/v2/farm-seasons/'.$farm['id'])->assertOk()->json('data');

        $this->assertSame('20000.00', $data['sales_amount']);
        $this->assertSame('5.000000', $data['members'][0]['harvested_kg']);
        $this->assertSame('Varietas sintetis', $data['members'][0]['groups'][0]['variety_name']);

        // Sown means an active group (owner, 2 Dec 2026): a deactivated group leaves the member list, its harvest stays.
        DB::table('planting_groups')->where('id', $group['id'])->update(['active' => false]);
        $data = $this->getJson('/api/v2/farm-seasons/'.$farm['id'])->assertOk()->json('data');
        $this->assertSame([], $data['members'][0]['groups']);
        $this->assertSame('5.000000', $data['members'][0]['harvested_kg']);
    }

    private function closeFarm(string $id, int $version, ?string $notes = null): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons/'.$id.'/close', $this->operation('farm_season', ['notes' => $notes], 'close', $id, $version));
    }

    private function reopenFarm(string $id, int $version): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons/'.$id.'/reopen', $this->operation('farm_season', [], 'reopen', $id, $version));
    }

    private function legacy(string $action, string $seasonId, array $payload = [], int $version = 1): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/seasons/'.$seasonId.'/'.$action, $this->operation('seasons', $payload, $action, $seasonId, $version));
    }

    /** Leaves 5 kg of saleable fruit unsold in the context's season. */
    private function unsoldHarvest(array $ctx): void
    {
        $grade = $this->createMaster('grades', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'A']);
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $ctx['group']['id'], 'occurred_at' => '2026-10-30T08:00:00+07:00',
            'notes' => 'Panen sintetis', 'items' => [['id' => (string) Str::uuid(), 'grade_id' => $grade['id'], 'fruit_count' => null, 'weight_kg' => '5', 'quality' => 'saleable']]]))
            ->assertCreated();
    }

    public function test_close_any_time_ends_running_period_and_closes_members(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        $this->unsoldHarvest($ctx);
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $version = (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');

        $data = $this->closeFarm($farmId, $version)->assertOk()->json('data');

        $this->assertSame('closed', $data['status']);
        $this->assertSame($version + 1, $data['version']);
        $this->assertNotNull($data['closed_at']);
        $this->assertSame($manager->id, (int) DB::table('farm_seasons')->where('id', $farmId)->value('closed_by'));
        $this->assertSame('closed', DB::table('seasons')->where('id', $ctx['season']['id'])->value('status'));
        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->assertNull($row->running_group_id);
        $this->assertTrue((bool) $row->running_period_reviewed);
        $this->assertSame(3, (int) $row->version);
        $feed = DB::table('change_feed')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->orderByDesc('sequence')->first();
        $this->assertSame(3, (int) $feed->version);
        $this->assertNull(json_decode($feed->body, true)['running_group_id']);
        $this->assertSame('closed', json_decode(DB::table('change_feed')->where('entity_type', 'seasons')->where('entity_id', $ctx['season']['id'])
            ->orderByDesc('sequence')->value('body'), true)['status']);

        $data = $this->reopenFarm($farmId, $version + 1)->assertOk()->json('data');

        $this->assertSame('open', $data['status']);
        $this->assertNull($data['closed_at']);
        $this->assertSame('open', DB::table('seasons')->where('id', $ctx['season']['id'])->value('status'));
    }

    public function test_reopen_restores_the_running_period_the_close_ended(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $version = (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');
        $this->closeFarm($farmId, $version)->assertOk();
        $this->assertNull(DB::table('greenhouses')->where('id', $gh)->value('running_group_id'));

        $this->reopenFarm($farmId, $version + 1)->assertOk();

        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->assertSame($ctx['group']['id'], $row->running_group_id);
        $this->assertTrue((bool) $row->running_period_reviewed);
        $this->assertSame(4, (int) $row->version);
        $feed = DB::table('change_feed')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->orderByDesc('sequence')->first();
        $this->assertSame(4, (int) $feed->version);
        $this->assertSame($ctx['group']['id'], json_decode($feed->body, true)['running_group_id']);
        $ghAudit = collect($this->getJson('/api/v2/greenhouses/'.$gh.'/audit')->assertOk()->json('data'))->last();
        $this->assertSame('farm_reopen', $ghAudit['action']);
        $this->assertSame(4, $ghAudit['version']);
        $this->assertNull($ghAudit['changes']['before']['running_group_id']);
        $this->assertSame($ctx['group']['id'], $ghAudit['changes']['after']['running_group_id']);
        // Manager home reads the period as running again.
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->where('action', 'farm_reopen')->count());
    }

    public function test_reopen_does_not_restore_the_period_of_a_greenhouse_that_is_inactive_now(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $version = (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');
        $this->closeFarm($farmId, $version)->assertOk();
        DB::table('greenhouses')->where('id', $gh)->update(['active' => false]);

        $this->reopenFarm($farmId, $version + 1)->assertOk();

        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->assertNull($row->running_group_id);
        $this->assertSame(3, (int) $row->version);
    }

    public function test_reopen_does_not_restore_a_group_that_was_deactivated_meanwhile(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $version = (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');
        $this->closeFarm($farmId, $version)->assertOk();
        DB::table('planting_groups')->where('id', $ctx['group']['id'])->update(['active' => false]);

        $this->reopenFarm($farmId, $version + 1)->assertOk();

        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->assertNull($row->running_group_id);
        $this->assertSame(3, (int) $row->version);
    }

    public function test_close_leaves_a_running_group_from_another_season_untouched(): void
    {
        $ctx = $this->context($this->account());
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        // Stale designation: the old season was closed outside the API while its group stayed the running one.
        DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed']);
        $farm = $this->farm([$gh], 'Musim baru')->assertCreated()->json('data');
        $feedBefore = DB::table('change_feed')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->count();

        $this->closeFarm($farm['id'], 1)->assertOk();

        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->assertSame($ctx['group']['id'], $row->running_group_id);
        $this->assertSame(2, (int) $row->version);
        $this->assertSame($feedBefore, DB::table('change_feed')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->count());
    }

    public function test_reopen_rejected_when_greenhouse_joined_another_open_season(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $x = $this->farm([$a['id']], 'Musim X')->assertCreated()->json('data');
        $this->closeFarm($x['id'], 1)->assertOk();
        $this->farm([$a['id']], 'Musim Y')->assertCreated();

        $this->reopenFarm($x['id'], 2)->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
        $this->legacy('reopen', $x['members'][0]['season_id'], [], 2)->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
        $this->assertSame('closed', DB::table('farm_seasons')->where('id', $x['id'])->value('status'));
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->where('status', 'open')->count());
    }

    public function test_legacy_close_of_single_member_season_closes_farm_season(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');

        $this->legacy('close', $ctx['season']['id'], ['reason' => 'Musim selesai'])->assertOk()->assertJsonPath('data.status', 'closed');

        $farm = DB::table('farm_seasons')->where('id', $farmId)->first();
        $this->assertSame('closed', $farm->status);
        $this->assertSame($manager->id, (int) $farm->closed_by);
        $this->assertSame(2, (int) $farm->version);

        $this->legacy('reopen', $ctx['season']['id'], ['reason' => 'Koreksi'], 2)->assertOk();
        $farm = DB::table('farm_seasons')->where('id', $farmId)->first();
        $this->assertSame('open', $farm->status);
        $this->assertNull($farm->closed_at);
        $this->assertNull($farm->closed_by);
    }

    public function test_legacy_close_keeps_unsold_rule(): void
    {
        $ctx = $this->context($this->account());
        $this->unsoldHarvest($ctx);

        $this->legacy('close', $ctx['season']['id'])->assertStatus(422)->assertJsonPath('code', 'season_unsold_balance');
        $this->assertSame('open', DB::table('farm_seasons')->where('id', DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id'))->value('status'));
    }

    public function test_legacy_close_of_multi_member_season_is_rejected(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$a['id'], $b['id']])->assertCreated();
        $seasonA = DB::table('seasons')->where('greenhouse_id', $a['id'])->value('id');

        $this->legacy('close', $seasonA, ['reason' => 'Musim selesai'])->assertStatus(422)->assertJsonPath('code', 'use_farm_season');
        $this->assertSame('open', DB::table('seasons')->where('id', $seasonA)->value('status'));
    }

    public function test_legacy_season_create_makes_its_own_farm_season(): void
    {
        $this->asUser($this->account());
        $gh = $this->gh('GH9');

        $s = $this->createMaster('seasons', ['greenhouse_id' => $gh['id'], 'name' => 'GH9 Musim 1', 'start_date' => '2026-11-01', 'end_date' => null]);

        $this->assertSame('GH9 Musim 1', $s['farm_season_name']);
        $this->assertSame(1, DB::table('farm_seasons')->where('name', 'GH9 Musim 1')->count());
        $this->assertSame('2026-11-01', DB::table('farm_seasons')->where('id', $s['farm_season_id'])->value('start_date'));
        $this->postJson('/api/v2/seasons', $this->operation('seasons', ['greenhouse_id' => $gh['id'], 'name' => 'GH9 Musim 2', 'start_date' => '2026-11-02', 'end_date' => null]))
            ->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
    }

    /** Owner ruling 1 Dec 2026: an old client is never blocked by a farm season name clash; the farm season gets a suffix. */
    public function test_legacy_season_create_with_a_taken_name_gets_a_numbered_farm_season(): void
    {
        $manager = $this->account();
        $first = $this->context($manager);
        $second = $this->context($manager);

        $this->assertSame('Musim sintetis', $first['season']['farm_season_name']);
        $this->assertSame('Musim sintetis (2)', $second['season']['farm_season_name']);
        $this->assertSame('Musim sintetis', DB::table('seasons')->where('id', $first['season']['id'])->value('name'));
        $this->assertSame('Musim sintetis', DB::table('seasons')->where('id', $second['season']['id'])->value('name'));
    }

    public function test_add_members_rejects_a_greenhouse_already_in_this_season_even_when_closed(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        // Mixed state a backfill can leave: one member open, the other closed.
        DB::table('seasons')->where('greenhouse_id', $b['id'])->update(['status' => 'closed']);

        $this->addMembers($farm['id'], [$b['id']], 1)->assertStatus(422)->assertJsonPath('code', 'already_member');
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $b['id'])->where('farm_season_id', $farm['id'])->count());
    }

    public function test_update_rejects_start_date_after_a_member_end_date(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');
        DB::table('seasons')->where('greenhouse_id', $a['id'])->update(['end_date' => '2026-10-25']);

        $this->patchFarm($farm['id'], ['name' => 'Musim Akhir 2026', 'start_date' => '2026-11-01', 'notes' => null])->assertStatus(422);
        $this->assertSame('2026-10-20', DB::table('seasons')->where('greenhouse_id', $a['id'])->value('start_date'));
        $this->assertSame('2026-10-20', DB::table('farm_seasons')->where('id', $farm['id'])->value('start_date'));
    }

    private function legacyUpdate(string $seasonId, array $payload, int $version): \Illuminate\Testing\TestResponse
    {
        return $this->patchJson('/api/v2/seasons/'.$seasonId, $this->operation('seasons', $payload, 'update', $seasonId, $version));
    }

    public function test_legacy_update_of_shared_season_keeps_name_and_start_date_on_the_farm_season_page(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$a['id'], $b['id']])->assertCreated();
        $seasonA = DB::table('seasons')->where('greenhouse_id', $a['id'])->value('id');
        $same = ['name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'end_date' => null];

        $this->legacyUpdate($seasonA, [...$same, 'name' => 'Nama lain'], 1)->assertStatus(422)->assertJsonPath('code', 'use_farm_season');
        $this->legacyUpdate($seasonA, [...$same, 'start_date' => '2026-10-21'], 1)->assertStatus(422)->assertJsonPath('code', 'use_farm_season');
        $this->legacyUpdate($seasonA, [...$same, 'end_date' => '2026-12-31'], 1)->assertOk()->assertJsonPath('data.end_date', '2026-12-31');
        $this->assertSame('Musim Akhir 2026', DB::table('seasons')->where('id', $seasonA)->value('name'));
    }

    public function test_legacy_update_of_single_member_season_mirrors_name_and_start_date(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->farm([$b['id']], 'Musim dipakai')->assertCreated();
        $farm = $this->farm([$a['id']], 'Musim satu')->assertCreated()->json('data');
        $seasonA = $farm['members'][0]['season_id'];

        $this->legacyUpdate($seasonA, ['name' => 'Musim baru', 'start_date' => '2026-10-15', 'end_date' => null], 1)->assertOk();
        $row = DB::table('farm_seasons')->where('id', $farm['id'])->first();
        $this->assertSame('Musim baru', $row->name);
        $this->assertSame('2026-10-15', $row->start_date);
        $this->assertSame(2, (int) $row->version);

        // A name another farm season holds gets a number suffix on the farm season only.
        $this->legacyUpdate($seasonA, ['name' => 'musim dipakai', 'start_date' => '2026-10-15', 'end_date' => null], 2)->assertOk();
        $this->assertSame('musim dipakai (2)', DB::table('farm_seasons')->where('id', $farm['id'])->value('name'));
        $this->assertSame('musim dipakai', DB::table('seasons')->where('id', $seasonA)->value('name'));

        // Its own name, differently cased, stays exactly as typed.
        $this->legacyUpdate($seasonA, ['name' => 'MUSIM DIPAKAI (2)', 'start_date' => '2026-10-15', 'end_date' => null], 3)->assertOk();
        $this->assertSame('MUSIM DIPAKAI (2)', DB::table('farm_seasons')->where('id', $farm['id'])->value('name'));
    }

    public function test_farm_close_writes_audit_rows_for_touched_seasons_and_greenhouses(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $gh = $ctx['gh']['id'];
        $this->postJson('/api/v2/greenhouses/'.$gh.'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $ctx['group']['id'], 'reason' => 'Review sintetis'], 'designate_period', $gh, 1))->assertOk();
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $version = (int) DB::table('farm_seasons')->where('id', $farmId)->value('version');

        $this->closeFarm($farmId, $version)->assertOk();

        $ghAudit = collect($this->getJson('/api/v2/greenhouses/'.$gh.'/audit')->assertOk()->json('data'))->last();
        $this->assertSame('farm_close', $ghAudit['action']);
        $this->assertSame(3, $ghAudit['version']);
        $this->assertSame($ctx['group']['id'], $ghAudit['changes']['before']['running_group_id']);
        $this->assertNull($ghAudit['changes']['after']['running_group_id']);
        $seasonAudit = collect($this->getJson('/api/v2/seasons/'.$ctx['season']['id'].'/audit')->assertOk()->json('data'))->last();
        $this->assertSame('farm_close', $seasonAudit['action']);
        $this->assertSame('closed', $seasonAudit['changes']['after']['status']);
        $this->assertSame('open', $seasonAudit['changes']['before']['status']);
        $this->assertSame((int) DB::table('seasons')->where('id', $ctx['season']['id'])->value('version'), $seasonAudit['version']);
        $this->assertSame(DB::table('audit_logs')->where('entity_type', 'farm_season')->where('entity_id', $farmId)->orderByDesc('id')->value('operation_id'),
            DB::table('audit_logs')->where('entity_type', 'greenhouses')->where('entity_id', $gh)->orderByDesc('id')->value('operation_id'));
    }

    public function test_every_member_version_from_farm_operations_has_one_audit_row(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $c = $this->gh('GH C');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        $this->addMembers($farm['id'], [$c['id']], 1)->assertOk();
        $this->patchFarm($farm['id'], ['name' => 'Musim revisi', 'start_date' => '2026-10-18', 'notes' => null], 2)->assertOk();
        $this->removeMember($farm['id'], $c['id'], 3)->assertOk();
        $this->closeFarm($farm['id'], 4)->assertOk();
        $this->reopenFarm($farm['id'], 5)->assertOk();

        foreach (DB::table('seasons')->where('farm_season_id', $farm['id'])->get() as $season) {
            for ($v = 1; $v <= $season->version; $v++) {
                $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'seasons')->where('entity_id', $season->id)->where('version', $v)->count());
            }
        }
        $removed = DB::table('audit_logs')->where('entity_type', 'seasons')->where('action', 'farm_remove_member')->first();
        $this->assertNotNull($removed);
        $this->assertSame(3, (int) $removed->version);
    }

    public function test_legacy_update_of_single_member_season_mirrors_only_changed_fields(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH1');
        $farm = $this->farm([$a['id']], 'Musim 4')->assertCreated()->json('data');
        $seasonA = $farm['members'][0]['season_id'];
        // Backfill shape: farm season "Musim n", member keeps its own name.
        DB::table('seasons')->where('id', $seasonA)->update(['name' => 'GH1 Musim 4']);
        $form = ['name' => 'GH1 Musim 4', 'start_date' => '2026-10-20', 'end_date' => null];

        $this->legacyUpdate($seasonA, [...$form, 'end_date' => '2026-12-31'], 1)->assertOk();
        $row = DB::table('farm_seasons')->where('id', $farm['id'])->first();
        $this->assertSame('Musim 4', $row->name);
        $this->assertSame(1, (int) $row->version);

        $this->legacyUpdate($seasonA, [...$form, 'start_date' => '2026-10-10', 'end_date' => '2026-12-31'], 2)->assertOk();
        $row = DB::table('farm_seasons')->where('id', $farm['id'])->first();
        $this->assertSame('Musim 4', $row->name);
        $this->assertSame('2026-10-10', $row->start_date);
        $this->assertSame(2, (int) $row->version);
    }

    private function deleteFarm(string $id): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/farm-seasons/'.$id.'/delete', $this->operation('farm_season', [], 'delete', $id,
            (int) DB::table('farm_seasons')->where('id', $id)->value('version')));
    }

    /** One group in the member with one 20 kg saleable harvest; returns the sale line for 5 kg. */
    private function harvestLine(string $ghId, string $seasonId): array
    {
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $ghId, 'name' => 'Golden']);
        $group = $this->createMaster('planting_groups', ['season_id' => $seasonId, 'variety_id' => $variety['id'],
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '20']]]))->assertCreated();

        return ['id' => (string) Str::uuid(), 'planting_group_id' => $group['id'], 'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
            'quantity_kg' => '5', 'fruit_count' => null, 'price_per_kg' => '20000', 'buyer_grade' => null];
    }

    public function test_unused_farm_season_is_deleted_with_members(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $farm = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $a['id'], 'name' => 'Golden']);
        $group = $this->createMaster('planting_groups', ['season_id' => $seasons[$a['id']], 'variety_id' => $variety['id'],
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => null]);
        $this->postJson('/api/v2/greenhouses/'.$a['id'].'/running-period', $this->operation('greenhouses',
            ['planting_group_id' => $group['id'], 'reason' => null], 'designate_period', $a['id'], 1))->assertOk();
        $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk();

        $this->deleteFarm($farm['id'])->assertOk()->assertJsonPath('data.deleted', true)->assertJsonPath('data.id', $farm['id']);

        $this->assertDatabaseMissing('farm_seasons', ['id' => $farm['id']]);
        $this->assertSame(0, DB::table('seasons')->whereIn('greenhouse_id', [$a['id'], $b['id']])->count());
        $this->assertDatabaseMissing('planting_groups', ['id' => $group['id']]);
        $this->assertSame(0, DB::table('season_cost_sheets')->where('farm_season_id', $farm['id'])->count());
        $this->assertNull(DB::table('greenhouses')->where('id', $a['id'])->value('running_group_id'));
        $farmRow = DB::table('change_feed')->whereNull('greenhouse_id')->where('entity_id', $farm['id'])->orderByDesc('sequence')->first();
        $this->assertSame(['farm_season', 'manager', 1], [$farmRow->entity_type, $farmRow->audience, (int) $farmRow->tombstone]);
        foreach ([$a['id'], $b['id']] as $gh) {
            $row = DB::table('change_feed')->where('greenhouse_id', $gh)->where('entity_id', $seasons[$gh])->orderByDesc('sequence')->first();
            $this->assertSame(1, (int) $row->tombstone);
        }
        $this->assertSame(1, (int) DB::table('change_feed')->where('entity_id', $group['id'])->orderByDesc('sequence')->value('tombstone'));
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $farm['id']]);
        // Both greenhouses are free to join another season.
        $this->farm([$a['id'], $b['id']], 'Musim Baru')->assertCreated();
    }

    public function test_farm_season_with_filled_cost_sheet_is_in_use(): void
    {
        $this->asUser($this->account());
        $farm = $this->farm([$this->gh('GH A')['id']])->assertCreated()->json('data');
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk()->json('data.0');
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => '1000.00'], $sheet['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();

        $this->deleteFarm($farm['id'])->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'season_cost_lines', 'count' => count($lines)]]);
        $this->assertDatabaseHas('farm_seasons', ['id' => $farm['id']]);
    }

    public function test_closed_farm_season_with_archive_is_in_use(): void
    {
        $this->asUser($this->account());
        $farm = $this->farm([$this->gh('GH A')['id']])->assertCreated()->json('data');
        $this->closeFarm($farm['id'], $farm['version'])->assertOk();

        $this->deleteFarm($farm['id'])->assertConflict()->assertJsonPath('reasons', [['kind' => 'farm_season_archives', 'count' => 1]]);
        $this->reopenFarm($farm['id'], $farm['version'] + 1)->assertOk();
        $this->deleteFarm($farm['id'])->assertConflict()->assertJsonPath('reasons.0.kind', 'farm_season_archives');
    }

    public function test_closed_farm_season_without_archive_is_in_use(): void
    {
        $this->asUser($this->account());
        $farm = $this->farm([$this->gh('GH A')['id']])->assertCreated()->json('data');
        // Closed before farm seasons existed: migration 25 made those without a frozen copy.
        DB::table('farm_seasons')->where('id', $farm['id'])->update(['status' => 'closed']);

        $this->deleteFarm($farm['id'])->assertConflict()->assertJsonPath('code', 'in_use')
            ->assertJsonPath('reasons', [['kind' => 'closed_farm_season', 'count' => 1]]);
        $this->assertDatabaseHas('farm_seasons', ['id' => $farm['id']]);
    }

    public function test_farm_season_with_sale_is_in_use(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $farm = $this->farm([$a['id']])->assertCreated()->json('data');
        $line = $this->harvestLine($a['id'], $farm['members'][0]['season_id']);
        $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $farm['id'], 'paid_at' => '2026-11-20T10:00:00+07:00',
            'payment_status' => 'paid', 'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => [$line]]))->assertCreated();

        $kinds = array_column($this->deleteFarm($farm['id'])->assertConflict()->assertJsonPath('code', 'in_use')->json('reasons'), 'kind');
        $this->assertContains('sales', $kinds);
        $this->assertContains('planting_groups', $kinds);
    }

    public function test_worker_cannot_delete_farm_season(): void
    {
        $this->asUser($this->account());
        $farm = $this->farm([$this->gh('GH A')['id']])->assertCreated()->json('data');

        $this->asUser($this->account('worker'));
        $this->deleteFarm($farm['id'])->assertForbidden();
        $this->assertDatabaseHas('farm_seasons', ['id' => $farm['id']]);
    }
}
