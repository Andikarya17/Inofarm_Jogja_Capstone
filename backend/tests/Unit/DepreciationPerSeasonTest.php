<?php

namespace Tests\Unit;

use App\Domain\Finance\DepreciationPerSeason;
use PHPUnit\Framework\TestCase;

class DepreciationPerSeasonTest extends TestCase
{
    /** Asset 1,000,000 with residual 200,000 over two years from 2026-01-01: 400,000 a year. */
    private function compute(string $seasonStart, string $close, array $usedByYear = [], string $usedTotal = '0.00', string $inService = '2026-01-01'): ?array
    {
        return DepreciationPerSeason::compute('1000000.00', '200000.00', 2, $inService, $seasonStart, $close, $usedByYear, $usedTotal);
    }

    public function test_quarter_of_year_budget(): void
    {
        $row = $this->compute('2026-01-10', '2026-04-01');

        $this->assertSame(4, DepreciationPerSeason::SEASONS_PER_YEAR);
        $this->assertSame(1, $row['usage_year']);
        $this->assertSame('2026-01-10', $row['period_start']);
        $this->assertSame('2026-04-01', $row['period_end']);
        $this->assertSame('100000.00', $row['amount']);
        $this->assertSame('400000.00', $row['year_budget']);
        $this->assertSame('anniversary-cumulative-half-up-v1', $row['formula_version']);
    }

    public function test_capped_by_year_budget(): void
    {
        $this->assertSame('50000.00', $this->compute('2026-01-10', '2026-04-01', [1 => '350000.00'], '350000.00')['amount']);
        $this->assertNull($this->compute('2026-01-10', '2026-04-01', [1 => '400000.00'], '400000.00'));
    }

    public function test_capped_by_remaining_value(): void
    {
        $row = $this->compute('2027-01-10', '2027-04-01', [], '750000.00');

        $this->assertSame(2, $row['usage_year']);
        $this->assertSame('50000.00', $row['amount']);
    }

    public function test_null_before_in_service_and_after_life(): void
    {
        $this->assertNull($this->compute('2025-10-01', '2025-12-31'));
        $this->assertNull($this->compute('2027-10-01', '2028-01-01'));
    }

    public function test_half_up_cents(): void
    {
        $this->assertSame('33.34', DepreciationPerSeason::compute('133.36', '0.00', 1, '2026-01-01', '2026-01-01', '2026-03-01', [], '0.00')['amount']);
        $this->assertSame('0.03', DepreciationPerSeason::compute('0.10', '0.00', 1, '2026-01-01', '2026-01-01', '2026-03-01', [], '0.00')['amount']);
    }

    public function test_zero_length_period_gets_one_day(): void
    {
        $row = $this->compute('2026-05-05', '2026-05-05');

        $this->assertSame('2026-05-05', $row['period_start']);
        $this->assertSame('2026-05-06', $row['period_end']);
    }

    public function test_season_starting_before_year_uses_year_start(): void
    {
        $row = $this->compute('2026-02-01', '2026-05-01', inService: '2026-03-01');

        $this->assertSame('2026-03-01', $row['period_start']);
        $this->assertSame('2026-05-01', $row['period_end']);
    }

    public function test_period_never_runs_past_the_usage_year(): void
    {
        // Season spans the anniversary: the close date falls in year 2, so the period starts at year 2.
        $row = $this->compute('2026-11-01', '2027-02-01');

        $this->assertSame(2, $row['usage_year']);
        $this->assertSame('2027-01-01', $row['period_start']);
        $this->assertSame('2027-02-01', $row['period_end']);
    }
}
