<?php

namespace Tests\Feature;

use App\Domain\Cultivation\FarmSeasonMigration;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FarmSeasonBackfillTest extends FinanceTestCase
{
    private function gh(string $name): string
    {
        $this->asUser($this->account());

        return $this->createMaster('greenhouses', ['name' => $name])['id'];
    }

    private function season(string $gh, ?int $sequence, string $start, string $status, string $name = 'Musim lama'): void
    {
        DB::table('seasons')->insert(['id' => (string) Str::uuid(), 'greenhouse_id' => $gh, 'name' => $name, 'start_date' => $start,
            'status' => $status, 'sequence' => $sequence, 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
    }

    private function reset(): void
    {
        DB::table('seasons')->update(['farm_season_id' => null]);
        DB::table('farm_seasons')->delete();
    }

    public function test_seasons_with_the_same_number_become_one_farm_season(): void
    {
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->reset();
        $this->season($a, 1, '2026-10-22', 'open');
        $this->season($a, 2, '2026-12-01', 'closed');
        $this->season($b, 1, '2026-10-20', 'open');

        FarmSeasonMigration::backfill();

        $this->assertSame(2, DB::table('farm_seasons')->count());
        $musim1 = DB::table('farm_seasons')->where('name', 'Musim 1')->first();
        $this->assertSame('2026-10-20', $musim1->start_date);
        $this->assertSame('open', $musim1->status);
        $this->assertSame(2, DB::table('seasons')->where('farm_season_id', $musim1->id)->count());
        $this->assertSame('closed', DB::table('farm_seasons')->where('name', 'Musim 2')->value('status'));
        $this->assertSame(0, DB::table('seasons')->whereNull('farm_season_id')->count());
    }

    public function test_season_without_number_keeps_its_own_name(): void
    {
        $a = $this->gh('GH A');
        $this->reset();
        $this->season($a, null, '2026-10-22', 'closed', 'Musim uji coba');

        FarmSeasonMigration::backfill();

        $this->assertSame(1, DB::table('farm_seasons')->where('name', 'Musim uji coba')->count());
        $this->assertSame(0, DB::table('seasons')->whereNull('farm_season_id')->count());
    }

    public function test_backfill_stops_when_a_greenhouse_would_have_two_open_seasons(): void
    {
        $a = $this->gh('GH A');
        $this->reset();
        $this->season($a, 1, '2026-10-22', 'open');
        $this->season($a, 2, '2026-12-01', 'open');

        $this->expectException(\RuntimeException::class);
        $this->expectExceptionMessage('GH A');
        try {
            FarmSeasonMigration::backfill();
        } finally {
            $this->assertSame(0, DB::table('farm_seasons')->count());
        }
    }

    public function test_backfill_runs_twice_without_duplicates(): void
    {
        $a = $this->gh('GH A');
        $this->reset();
        $this->season($a, 1, '2026-10-22', 'open');
        $this->season($a, null, '2026-09-01', 'closed', 'Musim uji coba');

        FarmSeasonMigration::backfill();
        $first = DB::table('farm_seasons')->count();
        FarmSeasonMigration::backfill();

        $this->assertSame($first, DB::table('farm_seasons')->count());
    }

    private function farmSeason(string $name): void
    {
        DB::table('farm_seasons')->insert(['id' => (string) Str::uuid(), 'name' => $name, 'name_key' => FarmSeasonMigration::nameKey($name),
            'start_date' => '2026-01-01', 'status' => 'closed', 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
    }

    public function test_numbered_group_with_a_taken_name_gets_the_lama_suffix(): void
    {
        $a = $this->gh('GH A');
        $this->reset();
        $this->farmSeason('Musim 1');
        $this->farmSeason('musim 1 (lama)');
        $this->season($a, 1, '2026-10-22', 'closed');

        FarmSeasonMigration::backfill();

        $this->assertSame(1, DB::table('farm_seasons')->where('name', 'Musim 1 (lama) (2)')->count());
        $this->assertSame(0, DB::table('seasons')->whereNull('farm_season_id')->count());

        $this->reset();
        $this->farmSeason('Musim 1');
        FarmSeasonMigration::backfill();
        $this->assertSame(1, DB::table('farm_seasons')->where('name', 'Musim 1 (lama)')->count());
    }

    public function test_unnumbered_season_with_a_taken_name_gets_a_number_suffix(): void
    {
        $a = $this->gh('GH A');
        $this->reset();
        $this->farmSeason('Musim uji coba');
        $this->season($a, null, '2026-10-22', 'closed', 'Musim uji coba');

        FarmSeasonMigration::backfill();

        $this->assertSame(1, DB::table('farm_seasons')->where('name', 'Musim uji coba (2)')->count());
    }
}
