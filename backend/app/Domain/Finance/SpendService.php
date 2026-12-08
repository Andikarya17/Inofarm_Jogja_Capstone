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
            foreach ($op['payload']['split'] ?? [] as $part) {
                $this->access->require($current, $part['greenhouse_id']);
            }
        }, function (User $current) use ($op) {
            $p = $op['payload'];
            $this->assertShape($p, $op['entity_id']);
            $gh = $p['greenhouse_id'];
            // greenhouse id => expense id; a single-greenhouse spend is a batch of one.
            $parts = isset($p['split']) ? array_column($p['split'], 'expense_id', 'greenhouse_id') : [$gh => $op['entity_id']];
            if (DB::table('expenses')->whereIn('id', array_values($parts))->exists()) {
                throw new DomainFailure('entity_exists', 'Identitas pengeluaran sudah digunakan.');
            }
            foreach (array_keys($parts) as $partGh) {
                $this->expenses->writableGreenhouse($current, $partGh);
            }
            $seasons = isset($p['split']) ? $this->batchSeasons($gh, array_keys($parts)) : [$gh => $this->singleSeason($gh)];
            $farmSeasonId = $seasons[$gh]->farm_season_id;
            [$lineId, $name, $class] = $this->line($p, $this->sheets->ensureForFarmSeason($farmSeasonId, $current));
            $shares = SpendSplit::shares(Money::amount($p['amount']), array_keys($seasons));

            // Every validation is done; identities are claimed before the first row is written.
            $ids = [];
            foreach ($parts as $partGh => $expenseId) {
                if ($expenseId !== $op['entity_id']) {
                    app(EntityIdentity::class)->claim('expense', $expenseId);
                }
                $ids[$partGh] = ['expense' => $expenseId, 'balance' => (string) Str::uuid(), 'allocation' => (string) Str::uuid()];
                app(EntityIdentity::class)->claim('expense_balance', $ids[$partGh]['balance']);
                app(EntityIdentity::class)->claim('cost_allocation', $ids[$partGh]['allocation']);
            }

            $now = now();
            $audits = [];
            $feed = [];
            $main = null;
            foreach ($seasons as $partGh => $season) {
                $id = $ids[$partGh];
                DB::table('expenses')->insert(['id' => $id['expense'], 'balance_id' => $id['balance'], 'greenhouse_id' => $partGh,
                    'category_id' => null, 'category_name' => null, 'category_version' => null,
                    'cost_line_id' => $lineId, 'cost_line_name' => $name, 'cost_class' => $class, 'farm_season_id' => $farmSeasonId,
                    'entry_batch_id' => $p['entry_batch_id'] ?? null, 'amount' => $shares[$partGh], 'allocated_amount' => $shares[$partGh], 'currency' => 'IDR',
                    'paid_at' => CarbonImmutable::parse($p['paid_at'])->utc()->format('Y-m-d H:i:s.u'), 'payment_kind' => 'operating',
                    'notes' => $p['notes'], 'version' => 1, 'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);
                DB::table('cost_allocations')->insert(['id' => $id['allocation'], 'expense_id' => $id['expense'], 'season_id' => $season->id,
                    'amount' => $shares[$partGh], 'currency' => 'IDR', 'cost_class' => $class, 'allocation_basis' => 'Otomatis: '.$name,
                    'season_name' => $season->name, 'season_version' => $season->version, 'origin' => 'auto', 'version' => 1,
                    'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);

                $saved = DB::table('expenses')->where('id', $id['expense'])->first();
                $this->balance->publish($saved);
                $expense = $this->expenses->publicRow($saved);
                $allocation = $this->allocations->publicRow(DB::table('cost_allocations')->where('id', $id['allocation'])->first());
                // The ledger writes the main payment's audit and feed row; siblings get theirs here, in greenhouse order.
                if ($id['expense'] === $op['entity_id']) {
                    $main = $expense;
                } else {
                    $audits[] = ['entity_type' => 'expense', 'entity_id' => $id['expense'], 'action' => 'create', 'before' => null, 'after' => $expense];
                    $feed[] = ['greenhouse_id' => $partGh, 'audience' => 'manager', 'entity_type' => 'expense', 'entity_id' => $id['expense'],
                        'version' => $expense['version'], 'body' => $expense];
                }
                $audits[] = ['entity_type' => 'cost_allocation', 'entity_id' => $id['allocation'], 'action' => 'create', 'before' => null, 'after' => $allocation];
                $feed[] = ['greenhouse_id' => $partGh, 'audience' => 'manager', 'entity_type' => 'cost_allocation', 'entity_id' => $id['allocation'],
                    'version' => $allocation['version'], 'body' => $allocation];
            }

            return ['before' => null, 'after' => $main, 'greenhouse_id' => $gh, 'audience' => 'manager', 'audits' => $audits, 'feed' => $feed];
        });
    }

    /** The greenhouse's running member season, locked, or a refusal when it has none. */
    private function singleSeason(string $greenhouseId): object
    {
        $season = RunningMembership::forGreenhouse($greenhouseId, true) ?? throw $this->noRunningSeason();
        $this->expenses->openSeason($season);

        return $season;
    }

    /**
     * Locks the main greenhouse's farm season and all its member seasons, then checks that the split names exactly the
     * active members with an open season.
     *
     * @return array<string, object> greenhouse id => locked member season, in split order (name, then id)
     */
    private function batchSeasons(string $mainGreenhouseId, array $greenhouseIds): array
    {
        $running = RunningMembership::forGreenhouse($mainGreenhouseId) ?? throw $this->noRunningSeason();
        [$farm, $locked] = RunningMembership::lock($running->farm_season_id);
        if ($farm?->status !== 'open') {
            throw $this->noRunningSeason();
        }
        $byGreenhouse = collect($locked)->keyBy('greenhouse_id');
        $stale = fn () => new DomainFailure('members_changed', 'Daftar greenhouse musim berubah. Muat ulang form.', 422);
        foreach ($greenhouseIds as $id) {
            $this->expenses->openSeason($byGreenhouse[$id] ?? throw $stale());
        }
        $members = array_column(RunningMembership::activeMembers($farm->id), 'greenhouse_id');
        $sortedMembers = $members;
        $given = $greenhouseIds;
        sort($sortedMembers);
        sort($given);
        if ($sortedMembers !== $given) {
            throw $stale();
        }
        $ordered = [];
        foreach ($members as $id) {
            $ordered[$id] = $byGreenhouse[$id];
        }

        return $ordered;
    }

    private function noRunningSeason(): DomainFailure
    {
        return new DomainFailure('no_running_season', 'Greenhouse ini belum punya musim berjalan. Mulai musim dulu.', 422);
    }

    private function assertShape(array $p, string $entityId): void
    {
        $errors = [];
        if (isset($p['split'])) {
            $main = array_values(array_filter($p['split'], fn ($part) => $part['expense_id'] === $entityId));
            if (count($main) !== 1 || $main[0]['greenhouse_id'] !== $p['greenhouse_id']) {
                $errors['split'] = 'Daftar greenhouse harus memuat catatan ini untuk greenhouse yang dipilih.';
            }
            if (! isset($p['entry_batch_id'])) {
                $errors['entry_batch_id'] = 'Belanja beberapa greenhouse wajib punya ID batch.';
            }
        }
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
