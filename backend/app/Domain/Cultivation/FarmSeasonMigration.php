<?php

namespace App\Domain\Cultivation;

use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use RuntimeException;

/** Data step of migration 25, kept here so tests can run it against existing rows. Safe to run again. */
final class FarmSeasonMigration
{
    public static function nameKey(string $name): string
    {
        return preg_replace('/\s+/u', ' ', mb_strtolower(trim($name)));
    }

    public static function backfill(): void
    {
        $twoOpen = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('seasons.status', 'open')->groupBy('seasons.greenhouse_id', 'greenhouses.name')
            ->havingRaw('COUNT(*) > 1')->pluck('greenhouses.name')->all();
        if ($twoOpen !== []) {
            throw new RuntimeException('Backfill musim kebun berhenti: '.implode(', ', $twoOpen).' punya lebih dari satu musim terbuka. Tutup salah satu dulu.');
        }

        DB::transaction(function () {
            $pending = DB::table('seasons')->whereNull('farm_season_id')->orderBy('start_date')->orderBy('id')
                ->get(['id', 'name', 'sequence', 'start_date', 'status']);

            foreach ($pending->whereNotNull('sequence')->groupBy('sequence')->sortKeys() as $number => $members) {
                $name = self::freeName("Musim $number", "Musim $number (lama)");
                self::create($name, $members);
            }
            foreach ($pending->whereNull('sequence') as $season) {
                $name = $season->name;
                for ($i = 2; self::taken($name); $i++) {
                    $name = $season->name." ($i)";
                }
                self::create($name, collect([$season]));
            }
        });
    }

    private static function taken(string $name): bool
    {
        return DB::table('farm_seasons')->where('name_key', self::nameKey($name))->exists();
    }

    private static function freeName(string $name, string $fallback): string
    {
        return self::taken($name) ? $fallback : $name;
    }

    private static function create(string $name, $members): void
    {
        $id = (string) Str::uuid();
        $open = $members->contains(fn ($s) => $s->status === 'open');
        DB::table('farm_seasons')->insert(['id' => $id, 'name' => $name, 'name_key' => self::nameKey($name),
            'start_date' => $members->min('start_date'), 'status' => $open ? 'open' : 'closed',
            'closed_at' => $open ? null : now(), 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
        DB::table('seasons')->whereIn('id', $members->pluck('id')->all())->update(['farm_season_id' => $id]);
    }
}
