<?php

namespace App\Domain\Activities;

use Carbon\CarbonImmutable;

final class ActivityExportRows
{
    private const NAMES = [
        'measurement' => 'Pengukuran nutrisi', 'nutrition' => 'Penambahan pupuk',
        'stage' => 'Stadia tanaman', 'spray' => 'Penyemprotan', 'general' => 'Kegiatan umum',
    ];

    public static function render(array $snapshot): string
    {
        $days = $right = $history = [];
        foreach ($snapshot['rows'] as $row) {
            $day = $row->day;
            $at = CarbonImmutable::parse($row->occurred_at, 'UTC')->setTimezone('Asia/Jakarta');
            $time = $at->toDateString() === $day ? $at->format('H:i') : null;
            $age = self::age($row);
            $kind = $row->activity_type;
            $skipped = $row->work_state === 'skipped';
            [$materials, $litres] = self::materials($snapshot['materials'][$row->id] ?? []);
            $period = match ($row->spray_period) {
                'morning' => 'Pagi', 'afternoon' => 'Sore', default => null,
            };
            $description = self::observations($row);
            if ($row->group_name !== null) {
                $description[] = 'Kelompok '.$row->group_name;
            }
            $description[] = $row->notes;
            $details = $description;
            foreach (['manual_ec' => 'EC ', 'manual_ppm' => 'PPM ', 'manual_ph' => 'pH '] as $field => $label) {
                if ($row->$field !== null) {
                    $details[] = $label.self::decimal($row->$field).($field === 'manual_ec' ? ' mS/cm' : '');
                }
            }
            $name = self::NAMES[$kind];
            $stage = $kind === 'stage' ? ExportStage::label($row->actual_stage) : null;
            if ($skipped) {
                array_unshift($details, 'Dilewati — '.$row->skipped_reason);
            }
            $history[] = [count($history) + 1, $day, $time, $age, $name,
                self::join([...$details, $stage, $period, $materials])];
            if ($skipped || $kind === 'general') {
                continue;
            }
            if ($kind === 'spray') {
                $hst = str_starts_with($age, 'HST ') ? (int) substr($age, 4) : null;
                $right[] = [$hst, $day, $time, $materials, $period, self::join([...$description, $hst === null ? $age : null])];
            } else {
                $number = static fn ($value) => $value === null ? null : (float) $value;
                $days[$day][] = [$row->planting_group_id, [$day, $time, $age, $number($row->manual_ec), $number($row->manual_ppm), $number($row->manual_ph),
                    $stage, $kind === 'nutrition' ? $litres : null, self::join([...$description, $materials])]];
            }
        }

        $left = [];
        $stages = clone $snapshot['stages'];
        $meta = $snapshot['meta'];
        for ($day = CarbonImmutable::parse($meta['from']); $day->toDateString() <= $meta['to']; $day = $day->addDay()) {
            $date = $day->toDateString();
            foreach ($days[$date] ?? [[null, array_pad([$date], 9, null)]] as [$group, $values]) {
                $stages->observe($group, $values[6]);
                $values[6] = $stages->current($group);
                $left[] = $values;
            }
        }

        return ActivityWorkbook::render($snapshot['title'], $left, $right, $history);
    }

    private static function age(object $row): string
    {
        if ($row->age_basis !== null && $row->age_day !== null) {
            return strtoupper($row->age_basis).' '.$row->age_day;
        }
        $age = json_decode($row->age ?? '{}', true, flags: JSON_THROW_ON_ERROR);

        return isset($age['hst']) ? 'HST '.$age['hst'] : (isset($age['hss']) ? 'HSS '.$age['hss'] : '');
    }

    private static function decimal(string $value): string
    {
        return str_contains($value, '.') ? rtrim(rtrim($value, '0'), '.') : $value;
    }

    private static function join(array $items): string
    {
        return implode(' · ', array_filter($items, fn ($item) => $item !== null && $item !== ''));
    }

    private static function materials(iterable $items): array
    {
        $labels = [];
        $litres = null;
        foreach ($items as $item) {
            $labels[] = $item->name.($item->quantity === null ? '' : ' '.self::decimal($item->quantity).' '.$item->unit);
            if ($item->quantity !== null && in_array(strtolower($item->unit ?? ''), ['ml', 'l'], true)) {
                $litres = ($litres ?? 0) + (float) $item->quantity / (strtolower($item->unit) === 'ml' ? 1000 : 1);
            }
        }

        return [implode(', ', $labels), $litres];
    }

    private static function observations(object $row): array
    {
        $values = json_decode($row->observations ?? '{}', true, flags: JSON_THROW_ON_ERROR);
        $items = [match ($values['measurement_moment'] ?? null) {
            'before_injection' => 'Sebelum injeksi', 'after_injection' => 'Sesudah injeksi', default => null,
        }];
        foreach (['dissolved_oxygen_mg_l' => 'DO %s mg/L', 'water_temperature_c' => 'Suhu air %s °C',
            'plant_height_cm' => 'Tinggi %s cm', 'leaf_count' => '%s helai daun', 'leaf_width_cm' => 'Lebar daun %s cm',
            'sample_basis' => 'Sampel %s'] as $field => $format) {
            if (isset($values[$field])) {
                $items[] = sprintf($format, $values[$field]);
            }
        }

        return $items;
    }
}
