<?php

namespace App\Domain\Finance;

use App\Domain\Contracts\DomainFailure;
use App\Domain\Identity\EntityIdentity;
use App\Domain\Identity\GreenhouseAccess;
use App\Domain\Sync\MutationLedger;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Database\UniqueConstraintViolationException;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;

/**
 * One standard cost sheet per season number for the whole farm: every greenhouse season with sequence n
 * uses sheet n (user decision 21 Nov 2026). Sheets have no greenhouse, so they never enter the change feed.
 */
final class SeasonCostSheetService
{
    public function __construct(private GreenhouseAccess $access, private MutationLedger $ledger) {}

    /** Returns sheet n, creating it from sheet n-1 (or the required lines with blank amounts). Caller owns a transaction. */
    public function ensureFor(int $sequence, User $actor): object
    {
        $existing = DB::table('season_cost_sheets')->where('sequence', $sequence)->first();
        if ($existing) {
            return $existing;
        }
        // Concurrent first reads can both miss the lookup; the unique sequence makes the loser fail, so it rolls back its own attempt and reads the winner's sheet.
        try {
            return DB::transaction(fn () => $this->createSheet($sequence, $actor));
        } catch (UniqueConstraintViolationException) {
            // A locking read sees the winner's committed row even inside an outer REPEATABLE READ snapshot (ScopedRead).
            return DB::table('season_cost_sheets')->where('sequence', $sequence)->lockForUpdate()->first() ?? throw new \RuntimeException('Lembar biaya standar tidak ditemukan.');
        }
    }

    /**
     * Returns the farm season's sheet: sheet n of its earliest member (created when missing) unless another farm season holds it;
     * then a copy of sheet n when another farm season holds it, or for a member without a number a copy of the latest earlier
     * farm season's lines (or the blank required lines). Caller owns a transaction.
     */
    public function ensureForFarmSeason(string $farmSeasonId, User $actor): object
    {
        $existing = DB::table('season_cost_sheets')->where('farm_season_id', $farmSeasonId)->first();
        if ($existing) {
            return $existing;
        }
        try {
            return DB::transaction(function () use ($farmSeasonId, $actor) {
                $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->first() ?? abort(404);
                $sequence = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('created_at')->orderBy('id')->value('sequence');
                // A farm season made in the app copies the farm season before it by start date, or gets the blank required
                // lines (QA 10 Dec 2026, P1-2): its members' sequence says nothing about which costs apply. It still takes
                // sheet 1 when that sheet is new and nothing comes before it, since the result is the same blank lines.
                $madeInApp = $this->madeInApp($farm->id);
                $previousByDate = $this->previousByDate($farm);
                $mayLink = ! $madeInApp || ((int) $sequence === 1 && $previousByDate === null && ! DB::table('season_cost_sheets')->where('sequence', 1)->exists());
                // Transitional: the numbered sheet of the earliest membership becomes this farm season's sheet, so Keuangan and reports share one row.
                $linked = $mayLink ? $this->linkNumberedSheet($farm, $actor) : null;
                if ($linked) {
                    return $linked;
                }
                // Sheet n is held by another farm season: copy sheet n itself, so this season's totals stay what its reports used.
                $previous = ! $madeInApp && $sequence !== null
                    ? DB::table('season_cost_sheets')->where('sequence', $sequence)->first()
                    : $previousByDate;

                return $this->createSheet(null, $actor, $farmSeasonId, $previous, $madeInApp);
            });
        } catch (UniqueConstraintViolationException) {
            return DB::table('season_cost_sheets')->where('farm_season_id', $farmSeasonId)->lockForUpdate()->first() ?? throw new \RuntimeException('Lembar biaya standar tidak ditemukan.');
        }
    }

    /** The sheet of the latest farm season that starts before this one (ties broken by name), or null. */
    private function previousByDate(object $farm): ?object
    {
        return DB::table('season_cost_sheets')->join('farm_seasons', 'farm_seasons.id', '=', 'season_cost_sheets.farm_season_id')
            ->where(fn ($q) => $q->where('farm_seasons.start_date', '<', $farm->start_date)
                ->orWhere(fn ($same) => $same->where('farm_seasons.start_date', $farm->start_date)->where('farm_seasons.name', '<', $farm->name)))
            ->orderByDesc('farm_seasons.start_date')->orderByDesc('farm_seasons.name')->first(['season_cost_sheets.*']);
    }

    private function linkNumberedSheet(object $farm, User $actor): ?object
    {
        $sequence = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('created_at')->orderBy('id')->value('sequence');
        if ($sequence === null) {
            return null;
        }
        // Sheet n is created first when missing, so this farm season's sheet IS sheet n and `?sequence=n` shows the same row.
        if (! DB::table('season_cost_sheets')->where('sequence', $sequence)->exists()) {
            $this->ensureFor((int) $sequence, $actor);
        }
        $sheet = DB::table('season_cost_sheets')->where('sequence', $sequence)->whereNull('farm_season_id')->lockForUpdate()->first();
        if (! $sheet) {
            return null;
        }
        $before = $this->publicSheet($sheet);
        DB::table('season_cost_sheets')->where('id', $sheet->id)->update(['farm_season_id' => $farm->id, 'version' => $sheet->version + 1, 'updated_at' => now()]);
        $linked = DB::table('season_cost_sheets')->where('id', $sheet->id)->first();
        DB::table('audit_logs')->insert(['actor_id' => $actor->id, 'operation_id' => (string) Str::uuid(), 'entity_type' => 'season_cost_sheet',
            'entity_id' => $sheet->id, 'action' => 'update', 'version' => (int) $linked->version, 'reason' => null,
            'changes' => json_encode(['before' => $before, 'after' => $this->publicSheet($linked)], JSON_THROW_ON_ERROR), 'server_at' => now()]);

        return $linked;
    }

    /**
     * True for a farm season created through POST farm-seasons, which audits its create; the backfill (migration 25) and the
     * old seasons path (createForLegacySeason) write no farm season audit row.
     */
    public function madeInApp(string $farmSeasonId): bool
    {
        return DB::table('audit_logs')->where('entity_type', 'farm_season')->where('entity_id', $farmSeasonId)->where('action', 'create')->exists();
    }

    /**
     * The farm season a sheet was copied from, while the manager has not saved it (version 1): read from the create audit row,
     * so no column is needed. Null for blank, linked and numbered sheets.
     */
    public function copiedFrom(object $sheet): ?array
    {
        if ($sheet->farm_season_id === null || (int) $sheet->version !== 1) {
            return null;
        }
        $changes = DB::table('audit_logs')->where('entity_type', 'season_cost_sheet')->where('entity_id', $sheet->id)->where('action', 'create')->value('changes');
        $source = $changes === null ? null : (json_decode($changes, true, 512, JSON_THROW_ON_ERROR)['source'] ?? null);
        if (! is_array($source)) {
            return null;
        }
        $name = DB::table('farm_seasons')->where('id', $source['farm_season_id'])->value('name');

        return $name === null ? null : ['farm_season_id' => $source['farm_season_id'], 'name' => $name];
    }

    private function createSheet(?int $sequence, User $actor, ?string $farmSeasonId = null, ?object $previous = null, bool $namesSource = false): object
    {
        $id = (string) Str::uuid();
        app(EntityIdentity::class)->claim('season_cost_sheet', $id);
        $now = now();
        DB::table('season_cost_sheets')->insert(['id' => $id, 'sequence' => $sequence, 'farm_season_id' => $farmSeasonId, 'record_state' => 'active', 'version' => 1, 'created_at' => $now, 'updated_at' => $now]);
        if ($sequence !== null) {
            $previous = DB::table('season_cost_sheets')->where('sequence', '<', $sequence)->orderByDesc('sequence')->first();
        }
        $source = $previous
            ? DB::table('season_cost_lines')->where('sheet_id', $previous->id)->where('active', true)->orderBy('sort_order')->get()
                ->map(fn ($line) => ['name' => $line->name, 'cost_class' => $line->cost_class, 'amount' => $line->amount, 'is_required' => (bool) $line->is_required])->all()
            : array_map(fn ($line) => [...$line, 'amount' => null, 'is_required' => true], StandardCostCatalog::REQUIRED);
        foreach (array_values($source) as $order => $line) {
            $lineId = (string) Str::uuid();
            app(EntityIdentity::class)->claim('season_cost_line', $lineId);
            DB::table('season_cost_lines')->insert(['id' => $lineId, 'sheet_id' => $id, 'name' => $line['name'], 'cost_class' => $line['cost_class'],
                'amount' => $line['amount'], 'is_required' => $line['is_required'], 'sort_order' => $order, 'active' => true]);
        }
        $sheet = DB::table('season_cost_sheets')->where('id', $id)->first();
        $changes = ['before' => null, 'after' => $this->publicSheet($sheet)];
        // Only amounts need checking: a copy of blank lines has nothing to warn about.
        if ($namesSource && $previous?->farm_season_id !== null && array_filter(array_column($source, 'amount'), fn ($amount) => $amount !== null) !== []) {
            $changes['source'] = ['farm_season_id' => $previous->farm_season_id, 'sheet_id' => $previous->id, 'sheet_version' => (int) $previous->version];
        }
        DB::table('audit_logs')->insert(['actor_id' => $actor->id, 'operation_id' => (string) Str::uuid(), 'entity_type' => 'season_cost_sheet',
            'entity_id' => $id, 'action' => 'create', 'version' => 1, 'reason' => null,
            'changes' => json_encode($changes, JSON_THROW_ON_ERROR), 'server_at' => $now]);

        return $sheet;
    }

    /** Every sequence that has at least one greenhouse season gets its sheet; returns them newest first. */
    public function all(User $actor): array
    {
        $this->access->manager($actor);
        $this->ensureSequences(DB::table('seasons')->whereNotNull('sequence')->distinct()->orderBy('sequence')->pluck('sequence')->all(), $actor);

        // Farm-only sheets (no number) stay out of this list: the installed Android reads `sequence` as an int.
        return $this->publicSheets(DB::table('season_cost_sheets')->whereNotNull('sequence')->orderByDesc('sequence')->get()->all());
    }

    /** Creates the missing numbered sheets, in the order given. Caller owns a transaction. */
    public function ensureSequences(array $sequences, User $actor): void
    {
        $existing = DB::table('season_cost_sheets')->whereIn('sequence', $sequences)->pluck('sequence')->all();
        foreach (array_diff($sequences, $existing) as $sequence) {
            $this->ensureFor((int) $sequence, $actor);
        }
    }

    public function publicSheet(object $sheet): array
    {
        return $this->publicSheets([$sheet])[0];
    }

    /**
     * The same few queries for one sheet or all of them.
     *
     * @param  list<object>  $sheets
     */
    public function publicSheets(array $sheets): array
    {
        $farmIds = array_filter(array_column($sheets, 'farm_season_id'));
        $lines = DB::table('season_cost_lines')->whereIn('sheet_id', array_column($sheets, 'id'))->where('active', true)->orderBy('sort_order')->get()->groupBy('sheet_id');
        $farms = DB::table('farm_seasons')->whereIn('id', $farmIds)->get()->keyBy('id');
        $seasons = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where(fn ($q) => $q->whereIn('seasons.farm_season_id', $farmIds)->orWhereIn('seasons.sequence', array_filter(array_column($sheets, 'sequence'))))
            ->orderBy('greenhouses.name')->get(['seasons.farm_season_id', 'seasons.sequence', 'seasons.status', 'greenhouses.name', 'greenhouses.active']);

        return array_map(fn ($sheet) => self::publicBody($sheet, $lines[$sheet->id] ?? collect(), $farms[$sheet->farm_season_id ?? ''] ?? null, $seasons), $sheets);
    }

    private static function publicBody(object $sheet, Collection $lines, ?object $farm, Collection $seasons): array
    {
        $lines = $lines->map(fn ($line) => ['id' => $line->id, 'name' => $line->name, 'cost_class' => $line->cost_class,
                'amount' => $line->amount === null ? null : (string) $line->amount, 'is_required' => (bool) $line->is_required, 'sort_order' => (int) $line->sort_order])->all();
        $farmClosed = $farm !== null && $farm->status === 'closed';
        $numbered = $sheet->sequence === null ? collect() : $seasons->where('sequence', $sheet->sequence)->where('active', 1);
        // Only active greenhouses count, for a farm-season sheet as for a numbered one (owner ruling 1 Dec 2026), except that a
        // closed farm season counts every member (owner ruling 3 Dec 2026), as countedMembers and SeasonOverview::selectedFarm.
        $members = $farm === null ? $numbered : $seasons->where('farm_season_id', $farm->id)->filter(fn ($season) => $farmClosed || $season->active);
        $closed = $members->where('status', 'closed')->pluck('name')->values()->all();
        // A numbered sheet keeps the per-number rule even when a farm season has claimed it.
        $numberClosed = $numbered->contains('status', 'closed');

        return ['id' => $sheet->id, 'sequence' => $sheet->sequence === null ? null : (int) $sheet->sequence,
            'farm_season_id' => $farm?->id, 'farm_season_name' => $farm?->name, 'version' => (int) $sheet->version, 'lines' => $lines,
            'totals' => self::totals($lines), 'greenhouse_count' => $members->count(),
            'open_greenhouse_names' => $members->where('status', 'open')->pluck('name')->values()->all(),
            // Editing is refused while an active greenhouse has closed this season number; inactive greenhouses do not lock it.
            'locked' => $farmClosed || $numberClosed, 'closed_greenhouse_names' => $closed,
            'updated_at' => CarbonImmutable::parse($sheet->updated_at, 'UTC')->toISOString()];
    }

    /**
     * VC of each greenhouse in a farm season (revisi pengguna 11 Des 2026): active automatic allocations of active spend payments
     * marked VC, on a sheet line or "Lainnya". A greenhouse with no VC spend is Rp0, not blank: spend is what was paid.
     *
     * @param  list<string>  $greenhouseIds
     * @return array<string,string> greenhouse id => VC (2 decimals)
     */
    public static function variableByGreenhouse(string $farmSeasonId, array $greenhouseIds): array
    {
        return self::variableByFarm([$farmSeasonId => $greenhouseIds])[$farmSeasonId];
    }

    /**
     * variableByGreenhouse for several farm seasons at once.
     *
     * @param  array<string, list<string>>  $greenhouseIds  farm season id => counted greenhouse ids
     * @return array<string, array<string,string>> farm season id => greenhouse id => VC
     */
    public static function variableByFarm(array $greenhouseIds): array
    {
        $out = array_map(fn ($ids) => array_fill_keys($ids, '0.00'), $greenhouseIds);
        $sums = DB::table('cost_allocations')->join('expenses', 'expenses.id', '=', 'cost_allocations.expense_id')
            ->where('cost_allocations.origin', 'auto')->where('cost_allocations.record_state', 'active')
            ->where('expenses.record_state', 'active')->where('expenses.cost_class', 'VC')
            ->whereIn('expenses.farm_season_id', array_keys($greenhouseIds))
            ->groupBy('expenses.farm_season_id', 'expenses.greenhouse_id')
            ->selectRaw('expenses.farm_season_id as farm, expenses.greenhouse_id as gh, SUM(cost_allocations.amount) as total')->get();
        foreach ($sums as $sum) {
            if (isset($out[$sum->farm][$sum->gh])) {
                $out[$sum->farm][$sum->gh] = bcadd((string) $sum->total, '0', 2);
            }
        }

        return $out;
    }

    /** Member seasons whose greenhouses count on this sheet: active only, except a closed farm season counts every member. */
    private function countedMembers(object $sheet, ?object $farm): \Illuminate\Database\Query\Builder
    {
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id');
        if ($farm === null || $farm->status !== 'closed') {
            $members->where('greenhouses.active', true);
        }
        if ($farm) {
            $members->where('seasons.farm_season_id', $farm->id);
        } else {
            $members->where('seasons.sequence', $sheet->sequence);
        }

        return $members;
    }

    /**
     * Spend recorded for the farm season, as an average per counted greenhouse (HALF_UP, 2 decimals): active auto allocations of
     * active spend payments, keyed by active cost line id; payments without a line ("Lainnya") or on a line since removed go to `other`. Kept out of publicSheet so
     * sheet audit rows and report source hashes stay as they were.
     *
     * @return array{lines: array<string,string>, other: ?string}
     */
    public function recorded(object $sheet): array
    {
        $empty = ['lines' => [], 'other' => null];
        if (! $sheet->farm_season_id) {
            return $empty;
        }
        $farm = DB::table('farm_seasons')->where('id', $sheet->farm_season_id)->first();
        $ghIds = $this->countedMembers($sheet, $farm)->distinct()->pluck('seasons.greenhouse_id')->all();
        if (! $ghIds) {
            return $empty;
        }
        $count = (string) count($ghIds);
        $sums = DB::table('cost_allocations')->join('expenses', 'expenses.id', '=', 'cost_allocations.expense_id')
            ->where('cost_allocations.origin', 'auto')->where('cost_allocations.record_state', 'active')
            ->where('expenses.record_state', 'active')->whereNotNull('expenses.cost_line_name')
            ->where('expenses.farm_season_id', $sheet->farm_season_id)->whereIn('expenses.greenhouse_id', $ghIds)
            ->groupBy('expenses.cost_line_id')->selectRaw('expenses.cost_line_id as line_id, SUM(cost_allocations.amount) as total')->get();
        // Spend on a line later removed from the sheet would show nowhere (only active lines are listed), so it joins Lainnya.
        $active = DB::table('season_cost_lines')->where('sheet_id', $sheet->id)->where('active', true)->pluck('id')->flip();
        $totals = [];
        $other = null;
        foreach ($sums as $row) {
            if ($row->line_id !== null && $active->has($row->line_id)) {
                $totals[$row->line_id] = (string) $row->total;
            } else {
                $other = bcadd($other ?? '0', (string) $row->total, 2);
            }
        }
        // Depreciation (Fase 2): active allocations, automatic and manual, into the counted member seasons. Asset
        // purchases themselves are never summed on any line.
        $depreciation = (string) DB::table('depreciation_allocations')->where('record_state', 'active')
            ->whereIn('season_id', $this->countedMembers($sheet, $farm)->select('seasons.id'))->sum('amount');
        $depreciationLine = DB::table('season_cost_lines')->where('sheet_id', $sheet->id)->where('active', true)
            ->where('name', StandardCostCatalog::REQUIRED[0]['name'])->value('id');
        if ($depreciationLine !== null && bccomp($depreciation, '0', 2) > 0) {
            $totals[$depreciationLine] = bcadd($totals[$depreciationLine] ?? '0', $depreciation, 2);
        }
        $out = $empty;
        foreach ($totals as $lineId => $total) {
            $out['lines'][$lineId] = self::halfUpDivide($total, $count);
        }
        if ($other !== null) {
            $out['other'] = self::halfUpDivide($other, $count);
        }

        return $out;
    }

    /** Non-negative decimal string divided by a positive integer string, rounded HALF_UP to 2 decimals. */
    private static function halfUpDivide(string $total, string $divisor): string
    {
        // bcdiv truncates, so add half a cent to a 6-decimal quotient before truncating to 2.
        return bcadd(bcadd(bcdiv($total, $divisor, 6), '0.005', 6), '0', 2);
    }

    /** What a season report depends on: the sheet's own inputs, not other greenhouses' names or statuses. */
    public static function reportSource(array $public): array
    {
        $source = ['id' => $public['id'], 'sequence' => $public['sequence'], 'version' => $public['version'], 'lines' => $public['lines'], 'totals' => $public['totals']];

        // Added only for farm-season sheets so reports built on a numbered sheet keep their source hash.
        return $public['farm_season_id'] === null ? $source : [...$source, 'farm_season_id' => $public['farm_season_id']];
    }

    /**
     * Farm-season Keuangan reads VC from each greenhouse's VC spend, not from the sheet (revisi pengguna 11 Des 2026). The
     * sheet's own totals stay as they were, so sheet audit rows and report source hashes do not move.
     */
    public const VC_FROM_SPEND = 'spend_per_greenhouse';

    /** FC and VC per greenhouse; a class is null while one of its lines has no amount (blank is not zero). */
    public static function totals(array $lines): array
    {
        $sum = ['FC' => '0.00', 'VC' => '0.00'];
        foreach ($lines as $line) {
            if ($sum[$line['cost_class']] === null) {
                continue;
            }
            $sum[$line['cost_class']] = $line['amount'] === null ? null : bcadd($sum[$line['cost_class']], $line['amount'], 2);
        }
        $tc = $sum['FC'] !== null && $sum['VC'] !== null ? bcadd($sum['FC'], $sum['VC'], 2) : null;

        return ['FC' => $sum['FC'], 'VC' => $sum['VC'], 'TC' => $tc, 'complete' => $tc !== null];
    }

    public function mutate(User $actor, array $op): array
    {
        return $this->ledger->run($actor, $op, function (User $current) {
            $this->access->manager($current);
        }, function (User $current) use ($op) {
            $sheet = DB::table('season_cost_sheets')->where('id', $op['entity_id'])->lockForUpdate()->first() ?? abort(404);
            $before = $this->publicSheet($sheet);
            $this->ledger->version($sheet, $op['base_version'], $before);
            if ($before['locked']) {
                $farmClosed = $sheet->farm_season_id !== null && DB::table('farm_seasons')->where('id', $sheet->farm_season_id)->value('status') === 'closed';
                throw new DomainFailure('season_closed', $farmClosed
                    ? 'Musim ini sudah ditutup. Buka kembali musim untuk mengubah biaya standar.'
                    : 'Ada greenhouse yang sudah menutup musim ini. Buka kembali musimnya sebelum mengubah biaya standar.');
            }
            $this->replaceLines($sheet->id, $op['payload']['lines']);
            DB::table('season_cost_sheets')->where('id', $sheet->id)->update(['version' => $sheet->version + 1, 'updated_at' => now()]);

            return ['before' => $before, 'after' => $this->publicSheet(DB::table('season_cost_sheets')->where('id', $sheet->id)->first()), 'greenhouse_id' => null];
        });
    }

    private function replaceLines(string $sheetId, array $lines): void
    {
        $current = DB::table('season_cost_lines')->where('sheet_id', $sheetId)->where('active', true)->get()->keyBy('id');
        $errors = [];
        $names = [];
        $kept = [];
        foreach ($lines as $index => $line) {
            $key = mb_strtolower(trim($line['name']));
            if (isset($names[$key])) {
                $errors["lines.$index.name"] = 'Nama biaya sudah dipakai di lembar ini.';
            }
            $names[$key] = true;
            $old = $current[$line['id']] ?? null;
            if ($old && (bool) $old->is_required && ($old->name !== $line['name'] || $old->cost_class !== $line['cost_class'] || ! $line['is_required'])) {
                $errors["lines.$index.name"] = 'Baris wajib tidak dapat diganti nama atau jenisnya.';
            }
            if (! $old && $line['is_required']) {
                $errors["lines.$index.is_required"] = 'Baris tambahan tidak dapat dijadikan wajib.';
            }
            $kept[$line['id']] = true;
        }
        foreach ($current as $id => $old) {
            if ($old->is_required && ! isset($kept[$id])) {
                $errors['lines'] = 'Baris wajib "'.$old->name.'" tidak dapat dihapus.';
            }
        }
        if ($errors) {
            throw ValidationException::withMessages($errors);
        }
        foreach ($current as $id => $old) {
            if (! isset($kept[$id])) {
                DB::table('season_cost_lines')->where('id', $id)->update(['active' => false]);
            }
        }
        foreach (array_values($lines) as $order => $line) {
            $values = ['name' => trim($line['name']), 'cost_class' => $line['cost_class'], 'amount' => $line['amount'], 'sort_order' => $order];
            if (isset($current[$line['id']])) {
                DB::table('season_cost_lines')->where('id', $line['id'])->update($values);
            } else {
                app(EntityIdentity::class)->claim('season_cost_line', $line['id']);
                DB::table('season_cost_lines')->insert(['id' => $line['id'], 'sheet_id' => $sheetId, ...$values, 'is_required' => false, 'active' => true]);
            }
        }
    }
}
