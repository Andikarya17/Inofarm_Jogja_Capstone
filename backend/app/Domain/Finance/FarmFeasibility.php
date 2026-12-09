<?php

namespace App\Domain\Finance;

use App\Domain\Identity\GreenhouseAccess;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

/**
 * Kelayakan kebun (Fase 4, KF-11): initial outlay, cash per year and NPV/IRR/PP/DPP for the whole farm, computed on
 * read from assets, paid sales and farm season cost sheets. Nothing is stored. All dates are WIB calendar dates.
 */
final class FarmFeasibility
{
    public function __construct(private GreenhouseAccess $access, private SeasonOverview $overview) {}

    public function build(User $actor, ?string $baseDate, int $horizonYears, ?string $ratePercent, ?string $projection, ?CarbonImmutable $today = null): array
    {
        $this->access->manager($actor);
        $today = ($today ?? CarbonImmutable::now('Asia/Jakarta'))->format('Y-m-d');
        $projection = $projection === null ? null : bcadd($projection, '0', 2);
        $farms = $this->overview->farmSeasons($actor);
        usort($farms, fn ($a, $b) => strcmp($a['start_date'], $b['start_date']) ?: strcmp($a['name'], $b['name']));
        $baseDate ??= $farms[0]['start_date'] ?? null;
        $head = ['has_data' => $baseDate !== null, 'base_date' => $baseDate, 'horizon_years' => $horizonYears, 'rate_percent' => $ratePercent,
            'projection' => $projection, 'today' => $today, 'formula_version' => InvestmentEvaluation::VERSION];
        if ($baseDate === null) {
            return [...$head, 'initial' => ['amount' => '0.00', 'assets' => []], 'years' => [], 'metrics' => null];
        }

        $base = CarbonImmutable::createFromFormat('!Y-m-d', $baseDate, 'Asia/Jakarta');
        // Everything bought before the end of year 1, earlier purchases included, is the initial outlay.
        $assets = DB::table('assets')->join('greenhouses', 'greenhouses.id', '=', 'assets.greenhouse_id')->where('assets.record_state', 'active')
            ->where('assets.in_service_date', '<', $base->addYearsNoOverflow(1)->format('Y-m-d'))
            ->orderBy('assets.in_service_date')->orderBy('assets.name')->orderBy('assets.id')
            ->get(['assets.id', 'assets.name', 'greenhouses.name as greenhouse_name', 'assets.in_service_date', 'assets.cost'])
            ->map(fn ($asset) => (array) $asset)->all();
        $outlay = array_reduce($assets, fn ($sum, $asset) => bcadd($sum, $asset['cost'], 2), '0.00');

        $years = [];
        for ($year = 1; $year <= $horizonYears; $year++) {
            // Counted from the base date each time, so 29 February never drifts into March.
            $from = $base->addYearsNoOverflow($year - 1);
            $to = $base->addYearsNoOverflow($year);
            [$start, $end] = [$from->format('Y-m-d'), $to->format('Y-m-d')];
            $inside = array_values(array_filter($farms, fn ($farm) => $farm['start_date'] >= $start && $farm['start_date'] < $end));
            $cost = '0.00';
            $reasons = [];
            foreach ($inside as $farm) {
                $own = $this->standardCost($farm);
                if ($own === null) {
                    $reasons[] = 'Lembar biaya '.$farm['name'].' belum lengkap.';
                }
                $cost = $cost === null || $own === null ? null : bcadd($cost, $own, 2);
            }
            $sales = $this->sales($from, $to);
            // Year 1 purchases are already in the initial outlay.
            $bought = $year === 1 ? '0.00' : bcadd((string) DB::table('assets')->where('record_state', 'active')
                ->where('in_service_date', '>=', $start)->where('in_service_date', '<', $end)->sum('cost'), '0', 2);
            $actual = $end <= $today;
            if ($actual) {
                $amount = $cost === null ? null : bcsub(bcsub($sales, $cost, 2), $bought, 2);
            } else {
                $amount = $projection;
                $reasons = $projection === null ? ['Perkiraan kas per tahun belum diisi.'] : [];
            }
            $years[] = ['year' => $year, 'period_start' => $start, 'period_end' => $to->subDay()->format('Y-m-d'), 'kind' => $actual ? 'actual' : 'projection',
                'amount' => $amount, 'sales' => $sales, 'standard_cost' => $cost, 'asset_purchases' => $bought,
                'farm_seasons' => array_map(fn ($farm) => ['id' => $farm['id'], 'name' => $farm['name']], $inside), 'reasons' => $reasons];
        }

        return [...$head, 'initial' => ['amount' => $outlay, 'assets' => $assets], 'years' => $years,
            'metrics' => InvestmentEvaluation::calculate($outlay, array_column($years, 'amount'),
                $ratePercent === null ? null : bcdiv($ratePercent, '100', 8), 'interpolation', true)];
    }

    /**
     * (TC per greenhouse − Biaya penyusutan) × the greenhouses Keuangan counts; null while the sheet is missing or has a
     * blank line. Depreciation is left out because the assets already count as money out.
     */
    private function standardCost(array $farm): ?string
    {
        $depreciation = DB::table('season_cost_lines')->join('season_cost_sheets', 'season_cost_sheets.id', '=', 'season_cost_lines.sheet_id')
            ->where('season_cost_sheets.farm_season_id', $farm['id'])->where('season_cost_lines.active', true)
            ->where('season_cost_lines.name', StandardCostCatalog::REQUIRED[0]['name'])->value('season_cost_lines.amount');

        return $farm['tc'] === null || $depreciation === null ? null
            : bcsub($farm['tc'], bcmul((string) $depreciation, (string) $farm['greenhouse_count'], 2), 2);
    }

    /** Paid active sales dated inside the year, counted as Keuangan counts them: a running farm season has active greenhouses only. */
    private function sales(CarbonImmutable $from, CarbonImmutable $to): string
    {
        $sales = DB::table('sales')->where('sales.record_state', 'active')->where('sales.payment_status', 'paid')
            ->where('sales.paid_at', '>=', $from->utc()->format('Y-m-d H:i:s'))->where('sales.paid_at', '<', $to->utc()->format('Y-m-d H:i:s'));

        return bcadd((string) SaleShares::counted($sales)->sum('sales.total_amount'), '0', 2);
    }
}
