<?php

namespace App\Domain\Finance;

use App\Domain\Harvest\QualityGradeCatalog;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

/** Builds the season workbook from SeasonOverview and the active sale lines. Blank cost lines stay empty cells. */
final class SeasonExport
{
    public const PARTS = ['summary', 'costs', 'sales'];

    public const TYPES = ['consumer' => 'Perorangan', 'retail' => 'Retail', 'partner' => 'Mitra'];

    public function __construct(private SeasonOverview $overview) {}

    /** @param list<string> $parts @return array{bytes: string, label: string} */
    public function build(User $actor, ?int $sequence, array $parts): array
    {
        $now = CarbonImmutable::now('Asia/Jakarta');
        $selected = $sequence === null
            ? array_column($this->overview->sequences($actor), 'sequence')
            : [$this->overview->build($actor, $sequence)['selected']['sequence']];
        sort($selected);
        $selected = array_reverse($selected);
        $details = array_map(fn (int $n) => $this->overview->build($actor, $n)['selected'], $selected);
        $title = ($sequence === null ? 'Semua musim' : 'Musim '.$sequence).' · diunduh '.$now->day.' '.FieldReports::MONTHS[$now->month - 1].' '.$now->format('Y H.i').' WIB';

        $sheets = [];
        foreach (self::PARTS as $part) {
            if (in_array($part, $parts, true)) {
                [$name, [$body, $bold]] = match ($part) {
                    'summary' => ['Ringkasan per GH', self::summary($details)],
                    'costs' => ['Rincian biaya', $this->costs($details)],
                    'sales' => ['Daftar penjualan', $this->sales($selected)],
                };
                $sheets[] = ['name' => $name, 'rows' => [[$title], ...$body], 'bold' => array_map(fn (int $i) => $i + 2, $bold)];
            }
        }

        return ['bytes' => SeasonWorkbook::render($sheets), 'label' => $sequence === null ? 'semua' : (string) $sequence];
    }

    /**
     * Workbook per farm season (musim kebun, Dec 2026): the first column names the farm season; null means every farm season, oldest first.
     *
     * @param list<string> $parts @return array{bytes: string, label: string} label is the file name part
     */
    public function buildFarm(User $actor, ?string $farmSeasonId, array $parts): array
    {
        $now = CarbonImmutable::now('Asia/Jakarta');
        if ($farmSeasonId === null) {
            $list = $this->overview->farmSeasons($actor);
            usort($list, fn (array $a, array $b) => [$a['start_date'], $a['name']] <=> [$b['start_date'], $b['name']]);
            $details = array_map(fn (array $row) => $this->overview->selectedFarm($actor, $row['id']), $list);
        } else {
            $details = [$this->overview->buildFarm($actor, $farmSeasonId)['selected']];
        }
        $name = $farmSeasonId === null ? 'Semua musim' : $details[0]['name'];
        $title = $name.' · diunduh '.$now->day.' '.FieldReports::MONTHS[$now->month - 1].' '.$now->format('Y H.i').' WIB';

        $sheets = [];
        foreach (self::PARTS as $part) {
            if (in_array($part, $parts, true)) {
                [$sheetName, [$body, $bold]] = match ($part) {
                    'summary' => ['Ringkasan per GH', self::summary($details)],
                    'costs' => ['Rincian biaya', $this->costs($details)],
                    'sales' => ['Daftar penjualan', $this->farmSales(array_column($details, 'farm_season_id'))],
                };
                $sheets[] = ['name' => $sheetName, 'rows' => [[$title], ...$body], 'bold' => array_map(fn (int $i) => $i + 2, $bold)];
            }
        }

        return ['bytes' => SeasonWorkbook::render($sheets), 'label' => $farmSeasonId === null ? 'semua-musim' : self::slug($name)];
    }

    /** Lower case, spaces to dashes, anything outside a-z, 0-9 and dash dropped; "musim" when nothing is left. */
    public static function slug(string $name): string
    {
        $slug = preg_replace('/[^a-z0-9-]/', '', str_replace(' ', '-', mb_strtolower(trim($name))));

        return $slug === '' ? 'musim' : $slug;
    }

    private static function season(array $detail): string|XlsxNumber
    {
        return array_key_exists('farm_season_id', $detail) ? $detail['name'] : XlsxNumber::of($detail['sequence']);
    }

    /** @return array{0: list<list<mixed>>, 1: list<int>} rows and the body indexes of Total rows (header is 0) */
    public static function summary(array $details): array
    {
        $m = XlsxNumber::money(...);
        $rows = [['Musim', 'GH', 'FC (Rp)', 'VC (Rp)', 'TC (Rp)', 'Penjualan (Rp)', 'Terjual (kg)', 'Transaksi']];
        $bold = [];
        foreach ($details as $d) {
            $per = $d['cost_sheet']['per_greenhouse'];
            // Revisi 11 Des 2026: VC and TC differ per greenhouse when VC comes from spend.
            $costs = array_column($d['cost_sheet']['greenhouses'] ?? [], null, 'greenhouse_id');
            foreach ($d['by_greenhouse'] as $line) {
                $own = $costs[$line['greenhouse_id'] ?? ''] ?? $per;
                $rows[] = [self::season($d), $line['name'], $m($own['fc']), $m($own['vc']), $m($own['tc']), $m($line['amount']), XlsxNumber::of($line['kg']), XlsxNumber::of($line['count'])];
            }
            $farm = $d['cost_sheet']['farm'];
            $bold[] = count($rows);
            $rows[] = ['Total', count($d['by_greenhouse']).' GH', $m($farm['fc']), $m($farm['vc']), $m($farm['tc']), $m($d['sales']['amount']), XlsxNumber::of($d['sales']['kg']), XlsxNumber::of($d['sales']['count'])];
        }

        return [$rows, $bold];
    }

    private function costs(array $details): array
    {
        $m = XlsxNumber::money(...);
        $rows = [['Musim', 'Kelas', 'Baris biaya', 'Wajib', 'Per GH (Rp)', 'Jumlah GH', 'Total kebun (Rp)']];
        $bold = [];
        foreach ($details as $d) {
            $count = count($d['by_greenhouse']);
            foreach ($d['cost_sheet']['lines'] as $line) {
                $amount = $line['amount'];
                $rows[] = [self::season($d), $line['cost_class'], $line['name'], $line['is_required'] ? 'Ya' : 'Tidak', $m($amount), XlsxNumber::of($count), $m($amount === null ? null : bcmul($amount, (string) $count, 2))];
            }
            if (isset($d['cost_sheet']['greenhouses'])) {
                $rows[] = [self::season($d), 'VC', 'Belanja biaya variabel semua GH', null, null, XlsxNumber::of($count), $m($d['cost_sheet']['farm']['vc'])];
            }
            $bold[] = count($rows);
            $rows[] = [self::season($d), null, 'TC', null, $m($d['cost_sheet']['per_greenhouse']['tc']), XlsxNumber::of($count), $m($d['cost_sheet']['farm']['tc'])];
        }

        return [$rows, $bold];
    }

    /** Line totals are each line's exact amount rounded half up; the footer is the sum of the sales' own totals, as the screen shows. */
    private function sales(array $sequences): array
    {
        $m = XlsxNumber::money(...);
        $rows = [['Musim', 'Tanggal', 'GH', 'Pembeli', 'Tipe', 'Varietas', 'Kualitas', 'Grade', 'kg', 'Buah', 'Harga/kg (Rp)', 'Total (Rp)']];
        $scope = fn () => DB::table('sales')->join('seasons', 'seasons.id', '=', 'sales.season_id')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('greenhouses.active', true)->whereIn('seasons.sequence', $sequences ?: [0])
            ->where('sales.record_state', 'active')->where('sales.payment_status', 'paid');
        $lines = $scope()->join('sale_lines', 'sale_lines.sale_id', '=', 'sales.id')->where('sale_lines.active', true)
            ->orderByDesc('seasons.sequence')->orderBy('sales.paid_at')->orderBy('sale_lines.created_at')->orderBy('sale_lines.id')
            ->get(['seasons.sequence', 'sales.paid_at', 'greenhouses.name as greenhouse', 'sales.customer_name', 'sales.customer_type', 'sale_lines.variety_name', 'sale_lines.grade_name',
                'sale_lines.buyer_grade', 'sale_lines.quantity_kg', 'sale_lines.fruit_count', 'sale_lines.price_per_kg', 'sale_lines.exact_amount']);
        foreach ($lines as $line) {
            $date = CarbonImmutable::parse($line->paid_at, 'UTC')->setTimezone('Asia/Jakarta');
            $rows[] = [XlsxNumber::of((int) $line->sequence), $date->day.' '.FieldReports::MONTHS[$date->month - 1].' '.$date->format('Y'), $line->greenhouse, $line->customer_name ?: null,
                self::TYPES[$line->customer_type] ?? 'Tanpa tipe', $line->variety_name, self::quality($line->grade_name),
                $line->buyer_grade, XlsxNumber::of($line->quantity_kg), XlsxNumber::of($line->fruit_count), $m((string) $line->price_per_kg), $m($this->money((string) $line->exact_amount))];
        }
        $bold = [count($rows)];
        $total = (string) $scope()->sum('sales.total_amount');
        $rows[] = ['Total', ...array_fill(0, 10, null), $m(bcadd($total === '' ? '0' : $total, '0', 2))];

        return [$rows, $bold];
    }

    /**
     * Farm-season sales by sales.farm_season_id, so cross-greenhouse sales (season_id null) are listed; each line names its own
     * greenhouse. Farm seasons in the given order (oldest first for "all"), then as the numbered sheet. Only the sales the overview
     * counts (SaleShares::counted), with all their active lines, so the lines add up to the footer.
     */
    private function farmSales(array $farmSeasonIds): array
    {
        $m = XlsxNumber::money(...);
        $rows = [['Musim', 'Tanggal', 'GH', 'Pembeli', 'Tipe', 'Varietas', 'Kualitas', 'Grade', 'kg', 'Buah', 'Harga/kg (Rp)', 'Total (Rp)']];
        $scope = fn () => SaleShares::counted(DB::table('sales')->whereIn('sales.farm_season_id', $farmSeasonIds ?: [''])
            ->where('sales.record_state', 'active')->where('sales.payment_status', 'paid'));
        $order = array_flip($farmSeasonIds);
        $lines = $scope()->join('farm_seasons', 'farm_seasons.id', '=', 'sales.farm_season_id')
            ->join('sale_lines', 'sale_lines.sale_id', '=', 'sales.id')->leftJoin('greenhouses', 'greenhouses.id', '=', 'sale_lines.greenhouse_id')
            ->where('sale_lines.active', true)->orderBy('sales.paid_at')->orderBy('sale_lines.created_at')->orderBy('sale_lines.id')
            ->get(['sales.farm_season_id', 'farm_seasons.name as season', 'sales.paid_at', 'greenhouses.name as greenhouse', 'sales.customer_name', 'sales.customer_type',
                'sale_lines.variety_name', 'sale_lines.grade_name', 'sale_lines.buyer_grade', 'sale_lines.quantity_kg', 'sale_lines.fruit_count', 'sale_lines.price_per_kg', 'sale_lines.exact_amount'])
            ->sortBy(fn ($line) => $order[$line->farm_season_id], SORT_NUMERIC)->values();
        foreach ($lines as $line) {
            $date = CarbonImmutable::parse($line->paid_at, 'UTC')->setTimezone('Asia/Jakarta');
            $rows[] = [$line->season, $date->day.' '.FieldReports::MONTHS[$date->month - 1].' '.$date->format('Y'), $line->greenhouse, $line->customer_name ?: null,
                self::TYPES[$line->customer_type] ?? 'Tanpa tipe', $line->variety_name, self::quality($line->grade_name),
                $line->buyer_grade, XlsxNumber::of($line->quantity_kg), XlsxNumber::of($line->fruit_count), $m((string) $line->price_per_kg), $m($this->money((string) $line->exact_amount))];
        }
        $bold = [count($rows)];
        $total = (string) $scope()->sum('sales.total_amount');
        $rows[] = ['Total', ...array_fill(0, 10, null), $m(bcadd($total === '' ? '0' : $total, '0', 2))];

        return [$rows, $bold];
    }

    public static function quality(string $gradeName): string
    {
        foreach (QualityGradeCatalog::NAMES as $name) {
            if (strcasecmp(trim($gradeName), $name) === 0) {
                return $name;
            }
        }

        return $gradeName;
    }

    /** Half-up to two decimals; amounts are never negative. */
    private function money(string $exact): string
    {
        return bcadd($exact, '0.005', 2);
    }
}
