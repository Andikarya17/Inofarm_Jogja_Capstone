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
                default => abort(422, 'Aksi tidak dikenal.'),
            };
        });
    }

    private function create(User $current, array $op): array
    {
        $p = $op['payload'];
        $ids = $p['greenhouse_ids'];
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
        $key = FarmSeasonMigration::nameKey($p['name']);
        if (DB::table('farm_seasons')->where('name_key', $key)->exists()) {
            throw new DomainFailure('farm_season_name_taken', 'Nama musim sudah dipakai. Pakai nama lain.', 422);
        }
        $now = now();
        DB::table('farm_seasons')->insert(['id' => $op['entity_id'], 'name' => trim($p['name']), 'name_key' => $key, 'start_date' => $p['start_date'],
            'notes' => $p['notes'], 'status' => 'open', 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);
        $feed = [];
        foreach ($greenhouses as $gh) {
            $seasonId = (string) Str::uuid();
            // The max('sequence') read is race-free only because the ledger holds the global sync_state lock.
            app(EntityIdentity::class)->claim('seasons', $seasonId);
            DB::table('seasons')->insert(['id' => $seasonId, 'greenhouse_id' => $gh->id, 'name' => trim($p['name']), 'start_date' => $p['start_date'],
                'end_date' => null, 'status' => 'open', 'sequence' => (int) DB::table('seasons')->where('greenhouse_id', $gh->id)->max('sequence') + 1,
                'farm_season_id' => $op['entity_id'], 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);
            $feed[] = ['greenhouse_id' => $gh->id, 'entity_type' => 'seasons', 'entity_id' => $seasonId, 'version' => 1, 'audience' => 'all',
                'body' => $this->masters->publicRow('seasons', DB::table('seasons')->where('id', $seasonId)->first())];
        }
        $after = $this->publicRow(DB::table('farm_seasons')->where('id', $op['entity_id'])->first());

        return ['before' => null, 'after' => $after, 'greenhouse_id' => null, 'feed' => $feed];
    }
}
