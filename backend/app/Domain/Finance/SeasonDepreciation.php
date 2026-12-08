<?php

namespace App\Domain\Finance;

use App\Domain\Identity\EntityIdentity;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

/**
 * Penyusutan otomatis (spec 8 Dec 2026, Fase 2): closing a member season books depreciation for every active asset of
 * its greenhouse, inside the close operation; reopening cancels it. Called from both farm season and legacy season
 * close/reopen. Returns companion audits and feed rows for MutationLedger.
 */
final class SeasonDepreciation
{
    public function __construct(private AssetService $assets) {}

    /**
     * @param  list<object>  $memberSeasons  rows of `seasons` about to close (still open)
     * @return array{audits: list<array>, feed: list<array>}
     */
    public function onClose(User $actor, array $memberSeasons, CarbonImmutable $closedAt): array
    {
        $date = $closedAt->setTimezone('Asia/Jakarta')->toDateString();
        $out = ['audits' => [], 'feed' => []];
        $now = now();
        foreach ($memberSeasons as $season) {
            if ($season->status !== 'open') {
                continue;
            }
            // Inactive greenhouses keep their assets depreciating, like "musim selesai utuh".
            $assets = DB::table('assets')->where('greenhouse_id', $season->greenhouse_id)->where('record_state', 'active')
                ->where('in_service_date', '<=', $date)->orderBy('id')->lockForUpdate()->get();
            foreach ($assets as $asset) {
                $allocations = DB::table('depreciation_allocations')->where('asset_id', $asset->id)->orderBy('id')->lockForUpdate()->get();
                // A season the manager already depreciated by hand is not depreciated twice.
                if ($allocations->contains(fn ($a) => $a->origin === 'manual' && $a->record_state === 'active' && $a->season_id === $season->id)) {
                    continue;
                }
                $own = $allocations->first(fn ($a) => $a->origin === 'auto' && $a->usage_reference === $season->id);
                $byYear = [];
                $total = '0.00';
                foreach ($allocations as $a) {
                    if ($a->record_state === 'active' && $a->id !== $own?->id) {
                        $byYear[(int) $a->usage_year] = bcadd($byYear[(int) $a->usage_year] ?? '0', $a->amount, 2);
                        $total = bcadd($total, $a->amount, 2);
                    }
                }
                $row = DepreciationPerSeason::compute($asset->cost, $asset->residual, (int) $asset->life_years, $asset->in_service_date,
                    $season->start_date, $date, $byYear, $total);
                // asset_unique_period: another allocation of the asset (even cancelled) may already hold this exact period.
                if ($row === null || $allocations->contains(fn ($a) => $a->id !== $own?->id
                    && $a->period_start === $row['period_start'] && $a->period_end === $row['period_end'])) {
                    continue;
                }
                $values = ['asset_version' => $asset->version, 'season_id' => $season->id, 'usage_year' => $row['usage_year'],
                    'period_start' => $row['period_start'], 'period_end' => $row['period_end'], 'amount' => $row['amount'],
                    'year_budget' => $row['year_budget'], 'allocation_basis' => 'Otomatis: tutup '.$season->name,
                    'formula_version' => $row['formula_version'], 'record_state' => 'active', 'updated_at' => $now];
                if ($own !== null) {
                    DB::table('depreciation_allocations')->where('id', $own->id)->update([...$values, 'version' => $own->version + 1]);
                    $this->companion($out, $asset->greenhouse_id, 'update', $this->assets->publicRow($own), $own->id);
                } else {
                    $id = (string) Str::uuid();
                    app(EntityIdentity::class)->claim('depreciation_allocation', $id);
                    DB::table('depreciation_allocations')->insert([...$values, 'id' => $id, 'asset_id' => $asset->id,
                        'greenhouse_id' => $asset->greenhouse_id, 'usage_reference' => $season->id, 'origin' => 'auto', 'version' => 1,
                        'recorded_by' => $actor->id, 'created_at' => $now]);
                    $this->companion($out, $asset->greenhouse_id, 'create', null, $id);
                }
            }
        }

        return $out;
    }

    /**
     * @param  list<object>  $memberSeasons  rows of `seasons` about to reopen
     * @return array{audits: list<array>, feed: list<array>}
     */
    public function onReopen(User $actor, array $memberSeasons): array
    {
        $out = ['audits' => [], 'feed' => []];
        $rows = DB::table('depreciation_allocations')->where('origin', 'auto')->where('record_state', 'active')
            ->whereIn('season_id', array_column($memberSeasons, 'id'))->orderBy('id')->lockForUpdate()->get();
        $now = now();
        foreach ($rows as $row) {
            DB::table('depreciation_allocations')->where('id', $row->id)->update(['record_state' => 'cancelled', 'version' => $row->version + 1, 'updated_at' => $now]);
            $this->companion($out, $row->greenhouse_id, 'cancel', $this->assets->publicRow($row), $row->id);
        }

        return $out;
    }

    private function companion(array &$out, string $greenhouseId, string $action, ?array $before, string $id): void
    {
        $after = $this->assets->publicRow(DB::table('depreciation_allocations')->where('id', $id)->first());
        $out['audits'][] = ['entity_type' => 'depreciation_allocation', 'entity_id' => $id, 'action' => $action, 'before' => $before, 'after' => $after];
        $out['feed'][] = ['greenhouse_id' => $greenhouseId, 'audience' => 'manager', 'entity_type' => 'depreciation_allocation', 'entity_id' => $id,
            'version' => $after['version'], 'body' => $after];
    }
}
