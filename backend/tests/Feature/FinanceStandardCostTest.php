<?php

namespace Tests\Feature;

use App\Domain\Finance\StandardCostMigration;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceStandardCostTest extends FinanceTestCase
{
    public function test_sequence_backfill_breaks_ties_by_id(): void
    {
        $ctx = $this->context($this->account());
        // Satu GH hanya boleh punya satu musim terbuka sejak musim kebun (30 Nov 2026).
        DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed']);
        $second = $this->createMaster('seasons', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Musim kembar', 'start_date' => '2026-10-01', 'end_date' => null]);
        DB::table('seasons')->update(['sequence' => null]);

        StandardCostMigration::backfillSequences();

        $ids = [$ctx['season']['id'], $second['id']];
        sort($ids);
        $this->assertSame(1, (int) DB::table('seasons')->where('id', $ids[0])->value('sequence'));
        $this->assertSame(2, (int) DB::table('seasons')->where('id', $ids[1])->value('sequence'));
    }

    /** Inofarm's own table (20 Nov 2026), used only as test values; production never seeds amounts. */
    public const INOFARM = ['Biaya penyusutan' => '5806100.00', 'Sewa tanah' => '275000.00', 'Tenaga kerja' => '1500000.00',
        'Cocopeat/rockwool' => '180000.00', 'Nutrisi AB Mix' => '1600000.00', 'Nutrisi tambahan dan pestisida' => '350000.00', 'Benih' => '1300000.00'];

    private function sheet(int $sequence = 1): array
    {
        return $this->getJson('/api/v2/season-cost-sheets?sequence='.$sequence)->assertOk()->json('data.0');
    }

    private function lines(array $sheet, array $amounts = self::INOFARM): array
    {
        return array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'amount' => array_key_exists($line['name'], $amounts) ? $amounts[$line['name']] : $line['amount'], 'is_required' => $line['is_required']], $sheet['lines']);
    }

    private function save(array $sheet, array $lines)
    {
        return $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']));
    }

    public function test_sheet_totals_match_inofarm_table(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $this->assertCount(7, $sheet['lines']);
        $this->assertNull($sheet['totals']['TC']);

        $saved = $this->save($sheet, $this->lines($sheet))->assertOk()->json('data');

        $this->assertSame(['FC' => '7581100.00', 'VC' => '3430000.00', 'TC' => '11011100.00', 'complete' => true], $saved['totals']);
        $this->assertSame(1, $saved['greenhouse_count']);
    }

    public function test_empty_required_amount_is_incomplete_not_zero(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $saved = $this->save($sheet, $this->lines($sheet, [...self::INOFARM, 'Sewa tanah' => null]))->assertOk()->json('data');

        $this->assertNull($saved['totals']['FC']);
        $this->assertSame('3430000.00', $saved['totals']['VC']);
        $this->assertNull($saved['totals']['TC']);
        $this->assertFalse($saved['totals']['complete']);
    }

    public function test_required_line_cannot_be_renamed_or_removed(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $renamed = $this->lines($sheet);
        $renamed[1]['name'] = 'Sewa lahan';
        $this->save($sheet, $renamed)->assertUnprocessable();
        $this->save($sheet, array_slice($this->lines($sheet), 1))->assertUnprocessable();
    }

    public function test_extra_line_can_be_added_and_removed(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $extra = ['id' => (string) Str::uuid(), 'name' => 'Listrik pompa', 'cost_class' => 'VC', 'amount' => '150000.00', 'is_required' => false];
        $saved = $this->save($sheet, [...$this->lines($sheet), $extra])->assertOk()->json('data');
        $this->assertSame('3580000.00', $saved['totals']['VC']);
        $this->assertCount(8, $saved['lines']);

        $removed = $this->save($saved, $this->lines($sheet))->assertOk()->json('data');
        $this->assertSame('3430000.00', $removed['totals']['VC']);
        $this->assertCount(7, $removed['lines']);
    }

    public function test_duplicate_line_name_rejected_case_insensitive(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $dup = ['id' => (string) Str::uuid(), 'name' => 'sewa TANAH', 'cost_class' => 'FC', 'amount' => '1.00', 'is_required' => false];
        $this->save($sheet, [...$this->lines($sheet), $dup])->assertUnprocessable();
    }

    public function test_update_rejected_when_any_season_of_sequence_closed(): void
    {
        $ctx = $this->context($this->account());
        $sheet = $this->sheet();
        DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed']);

        $this->save($sheet, $this->lines($sheet))->assertStatus(409)->assertJsonPath('code', 'season_closed');
    }

    public function test_new_sequence_copies_previous_sheet(): void
    {
        $ctx = $this->context($this->account());
        $sheet = $this->sheet();
        $this->save($sheet, $this->lines($sheet))->assertOk();
        // Satu GH hanya boleh punya satu musim terbuka sejak musim kebun (30 Nov 2026).
        DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed']);
        $this->createMaster('seasons', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Musim lanjut', 'start_date' => '2027-01-01', 'end_date' => null]);

        $second = $this->sheet(2);
        $this->assertSame(2, $second['sequence']);
        $this->assertSame('11011100.00', $second['totals']['TC']);
        $this->assertNotSame($sheet['id'], $second['id']);
    }

    public function test_worker_gets_403(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $this->asUser($this->account('worker'));
        $this->getJson('/api/v2/season-cost-sheets?sequence=1')->assertForbidden();
        $this->save($sheet, $this->lines($sheet))->assertForbidden();
    }

    public function test_ledger_skips_feed_without_greenhouse(): void
    {
        $this->context($this->account());
        $sheet = $this->sheet();
        $before = DB::table('change_feed')->count();
        $this->save($sheet, $this->lines($sheet))->assertOk();

        $this->assertSame($before, DB::table('change_feed')->count());
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'season_cost_sheet')->where('action', 'update')->count());
    }

    /** A season with a full Inofarm sheet, a real-cost allocation of 4.999.990 and one paid sale of 500 kg x 30.900. */
    private function reportSeason(): array
    {
        $ctx = $this->context($this->account());
        $sheet = $this->sheet();
        $this->save($sheet, $this->lines($sheet))->assertOk();
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Biaya nyata sintetis']);
        $payment = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'], 'amount' => '4999990.00',
            'paid_at' => '2026-10-30T08:00:00+07:00', 'payment_kind' => 'operating', 'notes' => '']);
        $this->postJson('/api/v2/expenses', $payment)->assertCreated();
        $this->postJson('/api/v2/cost-allocations', $this->operation('cost_allocation', ['expense_id' => $payment['entity_id'], 'season_id' => $ctx['season']['id'],
            'amount' => '4999990.00', 'cost_class' => 'FC', 'allocation_basis' => 'Dasar sintetis']))->assertCreated();
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $ctx['group']['id'], 'occurred_at' => '2026-10-29T12:00:00+07:00', 'notes' => '',
            'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '500']]]))->assertCreated();
        $this->postJson('/api/v2/sales', $this->operation('sale', ['season_id' => $ctx['season']['id'], 'paid_at' => '2026-10-30T09:00:00+07:00',
            'payment_status' => 'paid', 'customer_name' => '', 'notes' => '',
            'items' => [['id' => (string) Str::uuid(), 'harvest_item_id' => $item, 'quantity_kg' => '500', 'price_per_kg' => '30900']]]))->assertCreated();

        return [...$ctx, 'sheet' => $this->sheet(), 'input' => ['season_id' => $ctx['season']['id'], 'coverage' => ['costs' => 'complete', 'sales' => 'complete'],
            'known_pending_count' => 0, 'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis']];
    }

    public function test_report_uses_standard_costs_not_allocations(): void
    {
        $ctx = $this->reportSeason();
        $preview = $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json();

        foreach (['FC' => '7581100.00', 'VC' => '3430000.00', 'TC' => '11011100.00', 'TR' => '15450000.00', 'L' => '4438900.00'] as $key => $value) {
            $this->assertSame($value, $preview['metrics'][$key]['value'], $key);
        }
        $this->assertSame('standard', $preview['cost_basis']);
        $this->assertSame(['id' => $ctx['sheet']['id'], 'sequence' => 1, 'version' => $ctx['sheet']['version']], $preview['cost_sheet']);
    }

    public function test_allocations_listed_as_reference_only(): void
    {
        $ctx = $this->reportSeason();
        $hash = $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json('sources_hash');
        $sources = $this->getJson('/api/v2/season-reports/preview/sources?'.http_build_query(['season_id' => $ctx['season']['id'], 'sources_hash' => $hash, 'limit' => 100]))
            ->assertOk()->json('data');
        $allocation = collect($sources)->firstWhere('kind', 'cost_allocation');
        $sheet = collect($sources)->firstWhere('kind', 'season_cost_sheet');

        $this->assertFalse($allocation['included']);
        $this->assertSame('reference_only', $allocation['role']);
        $this->assertTrue($sheet['included']);
        $this->assertSame(['FC' => '7581100.00', 'VC' => '3430000.00'], $sheet['contribution']);
    }

    public function test_incomplete_sheet_keeps_report_provisional(): void
    {
        $ctx = $this->reportSeason();
        $this->save($ctx['sheet'], $this->lines($ctx['sheet'], [...self::INOFARM, 'Benih' => null]))->assertOk();
        $preview = $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json();

        $this->assertNull($preview['metrics']['VC']['value']);
        $this->assertNull($preview['metrics']['TC']['value']);
        $this->assertSame('7581100.00', $preview['metrics']['FC']['value']);
        $this->assertSame(['Benih'], $preview['cost_gaps']);
    }

    public function test_published_report_is_unchanged_by_cost_sheet_edit(): void
    {
        $ctx = $this->reportSeason();
        $preview = $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json();
        $op = $this->operation('season_report', [...$ctx['input'], 'expected_sources_hash' => $preview['sources_hash'], 'expected_formula_version' => $preview['formula_version']]);
        $published = $this->postJson('/api/v2/season-reports', $op)->assertCreated()->json('data');

        $this->save($ctx['sheet'], $this->lines($ctx['sheet'], [...self::INOFARM, 'Sewa tanah' => '300000.00']))->assertOk();

        $this->getJson('/api/v2/reports/'.$op['entity_id'])->assertExactJson($published);
        $this->assertSame('7606100.00', $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->json('metrics.FC.value'));
    }

    public function test_final_report_refused_while_sheet_has_blank_line(): void
    {
        $ctx = $this->reportSeason();
        $this->save($ctx['sheet'], $this->lines($ctx['sheet'], [...self::INOFARM, 'Benih' => null]))->assertOk();
        $this->postJson('/api/v2/seasons/'.$ctx['season']['id'].'/close', $this->operation('seasons', ['reason' => 'Tutup sintetis'], 'close', $ctx['season']['id'], $ctx['season']['version']))->assertOk();

        $response = $this->postJson('/api/v2/season-reports/preview', [...$ctx['input'], 'requested_state' => 'reviewed_final'])
            ->assertConflict()->assertJsonPath('code', 'report_review_incomplete');
        $this->assertStringContainsString('Benih', $response->json('message'));
    }

    public function test_other_greenhouse_season_does_not_change_sources_hash(): void
    {
        $ctx = $this->reportSeason();
        $before = $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json('sources_hash');
        $other = $this->createMaster('greenhouses', ['name' => 'GH lain']);
        $this->createMaster('seasons', ['greenhouse_id' => $other['id'], 'name' => 'Musim GH lain', 'start_date' => '2026-10-05', 'end_date' => null]);

        $this->assertSame($before, $this->postJson('/api/v2/season-reports/preview', $ctx['input'])->assertOk()->json('sources_hash'));
    }

    public function test_closed_season_of_inactive_greenhouse_does_not_lock_sheet(): void
    {
        $this->context($this->account());
        $other = $this->createMaster('greenhouses', ['name' => 'GH lama']);
        $old = $this->createMaster('seasons', ['greenhouse_id' => $other['id'], 'name' => 'Musim lama', 'start_date' => '2026-09-01', 'end_date' => null]);
        DB::table('seasons')->where('id', $old['id'])->update(['status' => 'closed']);
        $locked = $this->sheet();
        $this->assertTrue($locked['locked']);
        $this->assertSame(['GH lama'], $locked['closed_greenhouse_names']);

        DB::table('greenhouses')->where('id', $other['id'])->update(['active' => false]);
        $sheet = $this->sheet();
        $this->assertFalse($sheet['locked']);
        $this->save($sheet, $this->lines($sheet))->assertOk();
    }

    public function test_new_season_gets_next_sequence(): void
    {
        $ctx = $this->context($this->account());
        $this->assertSame(1, $ctx['season']['sequence']);
        // Satu GH hanya boleh punya satu musim terbuka sejak musim kebun (30 Nov 2026).
        DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed']);
        $next = $this->createMaster('seasons', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Musim lanjut', 'start_date' => '2027-01-01', 'end_date' => null]);

        $this->assertSame(2, $next['sequence']);
    }

    public function test_ensure_for_survives_a_competing_insert_of_the_same_sequence(): void
    {
        $manager = $this->account();
        $this->context($manager);
        $competing = (string) Str::uuid();
        $armed = true;
        // Fires right after the lookup missed, before ensureFor opens its own transaction: the rival wins the unique sequence.
        DB::listen(function ($query) use (&$armed, $competing) {
            if ($armed && str_contains($query->sql, 'from `season_cost_sheets` where `sequence` = ?')) {
                $armed = false;
                DB::table('season_cost_sheets')->insert(['id' => $competing, 'sequence' => 7, 'record_state' => 'active', 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
            }
        });

        $sheet = app(\App\Domain\Finance\SeasonCostSheetService::class)->ensureFor(7, $manager);

        $this->assertFalse($armed);
        $this->assertSame($competing, $sheet->id);
        $this->assertSame(1, DB::table('season_cost_sheets')->where('sequence', 7)->count());
        $this->assertSame(0, DB::table('season_cost_lines')->where('sheet_id', $competing)->count());
        $this->assertSame(0, DB::table('audit_logs')->where('entity_type', 'season_cost_sheet')->where('entity_id', $competing)->count());
    }

    private function farmSheet(string $farmId): array
    {
        return $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0');
    }

    private function newFarm(array $ghIds, string $name, string $start): array
    {
        return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => $ghIds]))->assertCreated()->json('data');
    }

    public function test_farm_season_sheet_counts_active_member_greenhouses(): void
    {
        $this->asUser($this->account());
        $ids = array_map(fn ($name) => $this->createMaster('greenhouses', ['name' => $name])['id'], ['GH A', 'GH B', 'GH C']);
        $farm = $this->newFarm($ids, 'Musim Gabungan', '2026-10-20');
        DB::table('greenhouses')->where('id', $ids[2])->update(['active' => false]);

        $sheet = $this->farmSheet($farm['id']);

        // Owner ruling 1 Dec 2026: only active greenhouses count, as on the numbered sheet; GH C stays a member.
        $this->assertSame(2, $sheet['greenhouse_count']);
        $this->assertSame($farm['id'], $sheet['farm_season_id']);
        $this->assertSame('Musim Gabungan', $sheet['farm_season_name']);
        // Sheet 1 did not exist yet, so it is created and becomes this farm season's sheet (Task 6 fix round 1).
        $this->assertSame(1, $sheet['sequence']);
        $this->assertFalse($sheet['locked']);
        $this->assertSame(['GH A', 'GH B'], $sheet['open_greenhouse_names']);
        $this->assertSame(3, DB::table('seasons')->where('farm_season_id', $farm['id'])->count());
        $this->assertCount(7, $sheet['lines']);
        $this->assertSame($sheet['id'], $this->farmSheet($farm['id'])['id']);
    }

    public function test_new_farm_season_copies_previous_sheet_lines(): void
    {
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH A']);
        $b = $this->createMaster('greenhouses', ['name' => 'GH B']);
        $first = $this->newFarm([$a['id']], 'Musim Lama', '2026-06-01');
        $sheet = $this->farmSheet($first['id']);
        $extra = ['id' => (string) Str::uuid(), 'name' => 'Biaya tambahan', 'cost_class' => 'VC', 'amount' => '100000.00', 'is_required' => false];
        $this->save($sheet, [...$this->lines($sheet), $extra])->assertOk();
        $this->newFarm([$b['id']], 'Musim Tengah', '2026-08-01');

        // Musim Tengah punya lembar kosong yang dibuat setelah Musim Lama; hanya yang terakhir sebelum Musim Baru yang disalin.
        $middle = $this->farmSheet(DB::table('farm_seasons')->where('name', 'Musim Tengah')->value('id'));
        $this->assertCount(8, $middle['lines']);
        $c = $this->createMaster('greenhouses', ['name' => 'GH C']);

        $copy = $this->farmSheet($this->newFarm([$c['id']], 'Musim Baru', '2026-12-01')['id']);

        $this->assertCount(8, $copy['lines']);
        $this->assertSame('11111100.00', $copy['totals']['TC']);
        $this->assertSame(array_column($this->farmSheet($first['id'])['lines'], 'name'), array_column($copy['lines'], 'name'));
        $this->assertSame(array_column($this->farmSheet($first['id'])['lines'], 'amount'), array_column($copy['lines'], 'amount'));
        $this->assertNotSame($first['id'], $copy['farm_season_id']);
    }

    public function test_closed_farm_season_sheet_is_locked(): void
    {
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH A']);
        $farm = $this->newFarm([$a['id']], 'Musim Tutup', '2026-10-20');
        $sheet = $this->farmSheet($farm['id']);
        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $farm['id'], $farm['version']))->assertOk();

        $locked = $this->farmSheet($farm['id']);
        $this->assertTrue($locked['locked']);
        $this->assertSame(['GH A'], $locked['closed_greenhouse_names']);
        $this->save($sheet, $this->lines($sheet))->assertStatus(409)->assertJsonPath('code', 'season_closed');
    }

    public function test_season_report_uses_farm_season_sheet(): void
    {
        $ctx = $this->context($this->account());
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $sheet = $this->farmSheet($farmId);
        $saved = $this->save($sheet, $this->lines($sheet))->assertOk()->json('data');

        $preview = $this->postJson('/api/v2/season-reports/preview', ['season_id' => $ctx['season']['id'], 'coverage' => ['costs' => 'complete', 'sales' => 'complete'],
            'known_pending_count' => 0, 'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis'])->assertOk()->json();

        $this->assertSame('11011100.00', $preview['metrics']['TC']['value']);
        // The farm season's sheet is sheet 1 itself, so the report and `?sequence=1` read one row.
        $this->assertSame(['id' => $saved['id'], 'sequence' => 1, 'version' => $saved['version'], 'farm_season_id' => $farmId], $preview['cost_sheet']);
        $this->assertSame(1, DB::table('season_cost_sheets')->count());
    }

    public function test_preview_first_then_numbered_fill_is_what_the_report_reads(): void
    {
        $ctx = $this->context($this->account());
        $input = ['season_id' => $ctx['season']['id'], 'coverage' => ['costs' => 'complete', 'sales' => 'complete'],
            'known_pending_count' => 0, 'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis'];
        $this->postJson('/api/v2/season-reports/preview', $input)->assertOk();
        $sheet = $this->sheet();
        $this->save($sheet, $this->lines($sheet))->assertOk();

        $preview = $this->postJson('/api/v2/season-reports/preview', $input)->assertOk()->json();

        $this->assertSame('11011100.00', $preview['metrics']['TC']['value']);
        $this->assertSame($sheet['id'], $preview['cost_sheet']['id']);
        $this->assertSame(0, DB::table('season_cost_sheets')->whereNull('sequence')->count());
    }

    public function test_farm_season_read_links_the_unlinked_numbered_sheet(): void
    {
        $ctx = $this->context($this->account());
        $numbered = $this->sheet();
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');

        $byFarm = $this->farmSheet($farmId);

        $this->assertSame($numbered['id'], $byFarm['id']);
        $this->assertSame($farmId, $byFarm['farm_season_id']);
        $this->assertSame(1, $byFarm['sequence']);
        $this->assertSame($numbered['version'] + 1, $byFarm['version']);
        $this->assertSame($byFarm['id'], $this->sheet()['id']);
        $this->assertSame(1, DB::table('season_cost_sheets')->count());
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'season_cost_sheet')->where('entity_id', $numbered['id'])->where('action', 'update')->count());
    }

    public function test_unfiltered_list_omits_farm_only_sheets(): void
    {
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH A']);
        $b = $this->createMaster('greenhouses', ['name' => 'GH B']);
        $first = $this->newFarm([$a['id']], 'Musim Bernomor', '2026-10-20');
        $this->assertSame(1, $this->farmSheet($first['id'])['sequence']);
        // Sheet 1 is already held by the first farm season, so the second one gets a farm-only copy.
        $farm = $this->newFarm([$b['id']], 'Musim Tanpa Nomor', '2026-10-20');

        $this->assertNull($this->farmSheet($farm['id'])['sequence']);

        $list = $this->getJson('/api/v2/season-cost-sheets')->assertOk()->json('data');
        $this->assertNotEmpty($list);
        foreach ($list as $row) {
            $this->assertIsInt($row['sequence']);
        }
        $this->assertSame(1, DB::table('season_cost_sheets')->whereNull('sequence')->count());
    }

    public function test_number_rule_still_locks_a_linked_sheet_while_farm_season_is_open(): void
    {
        $ctx = $this->context($this->account());
        $farmId = DB::table('seasons')->where('id', $ctx['season']['id'])->value('farm_season_id');
        $this->sheet();
        $sheet = $this->farmSheet($farmId);
        $this->assertSame(1, $sheet['sequence']);
        $this->assertFalse($sheet['locked']);
        // Another active greenhouse's season with the same number is closed; the farm season itself stays open.
        $other = $this->createMaster('greenhouses', ['name' => 'GH Lain']);
        $this->newFarm([$other['id']], 'Musim Lain', '2026-10-21');
        DB::table('seasons')->where('greenhouse_id', $other['id'])->update(['sequence' => $sheet['sequence'], 'status' => 'closed']);

        $this->assertTrue($this->farmSheet($farmId)['locked']);
        $this->save($sheet, $this->lines($sheet))->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Ada greenhouse yang sudah menutup musim ini. Buka kembali musimnya sebelum mengubah biaya standar.');
    }

    public function test_closed_farm_season_uses_its_own_lock_message(): void
    {
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH A']);
        $farm = $this->newFarm([$a['id']], 'Musim Tutup', '2026-10-20');
        $sheet = $this->farmSheet($farm['id']);
        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $farm['id'], $farm['version']))->assertOk();
        // The farm season holds sheet 1; a closed farm season names itself in the message, before the numbered rule.
        $this->assertSame($farm['id'], $sheet['farm_season_id']);

        $this->save($sheet, $this->lines($sheet))->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Musim ini sudah ditutup. Buka kembali musim untuk mengubah biaya standar.');
    }

    public function test_sequence_and_farm_season_id_together_are_rejected(): void
    {
        $this->asUser($this->account());
        $this->getJson('/api/v2/season-cost-sheets?sequence=1&farm_season_id='.Str::uuid())->assertUnprocessable();
    }

    public function test_recorded_depreciation_on_depreciation_line(): void
    {
        $this->asUser($this->account());
        $ids = array_map(fn ($name) => $this->createMaster('greenhouses', ['name' => $name])['id'], ['GH A', 'GH B']);
        $farm = $this->newFarm($ids, 'Musim Penyusutan', '2026-10-20');
        $today = \Carbon\CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d');
        foreach ($ids as $id) {
            $this->postJson('/api/v2/assets', $this->operation('asset', ['greenhouse_id' => $id, 'name' => 'Mesin diesel', 'cost' => '1000000',
                'residual' => '200000', 'life_years' => 2, 'paid_at' => $today.'T00:00:00+07:00', 'notes' => '']))->assertCreated();
        }
        $this->assertSame(['lines' => [], 'other' => null], $this->farmSheet($farm['id'])['recorded']);

        $version = (int) DB::table('farm_seasons')->where('id', $farm['id'])->value('version');
        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $farm['id'], $version))->assertOk();

        $sheet = $this->farmSheet($farm['id']);
        $depreciation = collect($sheet['lines'])->firstWhere('name', 'Biaya penyusutan')['id'];
        $this->assertSame([$depreciation => '100000.00'], $sheet['recorded']['lines']);
        $this->assertNull($sheet['recorded']['other']);
    }

    public function test_sheet_shows_recorded_average_per_greenhouse(): void
    {
        $this->asUser($this->account());
        $ids = array_map(fn ($name) => $this->createMaster('greenhouses', ['name' => $name])['id'], ['GH A', 'GH B']);
        $farm = $this->newFarm($ids, 'Musim Tercatat', '2026-10-20');
        $before = $this->farmSheet($farm['id']);
        $this->assertSame(['lines' => [], 'other' => null], $before['recorded']);
        $line = fn (string $name) => collect($before['lines'])->firstWhere('name', $name)['id'];
        $paidAt = \Carbon\CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T10:00:00+07:00';

        $spend = function (array $payload, ?array $letters = null) use ($ids, $paidAt) {
            $op = $this->operation('expense', ['greenhouse_id' => $ids[0], 'paid_at' => $paidAt, 'notes' => '', ...$payload]);
            if ($letters) {
                $op['payload']['entry_batch_id'] = (string) Str::uuid();
                $op['payload']['split'] = array_map(fn ($i) => ['greenhouse_id' => $ids[$i], 'expense_id' => $i === 0 ? $op['entity_id'] : (string) Str::uuid()], $letters);
            }
            $this->postJson('/api/v2/expenses', $op)->assertCreated();
        };
        $sorted = function (array $map) { ksort($map); return $map; };
        $spend(['cost_line_id' => $line('Benih'), 'amount' => '300000']);
        $spend(['cost_line_id' => $line('Tenaga kerja'), 'amount' => '100000'], [0, 1]);
        $spend(['cost_line_name' => 'Lainnya', 'cost_class' => 'VC', 'amount' => '1000']);

        $after = $this->farmSheet($farm['id']);
        $this->assertSame($sorted([$line('Benih') => '150000.00', $line('Tenaga kerja') => '50000.00']), $sorted($after['recorded']['lines']));
        $this->assertSame('500.00', $after['recorded']['other']);
        $unchanged = fn (array $sheet) => array_diff_key($sheet, ['recorded' => 1]);
        $this->assertSame($unchanged($before), $unchanged($after));
        $this->assertSame($after['recorded'], $this->getJson('/api/v2/season-cost-sheets/'.$after['id'])->assertOk()->json('data.recorded'));

        // Running farm season: an inactive greenhouse neither divides nor contributes (GH B's half of Tenaga kerja drops out).
        DB::table('greenhouses')->where('id', $ids[1])->update(['active' => false]);
        $solo = $this->farmSheet($farm['id'])['recorded'];
        $this->assertSame($sorted([$line('Benih') => '300000.00', $line('Tenaga kerja') => '50000.00']), $sorted($solo['lines']));
        $this->assertSame('1000.00', $solo['other']);
    }
    public function test_recorded_spend_on_a_removed_line_counts_as_other(): void
    {
        $this->asUser($this->account());
        $gh = $this->createMaster('greenhouses', ['name' => 'GH A'])['id'];
        $farm = $this->newFarm([$gh], 'Musim Baris Hilang', '2026-10-20');
        $sheet = $this->farmSheet($farm['id']);
        $tali = (string) Str::uuid();
        $this->save($sheet, [...$this->lines($sheet), ['id' => $tali, 'name' => 'Tali', 'cost_class' => 'VC', 'amount' => '0', 'is_required' => false]])->assertOk();
        $paidAt = \Carbon\CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T10:00:00+07:00';
        foreach ([['cost_line_id' => $tali, 'amount' => '2000'], ['cost_line_name' => 'Plastik', 'cost_class' => 'VC', 'amount' => '1000']] as $payload) {
            $this->postJson('/api/v2/expenses', $this->operation('expense', ['greenhouse_id' => $gh, 'paid_at' => $paidAt, 'notes' => '', ...$payload]))->assertCreated();
        }
        $this->assertSame([$tali => '2000.00'], $this->farmSheet($farm['id'])['recorded']['lines']);

        // Tali leaves the sheet: its spend is still shown, under Lainnya, so the recorded total does not drop.
        $sheet = $this->farmSheet($farm['id']);
        $this->save($sheet, array_values(array_filter($this->lines($sheet), fn ($line) => $line['id'] !== $tali)))->assertOk();
        $after = $this->farmSheet($farm['id']);
        $this->assertNotContains($tali, array_column($after['lines'], 'id'));
        $this->assertSame([], $after['recorded']['lines']);
        $this->assertSame('3000.00', $after['recorded']['other']);
    }
}
