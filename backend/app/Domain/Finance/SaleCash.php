<?php

namespace App\Domain\Finance;

use Carbon\CarbonImmutable;
use Illuminate\Database\Query\Builder;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;

final class SaleCash
{
    /** @return Collection<int, array{sale_id: string, at: CarbonImmutable, amount: string}> */
    public static function parts(Builder $sales, CarbonImmutable $from, CarbonImmutable $until): Collection
    {
        $start = $from->utc()->format('Y-m-d H:i:s.u');
        $end = $until->utc()->format('Y-m-d H:i:s.u');
        $active = (clone $sales)->where('sales.record_state', 'active');
        $deposits = (clone $active)->whereNotNull('sales.down_payment')->where('sales.paid_at', '>=', $start)->where('sales.paid_at', '<', $end)
            ->selectRaw('sales.id AS sale_id, sales.paid_at AS at, sales.down_payment AS amount');
        $balance = (clone $active)->where('sales.payment_status', 'paid')
            ->whereRaw('COALESCE(sales.settled_at, sales.paid_at) >= ? AND COALESCE(sales.settled_at, sales.paid_at) < ?', [$start, $end])
            ->selectRaw('sales.id AS sale_id, COALESCE(sales.settled_at, sales.paid_at) AS at, sales.total_amount - COALESCE(sales.down_payment, 0) AS amount');

        return $deposits->unionAll($balance)->get()->map(fn ($part) => ['sale_id' => $part->sale_id,
            'at' => CarbonImmutable::parse($part->at, 'UTC'), 'amount' => bcadd((string) $part->amount, '0', 2)]);
    }

    /** @return array<string, string> */
    public static function byGreenhouse(Collection $parts): array
    {
        $lines = DB::table('sale_lines as sl')->join('sales', 'sales.id', '=', 'sl.sale_id')
            ->whereIn('sl.sale_id', $parts->pluck('sale_id')->unique())->where('sl.active', true)
            ->groupBy('sl.sale_id', 'sl.greenhouse_id', 'sales.total_amount')
            ->selectRaw('sl.sale_id, sl.greenhouse_id, sales.total_amount, SUM(sl.exact_amount) AS exact')->get()->groupBy('sale_id');
        $out = [];
        foreach ($parts as $part) {
            $shares = $lines->get($part['sale_id'], collect());
            foreach ($shares as $share) {
                $amount = $shares->count() === 1 ? $part['amount'] : (bccomp($part['amount'], '0', 2) === 0 ? '0.00'
                    : SaleShares::round(bcdiv(bcmul($part['amount'], (string) $share->exact, 14), $share->total_amount, 12)));
                $out[$share->greenhouse_id] = bcadd($out[$share->greenhouse_id] ?? '0', $amount, 2);
            }
        }
        return $out;
    }
}
