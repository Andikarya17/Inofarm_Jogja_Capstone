<?php

namespace App\Domain\Finance;

use App\Domain\Contracts\DomainFailure;
use App\Domain\Cultivation\MasterService;
use App\Domain\Harvest\HarvestBalance;
use App\Domain\Harvest\QualityGradeCatalog;
use App\Domain\Identity\EntityIdentity;
use App\Domain\Identity\GreenhouseAccess;
use App\Domain\Sync\MutationLedger;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class SaleService
{
    public function __construct(private GreenhouseAccess $access, private MasterService $masters, private MutationLedger $ledger, private HarvestBalance $balances) {}

    public function scope(User $actor)
    {
        $this->access->manager($actor);
        $ids = $this->access->ids($actor);
        // A sale spanning greenhouses (greenhouse_id null) is in scope when every line's greenhouse is.
        return DB::table('sales')->where(fn ($q) => $q->whereIn('sales.greenhouse_id', $ids)->orWhere(fn ($cross) => $cross->whereNull('sales.greenhouse_id')
            ->whereNotExists(fn ($lines) => $lines->from('sale_lines')->whereColumn('sale_lines.sale_id', 'sales.id')
                ->where(fn ($out) => $out->whereNull('sale_lines.greenhouse_id')->orWhereNotIn('sale_lines.greenhouse_id', clone $ids)))));
    }

    public function publicRow(object $row): array
    {
        $data = (array) $row;$data['recorded_by'] = User::findOrFail($row->recorded_by)->public_id;
        $data['farm_season_name'] = $row->farm_season_id === null ? null : DB::table('farm_seasons')->where('id', $row->farm_season_id)->value('name');
        $greenhouses = DB::table('greenhouses')->whereIn('id', DB::table('sale_lines')->where('sale_id', $row->id)->select('greenhouse_id'))->pluck('name', 'id');
        foreach (['paid_at', 'created_at', 'updated_at'] as $key) {$data[$key] = CarbonImmutable::parse($data[$key], 'UTC')->toISOString();}
        $data['settled_at'] = ($row->settled_at ?? null) === null ? null : CarbonImmutable::parse($row->settled_at, 'UTC')->toISOString();
        $data['items'] = DB::table('sale_items')->where('sale_id', $row->id)->where('active', true)->orderBy('id')->get()->map(fn ($line) => [...(array) $line, 'active' => (bool) $line->active])->all();
        $allocations = DB::table('sale_items as si')->join('harvests as h', 'h.id', '=', 'si.harvest_id')->where('si.sale_id', $row->id)->where('si.active', true)
            ->orderBy('h.occurred_at')->orderBy('h.id')->orderBy('si.harvest_item_id')->select('si.sale_line_id', 'si.harvest_item_id', 'si.harvest_id', 'si.quantity_kg')->get()->groupBy('sale_line_id');
        $qualities = array_flip(array_map('mb_strtolower', QualityGradeCatalog::NAMES));
        $data['lines'] = DB::table('sale_lines')->where('sale_id', $row->id)->where('active', true)->orderBy('id')->get()->map(fn ($line) => [
            'id' => $line->id, 'planting_group_id' => $line->planting_group_id, 'grade_id' => $line->grade_id, 'grade_name' => $line->grade_name,
            'variety_name' => $line->variety_name, 'quality' => $qualities[mb_strtolower(trim($line->grade_name))] ?? null, 'buyer_grade' => $line->buyer_grade,
            'quantity_kg' => $line->quantity_kg, 'fruit_count' => $line->fruit_count === null ? null : (int) $line->fruit_count, 'price_per_kg' => $line->price_per_kg,
            'exact_amount' => $line->exact_amount, 'greenhouse_id' => $line->greenhouse_id, 'greenhouse_name' => $greenhouses[$line->greenhouse_id] ?? null,
            'allocations' => ($allocations[$line->id] ?? collect())->map(fn ($a) => ['harvest_item_id' => $a->harvest_item_id, 'harvest_id' => $a->harvest_id, 'quantity_kg' => $a->quantity_kg])->values()->all(),
        ])->all();
        return $data;
    }

    /**
     * A sale belongs to one farm season (musim kebun, 1 Dec 2026) and its lines may come from any member greenhouse.
     * A legacy payload names one greenhouse season instead and keeps its old rules. When every line comes from one
     * member, the sale keeps that member's greenhouse and season; otherwise both stay null. All lines are checked and
     * allocated before anything is written, so one bad line rejects the whole sale.
     */
    public function mutate(User $actor, array $op): array
    {
        return $this->ledger->run($actor, $op, function (User $current) use ($op) {
            $this->access->manager($current);
            if ($op['action'] !== 'create') {$this->scope($current)->where('id', $op['entity_id'])->first() ?? abort(404);}
            elseif (isset($op['payload']['season_id'])) {$this->masters->scope($current, 'seasons')->where('id', $op['payload']['season_id'])->first() ?? abort(404);}
            else {DB::table('farm_seasons')->where('id', $op['payload']['farm_season_id'])->first() ?? abort(404, 'Data tidak ditemukan.');}
        }, function (User $current) use ($op) {
            $row = $op['action'] === 'create' ? null : ($this->scope($current)->where('id', $op['entity_id'])->lockForUpdate()->first() ?? abort(404));
            $before = $row ? $this->publicRow($row) : null;
            if ($row) {$this->ledger->version($row, $op['base_version'], $before);abort_unless($row->record_state === 'active', 422, 'Penjualan telah dibatalkan.');}
            $p = $op['payload'];$legacy = isset($p['season_id']);
            if ($row && $op['action'] !== 'cancel') {
                $moved = $legacy ? $p['season_id'] !== $row->season_id : $p['farm_season_id'] !== $row->farm_season_id;
                abort_if($moved, 422, 'Musim penjualan tidak dapat dipindah.');
            }
            // Members known before the new lines are read (the legacy season, the sale's own, its active lines') are locked and checked first.
            $oldGroups = DB::table('sale_lines')->where('sale_id', $op['entity_id'])->where('active', true)->pluck('planting_group_id')->all();
            $known = array_merge($legacy ? [$p['season_id']] : [], $row && $row->season_id ? [$row->season_id] : [], $this->groupSeasons($oldGroups));
            $seasons = $this->openMembers($current, $known, $legacy ? $p['season_id'] : null);
            $farmId = $row->farm_season_id ?? ($legacy ? $seasons[$p['season_id']]->farm_season_id : $p['farm_season_id']);
            $old = DB::table('sale_items')->where('sale_id', $op['entity_id'])->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            $oldLines = DB::table('sale_lines')->where('sale_id', $op['entity_id'])->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            $used = [];
            if ($op['action'] === 'cancel') {
                // Lines and allocations stay as they were; the cancelled state alone releases the stock.
                $quote = null;$lines = [];$allocations = [];
            } else {
                abort_unless(isset($p['lines']) xor isset($p['items']), 422, 'Kirim baris penjualan atau rincian lama, tidak keduanya.');
                $lines = isset($p['lines']) ? $this->checkedLines($p['lines'], $oldLines, $old) : $this->legacyLines($p['items']);
                $quote = SaleMath::quote($lines, isset($p['lines']) ? 'lines' : 'items');
                $lines = $quote['items'];
                $members = $legacy ? [$p['season_id']] : DB::table('seasons')->where('farm_season_id', $farmId)->pluck('id')->all();
                // Lines outside the members are refused by the allocator; every member a line uses must be open with an active greenhouse.
                $used = array_values(array_intersect($this->groupSeasons(array_column($lines, 'planting_group_id')), $members));
                $seasons += $this->openMembers($current, array_diff($used, array_keys($seasons)));
                $allocations = $legacy
                    ? SaleAllocator::allocate($members, $lines, $old, 'Seluruh baris harus berasal dari kelompok tanam di musim penjualan yang sama.')
                    : SaleAllocator::allocate($members, $lines, $old);
            }
            // Every harvest item this sale used before or uses now gets its counter recomputed.
            $prior = [];$next = [];
            foreach ($old as $line) {if ($line->active) {$prior[$line->harvest_item_id] = bcadd($prior[$line->harvest_item_id] ?? '0', $line->quantity_kg, 6);}}
            foreach ($allocations as $allocation) {$next[$allocation['harvest_item_id']] = bcadd($next[$allocation['harvest_item_id']] ?? '0', $allocation['quantity_kg'], 6);}
            $sources = collect(array_keys($prior + $next))->sort()->values();
            $sourceRows = DB::table('harvest_items')->whereIn('id', $sources)->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            abort_unless($sourceRows->count() === $sources->count(), 422, 'Sumber panen tidak tersedia.');
            $locked = [];
            foreach ($sourceRows as $source) {
                $harvest = DB::table('harvests')->where('id', $source->harvest_id)->lockForUpdate()->first() ?? abort(422);
                $this->balances->assertConsistent($source);
                $sold = bcadd(bcsub($source->sold_weight_kg, $prior[$source->id] ?? '0', 6), $next[$source->id] ?? '0', 6);
                if (bccomp($sold, '0', 6) < 0 || bccomp($sold, $source->weight_kg, 6) > 0) {throw new DomainFailure('harvest_exceeded', 'Bobot penjualan melebihi panen tersedia. Tinjau saldo terbaru sebelum mengajukan kembali.');}
                $locked[$source->id] = [$source, $harvest, $sold];
            }
            $version = ($row->version ?? 0) + 1;
            if ($quote === null) {$data = ['record_state' => 'cancelled'];}
            else {
                $data = ['farm_season_id' => $farmId, ...$this->target($row, $used, $seasons, $farmId), 'paid_at' => CarbonImmutable::parse($p['paid_at'])->utc()->format('Y-m-d H:i:s.u'),
                    'payment_status' => $p['payment_status'], 'customer_name' => $p['customer_name'], 'notes' => $p['notes'], ...collect($quote)->except('items')->all()];
                // Older clients omit these keys; an update from them keeps the stored values instead of clearing them.
                foreach (['payment_method', 'payment_reference', 'customer_type'] as $key) {
                    $data[$key] = array_key_exists($key, $p) ? $p[$key] : ($row->$key ?? null);
                }
                $unpaid = $data['payment_status'] === 'unpaid';
                $settling = $row && $row->payment_status === 'unpaid' && !$unpaid;
                if (isset($p['settled_at']) && !$settling && !($row && $row->settled_at !== null)) {
                    throw ValidationException::withMessages(['settled_at' => 'Tanggal pelunasan hanya untuk penjualan yang sudah dicatat.']);
                }
                if ($settling) {
                    $data['paid_at'] = $row->paid_at;
                }
                $settled = $settling ? ($p['settled_at'] ?? $p['paid_at']) : ($p['settled_at'] ?? ($row->settled_at ?? null));
                $data['settled_at'] = null;
                if (!$unpaid && $settled !== null) {
                    $at = CarbonImmutable::parse($settled, 'UTC');
                    if ($at->lt(CarbonImmutable::parse($data['paid_at'], 'UTC'))) {
                        throw ValidationException::withMessages(['settled_at' => 'Tanggal pelunasan tidak boleh sebelum tanggal penjualan.']);
                    }
                    if ($at->setTimezone('Asia/Jakarta')->toDateString() > CarbonImmutable::now('Asia/Jakarta')->toDateString()) {
                        throw ValidationException::withMessages(['settled_at' => 'Tanggal pelunasan tidak boleh sesudah hari ini.']);
                    }
                    $data['settled_at'] = $at->utc()->format('Y-m-d H:i:s.u');
                }
                $dp = $settling || ($row && $row->payment_status === 'paid' && $unpaid)
                    ? $row->down_payment : ($p['down_payment'] ?? (($unpaid || $data['settled_at'] !== null) ? ($row->down_payment ?? null) : null));
                if ($dp !== null && ((!$unpaid && $data['settled_at'] === null) || !$data['payment_method'] || bccomp($dp, '0', 2) <= 0 || bccomp($dp, $quote['total_amount'], 2) >= 0)) {
                    throw new DomainFailure('invalid_down_payment', 'Pilih metode bayar dan isi DP lebih dari nol serta kurang dari total penjualan.');
                }
                $data['down_payment'] = $dp;
                if ($unpaid && $dp === null) {
                    $data['payment_method'] = $data['payment_reference'] = null;
                }
                // A named buyer (21 Nov 2026) sets the type and keeps a copy of the name as it was at the sale.
                if (isset($p['customer'])) {
                    [$data['customer_id'], $data['customer_type'], $data['customer_name']] = app(CustomerService::class)->forSale($current, $p['customer']);
                } elseif (array_key_exists('customer', $p)) {
                    // An explicit null unlinks the buyer (correction to "Tidak dicatat"); omitting the key keeps it for older clients.
                    $data['customer_id'] = null;
                }
                // Grades A/B/C are the mitra's own grading (20 Nov 2026); other buyers buy the Layak line ungraded.
                if (collect($lines)->contains(fn ($line) => $line['buyer_grade'] !== null)) {
                    abort_unless(($data['customer_type'] ?? null) === 'partner', 422, 'Grade A, B, C hanya untuk penjualan ke mitra.');
                }
            }
            $data = [...$data, 'version' => $version, 'updated_at' => now()];
            if (!$row) {DB::table('sales')->insert([...$data, 'id' => $op['entity_id'], 'recorded_by' => $current->id, 'recorded_by_name' => $current->name, 'created_at' => now()]);}
            else {DB::table('sales')->where('id', $row->id)->update($data);}
            if ($op['action'] !== 'cancel') {
                DB::table('sale_items')->where('sale_id', $op['entity_id'])->update(['active' => false]);
                DB::table('sale_lines')->where('sale_id', $op['entity_id'])->update(['active' => false]);
                $this->saveLines($op['entity_id'], $lines, $oldLines);
                $this->saveAllocations($op['entity_id'], $allocations, collect($lines)->keyBy('id'), $old);
            }
            foreach ($locked as [$source, $harvest, $sold]) {
                if (bccomp($sold, $source->sold_weight_kg, 6) !== 0) {
                    DB::table('harvest_items')->where('id', $source->id)->update(['sold_weight_kg' => $sold, 'balance_version' => $source->balance_version + 1]);
                    // The balance belongs to the harvest's greenhouse, which may differ from the sale's or the sale may have none.
                    $this->balances->publish($this->groupGreenhouse($harvest->planting_group_id), DB::table('harvest_items')->where('id', $source->id)->first(), $harvest);
                }
            }
            $saved = DB::table('sales')->where('id', $op['entity_id'])->first();

            // farm_feed marks a sale spanning greenhouses; the ledger publishes it as a manager-only farm feed row.
            return ['before' => $before, 'after' => $this->publicRow($saved), 'greenhouse_id' => $saved->greenhouse_id, 'audience' => 'manager',
                'farm_feed' => $saved->greenhouse_id === null];
        });
    }

    /** @return list<string> distinct season ids of the given planting groups */
    private function groupSeasons(array $groupIds): array
    {
        return $groupIds === [] ? [] : DB::table('planting_groups')->whereIn('id', array_unique($groupIds))->distinct()->pluck('season_id')->all();
    }

    private function groupGreenhouse(string $groupId): string
    {
        return DB::table('planting_groups as pg')->join('seasons as s', 's.id', '=', 'pg.season_id')->where('pg.id', $groupId)->value('s.greenhouse_id');
    }

    /**
     * Locks member seasons in id order and refuses an inactive greenhouse or a closed season, as for a one-greenhouse sale.
     * A missing $required season (the legacy payload's) is 404.
     *
     * @return array<string, object> keyed by season id
     */
    private function openMembers(User $current, array $seasonIds, ?string $required = null): array
    {
        $ids = array_values(array_unique($seasonIds));
        $seasons = $ids === [] ? collect() : $this->masters->scope($current, 'seasons')->whereIn('id', $ids)->orderBy('id')->lockForUpdate()->get()->keyBy('id');
        if ($required !== null && ! $seasons->has($required)) {abort(404);}
        foreach ($seasons as $season) {
            abort_unless($this->access->require($current, $season->greenhouse_id)->active, 422, 'Greenhouse tidak aktif.');
            if ($season->status !== 'open') {throw new DomainFailure('season_closed', 'Musim ditutup. Buka kembali dengan alasan sebelum mengubah penjualan.');}
        }

        return $seasons->all();
    }

    /**
     * Sale columns naming where it was sold: the one member season when every line comes from it, else the farm season
     * (greenhouse and season null). Names and versions are copied when the target changes and kept otherwise.
     */
    private function target(?object $row, array $used, array $seasons, string $farmId): array
    {
        if (count($used) === 1) {
            $season = $seasons[$used[0]];
            $same = $row && $row->season_id === $season->id;

            return ['season_id' => $season->id, 'greenhouse_id' => $season->greenhouse_id, 'season_name' => $same ? $row->season_name : $season->name,
                'season_version' => $same ? $row->season_version : $season->version];
        }
        $same = $row && $row->season_id === null;
        $farm = DB::table('farm_seasons')->where('id', $farmId)->first();

        return ['season_id' => null, 'greenhouse_id' => null, 'season_name' => $same ? $row->season_name : $farm->name,
            'season_version' => $same ? $row->season_version : $farm->version];
    }

    /**
     * New-shape lines: one line per group + grade (+ mitra grade); SaleAllocator picks the stock. A backfilled sale may
     * already hold several lines with one key (one per old harvest item), so a repeated key is allowed only when every
     * line carrying it already exists on this sale. Sales recorded before migration 24 reach older caches with items only, so
     * a client may send an old sale item id as the line id; that id is mapped to the line the backfill gave the item.
     */
    private function checkedLines(array $lines, Collection $oldLines, Collection $oldItems): array
    {
        $lines = array_map(function ($line) use ($oldLines, $oldItems) {
            $item = $oldLines->has($line['id']) ? null : $oldItems->get($line['id']);

            return $item && $item->sale_line_id ? [...$line, 'id' => $item->sale_line_id] : $line;
        }, $lines);
        abort_unless(count(array_unique(array_column($lines, 'id'))) === count($lines), 422, 'Identitas baris penjualan tidak boleh berulang.');
        $byKey = [];
        foreach ($lines as $line) {$byKey[$line['planting_group_id'].'|'.$line['grade_id'].'|'.($line['buyer_grade'] ?? '')][] = $line['id'];}
        foreach ($byKey as $ids) {
            abort_if(count($ids) > 1 && collect($ids)->contains(fn ($id) => ! $oldLines->has($id)), 422,
                'Baris dengan varietas, kualitas dan grade mitra yang sama tidak boleh berulang dalam satu penjualan.');
        }

        return array_map(fn ($line) => [...$line, 'fruit_count' => $line['fruit_count'] ?? null, 'buyer_grade' => $line['buyer_grade'] ?? null], $lines);
    }

    /**
     * Legacy `items` (queued by older apps): each item is one line whose id derives from the item id, allocated only to its
     * own harvest item under the item id, so replays and backfilled rows stay identical.
     */
    private function legacyLines(array $items): array
    {
        $pairs = array_map(fn ($item) => $item['harvest_item_id'].'|'.($item['buyer_grade'] ?? ''), $items);
        abort_unless(count(array_unique(array_column($items, 'id'))) === count($items) && count(array_unique($pairs)) === count($items), 422, 'Identitas rincian dan sumber panen tidak boleh berulang dalam satu transaksi.');
        $sources = DB::table('harvest_items as hi')->join('harvests as h', 'h.id', '=', 'hi.harvest_id')->whereIn('hi.id', array_column($items, 'harvest_item_id'))
            ->select('hi.id', 'hi.grade_id', 'h.planting_group_id')->get()->keyBy('id');

        return array_map(function ($item) use ($sources) {
            $source = $sources[$item['harvest_item_id']] ?? abort(422, 'Sumber panen tidak tersedia.');

            return ['id' => SaleLineMigration::lineId($item['id']), 'planting_group_id' => $source->planting_group_id, 'grade_id' => $source->grade_id,
                'quantity_kg' => $item['quantity_kg'], 'fruit_count' => null, 'price_per_kg' => $item['price_per_kg'], 'buyer_grade' => $item['buyer_grade'] ?? null,
                'fixed' => ['harvest_item_id' => $item['harvest_item_id'], 'allocation_id' => $item['id']]];
        }, $items);
    }

    /** Upserts lines by id; names are copied at first save and kept while the line keeps its group and grade. */
    private function saveLines(string $saleId, array $lines, Collection $oldLines): void
    {
        foreach ($lines as $line) {
            $previous = $oldLines->get($line['id']);
            $same = $previous && $previous->planting_group_id === $line['planting_group_id'] && $previous->grade_id === $line['grade_id'];
            $names = $same ? ['grade_name' => $previous->grade_name, 'variety_name' => $previous->variety_name] : [
                'grade_name' => DB::table('grades')->where('id', $line['grade_id'])->value('name') ?? abort(422, 'Kualitas tidak tersedia.'),
                'variety_name' => DB::table('planting_groups as pg')->join('varieties as v', 'v.id', '=', 'pg.variety_id')->where('pg.id', $line['planting_group_id'])->value('v.name')];
            $saved = ['sale_id' => $saleId, 'planting_group_id' => $line['planting_group_id'], 'greenhouse_id' => $this->groupGreenhouse($line['planting_group_id']),
                'grade_id' => $line['grade_id'], ...$names,
                'buyer_grade' => $line['buyer_grade'], 'quantity_kg' => $line['quantity_kg'], 'fruit_count' => $line['fruit_count'],
                'price_per_kg' => $line['price_per_kg'], 'exact_amount' => $line['exact_amount'], 'active' => true, 'updated_at' => now()];
            if ($previous) {DB::table('sale_lines')->where('id', $line['id'])->update($saved);}
            else {app(EntityIdentity::class)->claim('sale_line', $line['id']);DB::table('sale_lines')->insert(['id' => $line['id'], ...$saved, 'created_at' => now()]);}
        }
    }

    /** Upserts allocation rows (sale_items) by id; an existing row keeps its harvest item and its snapshot of the harvest. */
    private function saveAllocations(string $saleId, array $allocations, Collection $lines, Collection $old): void
    {
        foreach ($allocations as $allocation) {
            $previous = $old->get($allocation['id']);$line = $lines[$allocation['sale_line_id']];
            abort_if($previous && $previous->harvest_item_id !== $allocation['harvest_item_id'], 422, 'Sumber rincian penjualan tidak dapat diganti. Gunakan rincian baru.');
            $saved = ['sale_id' => $saleId, 'sale_line_id' => $allocation['sale_line_id'], 'harvest_item_id' => $allocation['harvest_item_id'], 'harvest_id' => $allocation['harvest_id'],
                'harvest_version' => $previous->harvest_version ?? $allocation['harvest_version'], 'grade_id' => $allocation['grade_id'],
                'grade_name' => $previous->grade_name ?? $allocation['grade_name'], 'quantity_kg' => $allocation['quantity_kg'], 'price_per_kg' => $line['price_per_kg'],
                'exact_amount' => bcmul($allocation['quantity_kg'], $line['price_per_kg'], 12), 'buyer_grade' => $line['buyer_grade'], 'active' => true];
            if ($previous) {DB::table('sale_items')->where('id', $allocation['id'])->update($saved);}
            else {app(EntityIdentity::class)->claim('sale_item', $allocation['id']);DB::table('sale_items')->insert(['id' => $allocation['id'], ...$saved]);}
        }
    }
}
