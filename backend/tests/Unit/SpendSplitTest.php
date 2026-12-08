<?php

namespace Tests\Unit;

use App\Domain\Finance\SpendSplit;
use Tests\TestCase;

class SpendSplitTest extends TestCase
{
    public function test_shares_give_leftover_cent_to_last(): void
    {
        $this->assertSame(['a' => '33333.33', 'b' => '33333.33', 'c' => '33333.34'], SpendSplit::shares('100000', ['a', 'b', 'c']));
        $this->assertSame(['a' => '0.00', 'b' => '0.01'], SpendSplit::shares('0.01', ['a', 'b']));
        $this->assertSame(['a' => '50.00', 'b' => '50.00'], SpendSplit::shares('100.00', ['a', 'b']));
    }

    public function test_shares_sum_to_total(): void
    {
        $shares = SpendSplit::shares('1000000.07', ['a', 'b', 'c', 'd', 'e', 'f', 'g']);
        $this->assertSame('1000000.07', array_reduce($shares, fn ($sum, $s) => bcadd($sum, $s, 2), '0.00'));
        $this->assertSame('142857.17', $shares['g']);
    }
}
