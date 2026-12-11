<?php

namespace App\Domain\Cultivation;

use App\Domain\Finance\FieldReports;
use Carbon\CarbonImmutable;
use Dompdf\Dompdf;
use Dompdf\Options;

/**
 * Laporan musim (Fase 3, KF-10): the PDF of a frozen copy, built from the archive alone (no query), so it shows the
 * same numbers as the copy on screen. Costs are the standard cost; no profit or ratio is printed.
 */
final class FarmSeasonReportPdf
{
    private const TYPES = ['consumer' => 'Perorangan', 'retail' => 'Retail', 'partner' => 'Mitra', 'unspecified' => 'Tanpa tipe'];

    public function html(array $archive): string
    {
        $s = $archive['snapshot'];
        $season = $s['farm_season'];
        $finance = $s['finance'];
        $sheet = $finance['cost_sheet'];
        $count = count($finance['by_greenhouse']);
        $html = '<!doctype html><html lang="id"><head><meta charset="utf-8"><style>'
            .'@page{margin:38px 42px 56px}body{font-family:"DejaVu Sans",sans-serif;font-size:11px;line-height:1.45;color:#172a24}'
            .'h1{font-size:21px;color:#14532d;margin:4px 0 4px}h2{font-size:13px;color:#14532d;margin:18px 0 6px;page-break-after:avoid}'
            .'p{margin:4px 0}.brand{font-size:9px;letter-spacing:2px;color:#527060}.muted{color:#527060}'
            .'table{border-collapse:collapse;width:100%;margin:4px 0 16px;page-break-inside:auto}tr{page-break-inside:avoid}'
            .'th{text-align:left;font-weight:bold;color:#527060;border-bottom:1px solid #c8d9ce;padding:4px 6px}'
            .'td{padding:4px 6px;border-bottom:1px solid #e1ebe4;vertical-align:top}.n{text-align:right;white-space:nowrap}'
            .'tr.total td{font-weight:bold;border-top:1px solid #c8d9ce;border-bottom:none}'
            .'.foot{position:fixed;bottom:-30px;left:0;font-size:8px;color:#527060}</style></head><body>';
        $html .= '<div class="foot">'.e('Dari salinan saat ditutup · hash '.substr((string) $archive['snapshot_hash'], 0, 8)).'</div>';
        $html .= '<p class="brand">INOFARM · LAPORAN MUSIM</p><h1>'.e('Laporan musim '.$season['name']).'</h1>';
        $html .= '<p class="muted">'.e('Mulai '.self::day($season['start_date']).' · Ditutup '.self::moment($season['closed_at']).' oleh '
            .$season['closed_by_name'].' · Salinan ke-'.$archive['copy_number']).'</p>';

        $html .= '<h2>Biaya musim (biaya standar)</h2>';
        $rows = array_map(fn ($l) => [$l['name'], $l['cost_class'], self::money($l['amount'])], $sheet['lines']);
        $per = $sheet['per_greenhouse'];
        if (isset($sheet['greenhouses'])) {
            // Revisi 11 Des 2026: the sheet is FC only; VC is each greenhouse's VC spend, so TC is listed per greenhouse.
            $html .= self::table(['Nama', 'Jenis', 'Rp per GH'], $rows, [['FC per GH', '', self::money($per['fc'])]], [2]);
            $html .= self::table(['Greenhouse', 'FC', 'VC (belanja)', 'TC'],
                array_map(fn ($g) => [$g['name'], self::money($g['fc']), self::money($g['vc']), self::money($g['tc'])], $sheet['greenhouses']),
                [['TC kebun ('.$count.' GH)', self::money($sheet['farm']['fc']), self::money($sheet['farm']['vc']), self::money($sheet['farm']['tc'])]], [1, 2, 3]);
        } else {
            $html .= self::table(['Nama', 'Jenis', 'Rp per GH'], $rows, [
                ['FC per GH', '', self::money($per['fc'])], ['VC per GH', '', self::money($per['vc'])], ['TC per GH', '', self::money($per['tc'])],
                ['TC kebun = TC per GH × '.$count.' GH', '', self::money($sheet['farm']['tc'])],
            ], [2]);
        }

        $html .= '<h2>Penjualan</h2>';
        $sales = $finance['sales'];
        $html .= self::table(['Greenhouse', 'Rp', 'kg', 'Transaksi'],
            array_map(fn ($g) => [$g['name'], self::money($g['amount']), self::kg($g['kg']), (string) $g['count']], $finance['by_greenhouse']), [], [1, 2, 3]);
        $types = [];
        foreach (self::TYPES as $key => $label) {
            $t = $sales['by_type'][$key] ?? ['amount' => '0.00', 'kg' => '0', 'count' => 0];
            $types[] = [$label, self::money($t['amount']), self::kg($t['kg']), (string) $t['count']];
        }
        $html .= self::table(['Tipe pembeli', 'Rp', 'kg', 'Transaksi'], $types,
            [['Total', self::money($sales['amount']), self::kg($sales['kg']), (string) $sales['count']]], [1, 2, 3]);

        $html .= '<h2>Panen</h2>';
        $harvest = $s['harvest'];
        $t = $harvest['totals'];
        // Kg whose quality was never recorded is neither Layak nor Cacat, so it gets its own column only when there is some.
        $unknown = bccomp((string) ($t['unknown_kg'] ?? '0'), '0', 6) > 0;
        $row = fn (string $name, array $g) => [$name, self::kg($g['saleable_kg']), self::kg($g['defective_kg']),
            ...($unknown ? [self::kg($g['unknown_kg'] ?? '0')] : [])];
        $html .= self::table(['Greenhouse', 'Layak', 'Cacat', ...($unknown ? ['Kualitas tidak tercatat'] : [])],
            array_map(fn ($g) => $row($g['name'], $g), $harvest['greenhouses']), [$row('Total', $t)], $unknown ? [1, 2, 3] : [1, 2]);

        if (isset($s['spending'])) {
            $sp = $s['spending'];
            $html .= '<h2>Uang keluar nyata</h2><p class="muted">Pembanding saja. Angka resmi musim memakai biaya standar di atas.</p>';
            $html .= self::table(['Belanja', 'Jenis', 'Rp'], array_map(fn ($l) => [$l['name'], $l['cost_class'], self::money($l['amount'])], $sp['lines'])
                ?: [['Belum ada belanja tercatat', '', self::money('0')]], [], [2]);
            $html .= self::table(['Greenhouse', 'Belanja', 'Penyusutan', 'Aset dibeli'],
                array_map(fn ($g) => [$g['name'], self::money($g['spend']), self::money($g['depreciation']), self::money($g['assets_bought'])], $sp['greenhouses']),
                [['Total', self::money($sp['totals']['spend']), self::money($sp['totals']['depreciation']), self::money($sp['totals']['assets_bought'])]], [1, 2, 3]);
        }

        $notes = [];
        foreach ($s['warnings']['unfinished_greenhouses'] ?? [] as $w) {
            $notes[] = $w['name'].' · panen '.$w['open_groups'].' kelompok belum selesai';
        }
        foreach ($s['warnings']['unsold'] ?? [] as $w) {
            // Copies from before 10 Dec 2026 have no Cacat figure and keep their old line.
            $notes[] = isset($w['defective_kg'])
                ? $w['name'].' · '.self::kg(bcadd($w['saleable_kg'], $w['defective_kg'], 6)).' buah belum terjual (Layak '.self::kg($w['saleable_kg']).', Cacat '.self::kg($w['defective_kg']).')'
                : $w['name'].' · '.self::kg($w['saleable_kg']).' buah belum terjual';
        }
        if (($s['close_notes'] ?? '') !== '' && $s['close_notes'] !== null) {
            $notes[] = ($notes === [] ? '' : 'Catatan: ').$s['close_notes'];
        }
        if ($notes !== []) {
            $html .= '<h2>'.(($s['warnings']['unfinished_greenhouses'] ?? []) || ($s['warnings']['unsold'] ?? []) ? 'Peringatan saat ditutup' : 'Catatan penutupan').'</h2>';
            foreach ($notes as $note) {
                $html .= '<p>'.e($note).'</p>';
            }
        }

        return $html.'</body></html>';
    }

    /** Same Dompdf options as ReportDocumentRenderer::pdf: no remote, PHP or JavaScript. */
    public function pdf(array $archive): string
    {
        $cache = storage_path('framework/cache/report-export');
        if (! is_dir($cache) && ! mkdir($cache, 0770, true) && ! is_dir($cache)) {
            throw new \RuntimeException('PDF cache directory unavailable');
        }
        $font = base_path('vendor/dompdf/dompdf/lib/fonts');
        $options = new Options;
        $options->setIsRemoteEnabled(false);
        $options->setIsPhpEnabled(false);
        $options->setIsJavascriptEnabled(false);
        $options->setChroot($font);
        $options->setFontDir($font);
        $options->setFontCache($cache);
        $options->setTempDir($cache);
        $options->setDefaultFont('DejaVu Sans');
        $options->setAllowedProtocols(['file://']);
        $pdf = new Dompdf($options);
        $pdf->setPaper('A4', 'portrait');
        $pdf->loadHtml($this->html($archive), 'UTF-8');
        $pdf->addInfo('Title', 'Laporan musim '.$archive['snapshot']['farm_season']['name']);
        $pdf->render();
        $pdf->getCanvas()->page_text(500, 811, 'Halaman {PAGE_NUM} / {PAGE_COUNT}', $pdf->getFontMetrics()->getFont('DejaVu Sans'), 8, [0.32, 0.44, 0.38]);

        return $pdf->output();
    }

    /** @param list<int> $right column indexes aligned right */
    private static function table(array $head, array $rows, array $totals = [], array $right = []): string
    {
        $cell = fn (string $tag, int $i, string $v) => '<'.$tag.(in_array($i, $right, true) ? ' class="n"' : '').'>'.e($v).'</'.$tag.'>';
        $html = '<table><tr>'.implode('', array_map(fn ($v, $i) => $cell('th', $i, $v), $head, array_keys($head))).'</tr>';
        foreach ($rows as $row) {
            $html .= '<tr>'.implode('', array_map(fn ($v, $i) => $cell('td', $i, $v), $row, array_keys($row))).'</tr>';
        }
        foreach ($totals as $row) {
            $html .= '<tr class="total">'.implode('', array_map(fn ($v, $i) => $cell('td', $i, $v), $row, array_keys($row))).'</tr>';
        }

        return $html.'</table>';
    }

    /** "Rp 1.234.567", cents only when not zero; null is an empty sheet line. Exact string arithmetic, no float. */
    private static function money(?string $value): string
    {
        if ($value === null) {
            return 'Belum diisi';
        }
        $rounded = bcadd($value, str_starts_with($value, '-') ? '-0.005' : '0.005', 2);
        [$whole, $cents] = explode('.', ltrim($rounded, '-'));

        return (str_starts_with($rounded, '-') ? '−' : '').'Rp '.self::group($whole).($cents === '00' ? '' : ','.$cents);
    }

    /** "12,5 kg": up to three decimals, trailing zeros dropped. */
    private static function kg(?string $value): string
    {
        [$whole, $fraction] = explode('.', bcadd($value ?? '0', '0.0005', 3));
        $fraction = rtrim($fraction, '0');

        return self::group($whole).($fraction === '' ? '' : ','.$fraction).' kg';
    }

    private static function group(string $digits): string
    {
        return preg_replace('/\B(?=(\d{3})+(?!\d))/', '.', $digits);
    }

    private static function day(string $date): string
    {
        $at = CarbonImmutable::parse($date, 'Asia/Jakarta');

        return $at->day.' '.FieldReports::MONTHS[$at->month - 1].' '.$at->year;
    }

    private static function moment(string $value): string
    {
        $at = CarbonImmutable::parse($value)->setTimezone('Asia/Jakarta');

        return self::day($at->format('Y-m-d')).' '.$at->format('H.i').' WIB';
    }
}
