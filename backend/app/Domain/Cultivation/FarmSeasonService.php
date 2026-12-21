<?php

namespace App\Domain\Cultivation;

use App\Domain\Contracts\DomainFailure;
use App\Domain\Finance\SaleShares;
use App\Domain\Finance\SeasonDepreciation;
use App\Domain\Identity\EntityIdentity;
use App\Domain\Identity\GreenhouseAccess;
use App\Domain\Sync\MutationLedger;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

/**
 * A farm season is a farm-level container; each member greenhouse owns one `seasons` row linked by farm_season_id.
 * Farm seasons have no greenhouse, so they stay out of change_feed; the member rows reach it through the ledger's `feed` list.
 */
final class FarmSeasonService
{
    public function __construct(private GreenhouseAccess $access, private MutationLedger $ledger, private MasterService $masters) {}

    public function list(User $actor): array
    {
        $this->access->manager($actor);

        return $this->publicRows(DB::table('farm_seasons')->orderByDesc('start_date')->orderBy('name')->get()->all());
    }

    public function show(User $actor, string $id): array
    {
        $this->access->manager($actor);

        return $this->publicRow(DB::table('farm_seasons')->where('id', $id)->first() ?? abort(404, 'Data tidak ditemukan.'));
    }

    public function publicRow(object $farm): array
    {
        return $this->publicRows([$farm])[0];
    }

    /**
     * The same few queries for one farm season or all of them.
     *
     * @param  list<object>  $farms
     */
    private function publicRows(array $farms): array
    {
        $ids = array_column($farms, 'id');
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->whereIn('seasons.farm_season_id', $ids)->orderBy('greenhouses.name')->orderBy('seasons.id')
            ->get(['seasons.id', 'seasons.farm_season_id', 'seasons.greenhouse_id', 'seasons.status', 'greenhouses.name as greenhouse_name', 'greenhouses.active as greenhouse_active']);
        $seasonIds = $members->pluck('id')->all();
        $groups = DB::table('planting_groups')->join('varieties', 'varieties.id', '=', 'planting_groups.variety_id')
            // Only active groups: "sown" in the apps means an active group in the membership (owner, 2 Dec 2026).
            ->whereIn('planting_groups.season_id', $seasonIds)->where('planting_groups.active', true)->orderBy('planting_groups.sowing_date')->orderBy('planting_groups.id')
            ->get(['planting_groups.id', 'planting_groups.season_id', 'planting_groups.sowing_date', 'varieties.name as variety_name'])->groupBy('season_id');
        $harvested = DB::table('harvest_items as item')->join('harvests as harvest', 'harvest.id', '=', 'item.harvest_id')
            ->join('planting_groups as grp', 'grp.id', '=', 'harvest.planting_group_id')->whereIn('grp.season_id', $seasonIds)
            ->where('harvest.record_state', 'active')->where('item.active', true)->groupBy('grp.season_id')
            ->selectRaw('grp.season_id, CAST(SUM(item.weight_kg) AS DECIMAL(20,6)) AS kg')->pluck('kg', 'season_id');
        // Members include inactive greenhouses; the sales total counts as Keuangan does (SaleShares::counted).
        $sales = SaleShares::counted(DB::table('sales')->whereIn('sales.farm_season_id', $ids)->where('sales.record_state', 'active')->where('sales.payment_status', 'paid'))
            ->groupBy('sales.farm_season_id')->selectRaw('sales.farm_season_id, CAST(SUM(sales.total_amount) AS DECIMAL(20,2)) AS total')->pluck('total', 'farm_season_id');
        $closers = DB::table('users')->whereIn('id', array_filter(array_column($farms, 'closed_by')))->pluck('name', 'id');
        $members = $members->groupBy('farm_season_id');

        return array_map(fn ($farm) => ['id' => $farm->id, 'name' => $farm->name, 'start_date' => $farm->start_date, 'notes' => $farm->notes, 'status' => $farm->status,
            'closed_at' => $farm->closed_at === null ? null : CarbonImmutable::parse($farm->closed_at, 'UTC')->toISOString(),
            'closed_by_name' => $closers[$farm->closed_by ?? 0] ?? null,
            'version' => (int) $farm->version,
            'created_at' => CarbonImmutable::parse($farm->created_at, 'UTC')->toISOString(),
            'updated_at' => CarbonImmutable::parse($farm->updated_at, 'UTC')->toISOString(),
            'members' => ($members[$farm->id] ?? collect())->map(fn ($m) => ['season_id' => $m->id, 'greenhouse_id' => $m->greenhouse_id, 'greenhouse_name' => $m->greenhouse_name,
                'greenhouse_active' => (bool) $m->greenhouse_active, 'status' => $m->status,
                'groups' => ($groups[$m->id] ?? collect())->map(fn ($g) => ['id' => $g->id, 'variety_name' => $g->variety_name, 'sowing_date' => $g->sowing_date])->values()->all(),
                'harvested_kg' => (string) ($harvested[$m->id] ?? '0.000000')])->values()->all(),
            'sales_amount' => (string) ($sales[$farm->id] ?? '0.00')], $farms);
    }

    public function mutate(User $actor, array $op): array
    {
        return $this->ledger->run($actor, $op, fn (User $current) => $this->access->manager($current), function (User $current) use ($op) {
            return match ($op['action']) {
                'create' => $this->create($current, $op),
                'update' => $this->update($current, $op),
                'add_members' => $this->addMembers($current, $op),
                'remove_member' => $this->removeMember($current, $op),
                'close' => $this->close($current, $op),
                'reopen' => $this->reopen($current, $op),
                'delete' => $this->delete($current, $op),
                default => abort(422, 'Aksi tidak dikenal.'),
            };
        });
    }

    private function create(User $current, array $op): array
    {
        $p = $op['payload'];
        $greenhouses = $this->lockedGreenhouses($current, $p['greenhouse_ids']);
        $key = FarmSeasonMigration::nameKey($p['name']);
        if (DB::table('farm_seasons')->where('name_key', $key)->exists()) {
            throw new DomainFailure('farm_season_name_taken', 'Nama musim sudah dipakai. Pakai nama lain.', 422);
        }
        $now = now();
        DB::table('farm_seasons')->insert(['id' => $op['entity_id'], 'name' => trim($p['name']), 'name_key' => $key, 'start_date' => $p['start_date'],
            'notes' => $p['notes'], 'status' => 'open', 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);
        $feed = [];
        foreach ($greenhouses as $gh) {
            $feed[] = $this->insertMember($current, $op, $op['entity_id'], $gh, trim($p['name']), $p['start_date'], $now);
        }
        $after = $this->publicRow(DB::table('farm_seasons')->where('id', $op['entity_id'])->first());

        return ['before' => null, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }

    /** Locks the greenhouses in id order and rejects unknown, out-of-scope, inactive or already-running ones. */
    private function lockedGreenhouses(User $current, array $ids)
    {
        $greenhouses = DB::table('greenhouses')->whereIn('id', $ids)->orderBy('id')->lockForUpdate()->get();
        abort_unless($greenhouses->count() === count($ids), 404, 'Data tidak ditemukan.');
        foreach ($greenhouses as $gh) {
            $this->access->require($current, $gh->id);
            abort_unless($gh->active, 422, 'Greenhouse '.$gh->name.' tidak aktif.');
        }
        self::assertNoOpenSeason($ids);

        return $greenhouses;
    }

    /** One greenhouse takes part in at most one open season; callers hold the greenhouse row locks. */
    public static function assertNoOpenSeason(array $greenhouseIds): void
    {
        if (DB::table('seasons')->whereIn('greenhouse_id', $greenhouseIds)->where('status', 'open')->exists()) {
            throw new DomainFailure('greenhouse_in_open_season', 'Ada greenhouse yang masih ikut musim lain yang berjalan. Tutup atau keluarkan dulu dari musim itu.', 422);
        }
    }

    /**
     * Writes the audit row of one member season or greenhouse the operation changed and returns its feed entry, so
     * GET seasons/{id}/audit, greenhouses/{id}/audit and report snapshots find every version a farm operation made.
     */
    private function touched(User $current, array $op, string $table, string $greenhouseId, ?array $before, array $after, bool $tombstone = false): array
    {
        DB::table('audit_logs')->insert(['actor_id' => $current->id, 'operation_id' => $op['operation_id'], 'entity_type' => $table,
            'entity_id' => $after['id'], 'action' => 'farm_'.$op['action'], 'version' => $after['version'], 'reason' => $op['payload']['reason'] ?? null,
            'changes' => json_encode(['before' => $before, 'after' => $after], JSON_THROW_ON_ERROR), 'server_at' => now()]);

        return ['greenhouse_id' => $greenhouseId, 'entity_type' => $table, 'entity_id' => $after['id'], 'version' => $after['version'],
            'audience' => 'all', 'body' => $after] + ($tombstone ? ['tombstone' => true] : []);
    }

    /** Inserts one open member season and returns its feed entry. */
    private function insertMember(User $current, array $op, string $farmId, object $gh, string $name, string $startDate, $now): array
    {
        $seasonId = (string) Str::uuid();
        // The max('sequence') read is race-free only because the ledger holds the global sync_state lock.
        app(EntityIdentity::class)->claim('seasons', $seasonId);
        DB::table('seasons')->insert(['id' => $seasonId, 'greenhouse_id' => $gh->id, 'name' => $name, 'start_date' => $startDate,
            'end_date' => null, 'status' => 'open', 'sequence' => (int) DB::table('seasons')->where('greenhouse_id', $gh->id)->max('sequence') + 1,
            'farm_season_id' => $farmId, 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);

        return $this->touched($current, $op, 'seasons', $gh->id, null, $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $seasonId)->first()));
    }

    /** Loads the farm season locked and checks the version. */
    private function lockedFarm(array $op): object
    {
        $farm = DB::table('farm_seasons')->where('id', $op['entity_id'])->lockForUpdate()->first() ?? abort(404, 'Data tidak ditemukan.');
        $this->ledger->version($farm, $op['base_version'], $this->publicRow($farm));

        return $farm;
    }

    /** Loads the farm season locked, checks the version and refuses a closed one. */
    private function openFarm(array $op): object
    {
        $farm = $this->lockedFarm($op);
        if ($farm->status !== 'open') {
            throw new DomainFailure('farm_season_closed', 'Musim sudah ditutup, tidak bisa diubah.', 422);
        }

        return $farm;
    }

    /**
     * Deletes a farm season nobody has used (2 Dec 2026): never closed, no records, an empty or unfilled cost sheet.
     * Its memberships and their empty groups go with it; a used season keeps "Tutup musim".
     */
    private function delete(User $current, array $op): array
    {
        $farm = $this->lockedFarm($op);
        $reasons = $this->deleteReasons($farm->id);
        if ($reasons !== []) {
            throw new DomainFailure('in_use', 'Musim ini sudah dipakai. Tutup musim saja.', 409, reasons: $reasons);
        }
        $before = $this->publicRow($farm);
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('id')->lockForUpdate()->get();
        $groups = DB::table('planting_groups')->whereIn('season_id', $members->pluck('id')->all())->orderBy('id')->lockForUpdate()->get();
        $groupGreenhouse = $groups->mapWithKeys(fn ($group) => [$group->id => $members->firstWhere('id', $group->season_id)->greenhouse_id]);
        $now = now();
        $feed = [];
        // Same shape as POST greenhouses/{id}/running-period with no group.
        foreach (DB::table('greenhouses')->whereIn('running_group_id', $groups->pluck('id')->all())->orderBy('id')->lockForUpdate()->get() as $gh) {
            $ghBefore = $this->masters->publicRow('greenhouses', $gh);
            DB::table('greenhouses')->where('id', $gh->id)->update(['running_group_id' => null, 'running_period_reviewed' => true,
                'version' => $gh->version + 1, 'updated_at' => $now]);
            $feed[] = $this->touched($current, $op, 'greenhouses', $gh->id, $ghBefore,
                $this->masters->publicRow('greenhouses', DB::table('greenhouses')->where('id', $gh->id)->first()));
        }
        foreach (['schedules', 'targets'] as $table) {
            foreach (DB::table($table)->whereIn('planting_group_id', $groups->pluck('id')->all())->orderBy('id')->get() as $row) {
                $body = app(ReferenceService::class)->publicRow($row);
                DB::table($table)->where('id', $row->id)->delete();
                $feed[] = $this->touched($current, $op, $table, $groupGreenhouse[$row->planting_group_id], $body, ['version' => $row->version + 1] + $body, true);
            }
        }
        foreach ($groups as $group) {
            $body = $this->masters->publicRow('planting_groups', $group);
            DB::table('planting_groups')->where('id', $group->id)->delete();
            $feed[] = $this->touched($current, $op, 'planting_groups', $groupGreenhouse[$group->id], $body, ['version' => $group->version + 1] + $body, true);
        }
        foreach ($members as $member) {
            $body = $this->masters->publicRow('seasons', $member);
            DB::table('seasons')->where('id', $member->id)->delete();
            $feed[] = $this->touched($current, $op, 'seasons', $member->greenhouse_id, $body, ['version' => $member->version + 1] + $body, true);
        }
        $sheets = DB::table('season_cost_sheets')->where('farm_season_id', $farm->id)->pluck('id')->all();
        DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->delete();
        DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
        DB::table('farm_seasons')->where('id', $farm->id)->delete();

        return ['before' => $before, 'after' => [...$before, 'version' => $before['version'] + 1, 'deleted' => true],
            'greenhouse_id' => null, 'farm_feed' => true, 'feed' => $feed];
    }

    /** @return list<array{kind:string,count:int}> what makes a farm season "used"; empty when it may be deleted */
    public function deleteReasons(string $farmId): array
    {
        $seasons = DB::table('seasons')->where('farm_season_id', $farmId)->pluck('id')->all();
        $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
        $counts = [
            'farm_season_archives' => DB::table('farm_season_archives')->where('farm_season_id', $farmId)->count(),
            // Closed without a frozen copy: closed before farm seasons existed (migration 25). Closed is never "unused".
            'closed_farm_season' => DB::table('farm_seasons')->where('id', $farmId)->where('status', 'closed')
                ->whereNotExists(fn ($e) => $e->from('farm_season_archives')->whereColumn('farm_season_archives.farm_season_id', 'farm_seasons.id'))->count(),
            'planting_groups' => DB::table('planting_groups')->whereIn('id', $groups)->where(fn ($q) => $q
                ->whereExists(fn ($e) => $e->from('activities')->whereColumn('activities.planting_group_id', 'planting_groups.id'))
                ->orWhereExists(fn ($e) => $e->from('harvests')->whereColumn('harvests.planting_group_id', 'planting_groups.id'))
                ->orWhereExists(fn ($e) => $e->from('sale_lines')->whereColumn('sale_lines.planting_group_id', 'planting_groups.id')))->count(),
            'activities' => DB::table('activities')->where(fn ($q) => $q->whereIn('season_id', $seasons)->orWhereIn('planting_group_id', $groups))->count(),
            'sales' => DB::table('sales')->where(fn ($q) => $q->where('farm_season_id', $farmId)->orWhereIn('season_id', $seasons))->count(),
            'cost_allocations' => DB::table('cost_allocations')->whereIn('season_id', $seasons)->count(),
            'depreciation_allocations' => DB::table('depreciation_allocations')->whereIn('season_id', $seasons)->count(),
            'report_snapshots' => DB::table('report_snapshots')->whereIn('season_id', $seasons)->count(),
            'season_cost_lines' => DB::table('season_cost_lines')->join('season_cost_sheets', 'season_cost_sheets.id', '=', 'season_cost_lines.sheet_id')
                ->where('season_cost_sheets.farm_season_id', $farmId)->whereNotNull('season_cost_lines.amount')->count(),
        ];

        return array_values(array_map(fn ($kind) => ['kind' => $kind, 'count' => $counts[$kind]],
            array_keys(array_filter($counts, fn ($count) => $count > 0))));
    }

    /**
     * Deletes the (empty) member seasons of a greenhouse that is being deleted or purged, the way removeMember does:
     * each farm season that loses a member gets a new version, an audit row and a manager-only farm feed row. The
     * greenhouse's own feed rows go with it, so the member tombstones are audit-only.
     *
     * @return array{farm_seasons: list<array{id:string,name:string}>, feed: list<array>}
     */
    public function dropGreenhouseMemberships(User $current, array $op, string $greenhouseId): array
    {
        $members = DB::table('seasons')->where('greenhouse_id', $greenhouseId)->orderBy('id')->lockForUpdate()->get();
        // The audit "before" still lists the greenhouse, so it is read before the memberships go.
        $farms = [];
        foreach ($members->pluck('farm_season_id')->filter()->unique()->sort()->values() as $farmId) {
            $farm = DB::table('farm_seasons')->where('id', $farmId)->lockForUpdate()->first();
            $farms[$farmId] = ['row' => $farm, 'before' => $this->publicRow($farm)];
        }
        foreach ($members as $member) {
            $body = $this->masters->publicRow('seasons', $member);
            DB::table('seasons')->where('id', $member->id)->delete();
            $this->touched($current, $op, 'seasons', $greenhouseId, $body, ['version' => $member->version + 1] + $body, true);
        }
        $result = ['farm_seasons' => [], 'feed' => []];
        foreach ($farms as $farmId => ['row' => $farm, 'before' => $before]) {
            $after = $this->bumpFarm($farm);
            $after['removed_greenhouse_id'] = $greenhouseId;
            DB::table('audit_logs')->insert(['actor_id' => $current->id, 'operation_id' => $op['operation_id'], 'entity_type' => 'farm_season',
                'entity_id' => $farmId, 'action' => 'farm_'.$op['action'], 'version' => $after['version'], 'reason' => $op['payload']['reason'] ?? null,
                'changes' => json_encode(['before' => $before, 'after' => $after], JSON_THROW_ON_ERROR), 'server_at' => now()]);
            $result['farm_seasons'][] = ['id' => $farmId, 'name' => $farm->name];
            $result['feed'][] = ['greenhouse_id' => null, 'audience' => 'manager', 'entity_type' => 'farm_season', 'entity_id' => $farmId,
                'version' => $after['version'], 'body' => $after];
        }

        return $result;
    }

    private function bumpFarm(object $farm, array $extra = []): array
    {
        DB::table('farm_seasons')->where('id', $farm->id)->update($extra + ['version' => $farm->version + 1, 'updated_at' => now()]);

        return $this->publicRow(DB::table('farm_seasons')->where('id', $farm->id)->first());
    }

    private function update(User $current, array $op): array
    {
        $p = $op['payload'];
        $farm = $this->openFarm($op);
        $before = $this->publicRow($farm);
        $key = FarmSeasonMigration::nameKey($p['name']);
        if (DB::table('farm_seasons')->where('name_key', $key)->where('id', '!=', $farm->id)->exists()) {
            throw new DomainFailure('farm_season_name_taken', 'Nama musim sudah dipakai. Pakai nama lain.', 422);
        }
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('id')->lockForUpdate()->get();
        // Same rule as PATCH seasons; a member may already carry an end date.
        abort_if($members->contains(fn ($m) => $m->end_date !== null && $m->end_date < $p['start_date']), 422, 'Tanggal akhir tidak boleh sebelum mulai.');
        $memberBefore = $members->mapWithKeys(fn ($m) => [$m->id => $this->masters->publicRow('seasons', $m)]);
        $now = now();
        $after = $this->bumpFarm($farm, ['name' => trim($p['name']), 'name_key' => $key, 'start_date' => $p['start_date'], 'notes' => $p['notes']]);
        // Every member row is rewritten and fed, even when only the notes changed: one version step per update.
        $feed = [];
        foreach ($members as $member) {
            DB::table('seasons')->where('id', $member->id)->update(['name' => trim($p['name']), 'start_date' => $p['start_date'],
                'version' => $member->version + 1, 'updated_at' => $now]);
            $feed[] = $this->touched($current, $op, 'seasons', $member->greenhouse_id, $memberBefore[$member->id],
                $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $member->id)->first()));
        }

        return ['before' => $before, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }

    private function addMembers(User $current, array $op): array
    {
        $farm = $this->openFarm($op);
        $before = $this->publicRow($farm);
        // A closed member (possible after the backfill) is not an open season, so it needs its own check.
        if (DB::table('seasons')->where('farm_season_id', $farm->id)->whereIn('greenhouse_id', $op['payload']['greenhouse_ids'])->exists()) {
            throw new DomainFailure('already_member', 'Ada greenhouse yang sudah ikut musim ini.', 422);
        }
        $greenhouses = $this->lockedGreenhouses($current, $op['payload']['greenhouse_ids']);
        $now = now();
        $feed = [];
        foreach ($greenhouses as $gh) {
            $feed[] = $this->insertMember($current, $op, $farm->id, $gh, $farm->name, $farm->start_date, $now);
        }

        return ['before' => $before, 'after' => $this->bumpFarm($farm), 'greenhouse_id' => null, 'feed' => $feed];
    }

    private function removeMember(User $current, array $op): array
    {
        $farm = $this->openFarm($op);
        $before = $this->publicRow($farm);
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('id')->lockForUpdate()->get();
        $member = $members->firstWhere('greenhouse_id', strtolower($op['greenhouse_id'])) ?? abort(404, 'Data tidak ditemukan.');
        $this->access->require($current, $member->greenhouse_id);
        if ($members->count() < 2) {
            throw new DomainFailure('last_member', 'Musim harus punya minimal satu greenhouse.', 422);
        }
        foreach (['planting_groups', 'activities', 'sales', 'cost_allocations', 'depreciation_allocations', 'report_snapshots'] as $table) {
            if (DB::table($table)->where('season_id', $member->id)->exists()) {
                throw new DomainFailure('member_has_records', 'Greenhouse ini sudah punya catatan di musim ini, jadi tidak bisa dikeluarkan.', 422);
            }
        }
        $body = $this->masters->publicRow('seasons', $member);
        DB::table('seasons')->where('id', $member->id)->delete();
        $after = $this->bumpFarm($farm);
        $after['removed_greenhouse_id'] = $member->greenhouse_id;
        // The identity reservation stays; the tombstone carries the last row with the next version so clients replace their cached copy.
        $feed = [$this->touched($current, $op, 'seasons', $member->greenhouse_id, $body, ['version' => $member->version + 1] + $body, true)];

        return ['before' => $before, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }

    /**
     * Closes every member at any time, unsold stock included (spec 30 Nov 2026), and ends the running period
     * of each member greenhouse whose running group belongs to this season.
     */
    private function close(User $current, array $op): array
    {
        $farm = $this->openFarm($op);
        $before = $this->publicRow($farm);
        // The frozen copy is taken before the members close, stamped with the closing time, and written in this transaction.
        // Whole seconds: the query grammar stores farm_seasons.closed_at without fractions, and the snapshot must show the same instant.
        $closedAt = CarbonImmutable::now('UTC')->startOfSecond();
        $archive = app(FarmSeasonArchive::class);
        // No sale can commit between this read and the member close: every mutation, sales included, runs in MutationLedger::run, which locks sync_state id=1 first.
        $this->assertNoUnpaidSales($farm->id);
        $snapshot = $archive->snapshot($farm->id, $current, $closedAt, $op['payload']['notes']);
        // Depreciation is booked while the members are still open; it never enters the frozen copy's money.
        $depreciation = app(SeasonDepreciation::class)->onClose($current, $this->members($farm->id), $closedAt);
        // Uang keluar nyata is read after that depreciation, so the report of this close holds it.
        $snapshot['spending'] = $archive->spending($farm->id, $closedAt);
        $feed = $this->setMemberStatus($current, $op, $farm, 'closed');
        $after = $this->bumpFarm($farm, ['status' => 'closed', 'closed_at' => $closedAt, 'closed_by' => $current->id]);
        $archive->write($farm->id, $current, $after['version'], $closedAt, $snapshot);
        $after['close_notes'] = $op['payload']['notes'];

        return ['before' => $before, 'after' => $after, 'greenhouse_id' => null, 'feed' => [...$feed, ...$depreciation['feed']],
            'audits' => $depreciation['audits']];
    }

    private function assertNoUnpaidSales(string $farmId): void
    {
        $count = count(app(FarmSeasonArchive::class)->unpaidSales($farmId));
        if ($count > 0) {
            throw new DomainFailure('unpaid_sales', "Masih ada $count penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu.", 422,
                reasons: [['kind' => 'unpaid_sales', 'count' => $count]]);
        }
    }
    private function reopen(User $current, array $op): array
    {
        $farm = $this->lockedFarm($op);
        abort_if($farm->status === 'open', 422, 'Status musim sudah sesuai permintaan.');
        $before = $this->publicRow($farm);
        $depreciation = app(SeasonDepreciation::class)->onReopen($current, $this->members($farm->id));
        $feed = $this->setMemberStatus($current, $op, $farm, 'open');

        return ['before' => $before, 'after' => $this->bumpFarm($farm, ['status' => 'open', 'closed_at' => null, 'closed_by' => null]),
            'greenhouse_id' => null, 'feed' => [...$feed, ...$depreciation['feed']], 'audits' => $depreciation['audits']];
    }

    /** @return list<object> the farm season's member seasons */
    private function members(string $farmId): array
    {
        return DB::table('seasons')->where('farm_season_id', $farmId)->orderBy('id')->get()->all();
    }

    /** Sets every member season to the status and returns the feed of the changed seasons and greenhouses. */
    private function setMemberStatus(User $current, array $op, object $farm, string $status): array
    {
        $ghIds = DB::table('seasons')->where('farm_season_id', $farm->id)->pluck('greenhouse_id')->all();
        $greenhouses = DB::table('greenhouses')->whereIn('id', $ghIds)->orderBy('id')->lockForUpdate()->get();
        foreach ($greenhouses as $gh) {
            $this->access->require($current, $gh->id);
        }
        if ($status === 'open') {
            self::assertNoOpenSeason($ghIds);
        }
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('id')->lockForUpdate()->get();
        $now = now();
        $feed = [];
        foreach ($members as $member) {
            $memberBefore = $this->masters->publicRow('seasons', $member);
            DB::table('seasons')->where('id', $member->id)->update(['status' => $status, 'version' => $member->version + 1, 'updated_at' => $now]);
            $feed[] = $this->touched($current, $op, 'seasons', $member->greenhouse_id, $memberBefore,
                $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $member->id)->first()));
        }
        if ($status === 'closed') {
            $seasonIds = $members->pluck('id')->all();
            foreach ($greenhouses as $gh) {
                $running = $gh->running_group_id === null ? null : DB::table('planting_groups')->where('id', $gh->running_group_id)->value('season_id');
                if ($running === null || ! in_array($running, $seasonIds, true)) {
                    continue;
                }
                // Same shape as POST greenhouses/{id}/running-period with no group.
                $ghBefore = $this->masters->publicRow('greenhouses', $gh);
                DB::table('greenhouses')->where('id', $gh->id)->update(['running_group_id' => null, 'running_period_reviewed' => true,
                    'version' => $gh->version + 1, 'updated_at' => $now]);
                $feed[] = $this->touched($current, $op, 'greenhouses', $gh->id, $ghBefore,
                    $this->masters->publicRow('greenhouses', DB::table('greenhouses')->where('id', $gh->id)->first()));
            }
        }
        if ($status === 'open') {
            $feed = [...$feed, ...$this->restorePeriods($current, $op, $farm, $greenhouses, $members->pluck('id')->all(), $now)];
        }

        return $feed;
    }

    /**
     * Reopening undoes what the latest close did to running periods (owner decision 2 Dec 2026): each greenhouse whose
     * period that close ended gets the same group back, read from the close's own greenhouse audit row, when the group is
     * still active in this season and the greenhouse has no period of its own meanwhile. The legacy close of one member
     * never ends a period (RunningPeriod::guardMasterChange refuses it), so the legacy reopen has nothing to restore.
     */
    private function restorePeriods(User $current, array $op, object $farm, $greenhouses, array $seasonIds, $now): array
    {
        $close = DB::table('audit_logs')->whereIn('entity_type', ['farm_season', 'farm_seasons'])->where('entity_id', $farm->id)
            ->where('action', 'close')->orderByDesc('id')->value('operation_id');
        if ($close === null) {
            return [];
        }
        $feed = [];
        $ended = DB::table('audit_logs')->where('operation_id', $close)->where('entity_type', 'greenhouses')->where('action', 'farm_close')->get();
        foreach ($ended as $row) {
            $groupId = json_decode($row->changes, true, flags: JSON_THROW_ON_ERROR)['before']['running_group_id'] ?? null;
            $gh = DB::table('greenhouses')->where('id', $row->entity_id)->first();
            if ($groupId === null || $gh === null || ! $gh->active || ! $greenhouses->contains('id', $gh->id) || $gh->running_group_id !== null) {
                continue;
            }
            $group = DB::table('planting_groups')->where('id', $groupId)->first();
            if ($group === null || ! $group->active || ! in_array($group->season_id, $seasonIds, true)) {
                continue;
            }
            $ghBefore = $this->masters->publicRow('greenhouses', $gh);
            DB::table('greenhouses')->where('id', $gh->id)->update(['running_group_id' => $groupId, 'running_period_reviewed' => true,
                'version' => $gh->version + 1, 'updated_at' => $now]);
            $feed[] = $this->touched($current, $op, 'greenhouses', $gh->id, $ghBefore,
                $this->masters->publicRow('greenhouses', DB::table('greenhouses')->where('id', $gh->id)->first()));
        }

        return $feed;
    }

    /**
     * POST seasons from old clients: each new season gets its own farm season. A taken farm season name gets a number
     * suffix instead of a refusal (owner ruling 1 Dec 2026); the member keeps the typed name. Runs inside the caller's ledger.
     */
    public function createForLegacySeason(string $greenhouseId, string $name, string $startDate): string
    {
        DB::table('greenhouses')->where('id', $greenhouseId)->lockForUpdate()->first() ?? abort(404, 'Data tidak ditemukan.');
        self::assertNoOpenSeason([$greenhouseId]);
        $id = (string) Str::uuid();
        app(EntityIdentity::class)->claim('farm_season', $id);
        $farmName = FarmSeasonMigration::freeName(trim($name));
        DB::table('farm_seasons')->insert(['id' => $id, 'name' => $farmName, 'name_key' => FarmSeasonMigration::nameKey($farmName),
            'start_date' => $startDate, 'notes' => null, 'status' => 'open', 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);

        return $id;
    }

    public function memberCount(string $farmSeasonId): int
    {
        return DB::table('seasons')->where('farm_season_id', $farmSeasonId)->count();
    }

    /**
     * Copies a legacy PATCH seasons of the only member onto its farm season. The typed name is kept when no other farm
     * season holds it, otherwise it gets a number suffix like POST seasons; the member keeps the typed name.
     * A null field was not changed on the member and stays as it is on the farm season.
     */
    public function mirrorLegacyDetails(string $farmSeasonId, ?string $name, ?string $startDate): void
    {
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->lockForUpdate()->first() ?? abort(404, 'Data tidak ditemukan.');
        $changes = $startDate === null ? [] : ['start_date' => $startDate];
        if ($name !== null) {
            $farmName = FarmSeasonMigration::freeName(trim($name), $farm->id);
            $changes += ['name' => $farmName, 'name_key' => FarmSeasonMigration::nameKey($farmName)];
        }
        DB::table('farm_seasons')->where('id', $farm->id)->update($changes + ['version' => $farm->version + 1, 'updated_at' => now()]);
    }

    /**
     * Copies a legacy close/reopen of the only member onto its farm season; a close writes the frozen copy like the farm close,
     * except that the member is already closed when the snapshot is taken.
     */
    public function mirrorLegacyStatus(string $farmSeasonId, string $status, User $actor, ?string $notes = null): void
    {
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->lockForUpdate()->first() ?? abort(404, 'Data tidak ditemukan.');
        $closed = $status === 'closed';
        $closedAt = CarbonImmutable::now('UTC')->startOfSecond();
        // No sale can commit between this read and the close: every mutation, sales included, runs in MutationLedger::run, which locks sync_state id=1 first.
        if ($closed) {
            $this->assertNoUnpaidSales($farm->id);
        }
        $snapshot = $closed ? app(FarmSeasonArchive::class)->snapshot($farm->id, $actor, $closedAt, $notes) : null;
        DB::table('farm_seasons')->where('id', $farm->id)->update(['status' => $status, 'closed_at' => $closed ? $closedAt : null,
            'closed_by' => $closed ? $actor->id : null, 'version' => $farm->version + 1, 'updated_at' => now()]);
        if ($closed) {
            // MasterService books the legacy close's depreciation before calling this, so spending holds it.
            $snapshot['spending'] = app(FarmSeasonArchive::class)->spending($farm->id, $closedAt);
            app(FarmSeasonArchive::class)->write($farm->id, $actor, $farm->version + 1, $closedAt, $snapshot);
        }
    }
}
