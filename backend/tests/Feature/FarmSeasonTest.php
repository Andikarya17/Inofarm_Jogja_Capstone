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
    }
}
