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
        $audits = DB::table('audit_logs')->where('operation_id', $op['operation_id'])->orderBy('id')->pluck('entity_type')->all();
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

    public function test_variable_cost_accepts_yesterday_and_tomorrow(): void
    {
        $f = $this->spendFarm();
        $line = $this->line($f['sheet'], 'Benih')['id'];
        foreach ([-1, 1] as $offset) {
            $date = CarbonImmutable::now('Asia/Jakarta')->addDays($offset)->format('Y-m-d').'T08:00:00+07:00';
            $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $line, 'paid_at' => $date]))
                ->assertCreated()->assertJsonPath('data.cost_class', 'VC');
        }
    }

    public function test_spend_rejects_future_fixed_cost_mixed_shape_and_bad_other_line(): void
    {
        $f = $this->spendFarm();
        $gh = $f['a']['id'];
        $benih = $this->line($f['sheet'], 'Benih')['id'];
        $tomorrow = CarbonImmutable::now('Asia/Jakarta')->addDay()->format('Y-m-d').'T08:00:00+07:00';
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $gh, 'name' => 'Kategori sintetis']);

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $gh, 'cost_line_name' => 'Sewa', 'cost_class' => 'FC', 'paid_at' => $tomorrow]))
            ->assertStatus(422)->assertJsonValidationErrors(['paid_at'], 'field_errors');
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

    public function test_spend_rejects_inactive_greenhouse(): void
    {
        $f = $this->spendFarm();
        $benih = $this->line($f['sheet'], 'Benih')['id'];
        DB::table('greenhouses')->where('id', $f['b']['id'])->update(['active' => false]);
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_id' => $benih]))
            ->assertStatus(422)->assertJsonPath('message', 'Greenhouse tidak aktif.');
        $this->assertSame(0, DB::table('expenses')->count());
    }

    public function test_spend_replay_returns_same_receipt_without_second_allocation(): void
    {
        $f = $this->spendFarm();
        // A single-greenhouse spend has no batch id (review akhir F2: entry_batch_id only with split).
        $op = $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id']]);

        $first = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();
        $second = $this->postJson('/api/v2/expenses', $op)->assertCreated()->json();

        $this->assertEquals($first, $second);
        $this->assertNull($first['data']['entry_batch_id']);
        $this->assertSame(1, DB::table('cost_allocations')->count());
        $this->assertSame(1, DB::table('audit_logs')->where('entity_type', 'cost_allocation')->count());
    }

    /** Revisi 11 Des 2026: spend leaves the sheet alone; VC spend (not FC spend) is the greenhouse's VC in farm finance. */
    public function test_spend_keeps_the_sheet_and_only_vc_spend_moves_farm_finance(): void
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
        $after = $overview();
        $this->assertSame($overviewBefore['selected']['sales'], $after['selected']['sales']);
        $this->assertSame(['fc' => '600000.00', 'vc' => '250000.00', 'tc' => '850000.00'], $after['selected']['cost_sheet']['farm']);
        $this->assertSame([['GH Belanja A', '250000.00', '550000.00'], ['GH Belanja B', '0.00', '300000.00']],
            array_map(fn ($g) => [$g['name'], $g['vc'], $g['tc']], $after['selected']['cost_sheet']['greenhouses']));
    }

    /** Records a spend in GH A on the Benih line and returns its operation. */
    private function recorded(array $f, array $payload = []): array
    {
        $op = $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id'], ...$payload]);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();

        return $op;
    }

    private function correct(array $op, array $payload, int $version = 1): \Illuminate\Testing\TestResponse
    {
        $p = array_diff_key($op['payload'], ['entry_batch_id' => 1]);

        return $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense', [...$p, ...$payload], 'update', $op['entity_id'], $version));
    }

    private function cancelSpend(string $id, int $version, array $payload = []): \Illuminate\Testing\TestResponse
    {
        return $this->postJson('/api/v2/expenses/'.$id.'/cancel', $this->operation('expense', $payload, 'cancel', $id, $version));
    }

    private function farmAction(string $farm, string $action, array $payload): void
    {
        $this->postJson('/api/v2/farm-seasons/'.$farm.'/'.$action,
            $this->operation('farm_season', $payload, $action, $farm, (int) DB::table('farm_seasons')->where('id', $farm)->value('version')))->assertOk();
    }

    public function test_spend_correction_updates_payment_and_auto_allocation_together(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $nutrisi = $this->line($f['sheet'], 'Nutrisi AB Mix');

        $patch = $this->correct($op, ['amount' => '300000', 'cost_line_id' => $nutrisi['id'], 'notes' => 'Salah baris']);

        $patch->assertOk()->assertJsonPath('data.amount', '300000.00')->assertJsonPath('data.cost_line_name', 'Nutrisi AB Mix')
            ->assertJsonPath('data.cost_class', $nutrisi['cost_class'])->assertJsonPath('data.version', 2);
        $expense = DB::table('expenses')->sole();
        $this->assertSame('300000.00', $expense->allocated_amount);
        $this->assertSame($nutrisi['id'], $expense->cost_line_id);
        $allocation = DB::table('cost_allocations')->sole();
        $this->assertSame('300000.00', $allocation->amount);
        $this->assertSame('Otomatis: Nutrisi AB Mix', $allocation->allocation_basis);
        $this->assertSame($nutrisi['cost_class'], $allocation->cost_class);
        $this->assertSame('active', $allocation->record_state);
        $this->assertEquals(2, $allocation->version);
        $operation = $patch->json('operation_id');
        $audit = DB::table('audit_logs')->where('operation_id', $operation)->where('entity_type', 'cost_allocation')->sole();
        $this->assertEquals(2, $audit->version);
        $this->assertSame('update', $audit->action);
        $changes = json_decode($audit->changes, true);
        $this->assertSame('250000.00', $changes['before']['amount']);
        $this->assertSame('300000.00', $changes['after']['amount']);
        $feed = DB::table('change_feed')->where('entity_type', 'cost_allocation')->where('version', 2)->sole();
        $this->assertSame($f['a']['id'], $feed->greenhouse_id);
        $this->assertSame($changes['after'], json_decode($feed->body, true));
        $this->assertSame(2, DB::table('change_feed')->where('entity_type', 'expense_balance')->count());
    }

    public function test_correction_keeps_copied_line_after_sheet_line_removed(): void
    {
        $f = $this->spendFarm();
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => $line['amount']], $f['sheet']['lines']);
        $plastik = (string) Str::uuid();
        $this->patchJson('/api/v2/season-cost-sheets/'.$f['sheet']['id'], $this->operation('season_cost_sheet',
            ['lines' => [...$lines, ['id' => $plastik, 'name' => 'Plastik', 'cost_class' => 'FC', 'is_required' => false, 'amount' => '0.00']]],
            'update', $f['sheet']['id'], $f['sheet']['version']))->assertOk();
        $op = $this->recorded($f, ['cost_line_id' => $plastik]);
        $sheet = $this->sheet($f['farm']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();
        $this->assertNotContains('Plastik', array_column($this->sheet($f['farm'])['lines'], 'name'));

        $this->correct($op, ['amount' => '275000'])->assertOk()
            ->assertJsonPath('data.cost_line_name', 'Plastik')->assertJsonPath('data.cost_class', 'FC')->assertJsonPath('data.cost_line_id', $plastik);
        $this->assertSame('Otomatis: Plastik', DB::table('cost_allocations')->value('allocation_basis'));
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $plastik]))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_id.0', 'Pilih biaya dari lembar musim ini.');
    }

    public function test_spend_correction_can_switch_to_typed_line(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $payload = array_diff_key($op['payload'], ['cost_line_id' => 1]);

        $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense',
            [...$payload, 'cost_line_name' => 'Tali', 'cost_class' => 'FC'], 'update', $op['entity_id'], 1))
            ->assertOk()->assertJsonPath('data.cost_line_id', null)->assertJsonPath('data.cost_line_name', 'Tali')->assertJsonPath('data.cost_class', 'FC');
        $allocation = DB::table('cost_allocations')->sole();
        $this->assertSame('FC', $allocation->cost_class);
        $this->assertSame('Otomatis: Tali', $allocation->allocation_basis);
    }

    public function test_spend_correction_keeps_greenhouse_and_positive_amount(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);

        $this->correct($op, ['greenhouse_id' => $f['b']['id']])
            ->assertStatus(422)->assertJsonPath('message', 'Greenhouse tidak dapat dipindah; batalkan lalu catat ulang.');
        $this->correct($op, ['amount' => '0'])->assertStatus(422)->assertJsonPath('field_errors.amount.0', 'Nominal harus lebih dari nol.');
        $this->correct($op, ['cost_line_id' => $this->line($f['sheet'], StandardCostCatalog::REQUIRED[0]['name'])['id']])
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_id.0', 'Biaya penyusutan dicatat lewat aset, bukan belanja.');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_name' => 'Tali', 'cost_class' => 'VC', 'amount' => '0.00']))
            ->assertStatus(422)->assertJsonPath('field_errors.amount.0', 'Nominal harus lebih dari nol.');
        $this->assertEquals(1, DB::table('expenses')->value('version'));
        $this->assertSame('250000.00', DB::table('cost_allocations')->sole()->amount);
    }

    public function test_spend_cancel_cancels_auto_allocation_first(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);

        $cancel = $this->cancelSpend($op['entity_id'], 1)->assertOk()->assertJsonPath('data.record_state', 'cancelled')->assertJsonPath('data.version', 2);

        $expense = DB::table('expenses')->sole();
        $this->assertSame('cancelled', $expense->record_state);
        $this->assertSame('0.00', $expense->allocated_amount);
        $allocation = DB::table('cost_allocations')->sole();
        $this->assertSame('cancelled', $allocation->record_state);
        $this->assertEquals(2, $allocation->version);
        $audits = DB::table('audit_logs')->where('operation_id', $cancel->json('operation_id'))->orderBy('id')->get();
        $this->assertSame([['expense', 'cancel'], ['cost_allocation', 'cancel']], $audits->map(fn ($a) => [$a->entity_type, $a->action])->all());
        $this->assertTrue((bool) DB::table('change_feed')->where('entity_type', 'cost_allocation')->where('version', 2)->value('tombstone'));
        $this->getJson('/api/v2/expenses/'.$op['entity_id'].'/availability')->assertOk()
            ->assertJsonPath('data.active', false)->assertJsonPath('data.allocated_amount', '0.00');
    }

    public function test_auto_allocation_cannot_be_edited_or_cancelled_directly(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $allocation = DB::table('cost_allocations')->sole();

        $this->patchJson('/api/v2/cost-allocations/'.$allocation->id, $this->operation('cost_allocation', ['expense_id' => $op['entity_id'],
            'season_id' => $allocation->season_id, 'amount' => '100000', 'cost_class' => 'VC', 'allocation_basis' => 'Ubah'], 'update', $allocation->id, 1))
            ->assertStatus(422)->assertJsonPath('message', 'Bagian ini ikut belanjanya. Ubah atau batalkan belanjanya.');
        $this->postJson('/api/v2/cost-allocations/'.$allocation->id.'/cancel', $this->operation('cost_allocation', [], 'cancel', $allocation->id, 1))
            ->assertStatus(422)->assertJsonPath('message', 'Bagian ini ikut belanjanya. Ubah atau batalkan belanjanya.');
        $this->assertSame('active', DB::table('cost_allocations')->value('record_state'));
        $this->assertEquals(1, DB::table('cost_allocations')->value('version'));
    }

    public function test_manual_allocation_to_spend_payment_is_rejected(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $season = DB::table('cost_allocations')->value('season_id');

        $this->postJson('/api/v2/cost-allocations', $this->operation('cost_allocation', ['expense_id' => $op['entity_id'],
            'season_id' => $season, 'amount' => '1', 'cost_class' => 'VC', 'allocation_basis' => 'Manual']))
            ->assertStatus(422)->assertJsonPath('message', 'Belanja ini sudah masuk ke musimnya.');
        $this->assertSame(1, DB::table('cost_allocations')->count());
    }

    public function test_spend_correction_rejected_while_season_closed_and_allowed_after_reopen(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $this->farmAction($f['farm'], 'close', ['notes' => null]);

        $this->correct($op, ['amount' => '300000'])->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Musim ditutup. Buka kembali dengan alasan sebelum mengubah biaya terkait.');
        $this->cancelSpend($op['entity_id'], 1)->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_name' => 'Tali', 'cost_class' => 'VC']))
            ->assertStatus(409)->assertJsonPath('code', 'season_closed')
            ->assertJsonPath('message', 'Musim ditutup. Buka kembali dengan alasan sebelum mengubah biaya terkait.');
        $this->assertSame('250000.00', DB::table('expenses')->sole()->amount);

        $this->farmAction($f['farm'], 'reopen', ['reason' => 'Koreksi belanja']);
        $this->correct($op, ['amount' => '300000'])->assertOk()->assertJsonPath('data.amount', '300000.00');
        $this->assertSame('300000.00', DB::table('cost_allocations')->sole()->amount);
    }

    public function test_spend_in_greenhouse_with_closed_member_season_asks_to_reopen(): void
    {
        $f = $this->spendFarm();
        DB::table('seasons')->where('greenhouse_id', $f['a']['id'])->update(['status' => 'closed']);

        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_name' => 'Tali', 'cost_class' => 'VC']))
            ->assertStatus(409)->assertJsonPath('code', 'season_closed');
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_name' => 'Tali', 'cost_class' => 'VC']))
            ->assertCreated();
    }

    public function test_legacy_payment_refuses_spend_keys(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);
        $category = $this->createMaster('expense_categories', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Kategori sintetis']);
        $payload = ['greenhouse_id' => $ctx['gh']['id'], 'category_id' => $category['id'], 'amount' => '100',
            'paid_at' => '2026-10-29T00:30:00+07:00', 'payment_kind' => 'operating', 'notes' => ''];
        $op = $this->operation('expense', $payload);
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        $id = $op['entity_id'];

        foreach ([['cost_class' => 'VC'], ['cost_line_name' => 'Tali'], ['cost_line_id' => (string) Str::uuid()],
            ['cost_line_name' => 'Tali', 'cost_class' => 'VC', 'category_id' => null, 'payment_kind' => null]] as $extra) {
            $body = array_filter([...$payload, ...$extra], fn ($v) => $v !== null);
            $this->patchJson('/api/v2/expenses/'.$id, $this->operation('expense', $body, 'update', $id, 1))
                ->assertStatus(422)->assertJsonPath('message', 'Pembayaran lama tetap memakai kategori.');
        }
        $this->cancelSpend($id, 1, ['whole_batch' => true])->assertStatus(422)->assertJsonPath('message', 'Pembayaran lama tetap memakai kategori.');
        $this->assertEquals(1, DB::table('expenses')->value('version'));
        $this->patchJson('/api/v2/expenses/'.$id, $this->operation('expense', [...$payload, 'amount' => '120'], 'update', $id, 1))->assertOk();
        $this->cancelSpend($id, 2)->assertOk()->assertJsonPath('data.record_state', 'cancelled');
    }

    public function test_spend_correction_with_class_but_no_line_is_refused(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $payload = array_diff_key($op['payload'], ['cost_line_id' => 1]);

        $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense', [...$payload, 'cost_class' => 'FC'], 'update', $op['entity_id'], 1))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_name.0', 'Ketik nama biaya.');
        $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $this->operation('expense', $payload, 'update', $op['entity_id'], 1))
            ->assertStatus(422)->assertJsonPath('field_errors.cost_line_name.0', 'Ketik nama biaya.')
            ->assertJsonPath('field_errors.cost_class.0', 'Pilih biaya tetap atau biaya variabel.');
        // A create with only cost_class is an old-shape payload: FC/VC without a line is refused there.
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_class' => 'FC']))
            ->assertStatus(422)->assertJsonValidationErrors(['operation.payload.cost_class'], 'field_errors');
        $this->assertEquals(1, DB::table('expenses')->value('version'));
    }

    public function test_spend_update_and_cancel_replay_return_same_receipt(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $update = $this->operation('expense', [...array_diff_key($op['payload'], ['entry_batch_id' => 1]), 'amount' => '300000'], 'update', $op['entity_id'], 1);

        $first = $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $update)->assertOk()->json();
        $audits = DB::table('audit_logs')->count();
        $this->assertEquals($first, $this->patchJson('/api/v2/expenses/'.$op['entity_id'], $update)->assertOk()->json());
        $this->assertEquals(2, DB::table('cost_allocations')->value('version'));
        $this->assertSame($audits, DB::table('audit_logs')->count());

        $cancel = $this->operation('expense', [], 'cancel', $op['entity_id'], 2);
        $first = $this->postJson('/api/v2/expenses/'.$op['entity_id'].'/cancel', $cancel)->assertOk()->json();
        $audits = DB::table('audit_logs')->count();
        $this->assertEquals($first, $this->postJson('/api/v2/expenses/'.$op['entity_id'].'/cancel', $cancel)->assertOk()->json());
        $this->assertEquals(3, DB::table('cost_allocations')->value('version'));
        $this->assertSame($audits, DB::table('audit_logs')->count());
    }

    public function test_spend_correction_with_stale_version_conflicts(): void
    {
        $f = $this->spendFarm();
        $op = $this->recorded($f);
        $this->correct($op, ['amount' => '300000'])->assertOk();

        $this->correct($op, ['amount' => '275000'], 1)->assertStatus(409)->assertJsonPath('code', 'version_conflict');
        $this->assertSame('300000.00', DB::table('cost_allocations')->sole()->amount);
        $this->assertEquals(2, DB::table('cost_allocations')->value('version'));
    }

    private function fillSheet(array $f): void
    {
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'],
            'is_required' => $line['is_required'], 'amount' => '100000.00'], $f['sheet']['lines']);
        $this->patchJson('/api/v2/season-cost-sheets/'.$f['sheet']['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $f['sheet']['id'], $f['sheet']['version']))->assertOk();
    }

    private function recordSpendInBothGreenhouses(array $f): void
    {
        $op = $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id'], 'entry_batch_id' => (string) Str::uuid()]);
        $op['payload']['split'] = [['greenhouse_id' => $f['a']['id'], 'expense_id' => $op['entity_id']], ['greenhouse_id' => $f['b']['id'], 'expense_id' => (string) Str::uuid()]];
        $this->postJson('/api/v2/expenses', $op)->assertCreated();
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['a']['id'], 'cost_line_name' => 'Plastik mulsa', 'cost_class' => 'FC']))->assertCreated();
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id']]))->assertCreated();
    }

    /** Harvests 20 kg in GH A and sells 10 kg at 20.000 (Rp 200.000), paid. */
    private function seedSale(array $f): void
    {
        $season = DB::table('seasons')->where('greenhouse_id', $f['a']['id'])->value('id');
        $variety = $this->createMaster('varieties', ['greenhouse_id' => $f['a']['id'], 'name' => 'Golden'])['id'];
        $group = $this->createMaster('planting_groups', ['season_id' => $season, 'variety_id' => $variety,
            'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25'])['id'];
        $item = (string) Str::uuid();
        $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group, 'occurred_at' => '2026-11-20T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => 10, 'weight_kg' => '20']]]))->assertCreated();
        $line = ['id' => (string) Str::uuid(), 'planting_group_id' => $group, 'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
            'quantity_kg' => '10', 'fruit_count' => null, 'price_per_kg' => '20000', 'buyer_grade' => null];
        $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $f['farm'], 'paid_at' => '2026-11-20T10:00:00+07:00', 'payment_status' => 'paid',
            'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => [$line]]))->assertCreated();
    }

    public function test_season_report_preview_reads_spend_sources(): void
    {
        $f = $this->spendFarm();
        $this->fillSheet($f);
        $this->seedSale($f);
        $season = DB::table('seasons')->where('greenhouse_id', $f['a']['id'])->value('id');
        $input = ['season_id' => $season, 'coverage' => ['costs' => 'complete', 'sales' => 'complete'], 'known_pending_count' => 0,
            'requested_state' => 'provisional', 'review_note' => 'Tinjauan sintetis'];
        $totals = fn (array $p) => [$p['metrics']['FC']['value'], $p['metrics']['VC']['value'], $p['metrics']['TC']['value'], $p['metrics']['TR']['value']];
        $before = $this->postJson('/api/v2/season-reports/preview', $input)->assertOk()->json();
        $this->assertSame('200000.00', $before['metrics']['TR']['value']);

        $this->recordSpendInBothGreenhouses($f);

        $after = $this->postJson('/api/v2/season-reports/preview', $input)->assertOk()->json();
        $this->assertSame($totals($before), $totals($after));
        $this->assertNotSame($before['sources_hash'], $after['sources_hash']);
        $sources = $this->getJson('/api/v2/season-reports/preview/sources?'.http_build_query(['season_id' => $season, 'sources_hash' => $after['sources_hash'], 'limit' => 100]))
            ->assertOk()->json('data');
        $allocationIds = DB::table('cost_allocations')->where('season_id', $season)->where('origin', 'auto')->pluck('id')->all();
        $this->assertNotEmpty($allocationIds);
        $kinds = collect($sources)->groupBy('kind');
        $this->assertEqualsCanonicalizing($allocationIds, $kinds->get('cost_allocation', collect())->pluck('id')->all());
        $expenseIds = DB::table('cost_allocations')->whereIn('id', $allocationIds)->pluck('expense_id')->all();
        $this->assertEqualsCanonicalizing($expenseIds, $kinds->get('expense', collect())->pluck('id')->all());
    }

    /** Revisi 11 Des 2026: the frozen copy keeps Keuangan as it stood at closing, VC spend included. */
    public function test_farm_season_archive_matches_keuangan_with_vc_spend(): void
    {
        $f = $this->spendFarm();
        $this->fillSheet($f);
        $this->seedSale($f);
        $view = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$f['farm'])->assertOk()->json('data.selected');
        $this->recordSpendInBothGreenhouses($f);
        $before = $view();
        $this->assertSame('200000.00', $before['sales']['amount']);
        $this->assertSame(['125000.00', '375000.00'], array_column($before['cost_sheet']['greenhouses'], 'vc'));

        $closed = $this->postJson('/api/v2/farm-seasons/'.$f['farm'].'/close', $this->operation('farm_season', ['notes' => 'Selesai'], 'close', $f['farm'],
            (int) DB::table('farm_seasons')->where('id', $f['farm'])->value('version')))->assertOk()->json('data');

        $archive = DB::table('farm_season_archives')->where('farm_season_id', $f['farm'])->sole();
        $finance = json_decode($archive->snapshot, true)['finance'];
        $this->assertSame($closed['version'], (int) $archive->closed_version);
        $strip = fn (array $x) => array_diff_key($x, ['date_range' => 1, 'weekly' => 1, 'farm_season_id' => 1]);
        $this->assertEquals($strip($before), $strip($finance));
        $this->assertNotNull($before['cost_sheet']['farm']['tc']);
        $this->assertEquals($before['cost_sheet']['per_greenhouse'], $finance['cost_sheet']['per_greenhouse']);
        $this->assertEquals($before['cost_sheet']['farm'], $finance['cost_sheet']['farm']);
        $this->assertSame($before['sales']['amount'], $finance['sales']['amount']);
        $this->assertEquals($before['sales'], $finance['sales']);
        $this->assertSame('200000.00', collect($finance['by_greenhouse'])->firstWhere('greenhouse_id', $f['a']['id'])['amount']);
        $this->assertEquals($before['by_greenhouse'], $finance['by_greenhouse']);
    }

    public function test_member_with_spend_cannot_be_removed(): void
    {
        $f = $this->spendFarm();
        $this->postJson('/api/v2/expenses', $this->spend(['greenhouse_id' => $f['b']['id'], 'cost_line_id' => $this->line($f['sheet'], 'Benih')['id']]))->assertCreated();
        $remove = fn (string $gh) => $this->postJson('/api/v2/farm-seasons/'.$f['farm'].'/members/'.$gh.'/remove',
            $this->operation('farm_season', [], 'remove_member', $f['farm'], (int) DB::table('farm_seasons')->where('id', $f['farm'])->value('version')));

        $remove($f['b']['id'])->assertStatus(422)->assertJsonPath('code', 'member_has_records');
        $this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $f['b']['id'])->count());
        $this->assertSame(1, DB::table('cost_allocations')->where('record_state', 'active')->count());

        $remove($f['a']['id'])->assertOk();
        $this->assertSame(0, DB::table('seasons')->where('greenhouse_id', $f['a']['id'])->count());
    }
}
