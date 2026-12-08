<?php

namespace Tests\Feature;

use App\Domain\Finance\StandardCostCatalog;
use App\Domain\Sync\MutationLedger;
use Carbon\CarbonImmutable;
use Illuminate\Database\QueryException;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class FinanceSpendTest extends FinanceTestCase
{
    public function test_migration_27_shapes_expenses_and_allocations(): void
    {
        foreach (['cost_line_id', 'cost_line_name', 'cost_class', 'farm_season_id', 'entry_batch_id'] as $c) {
            $this->assertTrue(Schema::hasColumn('expenses', $c), $c);
        }
        $this->assertTrue(Schema::hasColumn('cost_allocations', 'origin'));
        $nullable = collect(DB::select("SELECT COLUMN_NAME, IS_NULLABLE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME IN ('category_id','category_name','category_version')"))->pluck('IS_NULLABLE')->unique()->all();
        $this->assertSame(['YES'], $nullable);
        $this->assertSame('manual', DB::selectOne("SELECT COLUMN_DEFAULT d FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cost_allocations' AND COLUMN_NAME = 'origin'")->d);

        $name = DB::selectOne("SELECT CHARACTER_MAXIMUM_LENGTH l FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'category_name'");
        $this->assertEquals(150, $name->l);
        $this->assertSame('int unsigned', strtolower(DB::selectOne("SELECT COLUMN_TYPE t FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME = 'category_version'")->t));

        $fks = collect(DB::select("SELECT COLUMN_NAME c, REFERENCED_TABLE_NAME t FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND REFERENCED_TABLE_NAME IS NOT NULL"))->pluck('t', 'c');
        $this->assertSame('expense_categories', $fks['category_id']);
        $this->assertSame('season_cost_lines', $fks['cost_line_id']);
        $this->assertSame('farm_seasons', $fks['farm_season_id']);

        $checks = collect(DB::select("SELECT CONSTRAINT_NAME n FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()"))->pluck('n');
        $this->assertTrue($checks->contains('expense_source_shape'));
        $this->assertTrue($checks->contains('cost_allocation_origin'));
    }

    public function test_ledger_writes_extra_audits_with_the_same_operation(): void
    {
        $manager = $this->account();
        $operation = $this->operation('expense', ['notes' => 'Pembayaran sintetis']);
        $companionId = (string) Str::uuid();

        app(MutationLedger::class)->run($manager, $operation, fn () => null, fn () => [
            'greenhouse_id' => null, 'before' => null,
            'after' => ['id' => $operation['entity_id'], 'version' => 1],
            'audits' => [['entity_type' => 'cost_allocation', 'entity_id' => $companionId, 'action' => 'create',
                'before' => null, 'after' => ['id' => $companionId, 'version' => 1]]],
        ]);

        $rows = DB::table('audit_logs')->where('operation_id', $operation['operation_id'])->orderBy('id')->get();
        $this->assertCount(2, $rows);
        $this->assertSame('expense', $rows[0]->entity_type);
        $this->assertSame('cost_allocation', $rows[1]->entity_type);
        $this->assertSame($companionId, $rows[1]->entity_id);
        $this->assertEquals(1, $rows[1]->version);
        $this->assertSame($rows[0]->actor_id, $rows[1]->actor_id);
        $this->assertEquals($rows[0]->server_at, $rows[1]->server_at);
        $this->assertSame($companionId, json_decode($rows[1]->changes, true)['after']['id']);
    }

    public function test_migration_27_checks_reject_bad_rows(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Kategori sintetis']);
        $expense = $this->operation('expense', ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'], 'amount' => '100',
            'paid_at' => '2026-10-29T00:30:00+07:00', 'payment_kind' => 'operating', 'notes' => 'Pembayaran sintetis']);
        $this->postJson('/api/v2/expenses', $expense)->assertCreated();
        $allocation = $this->operation('cost_allocation', ['expense_id' => $expense['entity_id'], 'season_id' => $ctx['season']['id'], 'amount' => '60',
            'cost_class' => 'VC', 'allocation_basis' => 'Nominal sintetis']);
        $this->postJson('/api/v2/cost-allocations', $allocation)->assertCreated();

        try {
            DB::table('expenses')->where('id', $expense['entity_id'])->update(['cost_line_name' => 'Baris sintetis']);
            $this->fail('expense_source_shape harus menolak kategori dan baris biaya sekaligus');
        } catch (QueryException $e) {
            $this->assertStringContainsString('expense_source_shape', $e->getMessage());
        }
        try {
            DB::table('cost_allocations')->where('id', $allocation['entity_id'])->update(['origin' => 'other']);
            $this->fail('cost_allocation_origin harus menolak nilai lain');
        } catch (QueryException $e) {
            $this->assertStringContainsString('cost_allocation_origin', $e->getMessage());
        }
    }
    /** Two greenhouses in one running farm season; returns the greenhouses, the farm season id and its sheet. */
    private function spendFarm(string $name = 'Musim Belanja'): array
    {
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH Belanja A']);
        $b = $this->createMaster('greenhouses', ['name' => 'GH Belanja B']);
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => $name, 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$a['id'], $b['id']]]))->assertCreated()->json('data.id');

        return ['a' => $a, 'b' => $b, 'farm' => $farm, 'sheet' => $this->sheet($farm)];
    }

    private function sheet(string $farmId): array
    {
        return $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farmId)->assertOk()->json('data.0');
    }

    private function line(array $sheet, string $name): array
    {
        return collect($sheet['lines'])->firstWhere('name', $name);
    }

    private function today(string $time = '10:00:00'): string
    {
        return CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T'.$time.'+07:00';
    }

    private function spend(array $payload): array
    {
        return $this->operation('expense', [...['paid_at' => $this->today(), 'amount' => '250000', 'notes' => ''], ...$payload]);
    }

    public function test_spend_from_sheet_line_creates_payment_and_full_auto_allocation(): void
    {
        $f = $this->spendFarm();
        $op = $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id']]);

        $data = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json('data');

        $this->assertSame('Benih', $data['cost_line_name']);
        $this->assertSame('VC', $data['cost_class']);
        $this->assertSame($f['farm'], $data['farm_season_id']);
        $this->assertNull($data['category_id']);
        $this->assertSame('operating', $data['payment_kind']);
        $season = DB::table('seasons')->where('greenhouse_id', $f['a']['id'])->value('id');
        $allocations = DB::table('cost_allocations')->where('record_state', 'active')->get();
        $this->assertCount(1, $allocations);
        $allocation = $allocations[0];
        $this->assertSame($op['entity_id'], $allocation->expense_id);
        $this->assertSame($season, $allocation->season_id);
        $this->assertSame('250000.00', $allocation->amount);
        $this->assertSame('VC', $allocation->cost_class);
        $this->assertSame('Otomatis: Benih', $allocation->allocation_basis);
        $this->assertSame('auto', $allocation->origin);
        $this->assertSame('250000.00', DB::table('expenses')->where('id', $op['entity_id'])->value('allocated_amount'));
        $audits = DB::table('audit_logs')->where('operation_id', $op['operation_id'])->pluck('entity_type')->all();
        $this->assertSame(['expense', 'cost_allocation'], $audits);
        $audit = json_decode(DB::table('audit_logs')->where('operation_id', $op['operation_id'])->where('entity_type', 'cost_allocation')->value('changes'), true);
        $this->assertSame($allocation->id, $audit['after']['id']);
        $this->assertSame('auto', $audit['after']['origin']);
        foreach (['expense', 'cost_allocation', 'expense_balance'] as $type) {
            $feed = DB::table('change_feed')->where('entity_type', $type)->where('greenhouse_id', $f['a']['id'])->get();
            $this->assertCount(1, $feed, $type);
            $this->assertSame('manager', $feed[0]->audience, $type);
        }
        $this->assertSame($audit['after'], json_decode(DB::table('change_feed')->where('entity_type', 'cost_allocation')->value('body'), true));
        $this->getJson('/api/v2/cost-allocations/'.$allocation->id)->assertOk()->assertJsonPath('origin', 'auto');
    }

    public function test_spend_other_line_uses_typed_name_and_class(): void
    {
        $f = $this->spendFarm();

        $data = $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_name' => ' Plastik mulsa ', 'cost_class' => 'FC']))
            ->assertCreated()->json('data');

        $this->assertSame('Plastik mulsa', $data['cost_line_name']);
        $this->assertNull($data['cost_line_id']);
        $this->assertSame('FC', $data['cost_class']);
        $allocation = DB::table('cost_allocations')->sole();
        $this->assertSame('FC', $allocation->cost_class);
        $this->assertSame('Otomatis: Plastik mulsa', $allocation->allocation_basis);
    }

    public function test_spend_is_rejected_without_running_season(): void
    {
        $this->asUser($this->account());
        $gh = $this->createMaster('greenhouses', ['name' => 'GH tanpa musim']);

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh['id'], 'cost_line_name' => 'Benih', 'cost_class' => 'VC']))
            ->assertStatus(422)->assertJsonPath('code', 'no_running_season')
            ->assertJsonPath('message', 'Greenhouse ini belum punya musim berjalan. Mulai musim dulu.');
        $this->assertSame(0, DB::table('expenses')->count());
    }

    public function test_spend_rejects_line_of_another_farm_season_and_depreciation_line(): void
    {
        $f = $this->spendFarm();
        $c = $this->createMaster('greenhouses', ['name' => 'GH Belanja C']);
        $other = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim lain', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$c['id']]]))->assertCreated()->json('data.id');
        $foreign = $this->line($this->sheet($other), 'Benih');

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $foreign['id']]))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_id.0', 'Pilih biaya dari lembar musim ini.');
        $depreciation = $this->line($f['sheet'], StandardCostCatalog::REQUIRED[0]['name']);
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $depreciation['id']]))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_id.0', 'Biaya penyusutan dicatat lewat aset, bukan belanja.');
        $this->assertSame(0, DB::table('expenses')->count());
    }

    public function test_spend_rejects_future_date_mixed_shape_and_bad_other_line(): void
    {
        $f = $this->spendFarm();
        $gh = $f['a']['id'];
        $benih = $this->line($f['sheet'], 'Benih')['id'];
        $tomorrow = CarbonImmutable::now('Asia/Jakarta')->addDay()->format('Y-m-d').'T08:00:00+07:00';
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $gh, 'name' => 'Kategori sintetis']);

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_id' => $benih, 'paid_at' => $tomorrow]))
            ->assertStatus(422)->assertJsonValidationErrors(['operation.payload.paid_at'], 'field_errors');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_id' => $benih, 'category_id' => $category['id']]))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_id.0', 'Pilih salah satu: biaya dari lembar atau kategori lama.');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_name' => '   ', 'cost_class' => 'VC']))
            ->assertStatus(422)->assertJsonPath('field_errors', ['operation.payload.cost_line_name' => ['Nama biaya wajib diisi.']]);
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_name' => str_repeat('a', 151), 'cost_class' => 'VC']))
            ->assertStatus(422)->assertJsonPath('field_errors', ['operation.payload.cost_line_name' => ['Nama biaya maksimal 150 karakter.']]);
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_name' => 'Plastik']))
            ->assertStatus(422)->assertJsonValidationErrors(['cost_class'], 'field_errors');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_id' => $benih, 'payment_kind' => 'asset_acquisition']))
            ->assertStatus(422)->assertJsonValidationErrors(['payment_kind'], 'field_errors');
        $this->postJson('/api/v2/expenses', $this->operation('expense', ['greenhouse_id' => $gh, 'paid_at' => $this->today(), 'amount' => '1', 'notes' => '']))
            ->assertStatus(422)->assertJsonValidationErrors(['operation.payload.category_id', 'operation.payload.payment_kind'], 'field_errors');
        $this->assertSame(0, DB::table('expenses')->count());
    }

    public function test_spend_rejects_inactive_greenhouse_and_split_for_now(): void
    {
        $f = $this->spendFarm();
        $benih = $this->line($f['sheet'], 'Benih')['id'];
        $split = [['greenhouse_id' => $f['a']['id'], 'expense_id' => (string) Str::uuid()], ['greenhouse_id' => $f['b']['id'], 'expense_id' => (string) Str::uuid()]];
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $benih, 'split' => $split]))
            ->assertStatus(422)->assertJsonPath('message', 'Belanja beberapa greenhouse belum tersedia.');

        DB::table('greenhouses')->where('id', $f['b']['id'])->update(['active' => false]);
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_id' => $benih]))
            ->assertStatus(422)->assertJsonPath('message', 'Greenhouse tidak aktif.');
        $this->assertSame(0, DB::table('expenses')->count());
    }

    public function test_spend_replay_returns_same_receipt_without_second_allocation(): void
    {
        $f = $this->spendFarm();
        $op = $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id'], 'entry_batch_id' => (string) Str::uuid()]);

        $first = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();
        $second = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();

        $this->assertEquals($first, $second);
        $this->assertSame($op['payload']['entry_batch_id'], $first['data']['entry_batch_id']);
        $this->assertSame(1, DB::table('cost_allocations')->count());
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'cost_allocation')->count());
    }

    public function test_spend_does_not_change_standard_cost_or_farm_finance(): void
    {
        $f = $this->spendFarm();
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => '100000.00'], $f['sheet']['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$f['sheet']['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $f['sheet']['id'], $f['sheet']['version']))->assertOk();
        $overview = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$f['farm'])->assertOk()->json('data');
        $sheetBefore = $this->sheet($f['farm']);
        $overviewBefore = $overview();

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($sheetBefore, 'Benih')['id']]))->assertCreated();
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_name' => 'Plastik mulsa', 'cost_class' => 'FC']))->assertCreated();

        $sheetAfter = $this->sheet($f['farm']);
        $this->assertSame($sheetBefore['totals'], $sheetAfter['totals']);
        $this->assertSame($sheetBefore['lines'], $sheetAfter['lines']);
        $this->assertSame($overviewBefore, $overview());
    }
}
