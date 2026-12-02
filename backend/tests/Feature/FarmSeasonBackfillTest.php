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

    /**
     * Migration 25 claims farm season identities while migration 26's farm_season_archives does not exist yet (Fase 5,
     * 2 Dec 2026: the first migrate of inofarm_finance_local stopped here). A source table that is not there yet has no rows.
     */
    public function test_identity_lookup_skips_a_source_table_that_does_not_exist_yet(): void
    {
        $a = $this->gh('GH A');
        $sources = \App\Domain\Identity\EntityIdentity::SOURCES + ['ghost' => ['table_created_by_a_later_migration', 'id']];

        $this->assertTrue(\App\Domain\Identity\EntityIdentity::entries($sources, $a)->exists());
        $this->assertFalse(\App\Domain\Identity\EntityIdentity::entries($sources, (string) Str::uuid())->exists());
    }

    public function test_backfilled_farm_seasons_are_registered_identities(): void
    {
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->createMaster('seasons', ['greenhouse_id' => $a, 'name' => 'Musim lama', 'start_date' => '2026-10-01', 'end_date' => null]);
        $this->createMaster('seasons', ['greenhouse_id' => $b, 'name' => 'Musim lama', 'start_date' => '2026-10-02', 'end_date' => null]);
        $this->reset();

        FarmSeasonMigration::backfill();

        $ids = DB::table('farm_seasons')->pluck('id')->all();
        $this->assertCount(1, $ids);
        $this->assertSame(1, DB::table('entity_identities')->whereIn('entity_id', $ids)->where('entity_type', 'farm_season')->count());
        // Fixture accounts come from User::create and skip the registry; register them so the read-only check judges the rest.
        DB::table('entity_identities')->insertOrIgnore(DB::table('users')->pluck('public_id')->map(fn ($id) => ['entity_id' => $id, 'entity_type' => 'users'])->all());
        $this->artisan('inofarm:finance-identities', ['--json' => true])->assertExitCode(0);
    }

    public function test_numbered_name_never_exceeds_150_characters(): void
    {
        $this->asUser($this->account());
        $name = str_repeat('m', 150);
        $first = $this->createMaster('greenhouses', ['name' => 'GH A']);
        $second = $this->createMaster('greenhouses', ['name' => 'GH B']);
        $this->createMaster('seasons', ['greenhouse_id' => $first['id'], 'name' => $name, 'start_date' => '2026-10-01', 'end_date' => null]);

        $season = $this->createMaster('seasons', ['greenhouse_id' => $second['id'], 'name' => $name, 'start_date' => '2026-10-01', 'end_date' => null]);

        $this->assertSame(str_repeat('m', 146).' (2)', $season['farm_season_name']);
        $this->assertSame($name, DB::table('seasons')->where('id', $season['id'])->value('name'));
    }

    public function test_closed_farm_season_takes_the_last_member_change_as_closed_at(): void
    {
        $a = $this->gh('GH A');
        $b = $this->gh('GH B');
        $this->reset();
        $this->season($a, 3, '2026-05-01', 'closed');
        $this->season($b, 3, '2026-05-02', 'closed');
        DB::table('seasons')->where('greenhouse_id', $a)->where('sequence', 3)->update(['updated_at' => '2026-06-01 08:00:00']);
        DB::table('seasons')->where('greenhouse_id', $b)->where('sequence', 3)->update(['updated_at' => '2026-06-20 09:30:00']);

        FarmSeasonMigration::backfill();

        $this->assertStringStartsWith('2026-06-20 09:30:00', (string) DB::table('farm_seasons')->where('name', 'Musim 3')->value('closed_at'));
    }
}
