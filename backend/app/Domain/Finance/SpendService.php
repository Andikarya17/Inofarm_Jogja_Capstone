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
        return $this->ledger->run($actor, $op, function (User $current) use ($op) {
            $this->access->manager($current);
            if ($op['action'] !== 'create') {
                $row = $this->expenses->scope($current)->where('id', $op['entity_id'])->first() ?? abort(404);
                $this->access->require($current, $row->greenhouse_id);
                if ($op['action'] === 'cancel' && $this->wholeBatch($op['payload']) && $row->entry_batch_id !== null) {
                    foreach (DB::table('expenses')->where('entry_batch_id', $row->entry_batch_id)->pluck('greenhouse_id') as $gh) {
                        $this->access->require($current, $gh);
                    }
                }

                return;
            }
            $this->access->require($current, $op['payload']['greenhouse_id']);
            foreach ($op['payload']['split'] ?? [] as $part) {
                $this->access->require($current, $part['greenhouse_id']);
            }
        }, fn (User $current) => match ($op['action']) {
            'create' => $this->create($current, $op),
            'update' => $this->update($current, $op),
            'cancel' => $this->cancel($current, $op),
        });
    }

    private function create(User $current, array $op): array
    {
        $p = $op['payload'];
        $this->assertShape($p, $op['entity_id']);
        $amount = $this->positive($p['amount']);
        $gh = $p['greenhouse_id'];
        // greenhouse id => expense id; a single-greenhouse spend is a batch of one.
        $parts = isset($p['split']) ? array_column($p['split'], 'expense_id', 'greenhouse_id') : [$gh => $op['entity_id']];
        if (DB::table('expenses')->whereIn('id', array_values($parts))->exists()) {
            throw new DomainFailure('entity_exists', 'Identitas pengeluaran sudah digunakan.');
        }
        // A replay never gets here (the ledger answers from its receipt), so a batch id already in use is another spend's.
        if (isset($p['entry_batch_id']) && DB::table('expenses')->where('entry_batch_id', $p['entry_batch_id'])->exists()) {
            throw ValidationException::withMessages(['entry_batch_id' => 'ID batch ini sudah dipakai belanja lain. Muat ulang form.']);
        }
        foreach (array_keys($parts) as $partGh) {
            $this->expenses->writableGreenhouse($current, $partGh);
        }
        $seasons = isset($p['split']) ? $this->batchSeasons($gh, array_keys($parts)) : [$gh => $this->singleSeason($gh)];
        $farmSeasonId = $seasons[$gh]->farm_season_id;
        [$lineId, $name, $class] = $this->line($p, $this->sheets->ensureForFarmSeason($farmSeasonId, $current));
        $this->validateDate($p['paid_at'], $class);
        $shares = SpendSplit::shares($amount, array_keys($seasons));
        if (in_array('0.00', $shares, true)) {
            throw ValidationException::withMessages(['amount' => 'Nominal terlalu kecil untuk dibagi ke semua greenhouse.']);
        }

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

            $expense = $this->published($id['expense']);
            // The ledger writes the main payment's audit and feed row; siblings get theirs here, in greenhouse order.
            if ($id['expense'] === $op['entity_id']) {
                $main = $expense;
            } else {
                $this->companion($audits, $feed, 'expense', $partGh, 'create', null, $expense);
            }
            $allocation = $this->allocations->publicRow(DB::table('cost_allocations')->where('id', $id['allocation'])->first());
            $this->companion($audits, $feed, 'cost_allocation', $partGh, 'create', null, $allocation);
        }

        return ['before' => null, 'after' => $main, 'greenhouse_id' => $gh, 'audience' => 'manager', 'audits' => $audits, 'feed' => $feed];
    }

    /**
     * A correction changes the amount, date, note and line of one payment (one row of a batch at most); its automatic
     * allocation follows in the same operation. The greenhouse and member season stay.
     */
    private function update(User $current, array $op): array
    {
        $p = $op['payload'];
        [$row, $before] = $this->lockedRow($current, $op);
        $this->assertShape($p, $op['entity_id']);
        $amount = $this->positive($p['amount']);
        abort_if($p['greenhouse_id'] !== $row->greenhouse_id, 422, 'Greenhouse tidak dapat dipindah; batalkan lalu catat ulang.');
        $this->expenses->writableGreenhouse($current, $row->greenhouse_id);
        [$auto] = $this->lockedSeasons([$row], false);
        $keep = array_key_exists('cost_line_id', $p) && $p['cost_line_id'] === $row->cost_line_id;
        // The same line may stay although the sheet has since removed it: the payment keeps its copied name and class.
        [$lineId, $name, $class] = $keep ? [$row->cost_line_id, $row->cost_line_name, $row->cost_class]
            : $this->line($p, array_key_exists('cost_line_id', $p) ? $this->sheets->ensureForFarmSeason($row->farm_season_id, $current) : null);

        $this->validateDate($p['paid_at'], $class);
        $now = now();
        DB::table('expenses')->where('id', $row->id)->update(['cost_line_id' => $lineId, 'cost_line_name' => $name, 'cost_class' => $class,
            'amount' => $amount, 'allocated_amount' => $amount, 'paid_at' => CarbonImmutable::parse($p['paid_at'])->utc()->format('Y-m-d H:i:s.u'),
            'notes' => $p['notes'], 'version' => $row->version + 1, 'balance_version' => $row->balance_version + 1, 'updated_at' => $now]);
        $audits = [];
        $feed = [];
        $this->changeAllocation($audits, $feed, $row, $auto, ['amount' => $amount, 'cost_class' => $class, 'allocation_basis' => 'Otomatis: '.$name], $now);

        return ['before' => $before, 'after' => $this->published($row->id), 'greenhouse_id' => $row->greenhouse_id, 'audience' => 'manager',
            'audits' => $audits, 'feed' => $feed];
    }

    /**
     * Cancels the automatic allocation, then the payment. With whole_batch every active row of the batch is cancelled in
     * this operation, all or none; only the main row's base version is checked.
     */
    private function cancel(User $current, array $op): array
    {
        [$row, $before] = $this->lockedRow($current, $op);
        $rows = [$row];
        if ($this->wholeBatch($op['payload']) && $row->entry_batch_id !== null) {
            $rows = [...$rows, ...DB::table('expenses')->where('entry_batch_id', $row->entry_batch_id)->where('id', '!=', $row->id)
                ->where('record_state', 'active')->orderBy('id')->lockForUpdate()->get()->all()];
        }
        $named = count($rows) > 1;
        foreach ($rows as $expense) {
            $gh = $this->access->require($current, $expense->greenhouse_id);
            abort_unless($gh->active, 422, $named ? 'Greenhouse '.$gh->name.' tidak aktif.' : 'Greenhouse tidak aktif.');
        }
        $autos = $this->lockedSeasons($rows, $named);

        $now = now();
        $audits = [];
        $feed = [];
        $main = null;
        foreach ($rows as $index => $expense) {
            // CHECK expense_cancel_unused: a cancelled payment carries no allocated amount, so its allocation goes first.
            $this->changeAllocation($audits, $feed, $expense, $autos[$index], ['record_state' => 'cancelled'], $now);
            DB::table('expenses')->where('id', $expense->id)->update(['allocated_amount' => '0.00', 'record_state' => 'cancelled',
                'version' => $expense->version + 1, 'balance_version' => $expense->balance_version + 1, 'updated_at' => $now]);
            $after = $this->published($expense->id);
            if ($expense->id === $row->id) {
                $main = $after;
            } else {
                $this->companion($audits, $feed, 'expense', $expense->greenhouse_id, 'cancel', $this->expenses->publicRow($expense), $after);
            }
        }

        return ['before' => $before, 'after' => $main, 'greenhouse_id' => $row->greenhouse_id, 'audience' => 'manager', 'audits' => $audits, 'feed' => $feed];
    }

    /** @return array{0: object, 1: array} the locked active spend row and its public form before the change */
    private function lockedRow(User $current, array $op): array
    {
        $row = $this->expenses->scope($current)->where('id', $op['entity_id'])->lockForUpdate()->first() ?? abort(404);
        abort_if($row->cost_line_name === null, 422, 'Pembayaran lama tetap memakai kategori.');
        $before = $this->expenses->publicRow($row);
        $this->ledger->version($row, $op['base_version'], $before);
        abort_if($row->record_state !== 'active', 422, 'Pengeluaran telah dibatalkan.');

        return [$row, $before];
    }

    /**
     * Locks each row's automatic allocation, then the farm season and the member seasons in id order (the farm-then-season
     * order of FarmSeasonService), and checks that both are still open. Create locks the farm season first and takes no
     * expense lock; the two orders cannot deadlock only because every writer first takes the ledger's sync_state FOR UPDATE.
     *
     * @param  list<object>  $rows  payments of one farm season
     * @return list<object> the active automatic allocation of each row, in the order of $rows
     */
    private function lockedSeasons(array $rows, bool $named): array
    {
        $autos = [];
        foreach ($rows as $expense) {
            $this->balance->assertConsistent($expense);
            $autos[] = DB::table('cost_allocations')->where('expense_id', $expense->id)->where('origin', 'auto')->where('record_state', 'active')
                ->lockForUpdate()->sole();
        }
        [$farm, $seasons] = RunningMembership::lock($rows[0]->farm_season_id, array_values(array_unique(array_column($autos, 'season_id'))));
        $seasons = collect($seasons)->keyBy('id');
        foreach ($rows as $index => $expense) {
            $season = $seasons[$autos[$index]->season_id];
            if ($season->status !== 'open' || $farm->status !== 'open') {
                $name = DB::table('greenhouses')->where('id', $expense->greenhouse_id)->value('name');
                throw new DomainFailure('season_closed', $named
                    ? 'Musim greenhouse '.$name.' ditutup. Buka kembali dengan alasan sebelum mengubah biaya terkait.'
                    : ExpenseService::SEASON_CLOSED);
            }
        }

        return $autos;
    }

    /** Updates an automatic allocation and records its revision and feed row in the running operation. */
    private function changeAllocation(array &$audits, array &$feed, object $expense, object $allocation, array $changes, $now): void
    {
        $before = $this->allocations->publicRow($allocation);
        DB::table('cost_allocations')->where('id', $allocation->id)->update([...$changes, 'version' => $allocation->version + 1, 'updated_at' => $now]);
        $after = $this->allocations->publicRow(DB::table('cost_allocations')->where('id', $allocation->id)->first());
        $this->companion($audits, $feed, 'cost_allocation', $expense->greenhouse_id, isset($changes['record_state']) ? 'cancel' : 'update', $before, $after);
    }

    private function companion(array &$audits, array &$feed, string $type, string $greenhouseId, string $action, ?array $before, array $after): void
    {
        $audits[] = ['entity_type' => $type, 'entity_id' => $after['id'], 'action' => $action, 'before' => $before, 'after' => $after];
        $feed[] = ['greenhouse_id' => $greenhouseId, 'audience' => 'manager', 'entity_type' => $type, 'entity_id' => $after['id'],
            'version' => $after['version'], 'body' => $after];
    }

    /** Publishes the payment's balance and returns its public row. */
    private function published(string $expenseId): array
    {
        $saved = DB::table('expenses')->where('id', $expenseId)->first();
        $this->balance->publish($saved);

        return $this->expenses->publicRow($saved);
    }

    private function wholeBatch(array $payload): bool
    {
        return in_array($payload['whole_batch'] ?? false, [true, 1, '1', 'true'], true);
    }

    private function positive(mixed $value): string
    {
        $amount = Money::amount($value);
        if (bccomp($amount, '0', 2) <= 0) {
            throw ValidationException::withMessages(['amount' => 'Nominal harus lebih dari nol.']);
        }

        return $amount;
    }

    /** The greenhouse's running member season, locked, or a refusal when it has none. */
    private function singleSeason(string $greenhouseId): object
    {
        $season = RunningMembership::forGreenhouse($greenhouseId, true) ?? throw $this->noRunningSeason($greenhouseId);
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
        $running = RunningMembership::forGreenhouse($mainGreenhouseId) ?? throw $this->noRunningSeason($mainGreenhouseId);
        [$farm, $locked] = RunningMembership::lock($running->farm_season_id);
        if ($farm?->status !== 'open') {
            throw new DomainFailure('season_closed', ExpenseService::SEASON_CLOSED);
        }
        $byGreenhouse = collect($locked)->keyBy('greenhouse_id');
        $stale = fn () => new DomainFailure('members_changed', 'Daftar greenhouse musim berubah. Muat ulang form.', 422);
        foreach ($greenhouseIds as $id) {
            $this->expenses->openSeason($byGreenhouse[$id] ?? throw $stale());
        }
        // Unlocked but current: see RunningMembership::activeMembers.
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

    /** A greenhouse whose latest membership is closed can reopen it; one that never joined a farm season has to start one. */
    private function noRunningSeason(string $greenhouseId): DomainFailure
    {
        return RunningMembership::latest($greenhouseId) !== null
            ? new DomainFailure('season_closed', ExpenseService::SEASON_CLOSED)
            : new DomainFailure('no_running_season', 'Greenhouse ini belum punya musim berjalan. Mulai musim dulu.', 422);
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
        } elseif (isset($p['entry_batch_id'])) {
            // A batch id groups the rows of one Semua GH spend; on a single row it would let whole-batch cancel reach others.
            $errors['entry_batch_id'] = 'ID batch hanya untuk belanja beberapa greenhouse.';
        }
        if (array_key_exists('category_id', $p)) {
            $errors['cost_line_id'] = 'Pilih salah satu: biaya dari lembar atau kategori lama.';
        } elseif (array_key_exists('cost_line_id', $p) && (array_key_exists('cost_line_name', $p) || array_key_exists('cost_class', $p))) {
            $errors['cost_line_id'] = 'Pilih biaya dari lembar atau ketik biaya lain, jangan keduanya.';
        } elseif (! array_key_exists('cost_line_id', $p)) {
            if (! array_key_exists('cost_line_name', $p)) {
                $errors['cost_line_name'] = 'Ketik nama biaya.';
            }
            if (! array_key_exists('cost_class', $p)) {
                $errors['cost_class'] = 'Pilih biaya tetap atau biaya variabel.';
            }
        }
        if (array_key_exists('payment_kind', $p) && $p['payment_kind'] !== 'operating') {
            $errors['payment_kind'] = 'Belanja hanya untuk biaya operasi.';
        }
        if ($errors) {
            throw ValidationException::withMessages($errors);
        }
    }

    /** @return array{0: ?string, 1: string, 2: string} line id (null for an "other" line), copied name, FC/VC */
    private function line(array $p, ?object $sheet): array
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

    private function validateDate(string $at, string $class): void
    {
        if ($class !== 'VC' && CarbonImmutable::parse($at)->greaterThanOrEqualTo(CarbonImmutable::tomorrow('Asia/Jakarta'))) {
            throw ValidationException::withMessages(['paid_at' => 'Tanggal pembayaran tidak boleh sesudah hari ini.']);
        }
    }
}
