<?php

namespace App\Domain\Finance;

/** Splits a typed spend total evenly in cents across greenhouses; the last greenhouse takes the leftover cents. */
final class SpendSplit
{
    /**
     * @param  list<string>  $orderedGreenhouseIds  already in display order (name, then id)
     * @return array<string, string> greenhouse id => amount with 2 decimals; the amounts add up to the total
     */
    public static function shares(string $total, array $orderedGreenhouseIds): array
    {
        $cents = bcmul($total, '100', 0);
        $count = (string) count($orderedGreenhouseIds);
        $base = bcdiv($cents, $count, 0);
        $last = bcsub($cents, bcmul($base, bcsub($count, '1', 0), 0), 0);
        $shares = [];
        foreach (array_values($orderedGreenhouseIds) as $index => $id) {
            $shares[$id] = bcdiv($index === count($orderedGreenhouseIds) - 1 ? $last : $base, '100', 2);
        }

        return $shares;
    }
}
