<?php

namespace App\Domain\Finance;

use Illuminate\Database\Query\Builder;
use Illuminate\Support\Facades\DB;

/**
 * Splits sales by the greenhouse or member season of their active lines (musim kebun, 1 Dec 2026). Each sale's share sums
 * exact line amounts and rounds HALF_UP once per sale and greenhouse, so shares may differ from sales.total_amount by at most Rp 0,01 each.
 */
final class SaleShares
{
    /** @return array<string, array{amount: string, kg: string}> keyed by member season id, summed over the sales' rounded shares */
    public static function bySeason(array $saleIds): array
    {
        $out = [];
        foreach (self::bySaleAndSeason($saleIds) as $seasons) {
            foreach ($seasons as $seasonId => $share) {
                $out[$seasonId] = ['amount' => bcadd($out[$seasonId]['amount'] ?? '0', $share['amount'], 2), 'kg' => bcadd($out[$seasonId]['kg'] ?? '0', $share['kg'], 6)];
            }
        }

        return $out;
    }

    /** @return array<string, array<string, array{amount: string, kg: string}>> keyed by sale id, then member season id; one HALF_UP rounding per sale and season */
    public static function bySaleAndSeason(array $saleIds): array
    {
        if ($saleIds === []) {
            return [];
        }
        $rows = DB::table('sale_lines as sl')->join('planting_groups as pg', 'pg.id', '=', 'sl.planting_group_id')
            ->whereIn('sl.sale_id', $saleIds)->where('sl.active', true)->groupBy('sl.sale_id', 'pg.season_id')
            ->selectRaw('sl.sale_id AS sale_id, pg.season_id AS id, SUM(sl.exact_amount) AS amount, SUM(sl.quantity_kg) AS kg')->get();
        $out = [];
        foreach ($rows as $row) {
            $out[$row->sale_id][$row->id] = ['amount' => self::round((string) $row->amount), 'kg' => bcadd((string) $row->kg, '0', 6)];
        }

        return $out;
    }

    /**
     * $sales: a query on `sales` already narrowed by the caller (state, payment, period, scope). Every sale rounds its own share once,
     * so a single-greenhouse sale's share equals its total_amount and the sum matches the cash flow report.
     *
     * @return array<string, array{amount: string, kg: string, count: int}> keyed by greenhouse id
     */
    public static function byGreenhouse(Builder $sales): array
    {
        $ids = (clone $sales)->reorder()->select('sales.id');
        $rows = DB::table('sale_lines')->whereIn('sale_id', $ids)->where('active', true)->groupBy('sale_id', 'greenhouse_id')
            ->selectRaw('greenhouse_id AS id, SUM(exact_amount) AS amount, SUM(quantity_kg) AS kg')->get();
        $out = [];
        foreach ($rows as $row) {
            $out[$row->id] = ['amount' => bcadd($out[$row->id]['amount'] ?? '0', self::round((string) $row->amount), 2),
                'kg' => bcadd($out[$row->id]['kg'] ?? '0', (string) $row->kg, 6), 'count' => ($out[$row->id]['count'] ?? 0) + 1];
        }

        return $out;
    }

    /** Line amounts are nonnegative; adding half a cent then truncating is HALF_UP, as in SaleMath. */
    public static function round(string $exact): string
    {
        return bcadd(bcadd($exact, '0.005', 12), '0', 2);
    }
}
