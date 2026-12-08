<?php

namespace App\Domain\Finance;

use App\Domain\Contracts\DomainFailure;
use App\Domain\Identity\EntityIdentity;
use App\Domain\Identity\GreenhouseAccess;
use App\Domain\Sync\MutationLedger;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;

/**
 * Belanja (spec 8 Dec 2026): an operating payment names a line of the farm season's standard cost sheet (or a typed
 * "other" line) instead of an expense category, and the server books it in full to the greenhouse's running member
 * season as one automatic allocation, in the same ledger operation.
 */
final class SpendService
{
    public function __construct(private GreenhouseAccess $access, private MutationLedger $ledger, private ExpenseService $expenses,
        private ExpenseBalance $balance, private CostAllocationService $allocations, private SeasonCostSheetService $sheets) {}

    public static function isSpendPayload(array $payload): bool
    {
        return array_key_exists('cost_line_id', $payload) || array_key_exists('cost_line_name', $payload);
    }

    public static function isSpendRow(string $expenseId): bool
    {
        return DB::table('expenses')->where('id', $expenseId)->whereNotNull('cost_line_name')->exists();
    }

    public function mutate(User $actor, array $op): array
    {
        // Correction and cancellation of spend rows arrive with Task 5; the controller only routes create here.
        abort_unless($op['action'] === 'create', 422, 'Koreksi belanja belum tersedia.');

        return $this->ledger->run($actor, $op, function (User $current) use ($op) {
            $this->access->manager($current);
            $this->access->require($current, $op['payload']['greenhouse_id']);
        }, function (User $current) use ($op) {
            $p = $op['payload'];
            $this->assertShape($p);
            if (DB::table('expenses')->where('id', $op['entity_id'])->exists()) {
                throw new DomainFailure('entity_exists', 'Identitas pengeluaran sudah digunakan.');
            }
            $gh = $p['greenhouse_id'];
            $this->expenses->writableGreenhouse($current, $gh);
            $season = RunningMembership::forGreenhouse($gh, true)
                ?? throw new DomainFailure('no_running_season', 'Greenhouse ini belum punya musim berjalan. Mulai musim dulu.', 422);
            $this->expenses->openSeason($season);
            [$lineId, $name, $class] = $this->line($p, $this->sheets->ensureForFarmSeason($season->farm_season_id, $current));
            $amount = Money::amount($p['amount']);
            $now = now();

            $balanceId = (string) Str::uuid();
            app(EntityIdentity::class)->claim('expense_balance', $balanceId);
            DB::table('expenses')->insert(['id' => $op['entity_id'], 'balance_id' => $balanceId, 'greenhouse_id' => $gh,
                'category_id' => null, 'category_name' => null, 'category_version' => null,
                'cost_line_id' => $lineId, 'cost_line_name' => $name, 'cost_class' => $class, 'farm_season_id' => $season->farm_season_id,
                'entry_batch_id' => $p['entry_batch_id'] ?? null, 'amount' => $amount, 'allocated_amount' => $amount, 'currency' => 'IDR',
                'paid_at' => CarbonImmutable::parse($p['paid_at'])->utc()->format('Y-m-d H:i:s.u'), 'payment_kind' => 'operating',
                'notes' => $p['notes'], 'version' => 1, 'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);

            $allocationId = (string) Str::uuid();
            app(EntityIdentity::class)->claim('cost_allocation', $allocationId);
            DB::table('cost_allocations')->insert(['id' => $allocationId, 'expense_id' => $op['entity_id'], 'season_id' => $season->id,
                'amount' => $amount, 'currency' => 'IDR', 'cost_class' => $class, 'allocation_basis' => 'Otomatis: '.$name,
                'season_name' => $season->name, 'season_version' => $season->version, 'origin' => 'auto', 'version' => 1,
                'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);

            $saved = DB::table('expenses')->where('id', $op['entity_id'])->first();
            $this->balance->publish($saved);
            $allocation = $this->allocations->publicRow(DB::table('cost_allocations')->where('id', $allocationId)->first());

            return ['before' => null, 'after' => $this->expenses->publicRow($saved), 'greenhouse_id' => $gh, 'audience' => 'manager',
                'audits' => [['entity_type' => 'cost_allocation', 'entity_id' => $allocationId, 'action' => 'create', 'before' => null, 'after' => $allocation]],
                'feed' => [['greenhouse_id' => $gh, 'audience' => 'manager', 'entity_type' => 'cost_allocation', 'entity_id' => $allocationId,
                    'version' => $allocation['version'], 'body' => $allocation]]];
        });
    }

    private function assertShape(array $p): void
    {
        if (isset($p['split'])) {
            throw new DomainFailure('split_unavailable', 'Belanja beberapa greenhouse belum tersedia.', 422);
        }
        $errors = [];
        if (array_key_exists('category_id', $p)) {
            $errors['cost_line_id'] = 'Pilih salah satu: biaya dari lembar atau kategori lama.';
        } elseif (array_key_exists('cost_line_id', $p) && (array_key_exists('cost_line_name', $p) || array_key_exists('cost_class', $p))) {
            $errors['cost_line_id'] = 'Pilih biaya dari lembar atau ketik biaya lain, jangan keduanya.';
        } elseif (! array_key_exists('cost_line_id', $p) && ! array_key_exists('cost_class', $p)) {
            $errors['cost_class'] = 'Pilih biaya tetap atau biaya variabel.';
        }
        if (array_key_exists('payment_kind', $p) && $p['payment_kind'] !== 'operating') {
            $errors['payment_kind'] = 'Belanja hanya untuk biaya operasi.';
        }
        if ($errors) {
            throw ValidationException::withMessages($errors);
        }
    }

    /** @return array{0: ?string, 1: string, 2: string} line id (null for an "other" line), copied name, FC/VC */
    private function line(array $p, object $sheet): array
    {
        $depreciation = StandardCostCatalog::REQUIRED[0]['name'];
        if (! array_key_exists('cost_line_id', $p)) {
            $name = trim($p['cost_line_name']);
            if (mb_strtolower($name) === mb_strtolower($depreciation)) {
                throw ValidationException::withMessages(['cost_line_name' => 'Biaya penyusutan dicatat lewat aset, bukan belanja.']);
            }

            return [null, $name, $p['cost_class']];
        }
        $line = DB::table('season_cost_lines')->where('id', $p['cost_line_id'])->where('sheet_id', $sheet->id)->where('active', true)->first()
            ?? throw ValidationException::withMessages(['cost_line_id' => 'Pilih biaya dari lembar musim ini.']);
        if ($line->name === $depreciation) {
            throw ValidationException::withMessages(['cost_line_id' => 'Biaya penyusutan dicatat lewat aset, bukan belanja.']);
        }

        return [$line->id, $line->name, $line->cost_class];
    }
}
