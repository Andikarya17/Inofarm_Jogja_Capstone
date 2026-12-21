<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
use Tests\FinanceTestCase;

/** Lists read their rows together: more records or farm seasons must not mean more queries (audit BE-05, BE-06, BE-08). */
class ListQueryCountTest extends FinanceTestCase
{
    private const PATHS = ['activities', 'users', 'farm-seasons', 'season-cost-sheets', 'reports/season-overview?view=farm', 'reports/farm-feasibility?horizon_years=2'];

    private function addSeason(int $number): void
    {
        $gh = $this->createMaster('greenhouses', ['name' => "GH $number"])['id'];
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Golden'])['id'];
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season', ['name' => "Musim $number", 'start_date' => "2026-0$number-01",
            'greenhouse_ids' => [$gh], 'notes' => null]))->assertCreated()->json('data');
        $group = $this->createMaster('planting_groups', ['season_id' => $farm['members'][0]['season_id'], 'variety_id' => $variety, 'name' => 'Golden',
            'population' => 100, 'sowing_date' => "2026-0$number-01", 'transplant_date' => "2026-0$number-01"])['id'];
        $this->postJson('/api/v2/activities', $this->operation('activity', ['planting_group_id' => $group, 'activity_type' => 'general',
            'occurred_at' => "2026-0$number-02T08:00:00+07:00", 'work_state' => 'completed', 'materials' => [], 'notes' => 'Cek tanaman']))->assertCreated();
        $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk();
        $this->account('worker');
    }

    private function counts(): array
    {
        $counts = [];
        foreach (self::PATHS as $path) {
            DB::flushQueryLog();
            $this->getJson('/api/v2/'.$path)->assertOk();
            $counts[$path] = count(DB::getQueryLog());
        }

        return $counts;
    }

    public function test_query_count_does_not_grow_with_the_list(): void
    {
        $this->asUser($this->account());
        // Two, not one: Keuangan asks where the selected sheet was copied from only when a season came before it.
        $this->addSeason(1);
        $this->addSeason(2);
        DB::enableQueryLog();
        $this->counts();
        $before = $this->counts();
        foreach ([3, 4] as $number) {
            $this->addSeason($number);
        }
        $this->counts();

        $this->assertSame($before, $this->counts());
        $this->assertCount(4, $this->getJson('/api/v2/activities')->json('data'));
        $this->assertCount(4, $this->getJson('/api/v2/farm-seasons')->json('data'));
        $this->assertCount(5, $this->getJson('/api/v2/users')->json('data'));
    }
}
