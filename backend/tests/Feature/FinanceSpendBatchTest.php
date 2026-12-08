<?php

namespace Tests\Feature;

use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceSpendBatchTest extends FinanceTestCase
{
    /** Three greenhouses created B, A, C in one running farm season; returns them keyed by letter, the farm id and the Benih line id. */
    private function farm(): array
    {
        $this->asUser($this->account());
        $gh = [];
        foreach (['B', 'A', 'C'] as $letter) {
            $gh[$letter] = $this->createMaster('greenhouses', ['name' => 'GH '.$letter])['id'];
        }
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Batch', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => array_values($gh)]))->assertCreated()->json('data.id');
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm)->assertOk()->json('data.0');

        return ['gh' => $gh, 'farm' => $farm, 'benih' => collect($sheet['lines'])->firstWhere('name', 'Benih')['id']];
    }

    /** A batch operation whose main entity is greenhouse A; split lists the given greenhouses with fresh ids. */
    private function batch(array $f, ?array $letters = null, string $amount = '100000'): array
    {
        $op = $this->operation('expense', ['greenhouse_id' => $f['gh']['A'], 'cost_line_id' => $f['benih'], 'amount' => $amount,
            'paid_at' => CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T10:00:00+07:00', 'notes' => '',
            'entry_batch_id' => (string) Str::uuid()]);
        $op['payload']['split'] = array_map(fn ($letter) => ['greenhouse_id' => $f['gh'][$letter] ?? $letter,
            'expense_id' => $letter === 'A' ? $op['entity_id'] : (string) Str::uuid()], $letters ?? ['C', 'A', 'B']);

        return $op;
    }

    private function assertNothingSaved(): void
    {
        $this->assertSame(0, DB::table('expenses')->count());
        $this->assertSame(0, DB::table('cost_allocations')->count());
        $this->assertSame(0, DB::table('sync_operations')->where('entity_type', 'expense')->count());
    }

    public function test_batch_creates_one_payment_per_greenhouse_with_same_batch_id(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);

        $data = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json('data');

        $this->assertSame($op['entity_id'], $data['id']);
        $this->assertSame('33333.33', $data['amount']);
        $expenses = DB::table('expenses')->get()->keyBy('greenhouse_id');
        $this->assertCount(3, $expenses);
        $this->assertSame(['33333.33', '33333.33', '33333.34'], [$expenses[$f['gh']['A']]->amount, $expenses[$f['gh']['B']]->amount, $expenses[$f['gh']['C']]->amount]);
        $this->assertSame([$op['payload']['entry_batch_id']], $expenses->pluck('entry_batch_id')->unique()->values()->all());
        $this->assertSame('100000.00', DB::table('expenses')->selectRaw('SUM(amount) s')->value('s'));
        $ids = collect($op['payload']['split'])->pluck('expense_id', 'greenhouse_id');
        foreach ($expenses as $gh => $expense) {
            $this->assertSame($ids[$gh], $expense->id);
            $this->assertSame('Benih', $expense->cost_line_name);
            $this->assertSame($f['farm'], $expense->farm_season_id);
            $this->assertSame($expense->amount, $expense->allocated_amount);
            $allocations = DB::table('cost_allocations')->where('expense_id', $expense->id)->get();
            $this->assertCount(1, $allocations);
            $this->assertSame($expense->amount, $allocations[0]->amount);
            $this->assertSame('auto', $allocations[0]->origin);
            $this->assertSame('Otomatis: Benih', $allocations[0]->allocation_basis);
            $this->assertSame(DB::table('seasons')->where('greenhouse_id', $gh)->where('farm_season_id', $f['farm'])->value('id'), $allocations[0]->season_id);

            $audits = DB::table('audit_logs')->where('operation_id', $op['operation_id'])->whereIn('entity_id', [$expense->id, $allocations[0]->id])->orderBy('id')->get();
            $this->assertSame(['expense', 'cost_allocation'], $audits->pluck('entity_type')->all());
            foreach (['expense' => $expense->id, 'cost_allocation' => $allocations[0]->id, 'expense_balance' => $expense->balance_id] as $type => $id) {
                $feed = DB::table('change_feed')->where('entity_type', $type)->where('entity_id', $id)->get();
                $this->assertCount(1, $feed, $type);
                $this->assertSame($gh, $feed[0]->greenhouse_id);
                $this->assertSame('manager', $feed[0]->audience);
            }
            $expenseAudit = json_decode($audits[0]->changes, true)['after'];
            $this->assertEquals($expenseAudit, json_decode(DB::table('change_feed')->where('entity_type', 'expense')->where('entity_id', $expense->id)->value('body'), true));
            $this->assertSame($expense->amount, $expenseAudit['amount']);
            $this->assertSame(1, DB::table('entity_identities')->where('entity_id', $expense->id)->where('entity_type', 'expense')->count());
            $this->assertSame(1, DB::table('entity_identities')->where('entity_id', $allocations[0]->id)->where('entity_type', 'cost_allocation')->count());
            $this->assertSame(1, DB::table('entity_identities')->where('entity_id', $expense->balance_id)->where('entity_type', 'expense_balance')->count());
        }
        $this->assertSame(1, DB::table('sync_operations')->where('operation_id', $op['operation_id'])->count());
    }

    public function test_batch_split_gives_leftover_cent_to_last_greenhouse_by_name(): void
    {
        $f = $this->farm();
        // Renaming changes the order: A, C, Z (was B) so the leftover goes to the greenhouse now named last.
        DB::table('greenhouses')->where('id', $f['gh']['B'])->update(['name' => 'GH Z']);
        $this->postJson('/api/v2/expenses', $this->batch($f, ['A', 'B', 'C'], '0.05'))->assertCreated()->assertJsonPath('data.amount', '0.01');

        $amounts = DB::table('expenses')->pluck('amount', 'greenhouse_id');
        $this->assertSame('0.01', $amounts[$f['gh']['A']]);
        $this->assertSame('0.01', $amounts[$f['gh']['C']]);
        $this->assertSame('0.03', $amounts[$f['gh']['B']]);
    }

    public function test_batch_refuses_amount_too_small_to_share(): void
    {
        $f = $this->farm();
        $this->postJson('/api/v2/expenses', $this->batch($f, null, '0.02'))
            ->assertStatus(422)->assertJsonPath('field_errors.amount.0', 'Nominal terlalu kecil untuk dibagi ke semua greenhouse.');
        $this->assertNothingSaved();
    }

    public function test_batch_replay_creates_nothing_twice(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);

        $first = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();
        $audits = DB::table('audit_logs')->count();
        $feed = DB::table('change_feed')->count();
        $second = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();

        $this->assertEquals($first, $second);
        $this->assertSame(3, DB::table('expenses')->count());
        $this->assertSame(3, DB::table('cost_allocations')->count());
        $this->assertSame($audits, DB::table('audit_logs')->count());
        $this->assertSame($feed, DB::table('change_feed')->count());
        $this->assertSame(6, DB::table('audit_logs')->where('operation_id', $op['operation_id'])->count());
    }

    public function test_batch_is_all_or_nothing_when_one_greenhouse_is_closed(): void
    {
        $f = $this->farm();
        DB::table('seasons')->where('greenhouse_id', $f['gh']['C'])->update(['status' => 'closed']);

        $this->postJson('/api/v2/expenses', $this->batch($f))->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->assertNothingSaved();
        $this->assertSame(0, DB::table('entity_identities')->whereIn('entity_type', ['expense', 'expense_balance', 'cost_allocation'])->count());

        DB::table('seasons')->where('greenhouse_id', $f['gh']['C'])->update(['status' => 'open']);
        DB::table('greenhouses')->where('id', $f['gh']['B'])->update(['active' => false]);
        $this->postJson('/api/v2/expenses', $this->batch($f))->assertStatus(422)->assertJsonPath('message', 'Greenhouse tidak aktif.');
        $this->assertNothingSaved();
        $this->assertSame(0, DB::table('entity_identities')->whereIn('entity_type', ['expense', 'expense_balance', 'cost_allocation'])->count());
    }

    public function test_batch_asks_to_reopen_when_main_greenhouse_season_is_closed(): void
    {
        $f = $this->farm();
        DB::table('seasons')->where('greenhouse_id', $f['gh']['A'])->update(['status' => 'closed']);

        $this->postJson('/api/v2/expenses', $this->batch($f))->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Musim ditutup. Buka kembali dengan alasan sebelum mengubah biaya terkait.');
        $this->assertNothingSaved();
    }

    public function test_batch_from_greenhouse_without_any_membership_needs_a_season(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $outsider = $this->createMaster('greenhouses', ['name' => 'GH Luar'])['id'];
        $op['payload']['greenhouse_id'] = $outsider;
        $op['payload']['split'][1] = ['greenhouse_id' => $outsider, 'expense_id' => $op['entity_id']];
        $op['payload']['split'] = array_values(array_filter($op['payload']['split'], fn ($part) => $part['greenhouse_id'] !== $f['gh']['A']));

        $this->postJson('/api/v2/expenses', $op)->assertStatus(422)->assertJsonPath('code', 'no_running_season');
        $this->assertNothingSaved();
    }

    private function cancel(string $id, int $version, array $payload = []): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/expenses/'.$id.'/cancel', $this->operation('expense', $payload, 'cancel', $id, $version));
    }

    private function setActive(string $gh, bool $active): void
    {
        $row = DB::table('greenhouses')->where('id', $gh)->first();
        $this->patchJson('/api/v2/greenhouses/'.$gh, $this->operation('greenhouses',
            ['name' => $row->name, 'active' => $active, 'reason' => null], 'update', $gh, (int) $row->version))->assertOk();
    }

    public function test_whole_batch_cancel_is_all_or_nothing(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        $this->setActive($f['gh']['B'], false);

        $this->cancel($op['entity_id'], 1, ['whole_batch' => true])->assertStatus(422)->assertJsonPath('message', 'Greenhouse GH B tidak aktif.');
        $this->assertSame(['active'], DB::table('expenses')->distinct()->pluck('record_state')->all());
        $this->assertSame(['active'], DB::table('cost_allocations')->distinct()->pluck('record_state')->all());
        $this->assertSame(0, DB::table('audit_logs')->where('action', 'cancel')->count());

        $this->setActive($f['gh']['B'], true);
        $cancel = $this->cancel($op['entity_id'], 1, ['whole_batch' => true])->assertOk()->assertJsonPath('data.record_state', 'cancelled');

        $this->assertSame(['cancelled'], DB::table('expenses')->distinct()->pluck('record_state')->all());
        $this->assertSame(['0.00'], DB::table('expenses')->distinct()->pluck('allocated_amount')->all());
        $this->assertSame(['cancelled'], DB::table('cost_allocations')->distinct()->pluck('record_state')->all());
        $audits = DB::table('audit_logs')->where('operation_id', $cancel->json('operation_id'))->get();
        $this->assertSame(3, $audits->where('entity_type', 'expense')->count());
        $this->assertSame(3, $audits->where('entity_type', 'cost_allocation')->count());
        foreach (DB::table('expenses')->get() as $expense) {
            $feed = DB::table('change_feed')->where('entity_type', 'expense')->where('entity_id', $expense->id)->where('version', 2)->sole();
            $this->assertSame($expense->greenhouse_id, $feed->greenhouse_id);
            $this->assertTrue((bool) $feed->tombstone);
        }
    }

    public function test_whole_batch_cancel_names_greenhouse_with_closed_season(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        DB::table('seasons')->where('greenhouse_id', $f['gh']['C'])->update(['status' => 'closed']);

        $this->cancel($op['entity_id'], 1, ['whole_batch' => true])->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Musim greenhouse GH C ditutup. Buka kembali dengan alasan sebelum mengubah biaya terkait.');
        $this->assertSame(['active'], DB::table('expenses')->distinct()->pluck('record_state')->all());
    }

    public function test_single_row_cancel_in_batch_leaves_siblings(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        $sibling = collect($op['payload']['split'])->firstWhere('greenhouse_id', $f['gh']['B'])['expense_id'];

        $this->cancel($sibling, 1)->assertOk()->assertJsonPath('data.id', $sibling)->assertJsonPath('data.record_state', 'cancelled');

        $states = DB::table('expenses')->pluck('record_state', 'id');
        $this->assertSame('cancelled', $states[$sibling]);
        $this->assertSame(2, $states->filter(fn ($s) => $s === 'active')->count());
        $this->assertSame(2, DB::table('cost_allocations')->where('record_state', 'active')->count());
        // The rest of the batch can still be cancelled together; the row already cancelled is left alone.
        $this->cancel($op['entity_id'], 1, ['whole_batch' => true])->assertOk();
        $this->assertSame(0, DB::table('expenses')->where('record_state', 'active')->count());
        $this->assertEquals(2, DB::table('expenses')->where('id', $sibling)->value('version'));
    }

    public function test_correction_of_one_batch_row_changes_only_that_row(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        $payload = array_diff_key($op['payload'], ['entry_batch_id' => 1, 'split' => 1]);

        $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense', [...$payload, 'amount' => '50000'], 'update', $op['entity_id'], 1))
            ->assertOk()->assertJsonPath('data.amount', '50000.00');
        $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense', [...$payload, 'amount' => '1', 'entry_batch_id' => $op['payload']['entry_batch_id']], 'update', $op['entity_id'], 2))
            ->assertStatus(422)->assertJsonValidationErrors(['operation.payload.entry_batch_id'], 'field_errors');

        $amounts = DB::table('expenses')->pluck('amount', 'greenhouse_id');
        $this->assertSame(['50000.00', '33333.33', '33333.34'], [$amounts[$f['gh']['A']], $amounts[$f['gh']['B']], $amounts[$f['gh']['C']]]);
        $this->assertSame('50000.00', DB::table('cost_allocations')->where('expense_id', $op['entity_id'])->value('amount'));
    }

    public function test_batch_rejects_stale_member_list(): void
    {
        $f = $this->farm();
        $this->postJson('/api/v2/expenses', $this->batch($f, ['A', 'B']))
            ->assertStatus(422)->assertJsonPath('message', 'Daftar greenhouse musim berubah. Muat ulang form.');
        $this->assertNothingSaved();

        $outsider = $this->createMaster('greenhouses', ['name' => 'GH Luar'])['id'];
        $this->postJson('/api/v2/expenses', $this->batch($f, ['A', 'B', 'C', $outsider]))
            ->assertStatus(422)->assertJsonPath('message', 'Daftar greenhouse musim berubah. Muat ulang form.');
        $this->assertNothingSaved();
    }

    public function test_batch_rejects_split_without_main_entity_or_batch_id(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        $op['payload']['split'] = array_map(fn ($row) => [...$row, 'expense_id' => (string) Str::uuid()], $op['payload']['split']);
        $this->postJson('/api/v2/expenses', $op)->assertStatus(422)->assertJsonValidationErrors(['split'], 'field_errors');
        $this->assertNothingSaved();

        $op = $this->batch($f);
        // The main entity id paired with another greenhouse.
        $op['payload']['split'][0]['expense_id'] = $op['entity_id'];
        $op['payload']['split'][1]['expense_id'] = (string) Str::uuid();
        $this->postJson('/api/v2/expenses', $op)->assertStatus(422)->assertJsonValidationErrors(['split'], 'field_errors');
        $this->assertNothingSaved();

        $op = $this->batch($f);
        unset($op['payload']['entry_batch_id']);
        $this->postJson('/api/v2/expenses', $op)->assertStatus(422)->assertJsonValidationErrors(['entry_batch_id'], 'field_errors');
        $this->assertNothingSaved();
    }

    public function test_batch_id_only_with_split(): void
    {
        $f = $this->farm();
        $op = $this->batch($f);
        unset($op['payload']['split']);
        $this->postJson('/api/v2/expenses', $op)->assertStatus(422)
            ->assertJsonPath('field_errors.entry_batch_id.0', 'ID batch hanya untuk belanja beberapa greenhouse.');
        $this->assertNothingSaved();
    }

    public function test_batch_id_already_used_is_refused_but_replay_succeeds(): void
    {
        $f = $this->farm();
        $first = $this->batch($f);
        $this->postJson('/api/v2/expenses', $first)->assertCreated();
        $this->postJson('/api/v2/expenses', $first)->assertCreated();

        $reused = $this->batch($f);
        $reused['payload']['entry_batch_id'] = $first['payload']['entry_batch_id'];
        $this->postJson('/api/v2/expenses', $reused)->assertStatus(422)
            ->assertJsonPath('field_errors.entry_batch_id.0', 'ID batch ini sudah dipakai belanja lain. Muat ulang form.');
        $this->assertSame(3, DB::table('expenses')->count());
        $this->assertSame(3, DB::table('cost_allocations')->count());
    }

    public function test_legacy_create_rejects_spend_only_fields(): void
    {
        $this->asUser($this->account());
        $gh = $this->createMaster('greenhouses', ['name' => 'GH Lama']);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $gh['id'], 'name' => 'Kategori sintetis']);
        $base = ['greenhouse_id' => $gh['id'], 'category_id' => $category['id'], 'amount' => '100', 'paid_at' => '2026-10-29T00:30:00+07:00',
            'payment_kind' => 'operating', 'notes' => ''];
        $extra = ['split' => [['greenhouse_id' => $gh['id'], 'expense_id' => (string) Str::uuid()], ['greenhouse_id' => (string) Str::uuid(), 'expense_id' => (string) Str::uuid()]],
            'entry_batch_id' => (string) Str::uuid(), 'cost_class' => 'VC'];
        foreach ($extra as $key => $value) {
            $this->postJson('/api/v2/expenses', $this->operation('expense', [...$base, $key => $value]))
                ->assertStatus(422)->assertJsonValidationErrors(['operation.payload.'.$key], 'field_errors');
        }
        $this->assertSame(0, DB::table('expenses')->count());
    }
}
