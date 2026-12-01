<?php

namespace App\Domain\Cultivation;

use App\Domain\Contracts\DomainFailure;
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

        return DB::table('farm_seasons')->orderByDesc('start_date')->orderBy('name')->get()->map(fn ($farm) => $this->publicRow($farm))->all();
    }

    public function show(User $actor, string $id): array
    {
        $this->access->manager($actor);

        return $this->publicRow(DB::table('farm_seasons')->where('id', $id)->first() ?? abort(404, 'Data tidak ditemukan.'));
    }

    public function publicRow(object $farm): array
    {
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('seasons.farm_season_id', $farm->id)->orderBy('greenhouses.name')->orderBy('seasons.id')
            ->get(['seasons.id', 'seasons.greenhouse_id', 'seasons.status', 'greenhouses.name as greenhouse_name', 'greenhouses.active as greenhouse_active']);
        $seasonIds = $members->pluck('id')->all();
        $groups = DB::table('planting_groups')->join('varieties', 'varieties.id', '=', 'planting_groups.variety_id')
            ->whereIn('planting_groups.season_id', $seasonIds)->orderBy('planting_groups.sowing_date')->orderBy('planting_groups.id')
            ->get(['planting_groups.id', 'planting_groups.season_id', 'planting_groups.sowing_date', 'varieties.name as variety_name'])->groupBy('season_id');
        $harvested = DB::table('harvest_items as item')->join('harvests as harvest', 'harvest.id', '=', 'item.harvest_id')
            ->join('planting_groups as grp', 'grp.id', '=', 'harvest.planting_group_id')->whereIn('grp.season_id', $seasonIds)
            ->where('harvest.record_state', 'active')->where('item.active', true)->groupBy('grp.season_id')
            ->selectRaw('grp.season_id, CAST(SUM(item.weight_kg) AS DECIMAL(20,6)) AS kg')->pluck('kg', 'season_id');
        $sales = DB::table('sales')->whereIn('season_id', $seasonIds)->where('record_state', 'active')->where('payment_status', 'paid')
            ->selectRaw('CAST(COALESCE(SUM(total_amount), 0) AS DECIMAL(20,2)) AS total')->value('total');

        return ['id' => $farm->id, 'name' => $farm->name, 'start_date' => $farm->start_date, 'notes' => $farm->notes, 'status' => $farm->status,
            'closed_at' => $farm->closed_at === null ? null : CarbonImmutable::parse($farm->closed_at, 'UTC')->toISOString(),
            'closed_by_name' => $farm->closed_by === null ? null : DB::table('users')->where('id', $farm->closed_by)->value('name'),
            'version' => (int) $farm->version,
            'created_at' => CarbonImmutable::parse($farm->created_at, 'UTC')->toISOString(),
            'updated_at' => CarbonImmutable::parse($farm->updated_at, 'UTC')->toISOString(),
            'members' => $members->map(fn ($m) => ['season_id' => $m->id, 'greenhouse_id' => $m->greenhouse_id, 'greenhouse_name' => $m->greenhouse_name,
                'greenhouse_active' => (bool) $m->greenhouse_active, 'status' => $m->status,
                'groups' => ($groups[$m->id] ?? collect())->map(fn ($g) => ['id' => $g->id, 'variety_name' => $g->variety_name, 'sowing_date' => $g->sowing_date])->values()->all(),
                'harvested_kg' => (string) ($harvested[$m->id] ?? '0.000000')])->values()->all(),
            'sales_amount' => (string) ($sales ?? '0.00')];
    }

    public function mutate(User $actor, array $op): array
    {
        return $this->ledger->run($actor, $op, fn (User $current) => $this->access->manager($current), function (User $current) use ($op) {
            return match ($op['action']) {
                'create' => $this->create($current, $op),
                'update' => $this->update($current, $op),
                'add_members' => $this->addMembers($current, $op),
                'remove_member' => $this->removeMember($current, $op),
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
            $feed[] = $this->insertMember($op['entity_id'], $gh, trim($p['name']), $p['start_date'], $now);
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
        $busy = DB::table('seasons')->whereIn('greenhouse_id', $ids)->where('status', 'open')->exists();
        if ($busy) {
            throw new DomainFailure('greenhouse_in_open_season', 'Ada greenhouse yang masih ikut musim lain yang berjalan. Tutup atau keluarkan dulu dari musim itu.', 422);
        }

        return $greenhouses;
    }

    /** Inserts one open member season and returns its feed entry. */
    private function insertMember(string $farmId, object $gh, string $name, string $startDate, $now): array
    {
        $seasonId = (string) Str::uuid();
        // The max('sequence') read is race-free only because the ledger holds the global sync_state lock.
        app(EntityIdentity::class)->claim('seasons', $seasonId);
        DB::table('seasons')->insert(['id' => $seasonId, 'greenhouse_id' => $gh->id, 'name' => $name, 'start_date' => $startDate,
            'end_date' => null, 'status' => 'open', 'sequence' => (int) DB::table('seasons')->where('greenhouse_id', $gh->id)->max('sequence') + 1,
            'farm_season_id' => $farmId, 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);

        return ['greenhouse_id' => $gh->id, 'entity_type' => 'seasons', 'entity_id' => $seasonId, 'version' => 1, 'audience' => 'all',
            'body' => $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $seasonId)->first())];
    }

    /** Loads the farm season locked, checks the version and refuses a closed one. */
    private function openFarm(array $op): object
    {
        $farm = DB::table('farm_seasons')->where('id', $op['entity_id'])->lockForUpdate()->first() ?? abort(404, 'Data tidak ditemukan.');
        $this->ledger->version($farm, $op['base_version'], $this->publicRow($farm));
        if ($farm->status !== 'open') {
            throw new DomainFailure('farm_season_closed', 'Musim sudah ditutup, tidak bisa diubah.', 422);
        }

        return $farm;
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
        $now = now();
        $after = $this->bumpFarm($farm, ['name' => trim($p['name']), 'name_key' => $key, 'start_date' => $p['start_date'], 'notes' => $p['notes']]);
        // Every member row is rewritten and fed, even when only the notes changed: one version step per update.
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('id')->lockForUpdate()->get();
        $feed = [];
        foreach ($members as $member) {
            DB::table('seasons')->where('id', $member->id)->update(['name' => trim($p['name']), 'start_date' => $p['start_date'],
                'version' => $member->version + 1, 'updated_at' => $now]);
            $feed[] = ['greenhouse_id' => $member->greenhouse_id, 'entity_type' => 'seasons', 'entity_id' => $member->id, 'version' => $member->version + 1,
                'audience' => 'all', 'body' => $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $member->id)->first())];
        }

        return ['before' => $before, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }

    private function addMembers(User $current, array $op): array
    {
        $farm = $this->openFarm($op);
        $before = $this->publicRow($farm);
        $greenhouses = $this->lockedGreenhouses($current, $op['payload']['greenhouse_ids']);
        $now = now();
        $feed = [];
        foreach ($greenhouses as $gh) {
            $feed[] = $this->insertMember($farm->id, $gh, $farm->name, $farm->start_date, $now);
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
        $feed = [['greenhouse_id' => $member->greenhouse_id, 'entity_type' => 'seasons', 'entity_id' => $member->id, 'version' => $member->version + 1,
            'audience' => 'all', 'body' => ['version' => $member->version + 1] + $body, 'tombstone' => true]];

        return ['before' => $before, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }
}
