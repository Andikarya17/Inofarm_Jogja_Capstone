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
 * Catat aset (spec 8 Dec 2026, Fase 2): one form books the asset payment (no expense category) and the asset of each
 * greenhouse in one ledger operation. Semua GH splits price and residual over exactly the active greenhouses.
 */
final class AssetPurchaseService
{
    public const USAGE_BASIS = 'Otomatis: dibeli lewat Catat aset';

    public function __construct(private GreenhouseAccess $access, private MutationLedger $ledger, private ExpenseService $expenses,
        private ExpenseBalance $balance, private AssetService $assets) {}

    /** The old shape names the payment it depreciates; the new one names the greenhouse instead. */
    public static function isPurchasePayload(array $payload): bool
    {
        return ! array_key_exists('expense_id', $payload) && array_key_exists('greenhouse_id', $payload);
    }

    public static function isPurchaseRow(string $assetId): bool
    {
        return DB::table('assets')->where('id', $assetId)->where('origin', 'auto')->exists();
    }

    public function mutate(User $actor, array $op): array
    {
        return $this->ledger->run($actor, $op, function (User $current) use ($op) {
            $this->access->manager($current);
            $this->access->require($current, $op['payload']['greenhouse_id']);
            foreach ($op['payload']['split'] ?? [] as $part) {
                $this->access->require($current, $part['greenhouse_id']);
            }
        }, fn (User $current) => $this->create($current, $op));
    }

    private function create(User $current, array $op): array
    {
        $p = $op['payload'];
        $this->assertShape($p, $op['entity_id']);
        $cost = $this->positive($p['cost']);
        $residual = Money::amount($p['residual'], 'residual');
        DepreciationMath::base($cost, $residual);
        $gh = $p['greenhouse_id'];
        // greenhouse id => asset id; a single-greenhouse purchase is a batch of one.
        $parts = isset($p['split']) ? array_column($p['split'], 'asset_id', 'greenhouse_id') : [$gh => $op['entity_id']];
        if (DB::table('assets')->whereIn('id', array_values($parts))->exists()) {
            throw new DomainFailure('entity_exists', 'Identitas aset sudah digunakan.');
        }
        if (isset($p['entry_batch_id']) && DB::table('assets')->where('entry_batch_id', $p['entry_batch_id'])->exists()) {
            throw ValidationException::withMessages(['entry_batch_id' => 'ID batch ini sudah dipakai aset lain. Muat ulang form.']);
        }
        foreach (array_keys($parts) as $partGh) {
            $this->expenses->writableGreenhouse($current, $partGh);
        }
        $ordered = isset($p['split']) ? $this->batchGreenhouses($current, array_keys($parts)) : [$gh];
        $costs = SpendSplit::shares($cost, $ordered);
        $residuals = SpendSplit::shares($residual, $ordered);
        foreach ($ordered as $id) {
            if (bccomp($costs[$id], '0', 2) <= 0) {
                throw ValidationException::withMessages(['cost' => 'Harga terlalu kecil untuk dibagi ke semua greenhouse.']);
            }
            if (bccomp($residuals[$id], $costs[$id], 2) > 0) {
                throw ValidationException::withMessages(['residual' => 'Nilai sisa per greenhouse melebihi harga per greenhouse.']);
            }
        }
        $paidAt = CarbonImmutable::parse($p['paid_at']);
        $inService = $paidAt->setTimezone('Asia/Jakarta')->toDateString();

        // Every validation is done; identities are claimed before the first row is written.
        $ids = [];
        foreach ($ordered as $partGh) {
            if ($parts[$partGh] !== $op['entity_id']) {
                app(EntityIdentity::class)->claim('asset', $parts[$partGh]);
            }
            $ids[$partGh] = ['asset' => $parts[$partGh], 'expense' => (string) Str::uuid(), 'balance' => (string) Str::uuid()];
            app(EntityIdentity::class)->claim('expense', $ids[$partGh]['expense']);
            app(EntityIdentity::class)->claim('expense_balance', $ids[$partGh]['balance']);
        }

        $now = now();
        $audits = [];
        $feed = [];
        $main = null;
        foreach ($ordered as $partGh) {
            $id = $ids[$partGh];
            DB::table('expenses')->insert(['id' => $id['expense'], 'balance_id' => $id['balance'], 'greenhouse_id' => $partGh,
                'category_id' => null, 'category_name' => null, 'category_version' => null, 'asset_purchase' => true,
                'entry_batch_id' => $p['entry_batch_id'] ?? null, 'amount' => $costs[$partGh], 'allocated_amount' => '0.00', 'currency' => 'IDR',
                'paid_at' => $paidAt->utc()->format('Y-m-d H:i:s.u'), 'payment_kind' => 'asset_acquisition',
                'notes' => $p['notes'], 'version' => 1, 'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);
            DB::table('assets')->insert(['id' => $id['asset'], 'expense_id' => $id['expense'], 'greenhouse_id' => $partGh, 'name' => trim($p['name']),
                'cost' => $costs[$partGh], 'residual' => $residuals[$partGh], 'life_years' => $p['life_years'], 'in_service_date' => $inService,
                'usage_basis' => self::USAGE_BASIS, 'formula_version' => 'anniversary-cumulative-half-up-v1', 'entry_batch_id' => $p['entry_batch_id'] ?? null,
                'origin' => 'auto', 'version' => 1, 'recorded_by' => $current->id, 'created_at' => $now, 'updated_at' => $now]);

            $this->companion($audits, $feed, 'expense', $partGh, 'create', null, $this->publishedExpense($id['expense']));
            $asset = $this->assets->publicRow(DB::table('assets')->where('id', $id['asset'])->first());
            // The ledger writes the main asset's audit and feed row; siblings get theirs here, in greenhouse order.
            if ($id['asset'] === $op['entity_id']) {
                $main = $asset;
            } else {
                $this->companion($audits, $feed, 'asset', $partGh, 'create', null, $asset);
            }
        }

        return ['before' => null, 'after' => $main, 'greenhouse_id' => $gh, 'audience' => 'manager', 'audits' => $audits, 'feed' => $feed];
    }

    /**
     * Semua GH means exactly the active greenhouses the manager reaches, whether or not they run a season.
     *
     * @return list<string> greenhouse ids in split order (name, then id)
     */
    private function batchGreenhouses(User $current, array $given): array
    {
        $active = DB::table('greenhouses')->whereIn('id', $this->access->ids($current))->where('active', true)
            ->orderBy('id')->lockForUpdate()->get(['id', 'name'])->all();
        usort($active, fn ($a, $b) => strcmp($a->name, $b->name) ?: strcmp($a->id, $b->id));
        $ordered = array_column($active, 'id');
        $sortedActive = $ordered;
        sort($sortedActive);
        sort($given);
        if ($sortedActive !== $given) {
            throw new DomainFailure('members_changed', 'Daftar greenhouse berubah. Muat ulang form.', 422);
        }

        return $ordered;
    }

    private function companion(array &$audits, array &$feed, string $type, string $greenhouseId, string $action, ?array $before, array $after): void
    {
        $audits[] = ['entity_type' => $type, 'entity_id' => $after['id'], 'action' => $action, 'before' => $before, 'after' => $after];
        $feed[] = ['greenhouse_id' => $greenhouseId, 'audience' => 'manager', 'entity_type' => $type, 'entity_id' => $after['id'],
            'version' => $after['version'], 'body' => $after];
    }

    /** Publishes the payment's balance and returns its public row. */
    private function publishedExpense(string $expenseId): array
    {
        $saved = DB::table('expenses')->where('id', $expenseId)->first();
        $this->balance->publish($saved);

        return $this->expenses->publicRow($saved);
    }

    private function positive(mixed $value): string
    {
        $amount = Money::amount($value, 'cost');
        if (bccomp($amount, '0', 2) <= 0) {
            throw ValidationException::withMessages(['cost' => 'Harga harus lebih dari nol.']);
        }

        return $amount;
    }

    private function assertShape(array $p, string $entityId): void
    {
        $errors = [];
        if (isset($p['split'])) {
            $main = array_values(array_filter($p['split'], fn ($part) => $part['asset_id'] === $entityId));
            if (count($main) !== 1 || $main[0]['greenhouse_id'] !== $p['greenhouse_id']) {
                $errors['split'] = 'Daftar greenhouse harus memuat catatan ini untuk greenhouse yang dipilih.';
            }
            if (! isset($p['entry_batch_id'])) {
                $errors['entry_batch_id'] = 'Aset beberapa greenhouse wajib punya ID batch.';
            }
        } elseif (isset($p['entry_batch_id'])) {
            $errors['entry_batch_id'] = 'ID batch hanya untuk aset beberapa greenhouse.';
        }
        if ($errors) {
            throw ValidationException::withMessages($errors);
        }
    }
}
