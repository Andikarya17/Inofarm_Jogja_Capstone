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

    /**
     * Narrows a query on `sales` of farm seasons to what farm-season finance counts. A closed farm season counts every sale
     * (owner ruling 3 Dec 2026, "musim selesai utuh"), and so does $closing, for the frozen copy taken just before the close.
     * A running one counts active greenhouses only (owner ruling 1 Dec 2026): a one-greenhouse sale when its season's
     * greenhouse is active, a cross-greenhouse sale (season_id null) in full when at least one of its active lines is in an
     * active member greenhouse of its farm season, so a line in an inactive greenhouse stays inside that sale's total.
     */
    public static function counted(Builder $sales, bool $closing = false): Builder
    {
        if ($closing) {
            return $sales;
        }

        return $sales->where(fn (Builder $q) => $q
            ->whereExists(fn (Builder $closed) => $closed->selectRaw('1')->from('farm_seasons as cf')
                ->whereColumn('cf.id', 'sales.farm_season_id')->where('cf.status', 'closed'))
            ->orWhereExists(fn (Builder $one) => $one->selectRaw('1')->from('seasons as cs')->join('greenhouses as cg', 'cg.id', '=', 'cs.greenhouse_id')
                ->whereColumn('cs.id', 'sales.season_id')->where('cg.active', true))
            ->orWhere(fn (Builder $cross) => $cross->whereNull('sales.season_id')
                ->whereExists(fn (Builder $line) => $line->selectRaw('1')->from('sale_lines as cl')->join('greenhouses as clg', 'clg.id', '=', 'cl.greenhouse_id')
                    ->join('seasons as cms', fn ($join) => $join->on('cms.greenhouse_id', '=', 'cl.greenhouse_id')->on('cms.farm_season_id', '=', 'sales.farm_season_id'))
                    ->whereColumn('cl.sale_id', 'sales.id')->where('cl.active', true)->where('clg.active', true))));
    }

    /** Line amounts are nonnegative; adding half a cent then truncating is HALF_UP, as in SaleMath. */
    public static function round(string $exact): string
    {
        return bcadd(bcadd($exact, '0.005', 12), '0', 2);
    }
}
