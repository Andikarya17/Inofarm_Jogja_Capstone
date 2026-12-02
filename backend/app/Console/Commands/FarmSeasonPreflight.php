<?php

namespace App\Console\Commands;

use Illuminate\Console\Command;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Throwable;

/**
 * Musim kebun Fase 5: read-only check of the effective database before migrations 25 and 26, and the compare after them.
 * Every query runs in a transaction that is always rolled back. Without --compare it writes the per-number totals to
 * --out (or prints them); with --compare it reads that file and checks each number against its farm season.
 */
final class FarmSeasonPreflight extends Command
{
    protected $signature = 'inofarm:farm-season-preflight {--out= : JSON file for the preflight report} {--compare= : Preflight JSON taken before the migrations}';
    protected $description = 'Read-only farm season preflight and compare; never writes to the database.';

    public function handle(): int
    {
        if (app()->environment('testing') && DB::getDatabaseName() !== 'inofarm_test') {
            $this->error('Ditolak: lingkungan testing harus memakai inofarm_test.');

            return self::FAILURE;
        }
        DB::beginTransaction();
        try {
            return $this->option('compare') ? $this->compare((string) $this->option('compare')) : $this->preflight();
        } finally {
            DB::rollBack();
        }
    }

    private function preflight(): int
    {
        $report = [
            'database' => DB::getDatabaseName(),
            'generated_at' => now()->toIso8601String(),
            'pending_migrations' => $this->pending(),
            'greenhouses' => DB::table('greenhouses')->orderBy('name')->get(['id', 'name', 'active'])
                ->map(fn ($g) => ['id' => $g->id, 'name' => $g->name, 'active' => (bool) $g->active])->all(),
            'sequences' => [],
            'unnumbered' => DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->whereNull('seasons.sequence')
                ->orderBy('seasons.start_date')->get(['seasons.id', 'seasons.name', 'greenhouses.name as greenhouse', 'seasons.status'])
                ->map(fn ($s) => (array) $s)->all(),
            'open_conflicts' => $this->openConflicts(),
            'counts' => $this->counts(),
        ];
        foreach (DB::table('seasons')->whereNotNull('sequence')->distinct()->orderBy('sequence')->pluck('sequence') as $number) {
            $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.sequence', $number)
                ->orderBy('greenhouses.name')->get(['greenhouses.id', 'greenhouses.name', 'greenhouses.active', 'seasons.id as season_id',
                    'seasons.name as season_name', 'seasons.status', 'seasons.start_date']);
            $ids = $members->pluck('season_id')->all();
            $sheet = DB::table('season_cost_sheets')->where('sequence', $number)->value('id');
            $report['sequences'][] = ['sequence' => (int) $number,
                'greenhouses' => $members->map(fn ($m) => ['id' => $m->id, 'name' => $m->name, 'active' => (bool) $m->active, 'season_id' => $m->season_id,
                    'season_name' => $m->season_name, 'status' => $m->status, 'start_date' => (string) $m->start_date])->all(),
                ...$this->figures(DB::table('sales')->whereIn('season_id', $ids), $ids, $sheet)];
        }

        if ($path = $this->option('out')) {
            if (! is_dir(dirname($path))) {
                mkdir(dirname($path), 0777, true);
            }
            file_put_contents($path, json_encode($report, JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR), LOCK_EX);
            $this->line("Preflight tertulis di $path (hanya baca, tidak ada yang diubah).");
        } else {
            $this->line(json_encode($report, JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR));
        }
        $this->table(['Musim', 'Greenhouse', 'Penjualan (Rp)', 'Transaksi', 'Layak kg', 'Cacat kg', 'Biaya standar per GH'],
            collect($report['sequences'])->map(fn ($s) => ['Musim '.$s['sequence'],
                collect($s['greenhouses'])->map(fn ($g) => $g['name'].($g['active'] ? '' : ' (nonaktif)').($g['status'] === 'open' ? ' [berjalan]' : ''))->implode(', '),
                $s['sales_amount'], $s['sales_count'], $s['harvest_saleable_kg'], $s['harvest_defective_kg'], $s['cost_sheet_tc'] ?? '-'])->all());
        if ($report['pending_migrations'] !== []) {
            $this->line('Migration tertunda: '.implode(', ', $report['pending_migrations']));
        }
        foreach ($report['open_conflicts'] as $conflict) {
            $this->error($conflict['name'].' punya lebih dari satu musim terbuka: '.collect($conflict['seasons'])->pluck('name')->implode(', '));
        }

        return $report['open_conflicts'] === [] ? self::SUCCESS : self::FAILURE;
    }

    private function compare(string $path): int
    {
        if (! Schema::hasColumn('seasons', 'farm_season_id') || ! Schema::hasColumn('sales', 'farm_season_id')) {
            $this->error('Migration 25 dan 26 belum diterapkan; compare dijalankan sesudah migrate.');

            return self::FAILURE;
        }
        $before = json_decode((string) file_get_contents($path), true, flags: JSON_THROW_ON_ERROR);
        $different = false;
        foreach ($before['sequences'] as $number) {
            $ids = array_column($number['greenhouses'], 'season_id');
            $farms = DB::table('seasons')->whereIn('id', $ids)->distinct()->pluck('farm_season_id');
            $label = 'Musim '.$number['sequence'];
            if ($farms->count() !== 1 || $farms->first() === null) {
                $this->line("$label: BEDA (anggota tersebar di ".$farms->filter()->count().' musim kebun atau belum tertaut)');
                $different = true;

                continue;
            }
            $farm = $farms->first();
            $memberIds = DB::table('seasons')->where('farm_season_id', $farm)->pluck('id');
            $after = $this->figures(DB::table('sales')->where('farm_season_id', $farm), $memberIds->all(),
                DB::table('season_cost_sheets')->where('farm_season_id', $farm)->value('id'));
            $diffs = [];
            foreach ($after as $key => $value) {
                if (($number[$key] ?? null) !== $value) {
                    $diffs[] = "$key ".json_encode($number[$key] ?? null).' -> '.json_encode($value);
                }
            }
            if ($memberIds->sort()->values()->all() !== collect($ids)->sort()->values()->all()) {
                $diffs[] = 'anggota greenhouse berubah';
            }
            $name = DB::table('farm_seasons')->where('id', $farm)->value('name');
            $this->line("$label: ".($diffs === [] ? 'SAMA' : 'BEDA ('.implode('; ', $diffs).')')." (musim kebun \"$name\")");
            $different = $different || $diffs !== [];
        }
        foreach ($before['unnumbered'] ?? [] as $season) {
            $linked = DB::table('seasons')->where('id', $season['id'])->value('farm_season_id') !== null;
            $this->line('Musim tanpa nomor "'.$season['name'].'": '.($linked ? 'SAMA (tertaut)' : 'BEDA (belum tertaut)'));
            $different = $different || ! $linked;
        }
        foreach ($this->counts() as $table => $count) {
            if (($before['counts'][$table] ?? null) !== $count) {
                $this->line("Jumlah baris $table: BEDA (".($before['counts'][$table] ?? '-')." -> $count)");
                $different = true;
            }
        }

        return $different ? self::FAILURE : self::SUCCESS;
    }

    /** Totals of one season number (before) or one farm season (after), from the same columns either way. */
    private function figures($sales, array $seasonIds, ?string $sheetId): array
    {
        $paid = (clone $sales)->where('record_state', 'active')
            ->selectRaw('CAST(COALESCE(SUM(total_amount), 0) AS DECIMAL(24,2)) AS amount, CAST(COALESCE(SUM(total_weight_kg), 0) AS DECIMAL(26,6)) AS kg, COUNT(*) AS n')->first();
        $harvest = DB::table('harvest_items')->join('harvests', 'harvests.id', '=', 'harvest_items.harvest_id')
            ->join('planting_groups', 'planting_groups.id', '=', 'harvests.planting_group_id')->whereIn('planting_groups.season_id', $seasonIds)
            ->where('harvests.record_state', 'active')->where('harvest_items.active', true)
            ->selectRaw("CAST(COALESCE(SUM(CASE WHEN harvest_items.quality = 'saleable' THEN harvest_items.weight_kg END), 0) AS DECIMAL(26,6)) AS saleable,
                CAST(COALESCE(SUM(CASE WHEN harvest_items.quality = 'defective' THEN harvest_items.weight_kg END), 0) AS DECIMAL(26,6)) AS defective,
                CAST(COALESCE(SUM(CASE WHEN harvest_items.quality IS NULL THEN harvest_items.weight_kg END), 0) AS DECIMAL(26,6)) AS unknown")->first();
        $lines = $sheetId === null ? null : DB::table('season_cost_lines')->where('sheet_id', $sheetId)->where('active', true)
            ->selectRaw('CAST(COALESCE(SUM(amount), 0) AS DECIMAL(24,2)) AS total, SUM(amount IS NULL) AS blank')->first();

        return ['sales_amount' => (string) $paid->amount, 'sales_kg' => (string) $paid->kg, 'sales_count' => (int) $paid->n,
            'harvest_saleable_kg' => (string) $harvest->saleable, 'harvest_defective_kg' => (string) $harvest->defective,
            'harvest_unknown_kg' => (string) $harvest->unknown,
            'cost_sheet_tc' => $lines === null ? null : (string) $lines->total, 'cost_sheet_blank_lines' => $lines === null ? null : (int) $lines->blank];
    }

    private function openConflicts(): array
    {
        $greenhouses = DB::table('seasons')->where('status', 'open')->groupBy('greenhouse_id')->havingRaw('COUNT(*) > 1')->pluck('greenhouse_id');

        return DB::table('greenhouses')->whereIn('id', $greenhouses)->orderBy('name')->get(['id', 'name'])
            ->map(fn ($g) => ['greenhouse_id' => $g->id, 'name' => $g->name, 'seasons' => DB::table('seasons')->where('greenhouse_id', $g->id)
                ->where('status', 'open')->orderBy('start_date')->get(['id', 'name', 'sequence', 'start_date'])->map(fn ($s) => (array) $s)->all()])->all();
    }

    private function counts(): array
    {
        return collect(['seasons', 'sales', 'sale_lines', 'sale_items', 'harvest_items', 'activities', 'season_cost_sheets', 'season_cost_lines'])
            ->mapWithKeys(fn ($t) => [$t => DB::table($t)->count()])->all();
    }

    /** @return list<string> migration files not yet recorded in the migrations table */
    private function pending(): array
    {
        $migrator = app('migrator');
        $files = array_keys($migrator->getMigrationFiles([database_path('migrations')]));
        try {
            $ran = $migrator->getRepository()->getRan();
        } catch (Throwable) {
            $ran = [];
        }

        return array_values(array_diff($files, $ran));
    }
}
