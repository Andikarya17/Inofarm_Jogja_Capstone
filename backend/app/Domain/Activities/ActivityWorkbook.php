<?php

namespace App\Domain\Activities;

use RuntimeException;
use ZipArchive;

/** Fixed two-sheet layout. Only the supplied values are dynamic, never formulas or relationships. */
final class ActivityWorkbook
{
    private const MAIN = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main';

    private const REL = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';

    private const LEFT = ['Tanggal', 'Jam (WIB)', 'HSS/HST', 'EC (mS/cm)', 'PPM (ppm)', 'pH', 'Stadia', 'Penambahan pupuk (L)', 'Keterangan'];

    private const RIGHT = ['HST', 'Tanggal', 'Jam (WIB)', 'Bahan Spraying', 'Waktu', 'Keterangan'];

    private const HISTORY = ['No', 'Tanggal', 'Jam (WIB)', 'HSS/HST', 'Nama Kegiatan', 'Keterangan'];

    private const DATE = 164;

    private const TIME = 165;

    private const FILLS = ['D9F2D0', 'CAEEFB', 'B4E5A2', 'F6C6AD', 'FBE3D6'];

    /** @var array<string, int> Maps each distinct cell format to its index after Normal. */
    private array $styles = [];

    public static function render(string $title, array $left, array $right, array $history): string
    {
        $book = new self;
        $dir = storage_path('app/tmp');
        if (! is_dir($dir) && ! @mkdir($dir, 0700, true) && ! is_dir($dir)) {
            throw new RuntimeException('Cannot create workbook directory.');
        }
        $path = tempnam($dir, 'xlsx');
        if ($path === false) {
            throw new RuntimeException('Cannot create workbook.');
        }

        try {
            $zip = new ZipArchive;
            if ($zip->open($path, ZipArchive::OVERWRITE | ZipArchive::CREATE) !== true) {
                throw new RuntimeException('Cannot create workbook.');
            }
            foreach ($book->parts($title, $left, $right, $history) as $name => $xml) {
                if (! $zip->addFromString($name, $xml)) {
                    throw new RuntimeException('Cannot write workbook part.');
                }
            }
            if (! $zip->close() || ($bytes = file_get_contents($path)) === false) {
                throw new RuntimeException('Cannot finish workbook.');
            }

            return $bytes;
        } finally {
            unset($zip);
            @unlink($path);
        }
    }

    private function parts(string $title, array $left, array $right, array $history): iterable
    {
        $main = self::MAIN;
        $rel = self::REL;
        $type = 'application/vnd.openxmlformats-officedocument.spreadsheetml';
        yield '[Content_Types].xml' => <<<XML
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/xl/workbook.xml" ContentType="$type.sheet.main+xml"/>
              <Override PartName="/xl/styles.xml" ContentType="$type.styles+xml"/>
              <Override PartName="/xl/worksheets/sheet1.xml" ContentType="$type.worksheet+xml"/>
              <Override PartName="/xl/worksheets/sheet2.xml" ContentType="$type.worksheet+xml"/>
            </Types>
            XML;
        $rels = '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">';
        yield '_rels/.rels' => $rels.<<<XML
              <Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
            XML;
        yield 'xl/_rels/workbook.xml.rels' => $rels.<<<XML
              <Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="$rel/worksheet" Target="worksheets/sheet2.xml"/>
              <Relationship Id="rId3" Type="$rel/styles" Target="styles.xml"/>
            </Relationships>
            XML;
        yield 'xl/workbook.xml' => <<<XML
            <workbook xmlns="$main" xmlns:r="$rel">
              <sheets>
                <sheet name="Pemupukan dan Stadia Tumbuh" sheetId="1" r:id="rId1"/>
                <sheet name="Riwayat Kegiatan" sheetId="2" r:id="rId2"/>
              </sheets>
              <definedNames>
                <definedName name="_xlnm.Print_Titles" localSheetId="0">'Pemupukan dan Stadia Tumbuh'!\$3:\$5</definedName>
                <definedName name="_xlnm.Print_Titles" localSheetId="1">'Riwayat Kegiatan'!\$1:\$1</definedName>
              </definedNames>
            </workbook>
            XML;
        yield 'xl/worksheets/sheet1.xml' => $this->daily($title, $left, $right);
        yield 'xl/worksheets/sheet2.xml' => $this->history($history);
        yield 'xl/styles.xml' => $this->stylesXml();
    }

    private function startSheet(array $widths, int $freeze): string
    {
        $first = $freeze + 1;
        $xml = '<worksheet xmlns="'.self::MAIN.'">'.<<<XML
            <sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>
            <sheetViews><sheetView workbookViewId="0">
              <pane ySplit="$freeze" topLeftCell="A$first" activePane="bottomLeft" state="frozen"/>
            </sheetView></sheetViews><cols>
            XML;
        foreach ($widths as $i => $width) {
            $col = $i + 1;
            $xml .= "<col min=\"$col\" max=\"$col\" width=\"$width\" customWidth=\"1\"/>";
        }

        return $xml.'</cols><sheetData>';
    }

    private function endSheet(): string
    {
        return <<<'XML'
            <pageMargins left="0.7" right="0.7" top="0.75" bottom="0.75" header="0.3" footer="0.3"/>
            <pageSetup orientation="landscape" fitToWidth="1" fitToHeight="0"/>
            </worksheet>
            XML;
    }

    private function daily(string $title, array $left, array $right): string
    {
        $xml = $this->startSheet([3, 15, 10, 11, 10, 10, 7, 17, 14, 38, 3, 7, 16, 11, 26, 11, 32], 5);
        $xml .= $this->row(3, $this->cell('B3', $title, font: 3), max(30, 21 * $this->lines($title, 95)));
        $xml .= $this->row(4, $this->cells('L', 4, self::RIGHT, font: 4), 16);
        $xml .= $this->row(5, $this->cells('B', 5, self::LEFT, font: 2)
            .$this->cells('L', 5, array_fill(0, count(self::RIGHT), null), font: 4), 43.2);
        $merges = ['B3:J3'];
        foreach (range('L', 'Q') as $col) {
            $merges[] = "{$col}4:{$col}5";
        }

        $count = max(count($left), count($right));
        for ($i = 0; $i < $count; $i++) {
            $n = 6 + $i;
            $cells = '';
            $lines = 1;
            if (isset($left[$i])) {
                $data = $left[$i];
                // Day and age stop at midnight. A phase can span multiple dates.
                $rotate = false;
                foreach ([0 => 'B', 2 => 'D', 6 => 'H'] as $index => $col) {
                    if ($data[$index] === null || $data[$index] === '') {
                        continue;
                    }
                    $same = fn ($j) => isset($left[$j]) && ($index === 6 || $left[$j][0] === $left[$i][0])
                        && $left[$j][$index] === $left[$i][$index];
                    if ($same($i - 1)) {
                        $data[$index] = null;
                    } elseif ($same($i + 1)) {
                        $last = $i + 1;
                        while ($same($last + 1)) {
                            $last++;
                        }
                        // Match the reference's vertical labels only when the full text fits.
                        if ($index === 6) {
                            $rotate = ($last - $i + 1) * 22 >= mb_strwidth($data[6]) * 6 + 10;
                        }
                        $merges[] = $col.$n.':'.$col.($last + 6);
                    }
                }
                $cells .= $this->cells('B', $n, $data, [0 => self::DATE, 1 => self::TIME], [4 => 2, 5 => 3, 7 => 2], rotateStage: $rotate);
                $lines = max($lines, $rotate ? 1 : $this->lines($data[6], 14), $this->lines($data[8], 31));
            }
            if (isset($right[$i])) {
                $data = $right[$i];
                $fills = match ($data[4]) {
                    'Pagi' => [4, 4, 2, 2, 2, 2],
                    'Sore' => [5, 5, 6, 6, 6, 6],
                    default => [],
                };
                $cells .= $this->cells('L', $n, $data, [1 => self::DATE, 2 => self::TIME], $fills, 1);
                $lines = max($lines, $this->lines($data[3], 19), $this->lines($data[5], 24));
            }
            $xml .= $this->row($n, $cells, 18 * $lines + 4);
        }
        $xml .= '</sheetData><mergeCells count="'.count($merges).'">';
        foreach ($merges as $ref) {
            $xml .= '<mergeCell ref="'.$ref.'"/>';
        }

        return $xml.'</mergeCells>'.$this->endSheet();
    }

    private function history(array $history): string
    {
        $xml = $this->startSheet([9, 18, 14, 14, 28, 76], 1);
        $xml .= $this->row(1, $this->cells('A', 1, self::HISTORY, font: 2), 32);
        foreach ($history as $i => $data) {
            $n = $i + 2;
            $lines = max(1, $this->lines($data[4], 24), $this->lines($data[5], 64));
            $xml .= $this->row($n, $this->cells('A', $n, $data, [1 => self::DATE, 2 => self::TIME]), 17 * $lines + 4);
        }

        return $xml.'</sheetData><autoFilter ref="A1:F'.(count($history) + 1).'"/>'.$this->endSheet();
    }

    private function lines(?string $value, int $width): int
    {
        $lines = 0;
        foreach (explode("\n", (string) $value) as $line) {
            $lines += max(1, (int) ceil(mb_strwidth($line) / $width));
        }

        return $lines;
    }

    private function row(int $number, string $cells, float $height): string
    {
        return '<row r="'.$number.'" ht="'.min(409, $height).'" customHeight="1">'.$cells.'</row>';
    }

    private function cells(string $start, int $row, array $data, array $formats = [], array $fills = [], int $font = 0, bool $rotateStage = false): string
    {
        $cells = '';
        foreach ($data as $i => $value) {
            $col = chr(ord($start) + $i);
            $alignLeft = $font < 2 && in_array($col, match ($start) {
                'B' => ['J'],
                'L' => ['O', 'Q'],
                default => ['E', 'F'],
            }, true);
            $cells .= $this->cell($col.$row, $value, $formats[$i] ?? 0, $fills[$i] ?? 0, $font, $alignLeft, $rotateStage && $col === 'H');
        }

        return $cells;
    }

    private function cell(string $ref, mixed $value, int $format = 0, int $fill = 0, int $font = 0, bool $left = false, bool $rotate = false): string
    {
        $align = $left ? 'left' : 'center';
        $rotation = $rotate ? 90 : 0;
        $border = $font === 3 ? 0 : 1;
        $xf = <<<XML
            <xf numFmtId="$format" fontId="$font" fillId="$fill" borderId="$border" xfId="0"
                applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="$align" vertical="center" textRotation="$rotation" wrapText="1"/>
            </xf>
            XML;
        $style = $this->styles[$xf] ??= count($this->styles) + 1;
        $cell = '<c r="'.$ref.'" s="'.$style.'"';
        if ($value === null || $value === '') {
            return $cell.'/>';
        }
        if ($format === self::DATE) {
            $value = (int) (strtotime($value.' UTC') / 86400) + 25569;
        } elseif ($format === self::TIME) {
            [$hour, $minute] = explode(':', $value);
            $value = ($hour * 60 + $minute) / 1440;
        }
        if (is_int($value) || is_float($value)) {
            return $cell.' t="n"><v>'.$value.'</v></c>';
        }
        $value = preg_replace('/[\x00-\x08\x0B\x0C\x0E-\x1F\x{FFFE}\x{FFFF}]/u', '', $value);
        $text = htmlspecialchars($value, ENT_XML1 | ENT_SUBSTITUTE, 'UTF-8');

        return $cell.' t="inlineStr"><is><t xml:space="preserve">'.$text.'</t></is></c>';
    }

    private function stylesXml(): string
    {
        $main = self::MAIN;
        $fills = '';
        foreach (self::FILLS as $color) {
            $fills .= '<fill><patternFill patternType="solid"><fgColor rgb="FF'.$color.'"/></patternFill></fill>';
        }
        $count = count($this->styles) + 1;
        $formats = implode('', array_keys($this->styles));

        return <<<XML
            <styleSheet xmlns="$main">
              <numFmts count="2">
                <numFmt numFmtId="164" formatCode="[$-421]d\-mmm\-yyyy;@"/>
                <numFmt numFmtId="165" formatCode="hh:mm"/>
              </numFmts>
              <fonts count="5">
                <font><sz val="11"/><name val="Aptos Narrow"/></font>
                <font><sz val="12"/><name val="Times New Roman"/></font>
                <font><b/><sz val="11"/><name val="Aptos Narrow"/></font>
                <font><b/><sz val="14"/><name val="Aptos Narrow"/></font>
                <font><b/><sz val="12"/><name val="Times New Roman"/></font>
              </fonts>
              <fills count="7">
                <fill><patternFill patternType="none"/></fill>
                <fill><patternFill patternType="gray125"/></fill>
                $fills
              </fills>
              <borders count="2">
                <border><left/><right/><top/><bottom/><diagonal/></border>
                <border><left style="thin"/><right style="thin"/><top style="thin"/><bottom style="thin"/><diagonal/></border>
              </borders>
              <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
              <cellXfs count="$count">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                $formats
              </cellXfs>
              <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
            </styleSheet>
            XML;
    }
}
