<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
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
    }

    public function test_replayed_operation_returns_the_same_receipt(): void
    {
        $this->asUser($this->account());
        $a = $this->gh('GH A');
        $op = $this->operation('farm_season', ['name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$a['id']]]);

        $first = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();
        $second = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();

        $this->assertEquals($first, $second); // receipts live in a JSON column, which reorders keys
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());
    }

    public function test_worker_cannot_create_but_sees_the_new_membership(): void
    {
        $worker = $this->account('worker');
        $this->asUser($this->account());
        $a = $this->gh('GH A');

        $this->asUser($worker)->farm([$a['id']])->assertForbidden();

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
}
