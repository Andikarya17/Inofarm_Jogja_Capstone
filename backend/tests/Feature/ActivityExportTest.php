<?php

namespace Tests\Feature;

use DOMDocument;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;
use ZipArchive;

final class ActivityExportTest extends FinanceTestCase
{
    private const EXPORT = '/api/v2/reports/activity-export';

    private const PREVIEW = self::EXPORT.'/preview';

    private function exportQuery(array $ctx, array $filters = []): string
    {
        return '?'.http_build_query([
            'greenhouse_id' => $ctx['gh']['id'], 'season_id' => $ctx['season']['id'], ...$filters,
        ]);
    }

    private function record(array $ctx, string $notes, array $fields = []): array
    {
        $operation = $this->operation('activity', [
            'planting_group_id' => $ctx['group']['id'], 'activity_type' => 'general',
            'occurred_at' => '2026-11-17T08:00:00+07:00', 'work_state' => 'completed',
            'materials' => [], 'notes' => $notes, ...$fields,
        ]);
        $this->postJson('/api/v2/activities', $operation)->assertCreated();

        return $operation;
    }

    /** Read the actual ZIP response, including metadata and relationships for leakage checks. */
    private function workbook(string $query): array
    {
        $response = $this->get(self::EXPORT.$query)->assertOk()
            ->assertHeader('Content-Type', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
        $this->assertStringContainsString('attachment', $response->headers->get('Content-Disposition'));
        $this->assertStringContainsString('.xlsx', $response->headers->get('Content-Disposition'));
        $this->assertTrue($response->headers->hasCacheControlDirective('private'));
        $this->assertTrue($response->headers->hasCacheControlDirective('no-store'));

        $path = tempnam(sys_get_temp_dir(), 'activity');
        $zip = new ZipArchive;
        try {
            file_put_contents($path, $response->getContent());
            $this->assertTrue($zip->open($path));
            $parts = [];
            for ($i = 0; $i < $zip->numFiles; $i++) {
                $parts[$zip->getNameIndex($i)] = $zip->getFromIndex($i);
            }
            $zip->close();
        } finally {
            unlink($path);
        }
        $book = new DOMDocument;
        $this->assertTrue($book->loadXML($parts['xl/workbook.xml']));
        $sheets = $book->getElementsByTagName('sheet');
        $this->assertCount(2, $sheets);
        foreach (['Pemupukan dan Stadia Tumbuh', 'Riwayat Kegiatan'] as $index => $name) {
            $sheet = $sheets->item($index);
            $this->assertSame($name, $sheet->getAttribute('name'));
            $this->assertContains($sheet->getAttribute('state'), ['', 'visible']);
        }
        $all = implode("\n", $parts);
        $this->assertStringNotContainsString('TargetMode="External"', $all);

        return [$parts['xl/worksheets/sheet1.xml'], $parts['xl/worksheets/sheet2.xml'], $all];
    }

    /** Preserve cell types so a date or number exported as formatted text fails the test. */
    private function rows(string $xml): array
    {
        $doc = new DOMDocument;
        $this->assertTrue($doc->loadXML($xml));
        $this->assertCount(0, $doc->getElementsByTagName('f'));
        $rows = [];
        foreach ($doc->getElementsByTagName('row') as $row) {
            $cells = [];
            foreach ($row->getElementsByTagName('c') as $cell) {
                $value = $cell->textContent;
                if ($value !== '') {
                    $column = rtrim($cell->getAttribute('r'), '0123456789');
                    $cells[$column] = in_array($cell->getAttribute('t'), ['', 'n'], true) ? (float) $value : $value;
                }
            }
            $rows[] = $cells;
        }

        return $rows;
    }

    public function test_both_routes_require_authentication_manager_and_matching_greenhouse_season(): void
    {
        $routes = [self::PREVIEW, self::EXPORT];
        foreach ($routes as $route) {
            $this->getJson($route)->assertUnauthorized();
        }
        $manager = $this->account();
        $ctx = $this->context($manager);
        $other = $this->context($manager);
        foreach ($routes as $route) {
            $this->getJson($route)->assertUnprocessable();
            $this->getJson($route.$this->exportQuery($ctx, ['season_id' => $other['season']['id']]))->assertNotFound();
            $this->getJson($route.$this->exportQuery($ctx, ['greenhouse_id' => (string) Str::uuid()]))->assertNotFound();
        }
        $this->asUser($this->account('worker'));
        foreach ($routes as $route) {
            $this->getJson($route.$this->exportQuery($ctx))->assertForbidden();
        }
    }

    public function test_closed_window_uses_wib_and_an_empty_selection_never_downloads_a_file(): void
    {
        $ctx = $this->context($this->account());
        $season = DB::table('seasons')->where('id', $ctx['season']['id']);
        DB::table('farm_seasons')->where('id', $season->value('farm_season_id'))->update([
            'status' => 'closed', 'closed_at' => '2026-11-17 17:00:00',
        ]);
        $season->update(['status' => 'closed']);
        $query = $this->exportQuery($ctx);
        $this->getJson(self::PREVIEW.$query)->assertOk()
            ->assertJsonPath('data.window_start', '2026-10-01')->assertJsonPath('data.window_end', '2026-11-18')
            ->assertJsonPath('data.from', '2026-10-01')->assertJsonPath('data.to', '2026-11-18')
            ->assertJsonPath('data.count', 0);
        $this->getJson(self::EXPORT.$query)->assertUnprocessable();
        foreach ([
            ['from' => '2026-09-30'], ['to' => '2026-11-19'], ['from' => '2026-11-31'],
            ['from' => '2026-11-17', 'to' => '2026-11-16'],
        ] as $range) {
            foreach ([self::PREVIEW, self::EXPORT] as $route) {
                $this->getJson($route.$this->exportQuery($ctx, $range))->assertUnprocessable();
            }
        }
    }

    public function test_single_day_includes_both_wib_boundaries_and_only_the_selected_greenhouses_activities(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $this->record($this->context($manager), 'Rahasia GH lain');
        foreach ([
            'Kemarin' => '2026-11-16T16:59:59+00:00', 'Mulai hari' => '2026-11-16T17:00:00+00:00',
            'Akhir hari' => '2026-11-17T16:59:59+00:00', 'Besok' => '2026-11-17T17:00:00+00:00',
        ] as $notes => $time) {
            $this->record($ctx, $notes, ['occurred_at' => $time]);
        }
        $this->postJson('/api/v2/harvests', $this->operation('harvest', [
            'planting_group_id' => $ctx['group']['id'], 'occurred_at' => '2026-11-17T12:00:00+07:00', 'notes' => 'Rahasia panen',
            'items' => [['id' => (string) Str::uuid(), 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '200']],
        ]))->assertCreated();
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Kategori uji']);
        $this->postJson('/api/v2/expenses', $this->operation('expense', [
            'greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'], 'amount' => '100.01',
            'paid_at' => '2026-11-17T08:00:00+07:00', 'payment_kind' => 'operating', 'notes' => 'Rahasia biaya',
        ]))->assertCreated();

        $query = $this->exportQuery($ctx, ['from' => '2026-11-17', 'to' => '2026-11-17']);
        $preview = $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 2)->json('data');
        $this->assertStringEndsWith('.xlsx', $preview['filename']);
        [, $history, $all] = $this->workbook($query);
        foreach (['Kemarin', 'Besok', 'Rahasia', $manager->name, $manager->public_id] as $private) {
            $this->assertStringNotContainsString($private, $all);
        }
        $this->assertStringContainsString('Mulai hari', $history);
        $this->assertStringContainsString('Akhir hari', $history);
    }

    public function test_only_current_eligible_revisions_are_exported_once_and_skipped_work_is_history_only(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $this->asUser($this->account('worker'));
        $reading = ['activity_type' => 'measurement', 'manual_ec' => '1.25', 'manual_ppm' => '600'];
        $old = $this->record($ctx, 'Versi lama', $reading);
        $invalid = $this->record($ctx, 'Versi ditolak', $reading);
        $this->asUser($manager);
        foreach ([$old, $invalid] as $operation) {
            $this->postJson('/api/v2/activity-reviews', $this->operation('activity_review', [
                'activity_id' => $operation['entity_id'], 'activity_version' => 1,
                'decision' => 'invalid', 'reason' => 'Periksa pengukuran',
            ]))->assertCreated();
        }
        $this->patchJson('/api/v2/activities/'.$old['entity_id'], $this->operation('activity', [
            ...$old['payload'], 'manual_ppm' => '610', 'notes' => 'Hasil koreksi',
            'reason' => 'Koreksi PPM', 'reference_policy' => 'preserve',
        ], 'update', $old['entity_id'], 1))->assertOk();
        $id = $this->record($ctx, 'Versi batal')['entity_id'];
        $this->postJson('/api/v2/activities/'.$id.'/cancel',
            $this->operation('activity', ['reason' => 'Salah catat'], 'cancel', $id, 1))->assertOk();
        $skipped = $this->record($ctx, 'Pemupukan', [
            'activity_type' => 'nutrition', 'work_state' => 'skipped', 'skipped_reason' => 'Stok habis',
        ]);
        $this->postJson('/api/v2/sync/operations', $skipped)->assertCreated();

        $query = $this->exportQuery($ctx);
        $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 2)
            ->assertJsonPath('data.excluded', 1);
        [$first, $history, $all] = $this->workbook($query);
        $this->assertStringNotContainsString('Versi ', $all);
        $this->assertStringContainsString('Hasil koreksi', $history);
        $this->assertStringNotContainsString('Stok habis', $first);
        $this->assertStringContainsString('Dilewati', $history);
        $this->assertStringContainsString('Stok habis', $history);
        $this->assertCount(3, $this->rows($history));
    }

    public function test_nutrition_between_two_readings_does_not_fill_either_measurement_row(): void
    {
        $ctx = $this->context($this->account());
        $batch = [
            'entry_batch_id' => (string) Str::uuid(), 'season_id' => $ctx['season']['id'],
            'planting_group_id' => null, 'age_basis' => 'hst', 'age_day' => 30,
        ];
        foreach (['16:00' => '1150', '07:00' => '1050'] as $time => $ppm) {
            $this->record($ctx, 'Baca '.$ppm, [
                ...$batch, 'occurred_at' => '2026-11-17T'.$time.':00+07:00',
                'activity_type' => 'measurement', 'manual_ec' => '1.8', 'manual_ppm' => $ppm,
            ]);
        }
        $this->record($ctx, 'Pupuk', [
            ...$batch, 'occurred_at' => '2026-11-17T10:20:00+07:00', 'activity_type' => 'nutrition',
            'materials' => [['material_name' => 'AB Mix', 'unit_name' => 'mL', 'quantity' => '500']],
        ]);

        [$first, $history] = $this->workbook($this->exportQuery($ctx, ['from' => '2026-11-17', 'to' => '2026-11-17']));
        $left = array_slice($this->rows($first), 3);
        $this->assertCount(3, $left);
        $this->assertSame(1050.0, $left[0]['F']);
        $this->assertArrayNotHasKey('I', $left[0]);
        $this->assertSame(0.5, $left[1]['I']);
        $this->assertArrayNotHasKey('F', $left[1]);
        $this->assertSame(1150.0, $left[2]['F']);
        $this->assertArrayNotHasKey('I', $left[2]);
        $rows = array_slice($this->rows($history), 1);
        $this->assertCount(3, $rows);
        foreach (['Baca 1050', 'AB Mix', 'Baca 1150'] as $i => $text) {
            $this->assertStringContainsString($text, $rows[$i]['F']);
            $this->assertSame($left[$i]['C'], $rows[$i]['C']);
        }
    }

    public function test_measurements_nutrition_and_spray_preserve_order_types_and_materials(): void
    {
        $ctx = $this->context($this->account());
        $batch = [
            'entry_batch_id' => (string) Str::uuid(), 'season_id' => $ctx['season']['id'],
            'planting_group_id' => null, 'age_basis' => 'hst', 'age_day' => 30,
        ];
        $reading = [...$batch, 'activity_type' => 'measurement', 'manual_ec' => '1.8', 'manual_ph' => '6.1'];
        foreach (['after_injection' => '1150', 'before_injection' => '1050'] as $moment => $ppm) {
            $this->record($ctx, 'Baca '.$ppm, [
                ...$reading, 'manual_ppm' => $ppm, 'observations' => ['measurement_moment' => $moment],
            ]);
        }
        $this->record($ctx, '=1+2', [
            ...$batch, 'activity_type' => 'nutrition', 'occurred_at' => '2026-11-17T10:20:00+07:00',
            'materials' => [
                ['material_name' => 'AB Mix', 'unit_name' => 'mL', 'quantity' => '500'],
                ['material_name' => 'Kalsium', 'unit_name' => 'gram', 'quantity' => '12'],
            ],
        ]);
        $this->record($ctx, 'Semprot daun', [
            ...$batch, 'activity_type' => 'spray', 'planting_group_id' => $ctx['group']['id'],
            'spray_date' => '2026-11-17', 'spray_period' => 'afternoon', 'occurred_at' => '2026-11-17T16:00:00+07:00',
            'materials' => [
                ['material_name' => 'Bahan Alpha', 'unit_id' => null, 'unit_name' => 'mL', 'quantity' => '2'],
                ['material_name' => 'Bahan Beta', 'unit_id' => null, 'unit_name' => 'mL', 'quantity' => '3'],
            ],
        ]);

        $query = $this->exportQuery($ctx, ['from' => '2026-11-17', 'to' => '2026-11-17']);
        $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 4);
        [$first, $history] = $this->workbook($query);
        $left = array_slice($this->rows($first), 3);
        $this->assertCount(3, $left);
        $this->assertSame([1050.0, 1150.0], array_column($left, 'F'));
        $this->assertSame([0.5], array_column($left, 'I'));
        $this->assertSame(1.8, $left[0]['E']);
        $this->assertSame(6.1, $left[0]['G']);
        $this->assertIsFloat($left[0]['B']);
        $this->assertEqualsWithDelta(8 / 24, $left[0]['C'], 0.000001);
        $this->assertStringContainsString('gram', $left[2]['J']);
        $this->assertSame(['Sore'], array_column($left, 'P'));
        $this->assertStringContainsString('Bahan Alpha', $left[0]['O']);
        $this->assertStringContainsString('Bahan Beta', $left[0]['O']);

        $rows = array_slice($this->rows($history), 1);
        $this->assertSame([1.0, 2.0, 3.0, 4.0], array_column($rows, 'A'));
        foreach (['Baca 1050', 'Baca 1150', '=1+2', 'Semprot daun'] as $i => $text) {
            $this->assertStringContainsString($text, implode(' ', $rows[$i]));
        }
        $this->assertStringContainsString('autoFilter', $history);
        $this->assertStringContainsString('state="frozen"', $history);
        $this->assertStringNotContainsString('mergeCell', $history);
    }

    public function test_stage_is_carried_forward_and_the_same_form_note_is_not_an_extra_activity(): void
    {
        $ctx = $this->context($this->account());
        $batch = ['entry_batch_id' => (string) Str::uuid(), 'season_id' => $ctx['season']['id'],
            'planting_group_id' => null, 'age_basis' => 'hst', 'age_day' => 22];
        $this->record($ctx, 'Periksa bunga', $batch);
        $this->record($ctx, 'Periksa bunga', [...$batch, 'activity_type' => 'stage', 'actual_stage' => 'Polinasi']);
        $this->record($ctx, 'Ukur sore', [...$batch, 'activity_type' => 'measurement',
            'manual_ec' => '2', 'occurred_at' => '2026-11-17T16:00:00+07:00']);
        $query = $this->exportQuery($ctx, ['from' => '2026-11-17', 'to' => '2026-11-18']);
        $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 2);
        [$first, $history] = $this->workbook($query);
        $left = array_slice($this->rows($first), 3);
        $this->assertCount(3, $left);
        $this->assertSame('Polinasi', $left[0]['H']);
        $this->assertStringContainsString('ref="H6:H8"', $first);
        $this->assertArrayNotHasKey('H', $left[1]);
        $this->assertSame(['B'], array_keys($left[2]));
        $this->assertSame(1, substr_count($history, 'Periksa bunga'));
    }

    public function test_stage_before_filter_is_inherited_and_changes_at_recorded_time_without_extra_history(): void
    {
        $ctx = $this->context($this->account());
        $stage = ['activity_type' => 'stage', 'actual_stage' => ' Fase  VEGETATIF '];
        $this->record($ctx, 'Di luar periode', [...$stage, 'occurred_at' => '2026-11-14T23:59:00+07:00']);
        $this->record($ctx, 'Fase sama', [...$stage, 'actual_stage' => 'vegetatif', 'occurred_at' => '2026-11-16T08:00:00+07:00']);
        $this->record($ctx, 'Ukur pagi', ['activity_type' => 'measurement', 'manual_ec' => '2.0']);
        $this->record($ctx, 'Ukur sore', ['activity_type' => 'measurement', 'manual_ec' => '2.2', 'occurred_at' => '2026-11-17T16:00:00+07:00']);
        $this->record($ctx, 'Fase baru', [...$stage, 'actual_stage' => 'GENERATIVE', 'occurred_at' => '2026-11-17T16:00:00+07:00']);
        $query = $this->exportQuery($ctx, ['from' => '2026-11-15', 'to' => '2026-11-18']);
        $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 4);
        [$first, $history, $all] = $this->workbook($query);
        $this->assertStringNotContainsString('Di luar periode', $all);
        $this->assertStringContainsString('ref="H6:H8"', $first);
        $this->assertStringContainsString('ref="H9:H11"', $first);
        $this->assertSame(['Vegetatif', 'Generatif'], array_column(array_slice($this->rows($first), 3), 'H'));
        $this->assertCount(5, $this->rows($history));
        $this->assertSame(2, substr_count($history, 'Stadia tanaman'));
        $this->assertStringContainsString('Generatif', $history);
    }

    public function test_no_backfill_and_only_consecutive_valid_phases_are_merged(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $stage = ['activity_type' => 'stage', 'actual_stage' => 'Semai', 'occurred_at' => '2026-11-11T08:00:00+07:00'];
        $this->record($this->context($manager), 'GH lain', $stage);
        $this->asUser($this->account('worker'));
        $bad = $this->record($ctx, 'Perlu koreksi', $stage);
        $this->asUser($manager);
        $this->postJson('/api/v2/activity-reviews', $this->operation('activity_review', [
            'activity_id' => $bad['entity_id'], 'activity_version' => 1,
            'decision' => 'invalid', 'reason' => 'Salah fase',
        ]))->assertCreated();
        $cancelled = $this->record($ctx, 'Batal', $stage);
        $this->postJson('/api/v2/activities/'.$cancelled['entity_id'].'/cancel',
            $this->operation('activity', ['reason' => 'Salah catat'], 'cancel', $cancelled['entity_id'], 1))->assertOk();
        foreach ([14 => 'pembugaan  dan POLINASI', 16 => '=Fase X', 17 => 'Pembungaan dan polinasi'] as $day => $label) {
            $this->record($ctx, 'Catatan', [...$stage, 'actual_stage' => $label, 'occurred_at' => "2026-11-{$day}T08:00:00+07:00"]);
        }
        [$first, $history] = $this->workbook($this->exportQuery($ctx, ['from' => '2026-11-12', 'to' => '2026-11-18']));
        $left = array_slice($this->rows($first), 3);
        $this->assertArrayNotHasKey('H', $left[0]);
        $this->assertArrayNotHasKey('H', $left[1]);
        $this->assertSame(['Pembungaan dan polinasi', '=Fase X', 'Pembungaan dan polinasi'], array_column($left, 'H'));
        $this->assertStringContainsString('ref="H8:H9"', $first);
        $this->assertStringContainsString('ref="H11:H12"', $first);
        $this->assertCount(4, $this->rows($history));
    }

    public function test_download_includes_more_than_one_history_page_without_truncating_notes(): void
    {
        $ctx = $this->context($this->account());
        $notes = '@'.str_repeat('pemeriksaan ', 50).'selesai';
        $id = $this->record($ctx, $notes)['entity_id'];
        $row = (array) DB::table('activities')->where('id', $id)->first();
        $extra = [];
        for ($i = 1; $i <= 105; $i++) {
            $extra[] = [...$row, 'id' => (string) Str::uuid(), 'notes' => sprintf('Catatan %03d', $i)];
        }
        DB::table('activities')->insert($extra);

        $query = $this->exportQuery($ctx);
        $this->getJson(self::PREVIEW.$query)->assertOk()->assertJsonPath('data.count', 106);
        [, $history] = $this->workbook($query);
        $this->assertCount(107, $this->rows($history));
        $this->assertStringContainsString($notes, $history);
        foreach ($extra as $activity) {
            $this->assertStringContainsString($activity['notes'], $history);
        }
    }
}
