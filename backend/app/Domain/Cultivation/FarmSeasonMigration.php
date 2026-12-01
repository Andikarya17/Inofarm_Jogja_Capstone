<?php

namespace App\Domain\Cultivation;

use App\Domain\Identity\EntityIdentity;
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

    /** Read-only; migration 25 calls it before any DDL so a refusal leaves no half-created tables. */
    public static function assertOneOpenSeasonPerGreenhouse(): void
    {
        $twoOpen = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('seasons.status', 'open')->groupBy('seasons.greenhouse_id', 'greenhouses.name')
            ->havingRaw('COUNT(*) > 1')->pluck('greenhouses.name')->all();
        if ($twoOpen !== []) {
            throw new RuntimeException('Backfill musim kebun berhenti: '.implode(', ', $twoOpen).' punya lebih dari satu musim terbuka. Tutup salah satu dulu.');
        }
    }

    public static function backfill(): void
    {
        self::assertOneOpenSeasonPerGreenhouse();

        DB::transaction(function () {
            $pending = DB::table('seasons')->whereNull('farm_season_id')->orderBy('start_date')->orderBy('id')
                ->get(['id', 'name', 'sequence', 'start_date', 'status', 'updated_at']);

            foreach ($pending->whereNotNull('sequence')->groupBy('sequence')->sortKeys() as $number => $members) {
                $name = "Musim $number";
                if (self::taken($name)) {
                    $name = self::freeName("Musim $number (lama)");
                }
                self::create($name, $members);
            }
            foreach ($pending->whereNull('sequence') as $season) {
                self::create(self::freeName($season->name), collect([$season]));
            }
        });
    }

    private static function taken(string $name, ?string $exceptId = null): bool
    {
        return DB::table('farm_seasons')->where('name_key', self::nameKey($name))->when($exceptId !== null, fn ($q) => $q->where('id', '!=', $exceptId))->exists();
    }

    /**
     * Appends " (2)", " (3)", ... until the farm season name is free, shortening the base so the result fits 150 characters.
     * $exceptId leaves that farm season's own name out of the check.
     */
    public static function freeName(string $name, ?string $exceptId = null): string
    {
        $free = mb_substr($name, 0, 150);
        for ($i = 2; self::taken($free, $exceptId); $i++) {
            $suffix = " ($i)";
            $free = rtrim(mb_substr($name, 0, 150 - mb_strlen($suffix))).$suffix;
        }

        return $free;
    }

    private static function create(string $name, $members): void
    {
        $id = (string) Str::uuid();
        // farm_season is a registered identity kind; inofarm:finance-identities fails on unregistered rows.
        app(EntityIdentity::class)->claim('farm_season', $id);
        $open = $members->contains(fn ($s) => $s->status === 'open');
        // A closed farm season dates from its last member change, not from the migration run.
        $closedAt = $open ? null : ($members->max('updated_at') ?? now());
        DB::table('farm_seasons')->insert(['id' => $id, 'name' => $name, 'name_key' => self::nameKey($name),
            'start_date' => $members->min('start_date'), 'status' => $open ? 'open' : 'closed',
            'closed_at' => $closedAt, 'version' => 1, 'created_at' => now(), 'updated_at' => now()]);
        DB::table('seasons')->whereIn('id', $members->pluck('id')->all())->update(['farm_season_id' => $id]);
    }
}
