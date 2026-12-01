<?php

namespace App\Domain\Finance;

use Illuminate\Database\Query\Builder;
use Illuminate\Support\Facades\DB;

/**
 * Splits sales by the greenhouse or member season of their active lines (musim kebun, 1 Dec 2026). Each share sums
 * exact line amounts and rounds HALF_UP once, so shares may differ from sales.total_amount by at most Rp 0,01 each.
 */
final class SaleShares
{
    /** @return array<string, array{amount: string, kg: string}> keyed by member season id */
    public static function bySeason(array $saleIds): array
    {
        if ($saleIds === []) {
            return [];
        }
        $rows = DB::table('sale_lines as sl')->join('planting_groups as pg', 'pg.id', '=', 'sl.planting_group_id')
            ->whereIn('sl.sale_id', $saleIds)->where('sl.active', true)->groupBy('pg.season_id')
            ->selectRaw('pg.season_id AS id, SUM(sl.exact_amount) AS amount, SUM(sl.quantity_kg) AS kg')->get();

        return $rows->mapWithKeys(fn ($row) => [$row->id => ['amount' => self::round((string) $row->amount), 'kg' => bcadd((string) $row->kg, '0', 6)]])->all();
    }

    /**
     * $sales: a query on `sales` already narrowed by the caller (state, payment, period, scope).
     *
     * @return array<string, array{amount: string, kg: string, count: int}> keyed by greenhouse id
     */
    public static function byGreenhouse(Builder $sales): array
    {
        $ids = (clone $sales)->reorder()->select('sales.id');
        $rows = DB::table('sale_lines')->whereIn('sale_id', $ids)->where('active', true)->groupBy('greenhouse_id')
            ->selectRaw('greenhouse_id AS id, SUM(exact_amount) AS amount, SUM(quantity_kg) AS kg, COUNT(DISTINCT sale_id) AS sales')->get();

        return $rows->mapWithKeys(fn ($row) => [$row->id => ['amount' => self::round((string) $row->amount),
            'kg' => bcadd((string) $row->kg, '0', 6), 'count' => (int) $row->sales]])->all();
    }

    /** Line amounts are nonnegative; adding half a cent then truncating is HALF_UP, as in SaleMath. */
    private static function round(string $exact): string
    {
        return bcadd(bcadd($exact, '0.005', 12), '0', 2);
    }
}
