<?php

namespace Tests\Feature;

use Carbon\CarbonImmutable;
use Illuminate\Database\QueryException;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceAssetPurchaseTest extends FinanceTestCase
{
    public function test_migration_28_shapes_and_defaults(): void
    {
        $this->assertTrue(Schema::hasColumn('expenses', 'asset_purchase'));
        $this->assertTrue(Schema::hasColumn('assets', 'entry_batch_id'));
        $this->assertTrue(Schema::hasColumn('assets', 'origin'));
        $this->assertTrue(Schema::hasColumn('depreciation_allocations', 'origin'));

        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Aset sintetis']);
        $payment = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'],
            'amount' => '100.00', 'paid_at' => '2026-10-01T08:00:00+07:00', 'payment_kind' => 'asset_acquisition', 'notes' => 'Fixture']);
        $this->postJson('/api/v2/expenses', $payment)->assertCreated();
        $asset = $this->operation('asset', ['expense_id' => $payment['entity_id'], 'name' => 'Pompa sintetis', 'cost' => '100.00',
            'residual' => '0.00', 'life_years' => 3, 'in_service_date' => '2026-01-01', 'usage_basis' => 'Pemakaian manual sintetis']);
        $this->postJson('/api/v2/assets', $asset)->assertCreated();

        $this->assertEquals(0, DB::table('expenses')->where('id', $payment['entity_id'])->value('asset_purchase'));
        $this->assertSame('manual', DB::table('assets')->where('id', $asset['entity_id'])->value('origin'));
        $this->assertNull(DB::table('assets')->where('id', $asset['entity_id'])->value('entry_batch_id'));

        $rejects = [
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null]),
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null, 'asset_purchase' => 1, 'payment_kind' => 'operating']),
            fn () => DB::table('expenses')->where('id', $payment['entity_id'])->update(['asset_purchase' => 1]),
            fn () => DB::table('assets')->where('id', $asset['entity_id'])->update(['origin' => 'x']),
        ];
        foreach ($rejects as $i => $reject) {
            try {
                $reject();
                $this->fail("CHECK harus menolak perubahan #$i");
            } catch (QueryException $e) {
                $this->assertStringContainsString('check', strtolower($e->getMessage()));
            }
        }
        DB::table('expenses')->where('id', $payment['entity_id'])->update(['category_id' => null, 'category_name' => null, 'category_version' => null, 'asset_purchase' => 1]);
        $this->assertEquals(1, DB::table('expenses')->where('id', $payment['entity_id'])->value('asset_purchase'));
    }

    /** Active greenhouses created in the given order; returns name letter => id. */
    private function greenhouses(array $letters = ['B', 'A', 'C']): array
    {
        $this->asUser($this->account());
        $gh = [];
        foreach ($letters as $letter) {
            $gh[$letter] = $this->createMaster('greenhouses', ['name' => $letter])['id'];
        }

        return $gh;
    }

    private function buy(string $greenhouseId, array $payload = []): array
    {
        return $this->operation('asset', [...['greenhouse_id' => $greenhouseId, 'name' => 'Mesin diesel', 'cost' => '1000000',
            'residual' => '200000', 'life_years' => 2, 'paid_at' => CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T10:00:00+07:00',
            'notes' => ''], ...$payload]);
    }

    /** A Semua GH purchase whose main asset is greenhouse A; split names the given letters with fresh asset ids. */
    private function batchBuy(array $gh, ?array $letters = null, array $payload = []): array
    {
        $op = $this->buy($gh['A'], [...$payload, 'entry_batch_id' => (string) Str::uuid()]);
        $op['payload']['split'] = array_map(fn ($letter) => ['greenhouse_id' => $gh[$letter],
            'asset_id' => $letter === 'A' ? $op['entity_id'] : (string) Str::uuid()], $letters ?? array_keys($gh));

        return $op;
    }

    private function assertNothingSaved(): void
    {
        $this->assertSame(0, DB::table('assets')->count());
        $this->assertSame(0, DB::table('expenses')->count());
        $this->assertSame(0, DB::table('sync_operations')->where('entity_type', 'asset')->count());
    }

    public function test_buy_asset_one_greenhouse_creates_payment_and_asset(): void
    {
        $gh = $this->greenhouses(['A']);
        $op = $this->buy($gh['A'], ['paid_at' => '2026-12-01T23:30:00+07:00', 'notes' => 'Nota toko']);

        $data = $this->postJson('/api/v2/assets', $op)->assertCreated()->json('data');

        $this->assertSame($op['entity_id'], $data['id']);
        $this->assertSame('auto', $data['origin']);
        $this->assertSame('2026-12-01', $data['in_service_date']);
        $this->assertSame('1000000.00', $data['cost']);
        $this->assertSame('200000.00', $data['residual']);
        $this->assertSame('Otomatis: dibeli lewat Catat aset', $data['usage_basis']);
        $this->assertNull($data['entry_batch_id']);
        $expense = DB::table('expenses')->where('id', $data['expense_id'])->first();
        $this->assertSame('asset_acquisition', $expense->payment_kind);
        $this->assertNull($expense->category_id);
        $this->assertEquals(1, $expense->asset_purchase);
        $this->assertSame('1000000.00', $expense->amount);
        $this->assertSame('0.00', $expense->allocated_amount);
        $this->assertSame('Nota toko', $expense->notes);
        $this->assertSame($gh['A'], $expense->greenhouse_id);
        $audits = DB::table('audit_logs')->where('operation_id', $op['operation_id'])->orderBy('id')->pluck('entity_type')->all();
        $this->assertSame(['asset', 'expense'], $audits);
        foreach (['asset' => $data['id'], 'expense' => $expense->id, 'expense_balance' => $expense->balance_id] as $type => $id) {
            $feed = DB::table('change_feed')->where('entity_type', $type)->where('entity_id', $id)->get();
            $this->assertCount(1, $feed, $type);
            $this->assertSame('manager', $feed[0]->audience);
        }
    }

    public function test_batch_splits_cost_and_residual_with_leftover_to_last(): void
    {
        $gh = $this->greenhouses();
        $op = $this->batchBuy($gh, null, ['residual' => '100000']);

        $this->postJson('/api/v2/assets', $op)->assertCreated()->assertJsonPath('data.id', $op['entity_id']);

        $assets = DB::table('assets')->get()->keyBy('greenhouse_id');
        $this->assertCount(3, $assets);
        $this->assertSame(['333333.33', '333333.33', '333333.34'], [$assets[$gh['A']]->cost, $assets[$gh['B']]->cost, $assets[$gh['C']]->cost]);
        $this->assertSame(['33333.33', '33333.33', '33333.34'], [$assets[$gh['A']]->residual, $assets[$gh['B']]->residual, $assets[$gh['C']]->residual]);
        $ids = collect($op['payload']['split'])->pluck('asset_id', 'greenhouse_id');
        foreach ($assets as $greenhouse => $asset) {
            $this->assertSame($ids[$greenhouse], $asset->id);
            $this->assertSame($op['payload']['entry_batch_id'], $asset->entry_batch_id);
            $this->assertSame('auto', $asset->origin);
            $this->assertSame('Mesin diesel', $asset->name);
            $expense = DB::table('expenses')->where('id', $asset->expense_id)->first();
            $this->assertSame($asset->cost, $expense->amount);
            $this->assertSame($greenhouse, $expense->greenhouse_id);
            $this->assertSame($op['payload']['entry_batch_id'], $expense->entry_batch_id);
        }
        $this->assertSame(6, DB::table('audit_logs')->where('operation_id', $op['operation_id'])->count());
    }

    public function test_batch_must_name_all_active_greenhouses(): void
    {
        $gh = $this->greenhouses();

        $this->postJson('/api/v2/assets', $this->batchBuy($gh, ['A', 'B']))->assertStatus(422)
            ->assertJsonPath('code', 'members_changed')->assertJsonPath('message', 'Daftar greenhouse berubah. Muat ulang form.');
        $this->assertNothingSaved();
    }

    public function test_batch_all_or_nothing_when_one_greenhouse_inactive(): void
    {
        $gh = $this->greenhouses();
        DB::table('greenhouses')->where('id', $gh['C'])->update(['active' => false]);

        $this->postJson('/api/v2/assets', $this->batchBuy($gh))->assertStatus(422);
        $this->assertNothingSaved();
    }

    public function test_validation(): void
    {
        $gh = $this->greenhouses();
        $tomorrow = CarbonImmutable::now('Asia/Jakarta')->addDay()->format('Y-m-d').'T08:00:00+07:00';
        foreach ([['residual' => '1000000.01'], ['cost' => '0'], ['life_years' => 0], ['life_years' => 101], ['name' => '   '], ['paid_at' => $tomorrow]] as $bad) {
            $this->postJson('/api/v2/assets', $this->buy($gh['A'], $bad))->assertStatus(422);
        }
        $this->postJson('/api/v2/assets', $this->buy($gh['A'], ['residual' => '1000000.01']))->assertStatus(422)
            ->assertJsonValidationErrors(['residual'], 'field_errors');
        // Three cents to three greenhouses: one cent each, while two cents of residual all land on the last one.
        $this->postJson('/api/v2/assets', $this->batchBuy($gh, null, ['cost' => '0.03', 'residual' => '0.02']))->assertStatus(422)
            ->assertJsonValidationErrors(['residual'], 'field_errors');
        $this->postJson('/api/v2/assets', $this->batchBuy($gh, null, ['cost' => '0.02', 'residual' => '0']))->assertStatus(422)
            ->assertJsonValidationErrors(['cost'], 'field_errors');
        // expense_id makes it the old shape, which has no greenhouse_id.
        $this->postJson('/api/v2/assets', $this->buy($gh['A'], ['expense_id' => (string) Str::uuid()]))->assertStatus(422);
        $this->assertNothingSaved();
    }

    public function test_replay_creates_nothing_twice(): void
    {
        $gh = $this->greenhouses(['A']);
        $op = $this->buy($gh['A']);

        $first = $this->postJson('/api/v2/assets', $op)->assertCreated()->json();
        $this->postJson('/api/v2/assets', $op)->assertCreated()->assertExactJson($first);

        $this->assertSame(1, DB::table('assets')->count());
        $this->assertSame(1, DB::table('expenses')->count());
    }

    public function test_old_shape_still_works(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Aset sintetis']);
        $payment = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'],
            'amount' => '100.00', 'paid_at' => '2026-10-01T08:00:00+07:00', 'payment_kind' => 'asset_acquisition', 'notes' => 'Fixture']);
        $this->postJson('/api/v2/expenses', $payment)->assertCreated();

        $this->postJson('/api/v2/assets', $this->operation('asset', ['expense_id' => $payment['entity_id'], 'name' => 'Pompa sintetis', 'cost' => '100.00',
            'residual' => '0.00', 'life_years' => 3, 'in_service_date' => '2026-01-01', 'usage_basis' => 'Pemakaian manual sintetis']))
            ->assertCreated()->assertJsonPath('data.origin', 'manual');
    }
}
