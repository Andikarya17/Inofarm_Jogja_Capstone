<?php

namespace App\Domain\Cultivation;

use App\Domain\Attachments\PrivateEvidenceStore;
use App\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

/**
 * Removes a trial greenhouse with every record it holds (laptop only, 2 Dec 2026). The one exception to "no hard
 * delete" for records; it ends with the same order as MasterDeletion::deleteGreenhouse. Old audit rows, receipts and
 * entity identities stay; frozen copies of closed farm seasons are never touched.
 */
final class GreenhousePurge
{
    private const FINANCE = ['sales', 'expenses', 'cost_allocations', 'assets', 'depreciation_allocations', 'report_snapshots', 'investment_scenarios'];

    /** @return array<string, list<string>> ids per table of everything the greenhouse owns, deepest last */
    private function rows(string $id): array
    {
        $ids = fn ($query) => $query->pluck('id')->map(fn ($value) => (string) $value)->all();
        $seasons = $ids(DB::table('seasons')->where('greenhouse_id', $id));
        $groups = $ids(DB::table('planting_groups')->whereIn('season_id', $seasons));
        $activities = $ids(DB::table('activities')->where(fn ($q) => $q->whereIn('season_id', $seasons)->orWhereIn('planting_group_id', $groups)));
        $harvests = $ids(DB::table('harvests')->whereIn('planting_group_id', $groups));
        $items = $ids(DB::table('harvest_items')->whereIn('harvest_id', $harvests));
        $sales = $ids(DB::table('sales')->where(fn ($q) => $q->where('greenhouse_id', $id)->orWhereIn('season_id', $seasons)
            ->orWhereIn('id', DB::table('sale_lines')->where('greenhouse_id', $id)->orWhereIn('planting_group_id', $groups)->select('sale_id'))
            ->orWhereIn('id', DB::table('sale_items')->whereIn('harvest_item_id', $items)->select('sale_id'))));
        $expenses = $ids(DB::table('expenses')->where('greenhouse_id', $id));
        $assets = $ids(DB::table('assets')->where('greenhouse_id', $id));
        $scenarios = $ids(DB::table('investment_scenarios')->where('greenhouse_id', $id));

        return [
            'seasons' => $seasons, 'planting_groups' => $groups, 'activities' => $activities,
            'activity_materials' => $ids(DB::table('activity_materials')->whereIn('activity_id', $activities)),
            'activity_reference_snapshots' => DB::table('activity_reference_snapshots')->whereIn('activity_id', $activities)->pluck('activity_id')->all(),
            'activity_reviews' => $ids(DB::table('activity_reviews')->whereIn('activity_id', $activities)),
            'harvests' => $harvests, 'harvest_items' => $items,
            'harvest_reference_snapshots' => DB::table('harvest_reference_snapshots')->whereIn('harvest_id', $harvests)->pluck('harvest_id')->all(),
            'harvest_reviews' => $ids(DB::table('harvest_reviews')->whereIn('harvest_id', $harvests)),
            'sales' => $sales, 'sale_lines' => $ids(DB::table('sale_lines')->whereIn('sale_id', $sales)),
            'sale_items' => $ids(DB::table('sale_items')->whereIn('sale_id', $sales)),
            'expenses' => $expenses,
            'cost_allocations' => $ids(DB::table('cost_allocations')->where(fn ($q) => $q->whereIn('expense_id', $expenses)->orWhereIn('season_id', $seasons))),
            'assets' => $assets,
            'depreciation_allocations' => $ids(DB::table('depreciation_allocations')->where(fn ($q) => $q->whereIn('asset_id', $assets)
                ->orWhere('greenhouse_id', $id)->orWhereIn('season_id', $seasons))),
            'investment_scenarios' => $scenarios,
            'investment_cash_flow_versions' => DB::table('investment_cash_flow_versions')->whereIn('scenario_id', $scenarios)->pluck('scenario_id')->all(),
            'report_snapshots' => $ids(DB::table('report_snapshots')->where(fn ($q) => $q->where('greenhouse_id', $id)
                ->orWhereIn('season_id', $seasons)->orWhereIn('scenario_id', $scenarios))),
            'record_attachments' => $ids(DB::table('record_attachments')->where('greenhouse_id', $id)),
            'schedules' => $ids(DB::table('schedules')->whereIn('planting_group_id', $groups)),
            'targets' => $ids(DB::table('targets')->whereIn('planting_group_id', $groups)),
        ] + array_combine(['materials', 'units', 'varieties', 'grades', 'expense_categories', 'greenhouse_assignments'], array_map(
            fn ($table) => $ids(DB::table($table)->where('greenhouse_id', $id)),
            ['materials', 'units', 'varieties', 'grades', 'expense_categories', 'greenhouse_assignments'])) + [
            'change_feed' => DB::table('change_feed')->where('greenhouse_id', $id)->pluck('sequence')->all(),
        ];
    }

    /** @return array{tables: array<string,int>, farm_seasons: list<array{id:string,name:string,last_member:bool}>} */
    public function plan(string $id): array
    {
        $farms = DB::table('farm_seasons')->whereIn('id', DB::table('seasons')->where('greenhouse_id', $id)->whereNotNull('farm_season_id')->select('farm_season_id'))
            ->orderBy('name')->get(['id', 'name']);

        return ['tables' => array_map('count', $this->rows($id)),
            'farm_seasons' => $farms->map(fn ($farm) => ['id' => $farm->id, 'name' => $farm->name,
                'last_member' => DB::table('seasons')->where('farm_season_id', $farm->id)->count() === 1])->all()];
    }

    /**
     * Farm seasons that may disappear with this command: two or more members, every one of them in $batch, never closed.
     * Taken once before the first purge, because the last member is alone by the time its turn comes.
     *
     * @return list<string>
     */
    public function farmsPurgedTogether(array $batch): array
    {
        return DB::table('seasons')->whereIn('greenhouse_id', $batch)->whereNotNull('farm_season_id')->distinct()->pluck('farm_season_id')
            ->filter(fn ($farm) => DB::table('seasons')->where('farm_season_id', $farm)->count() >= 2
                && DB::table('seasons')->where('farm_season_id', $farm)->whereNotIn('greenhouse_id', $batch)->doesntExist()
                && DB::table('farm_season_archives')->where('farm_season_id', $farm)->doesntExist()
                && DB::table('farm_seasons')->where('id', $farm)->where('status', 'closed')->doesntExist())->values()->all();
    }

    /**
     * Reasons the greenhouse may not be purged. A farm season may lose its last member only when it is one of
     * $farmsTogether (farmsPurgedTogether).
     *
     * @return list<string>
     */
    public function refusals(string $id, bool $includeFinance, array $farmsTogether): array
    {
        $rows = $this->rows($id);
        $refusals = [];
        $finance = array_filter(self::FINANCE, fn ($table) => $rows[$table] !== []);
        if ($finance !== [] && ! $includeFinance) {
            $refusals[] = 'Ada catatan keuangan ('.implode(', ', $finance).'). Ulangi dengan --include-finance bila memang data uji coba.';
        }
        $sharedSale = DB::table('sale_lines')->whereIn('sale_id', $rows['sales'])->whereNotIn('planting_group_id', $rows['planting_groups'])->exists()
            || DB::table('sale_items')->whereIn('sale_id', $rows['sales'])->whereNotIn('harvest_item_id', $rows['harvest_items'])->exists();
        if ($sharedSale) {
            $refusals[] = 'Ada penjualan lintas greenhouse yang barisnya dari greenhouse lain. Satu penjualan tidak boleh dihapus sebagian.';
        }
        $sharedCost = DB::table('cost_allocations')->whereIn('id', $rows['cost_allocations'])
            ->where(fn ($q) => $q->whereNotIn('expense_id', $rows['expenses'])->orWhereNotIn('season_id', $rows['seasons']))->exists()
            || DB::table('depreciation_allocations')->whereIn('id', $rows['depreciation_allocations'])
                ->where(fn ($q) => $q->whereNotIn('asset_id', $rows['assets'])->orWhere('greenhouse_id', '!=', $id))->exists()
            || DB::table('assets')->whereIn('expense_id', $rows['expenses'])->whereNotIn('id', $rows['assets'])->exists();
        if ($sharedCost) {
            $refusals[] = 'Ada biaya, alokasi atau aset yang terhubung ke greenhouse lain.';
        }
        foreach ($this->plan($id)['farm_seasons'] as $farm) {
            if (DB::table('farm_season_archives')->where('farm_season_id', $farm['id'])->exists()
                || DB::table('farm_seasons')->where('id', $farm['id'])->where('status', 'closed')->exists()) {
                $refusals[] = 'Greenhouse ini anggota '.$farm['name'].' yang sudah ditutup. Angka musim itu harus tetap utuh.';
            } elseif ($farm['last_member'] && ! in_array($farm['id'], $farmsTogether, true)) {
                $refusals[] = 'Greenhouse ini satu-satunya anggota '.$farm['name'].'. Hapus musimnya dulu, atau purge semua anggotanya bersama.';
            } elseif ($farm['last_member'] && ! $includeFinance && DB::table('season_cost_lines')->join('season_cost_sheets', 'season_cost_sheets.id', '=', 'season_cost_lines.sheet_id')
                ->where('season_cost_sheets.farm_season_id', $farm['id'])->whereNotNull('season_cost_lines.amount')->exists()) {
                $refusals[] = 'Biaya standar '.$farm['name'].' sudah diisi dan ikut terhapus bersama musimnya. Ulangi dengan --include-finance.';
            }
        }

        return $refusals;
    }

    /**
     * Deletes everything in one transaction. Throws when a refusal appears meanwhile; returns the plan it executed.
     */
    public function purge(string $id, ?int $actorId, bool $includeFinance, array $farmsTogether): array
    {
        $blobs = [];
        $plan = DB::transaction(function () use ($id, $actorId, $includeFinance, $farmsTogether, &$blobs) {
            // Same global lock as MutationLedger::run, so feed sequences keep commit order.
            DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
            $gh = DB::table('greenhouses')->where('id', $id)->lockForUpdate()->first() ?? throw new \RuntimeException('Greenhouse tidak ditemukan.');
            $refusals = $this->refusals($id, $includeFinance, $farmsTogether);
            if ($refusals !== []) {
                throw new \RuntimeException(implode(' ', $refusals));
            }
            $plan = $this->plan($id);
            $rows = $this->rows($id);
            $actor = User::findOrFail($actorId ?? User::where('role', 'manager')->where('active', true)->orderBy('id')->value('id'));
            $op = ['operation_id' => (string) Str::uuid(), 'action' => 'purge', 'payload' => ['reason' => 'Purge greenhouse uji coba '.$gh->name]];
            $now = now();
            $feed = [];
            // A sale of this greenhouse alone can still carry a farm feed row (greenhouse_id null); managers must drop it too.
            foreach (DB::table('sales')->whereIn('id', $rows['sales'])->whereNull('greenhouse_id')->get() as $sale) {
                $feed[] = ['greenhouse_id' => null, 'audience' => 'manager', 'entity_type' => 'sale', 'entity_id' => $sale->id,
                    'version' => $sale->version + 1, 'tombstone' => true, 'body' => ['id' => $sale->id, 'version' => $sale->version + 1, 'deleted' => true]];
            }
            $blobs = DB::table('record_attachments')->whereIn('id', $rows['record_attachments'])->pluck('sha256')->unique()->all();
            $delete = fn (string $table, string $column = 'id') => DB::table($table)->whereIn($column, $rows[$table])->delete();
            $delete('activity_reviews');
            $delete('activity_materials');
            $delete('activity_reference_snapshots', 'activity_id');
            $delete('record_attachments');
            $delete('activities');
            $delete('sale_items');
            $delete('sale_lines');
            $delete('sales');
            $delete('harvest_reviews');
            $delete('harvest_reference_snapshots', 'harvest_id');
            $delete('harvest_items');
            $delete('harvests');
            $delete('depreciation_allocations');
            $delete('cost_allocations');
            $delete('report_snapshots');
            $delete('investment_cash_flow_versions', 'scenario_id');
            $delete('investment_scenarios');
            $delete('assets');
            $delete('expenses');
            $emptied = array_values(array_filter($plan['farm_seasons'], fn ($farm) => $farm['last_member']));
            $result = app(MasterDeletion::class)->deleteGreenhouse($actor, $op, $id);
            $feed = [...$feed, ...array_values(array_filter($result['feed'], fn ($entry) => ! in_array($entry['entity_id'], array_column($emptied, 'id'), true)))];
            foreach ($emptied as $farm) {
                $feed[] = $this->deleteFarmSeason($actor, $op, $farm['id']);
            }
            foreach ($feed as $entry) {
                DB::table('change_feed')->insert(['greenhouse_id' => $entry['greenhouse_id'], 'audience' => $entry['audience'],
                    'entity_type' => $entry['entity_type'], 'entity_id' => $entry['entity_id'], 'version' => $entry['version'],
                    'tombstone' => $entry['tombstone'] ?? false, 'body' => json_encode($entry['body'], JSON_THROW_ON_ERROR), 'committed_at' => $now]);
            }
            $before = (array) $gh;
            DB::table('audit_logs')->insert(['actor_id' => $actor->id, 'operation_id' => $op['operation_id'], 'entity_type' => 'greenhouses',
                'entity_id' => $id, 'action' => 'purge', 'version' => $gh->version + 1, 'reason' => $op['payload']['reason'],
                'changes' => json_encode(['before' => [...$plan, 'greenhouse' => $before], 'after' => null], JSON_THROW_ON_ERROR), 'server_at' => $now]);

            return $plan;
        }, 3);
        foreach ($blobs as $sha) {
            app(PrivateEvidenceStore::class)->forget($sha);
        }

        return $plan;
    }

    /** The farm season's last member left with this purge; it never had a frozen copy (refusals checked that). */
    private function deleteFarmSeason(User $actor, array $op, string $farmId): array
    {
        $farm = DB::table('farm_seasons')->where('id', $farmId)->lockForUpdate()->first();
        $body = app(FarmSeasonService::class)->publicRow($farm);
        $sheets = DB::table('season_cost_sheets')->where('farm_season_id', $farmId)->pluck('id')->all();
        DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->delete();
        DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
        DB::table('farm_seasons')->where('id', $farmId)->delete();
        $after = [...$body, 'version' => $body['version'] + 1, 'deleted' => true];
        DB::table('audit_logs')->insert(['actor_id' => $actor->id, 'operation_id' => $op['operation_id'], 'entity_type' => 'farm_season',
            'entity_id' => $farmId, 'action' => 'farm_purge', 'version' => $after['version'], 'reason' => $op['payload']['reason'],
            'changes' => json_encode(['before' => $body, 'after' => $after], JSON_THROW_ON_ERROR), 'server_at' => now()]);

        return ['greenhouse_id' => null, 'audience' => 'manager', 'entity_type' => 'farm_season', 'entity_id' => $farmId,
            'version' => $after['version'], 'tombstone' => true, 'body' => $after];
    }
}
