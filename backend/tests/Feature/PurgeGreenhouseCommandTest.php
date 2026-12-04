<?php

namespace Tests\Feature;

use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

/** Laptop-only cleanup of trial greenhouses that already hold records (2 Dec 2026). Never reachable over HTTP. */
class PurgeGreenhouseCommandTest extends FinanceTestCase
{
    private const COMMAND = 'inofarm:purge-greenhouse';

    /** @return array{0: list<string>, 1: array, 2: array<string,string>} greenhouse ids, farm season, season id per greenhouse */
    private function farmOf(array $names): array
    {
        $this->asUser($this->account());
        $ids = array_map(fn ($name) => $this->createMaster('greenhouses', ['name' => $name])['id'], $names);
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Uji', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => $ids]))->assertCreated()->json('data');

        return [$ids, $farm, array_column($farm['members'], 'season_id', 'greenhouse_id')];
    }

    /** One group with a spray activity and a 9,05 kg harvest; returns the saleable harvest item id. */
    private function records(string $gh, string $season): string
    {
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $gh, 'name' => 'Golden']);
        $group = $this->createMaster('planting_groups', ['season_id' => $season, 'variety_id' => $variety['id'],
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
        $material = DB::table('materials')->where('greenhouse_id', $gh)->orderBy('name')->value('id');
        $this->postJson('/api/v2/activities', $this->operation('activity', ['season_id' => $season, 'planting_group_id' => $group['id'],
            'entry_batch_id' => (string) Str::uuid(), 'schedule_id' => null, 'activity_type' => 'spray', 'occurred_at' => '2026-11-17T08:00:00+07:00',
            'age_basis' => 'hst', 'age_day' => 30, 'spray_date' => '2026-11-17', 'spray_period' => 'morning', 'manual_ec' => null, 'manual_ppm' => null,
            'manual_ph' => null, 'observations' => null, 'actual_stage' => null, 'work_state' => 'completed', 'skipped_reason' => null, 'notes' => '',
            'materials' => [['material_id' => $material, 'unit_id' => null, 'unit_name' => 'mL', 'quantity' => '2']]]))->assertCreated();
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '9.05']]]))->assertCreated();

        return $item;
    }

    private function line(string $item, string $kg = '2'): array
    {
        $harvest = DB::table('harvest_items')->where('id', $item)->first();

        return ['id' => (string) Str::uuid(), 'planting_group_id' => DB::table('harvests')->where('id', $harvest->harvest_id)->value('planting_group_id'),
            'grade_id' => $harvest->grade_id, 'quantity_kg' => $kg, 'fruit_count' => null, 'price_per_kg' => '20000', 'buyer_grade' => null];
    }

    private function sell(string $farmId, array $lines): void
    {
        $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $farmId, 'paid_at' => '2026-11-20T10:00:00+07:00',
            'payment_status' => 'paid', 'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines]))->assertCreated();
    }

    private function ghName(string $gh): string
    {
        return DB::table('greenhouses')->where('id', $gh)->value('name');
    }

    private function question(string $gh): string
    {
        return 'Ketik nama greenhouse "'.$this->ghName($gh).'" untuk menghapusnya';
    }

    /** @return array<string,int> row count of every table */
    private function allCounts(): array
    {
        $counts = [];
        foreach (DB::select('SELECT TABLE_NAME AS t FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = ?', ['BASE TABLE']) as $row) {
            $counts[$row->t] = DB::table($row->t)->count();
        }

        return $counts;
    }

    private function assertNoOrphans(): void
    {
        $orphans = [];
        foreach (DB::select('SELECT TABLE_NAME t, COLUMN_NAME c, REFERENCED_TABLE_NAME r, REFERENCED_COLUMN_NAME rc FROM information_schema.KEY_COLUMN_USAGE
            WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL') as $fk) {
            $count = DB::table($fk->t)->whereNotNull($fk->c)->whereNotExists(fn ($q) => $q->from($fk->r)->whereColumn($fk->r.'.'.$fk->rc, $fk->t.'.'.$fk->c))->count();
            if ($count > 0) {
                $orphans[] = $fk->t.'.'.$fk->c.' → '.$fk->r.': '.$count;
            }
        }
        $this->assertSame([], $orphans);
    }

    /** @return array<string,int> rows a greenhouse owns, through its seasons and groups */
    private function owned(string $gh): array
    {
        $seasons = DB::table('seasons')->where('greenhouse_id', $gh)->pluck('id');
        $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id');
        $activities = DB::table('activities')->whereIn('season_id', $seasons)->pluck('id');
        $harvests = DB::table('harvests')->whereIn('planting_group_id', $groups)->pluck('id');

        return ['seasons' => $seasons->count(), 'planting_groups' => $groups->count(), 'activities' => $activities->count(),
            'activity_materials' => DB::table('activity_materials')->whereIn('activity_id', $activities)->count(),
            'harvests' => $harvests->count(), 'harvest_items' => DB::table('harvest_items')->whereIn('harvest_id', $harvests)->count(),
            'sale_lines' => DB::table('sale_lines')->where('greenhouse_id', $gh)->count(),
            'materials' => DB::table('materials')->where('greenhouse_id', $gh)->count(), 'change_feed' => DB::table('change_feed')->where('greenhouse_id', $gh)->count()];
    }

    public function test_dry_run_counts_and_changes_nothing(): void
    {
        [[$a], , $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);
        $before = $this->allCounts();

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a]])
            ->expectsOutputToContain('UJI Pemulihan')->expectsOutputToContain('activities')->expectsOutputToContain('Musim Uji')
            ->expectsOutputToContain('Dry run')->assertExitCode(0);

        $this->assertSame($before, $this->allCounts());
    }

    public function test_execute_requires_typed_name(): void
    {
        [[$a], , $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsQuestion($this->question($a), 'uji pemulihan salah')->expectsOutputToContain('dilewati')->assertExitCode(1);

        $this->assertDatabaseHas('greenhouses', ['id' => $a]);
    }

    public function test_execute_removes_greenhouse_with_activities_and_harvests(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);
        $manager = DB::table('users')->where('role', 'manager')->value('id');

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsQuestion($this->question($a), 'UJI Pemulihan')->assertExitCode(0);

        $this->assertDatabaseMissing('greenhouses', ['id' => $a]);
        $this->assertSame(0, DB::table('activities')->count());
        $this->assertSame(0, DB::table('harvests')->count());
        $this->assertNoOrphans();
        $this->assertSame([$b], DB::table('seasons')->where('farm_season_id', $farm['id'])->pluck('greenhouse_id')->all());
        $this->assertSame($farm['version'] + 1, (int) DB::table('farm_seasons')->where('id', $farm['id'])->value('version'));
        $this->assertNotNull(DB::table('change_feed')->whereNull('greenhouse_id')->where('entity_id', $farm['id'])->first());
        $audit = DB::table('audit_logs')->where('entity_id', $a)->where('action', 'purge')->first();
        $this->assertSame($manager, (int) $audit->actor_id);
        $this->assertSame(1, json_decode($audit->changes, true)['before']['tables']['activities']);
        $this->assertDatabaseHas('entity_identities', ['entity_id' => $a]);
    }

    public function test_finance_greenhouse_refused_without_flag(): void
    {
        [[$a], $farm, $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $item = $this->records($a, $seasons[$a]);
        $this->sell($farm['id'], [$this->line($item)]);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsOutputToContain('--include-finance')->assertExitCode(1);
        $this->assertDatabaseHas('greenhouses', ['id' => $a]);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true, '--include-finance' => true])
            ->expectsQuestion($this->question($a), 'UJI Pemulihan')->assertExitCode(0);
        $this->assertDatabaseMissing('greenhouses', ['id' => $a]);
        $this->assertSame(0, DB::table('sales')->count());
        $this->assertNoOrphans();
    }

    public function test_cross_greenhouse_sale_always_refused(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->sell($farm['id'], [$this->line($this->records($a, $seasons[$a])), $this->line($this->records($b, $seasons[$b]))]);
        $before = $this->allCounts();

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true, '--include-finance' => true])
            ->expectsOutputToContain('lintas greenhouse')->assertExitCode(1);

        $this->assertSame($before, $this->allCounts());
    }

    public function test_purge_refuses_last_member_of_farm_season(): void
    {
        [[$a], $farm, $seasons] = $this->farmOf(['UJI Pemulihan']);
        $this->records($a, $seasons[$a]);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsOutputToContain('satu-satunya anggota')->assertExitCode(1);
        $this->assertDatabaseHas('greenhouses', ['id' => $a]);
        $this->assertDatabaseHas('farm_seasons', ['id' => $farm['id']]);
    }

    public function test_purging_every_member_deletes_the_farm_season(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['UJI A', 'UJI B']);
        $this->records($a, $seasons[$a]);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a, $b], '--execute' => true])
            ->expectsQuestion($this->question($a), 'UJI A')->expectsQuestion($this->question($b), 'UJI B')->assertExitCode(0);

        $this->assertSame(0, DB::table('greenhouses')->whereIn('id', [$a, $b])->count());
        $this->assertDatabaseMissing('farm_seasons', ['id' => $farm['id']]);
        $this->assertSame(1, (int) DB::table('change_feed')->whereNull('greenhouse_id')->where('entity_id', $farm['id'])->orderByDesc('sequence')->value('tombstone'));
        $this->assertNoOrphans();
    }

    public function test_purge_refuses_member_of_closed_farm_season(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->sell($farm['id'], [$this->line($this->records($a, $seasons[$a]))]);
        $this->records($b, $seasons[$b]);
        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => 'sisa'], 'close', $farm['id'],
            (int) DB::table('farm_seasons')->where('id', $farm['id'])->value('version')))->assertOk();
        $overview = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farm['id'])->assertOk()->json('data.selected');
        $numbers = $overview();
        $before = $this->allCounts();

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true, '--include-finance' => true])
            ->expectsOutputToContain('sudah ditutup')->assertExitCode(1);

        $this->assertSame($before, $this->allCounts());
        $this->assertSame($numbers, $overview());
    }

    public function test_purge_refuses_member_of_legacy_closed_farm_season(): void
    {
        [[$a, $b], $farm, $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);
        DB::table('farm_seasons')->where('id', $farm['id'])->update(['status' => 'closed']);
        $before = $this->allCounts();

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true, '--include-finance' => true])
            ->expectsOutputToContain('sudah ditutup')->assertExitCode(1);

        $this->assertSame($before, $this->allCounts());
    }

    public function test_other_greenhouse_untouched(): void
    {
        [[$a, $b], , $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);
        $this->records($b, $seasons[$b]);
        $kept = $this->owned($b);

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsQuestion($this->question($a), 'UJI Pemulihan')->assertExitCode(0);

        $this->assertSame($kept, $this->owned($b));
        $this->assertSame(1, $kept['activities']);
    }

    public function test_purge_deletes_attachment_blob_after_commit(): void
    {
        Storage::fake('finance_private');
        config(['finance.attachments' => ['max_bytes' => 32768, 'max_files' => 2, 'allowed_mime_types' => ['image/png']]]);
        [[$a], , $seasons] = $this->farmOf(['UJI Pemulihan', 'GH tetap']);
        $this->records($a, $seasons[$a]);
        $activity = DB::table('activities')->first();
        $png = base64_decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j0ioAAAAASUVORK5CYII=', true);
        $op = $this->operation('activity_attachment', ['owner_type' => 'activity', 'owner_id' => $activity->id, 'owner_version' => (int) $activity->version,
            'original_name' => 'bukti.png', 'mime' => 'image/png', 'bytes' => strlen($png), 'sha256' => hash('sha256', $png)]);
        $this->post('/api/v2/attachments', ['operation' => json_encode($op, JSON_THROW_ON_ERROR),
            'file' => UploadedFile::fake()->createWithContent('bukti.png', $png)], ['Accept' => 'application/json'])->assertCreated();
        $this->assertCount(1, Storage::disk('finance_private')->allFiles('blobs'));

        $this->artisan(self::COMMAND, ['greenhouse_id' => [$a], '--execute' => true])
            ->expectsOutputToContain('record_attachments')->expectsQuestion($this->question($a), 'UJI Pemulihan')->assertExitCode(0);

        $this->assertSame(0, DB::table('record_attachments')->count());
        $this->assertSame([], Storage::disk('finance_private')->allFiles('blobs'));
        $this->assertNoOrphans();
    }
}
