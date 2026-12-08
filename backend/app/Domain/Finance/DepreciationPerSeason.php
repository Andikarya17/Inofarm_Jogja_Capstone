<?php

namespace App\Domain\Finance;

use Carbon\CarbonImmutable;

/**
 * Depreciation for one asset when one member season closes: a quarter of the asset year's budget (Excel Inofarm:
 * yearly depreciation / 4 seasons), capped by what is left of that year's budget and of the asset's value.
 */
final class DepreciationPerSeason
{
    public const SEASONS_PER_YEAR = 4;

    /**
     * @param  array<int, string>  $usedByYear  usage year => sum of the asset's other active allocations in that year
     * @return array{usage_year: int, period_start: string, period_end: string, amount: string, year_budget: string, formula_version: string}|null
     */
    public static function compute(string $cost, string $residual, int $life, string $inService, string $seasonStart, string $closeDate, array $usedByYear, string $usedTotal): ?array
    {
        $base = DepreciationMath::base($cost, $residual);
        $year = null;
        for ($k = 1; $k <= $life; $k++) {
            $candidate = DepreciationMath::year($base, $life, $k, $inService);
            if ($candidate['start'] > $closeDate) {
                break;
            }
            if ($closeDate < $candidate['end']) {
                $year = $candidate;
                break;
            }
        }
        if ($year === null) {
            return null;
        }

        $amount = RationalDecimal::round($year['budget'], (string) self::SEASONS_PER_YEAR, 2);
        foreach ([bcsub($year['budget'], $usedByYear[$k] ?? '0', 2), bcsub($base, $usedTotal, 2)] as $cap) {
            if (bccomp($cap, $amount, 2) < 0) {
                $amount = $cap;
            }
        }
        if (bccomp($amount, '0', 2) <= 0) {
            return null;
        }

        $start = max($seasonStart, $year['start'], $inService);
        $end = min($closeDate, $year['end']);
        if ($end <= $start) {
            $end = CarbonImmutable::createFromFormat('!Y-m-d', $start, 'Asia/Jakarta')->addDay()->toDateString();
        }

        return ['usage_year' => $k, 'period_start' => $start, 'period_end' => $end, 'amount' => $amount,
            'year_budget' => $year['budget'], 'formula_version' => $year['formula_version']];
    }
}
