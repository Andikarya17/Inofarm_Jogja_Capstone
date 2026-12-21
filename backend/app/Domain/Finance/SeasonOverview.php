<?php

namespace App\Domain\Finance;

use App\Domain\Identity\GreenhouseAccess;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

/**
 * Per season number across active greenhouses: the standard cost sheet, paid sales by buyer type and by week.
 * Plain arrays with string decimals so the workbook export can reuse it. No profit or ratios here by decision.
 */
final class SeasonOverview
{
    public const TYPES = ['consumer', 'retail', 'partner', 'unspecified'];

    public function __construct(private GreenhouseAccess $access, private SeasonCostSheetService $sheets) {}

    /** Seasons of active greenhouses that have a sequence; every sequence's sheet is ensured on the way. */
    private function seasons(User $actor): array
    {
        $this->access->manager($actor);
        $rows = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->where('greenhouses.active', true)->whereNotNull('seasons.sequence')->orderBy('greenhouses.name')
            ->get(['seasons.id', 'seasons.greenhouse_id', 'greenhouses.name', 'seasons.status', 'seasons.start_date', 'seasons.end_date', 'seasons.sequence'])->all();
        $this->sheets->ensureSequences(array_unique(array_map(fn ($row) => (int) $row->sequence, $rows)), $actor);

        return $rows;
    }

    private static function slot(): array
    {
        return ['amount' => '0.00', 'kg' => '0.000000', 'count' => 0];
    }

    private static function add(array &$slot, object $sale): void
    {
        $slot['amount'] = bcadd($slot['amount'], $sale->total_amount, 2);
        $slot['kg'] = bcadd($slot['kg'], $sale->total_weight_kg, 6);
        $slot['count']++;
    }

    private static function typeOf(object $sale): string
    {
        return in_array($sale->customer_type, ['consumer', 'retail', 'partner'], true) ? $sale->customer_type : 'unspecified';
    }

    private static function emptyByType(): array
    {
        return array_fill_keys(self::TYPES, self::slot());
    }

    /** Sheet totals times the active greenhouses of that season number; null while a line is blank. */
    private static function farm(array $totals, int $count): array
    {
        $times = fn (?string $value) => $value === null ? null : bcmul($value, (string) $count, 2);

        return ['fc' => $times($totals['FC']), 'vc' => $times($totals['VC']), 'tc' => $times($totals['TC'])];
    }

    /**
     * Farm-season costs (revisi pengguna 11 Des 2026): FC per greenhouse from the sheet times the counted greenhouses, VC the
     * VC spend of those greenhouses, TC both; TC is null while an FC line is blank.
     *
     * @param  array<string,string>  $vc  greenhouse id => VC
     */
    private static function farmFromSpend(?string $fc, array $vc, int $count): array
    {
        $fcFarm = $fc === null ? null : bcmul($fc, (string) $count, 2);
        $vcFarm = array_reduce($vc, fn (string $sum, string $value) => bcadd($sum, $value, 2), '0.00');

        return ['fc' => $fcFarm, 'vc' => $vcFarm, 'tc' => $fcFarm === null ? null : bcadd($fcFarm, $vcFarm, 2)];
    }

    /** Paid, active sales grouped by season id. */
    private function sales(array $seasonIds): array
    {
        $grouped = [];
        foreach (DB::table('sales')->whereIn('season_id', $seasonIds)->where('record_state', 'active')->where('payment_status', 'paid')
            ->orderBy('paid_at')->get(['season_id', 'paid_at', 'total_amount', 'total_weight_kg', 'customer_type']) as $sale) {
            $grouped[$sale->season_id][] = $sale;
        }

        return $grouped;
    }

    public function sequences(User $actor, ?array $seasons = null): array
    {
        $seasons ??= $this->seasons($actor);
        $bySequence = [];
        foreach ($seasons as $season) {
            $bySequence[(int) $season->sequence][] = $season;
        }
        krsort($bySequence);
        $sales = $this->sales(array_column($seasons, 'id'));
        $sheets = array_column($this->sheets->publicSheets(DB::table('season_cost_sheets')->whereIn('sequence', array_keys($bySequence))->get()->all()), null, 'sequence');
        $out = [];
        foreach ($bySequence as $sequence => $group) {
            $sold = self::slot();
            foreach ($group as $season) {
                foreach ($sales[$season->id] ?? [] as $sale) {
                    self::add($sold, $sale);
                }
            }
            $farm = self::farm($sheets[$sequence]['totals'], count($group));
            $out[] = ['sequence' => $sequence, 'status' => in_array('open', array_column($group, 'status'), true) ? 'running' : 'closed',
                'greenhouse_count' => count($group), ...$farm, 'sales_amount' => $sold['amount'], 'sales_kg' => $sold['kg']];
        }

        return $out;
    }

    /** Without a sequence the largest running one is selected, else the largest closed one; unknown sequences are 404. */
    public function build(User $actor, ?int $sequence = null): array
    {
        $seasons = $this->seasons($actor);
        $sequences = $this->sequences($actor, $seasons);
        if ($sequence === null && $sequences !== []) {
            $running = array_values(array_filter($sequences, fn ($row) => $row['status'] === 'running'));
            $sequence = ($running[0] ?? $sequences[0])['sequence'];
        }
        abort_if($sequence !== null && ! in_array($sequence, array_column($sequences, 'sequence'), true), 404, 'Data tidak ditemukan.');

        return ['sequences' => $sequences, 'selected' => $sequence === null ? null : $this->selected($actor, $sequence, $seasons)];
    }

    private function selected(User $actor, int $sequence, array $loaded): array
    {
        $seasons = array_values(array_filter($loaded, fn ($row) => (int) $row->sequence === $sequence));
        $sheet = $this->sheets->publicSheet($this->sheets->ensureFor($sequence, $actor));
        $running = in_array('open', array_column($seasons, 'status'), true);
        $today = CarbonImmutable::now('Asia/Jakarta')->startOfDay();
        $ends = array_filter(array_column($seasons, 'end_date'));
        $until = $running || $ends === [] ? $today : CarbonImmutable::parse(max($ends), 'Asia/Jakarta');

        $sales = $this->sales(array_column($seasons, 'id'));
        $all = self::slot();
        $byType = self::emptyByType();
        $byGreenhouse = [];
        $weeks = [];
        foreach ($seasons as $season) {
            $line = ['greenhouse_id' => $season->greenhouse_id, 'name' => $season->name, ...self::slot()];
            foreach ($sales[$season->id] ?? [] as $sale) {
                $type = self::typeOf($sale);
                self::add($all, $sale);
                self::add($byType[$type], $sale);
                self::add($line, $sale);
                $start = FieldReports::bucketStart(CarbonImmutable::parse($sale->paid_at, 'UTC')->setTimezone('Asia/Jakarta'), 'week');
                $key = $start->format('Y-m-d');
                $weeks[$key] ??= ['start' => $start, 'amount' => '0.00', 'kg' => '0.000000', 'by_type' => self::emptyByType()];
                $weeks[$key]['amount'] = bcadd($weeks[$key]['amount'], $sale->total_amount, 2);
                $weeks[$key]['kg'] = bcadd($weeks[$key]['kg'], $sale->total_weight_kg, 6);
                self::add($weeks[$key]['by_type'][$type], $sale);
            }
            $byGreenhouse[] = $line;
        }

        return [
            'sequence' => $sequence,
            'date_range' => ['from' => min(array_column($seasons, 'start_date')), 'until' => $until->format('Y-m-d'), 'running' => $running],
            'cost_sheet' => self::costSheet($sheet, count($seasons)),
            'sales' => [...$all, 'by_type' => $byType],
            'by_greenhouse' => $byGreenhouse,
            'weekly' => self::weekly($weeks, $until),
        ];
    }

    /**
     * Farm seasons newest first (start_date, then name). Read-only: fc/vc/tc come from the sheet a farm season already holds and stay
     * null without one, so listing never links or copies sheets (only the selected farm season ensures its sheet). Plain queries (rule C).
     * A running farm season counts active greenhouses only (owner ruling 1 Dec 2026), a closed one every member (3 Dec 2026);
     * see SaleShares::counted.
     */
    public function farmSeasons(User $actor): array
    {
        $this->access->manager($actor);
        $farms = DB::table('farm_seasons')->orderByDesc('start_date')->orderBy('name')->get(['id', 'name', 'start_date', 'status', 'closed_at'])->all();
        $ids = array_column($farms, 'id') ?: [''];
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')
            ->join('farm_seasons', 'farm_seasons.id', '=', 'seasons.farm_season_id')
            ->where(fn ($q) => $q->where('greenhouses.active', true)->orWhere('farm_seasons.status', 'closed'))
            ->whereIn('seasons.farm_season_id', $ids)->get(['seasons.farm_season_id', 'seasons.greenhouse_id'])
            ->groupBy('farm_season_id')->map(fn ($rows) => $rows->pluck('greenhouse_id')->all())->all();
        $sold = SaleShares::counted(DB::table('sales')->whereIn('sales.farm_season_id', $ids)->where('sales.record_state', 'active')->where('sales.payment_status', 'paid'))
            ->groupBy('sales.farm_season_id')->selectRaw('sales.farm_season_id, CAST(SUM(sales.total_amount) AS DECIMAL(20,2)) AS amount, CAST(SUM(sales.total_weight_kg) AS DECIMAL(20,6)) AS kg')
            ->get()->keyBy('farm_season_id');
        $sheets = array_column($this->sheets->publicSheets(DB::table('season_cost_sheets')->whereIn('farm_season_id', $ids)->get()->all()), null, 'farm_season_id');
        $vc = SeasonCostSheetService::variableByFarm($members);
        $out = [];
        foreach ($farms as $farm) {
            $count = count($members[$farm->id] ?? []);
            $costs = isset($sheets[$farm->id])
                ? self::farmFromSpend($sheets[$farm->id]['totals']['FC'], $vc[$farm->id] ?? [], $count)
                : ['fc' => null, 'vc' => null, 'tc' => null];
            $out[] = ['id' => $farm->id, 'name' => $farm->name, 'start_date' => $farm->start_date, 'status' => $farm->status === 'open' ? 'running' : 'closed',
                'greenhouse_count' => $count, ...$costs,
                'sales_amount' => (string) ($sold[$farm->id]->amount ?? '0.00'), 'sales_kg' => (string) ($sold[$farm->id]->kg ?? '0.000000')];
        }

        return $out;
    }

    /**
     * Keuangan per farm season (musim kebun, Dec 2026). Without an id the newest running farm season is selected, else the newest
     * closed one; unknown ids are 404. Sales are read by sales.farm_season_id, so cross-greenhouse sales (season_id null) count.
     * $closing: the frozen copy, taken while the farm season is still open, counts as the closed season will (every member).
     */
    public function buildFarm(User $actor, ?string $farmSeasonId, bool $closing = false): array
    {
        $farmSeasons = $this->farmSeasons($actor);
        if ($farmSeasonId === null && $farmSeasons !== []) {
            $running = array_values(array_filter($farmSeasons, fn ($row) => $row['status'] === 'running'));
            $farmSeasonId = ($running[0] ?? $farmSeasons[0])['id'];
        }
        abort_if($farmSeasonId !== null && ! in_array($farmSeasonId, array_column($farmSeasons, 'id'), true), 404, 'Data tidak ditemukan.');

        $selected = $farmSeasonId === null ? null : $this->selectedFarm($actor, $farmSeasonId, $closing);
        if ($selected !== null && ! $closing) {
            // Keuangan only, and only while the sheet is a copy nobody saved: the closing copy keeps its old shape.
            $copied = $this->sheets->copiedFrom(DB::table('season_cost_sheets')->where('id', $selected['cost_sheet']['id'])->first());
            if ($copied !== null) {
                $selected['cost_sheet']['copied_from'] = $copied;
            }
        }
        foreach ($farmSeasons as &$row) {
            if ($row['id'] === $farmSeasonId) {
                // The list was read before the selected sheet was ensured.
                $row = [...$row, ...$selected['cost_sheet']['farm']];
            }
        }
        unset($row);

        return ['farm_seasons' => $farmSeasons, 'selected' => $selected];
    }

    /**
     * One farm season's Keuangan; ensures its cost sheet. The caller has checked the id exists and the actor is a manager.
     * A running farm season counts active greenhouses only (owner ruling 1 Dec 2026): TC times the active members, sales by
     * SaleShares::counted, and by_greenhouse lists active members only (a cross-GH sale's share in an inactive greenhouse is not
     * shown). A closed one, or $closing, counts every member, active or not (owner ruling 3 Dec 2026, "musim selesai utuh"), so
     * its figures do not move when a greenhouse is turned off later. The farm season page (FarmSeasonService) lists every member.
     */
    public function selectedFarm(User $actor, string $farmSeasonId, bool $closing = false): array
    {
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->first();
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.farm_season_id', $farmSeasonId)
            ->orderBy('greenhouses.name')->orderBy('seasons.id')->get(['seasons.greenhouse_id', 'greenhouses.name', 'greenhouses.active', 'seasons.end_date'])->all();
        $sheet = $this->sheets->publicSheet($this->sheets->ensureForFarmSeason($farmSeasonId, $actor));
        $running = $farm->status === 'open';
        $today = CarbonImmutable::now('Asia/Jakarta')->startOfDay();
        $ends = array_filter(array_column($members, 'end_date'));
        $until = match (true) {
            $running => $today,
            $farm->closed_at !== null => CarbonImmutable::parse($farm->closed_at, 'UTC')->setTimezone('Asia/Jakarta')->startOfDay(),
            $ends !== [] => CarbonImmutable::parse(max($ends), 'Asia/Jakarta'),
            default => $today,
        };

        $counted = $closing || ! $running ? $members : array_values(array_filter($members, fn ($m) => (bool) $m->active));
        $query = SaleShares::counted(DB::table('sales')->where('sales.farm_season_id', $farmSeasonId)->where('sales.record_state', 'active')->where('sales.payment_status', 'paid'), $closing);
        $all = self::slot();
        $byType = self::emptyByType();
        $weeks = [];
        foreach ((clone $query)->orderBy('sales.paid_at')->get(['sales.paid_at', 'sales.total_amount', 'sales.total_weight_kg', 'sales.customer_type']) as $sale) {
            $type = self::typeOf($sale);
            self::add($all, $sale);
            self::add($byType[$type], $sale);
            $start = FieldReports::bucketStart(CarbonImmutable::parse($sale->paid_at, 'UTC')->setTimezone('Asia/Jakarta'), 'week');
            $key = $start->format('Y-m-d');
            $weeks[$key] ??= ['start' => $start, 'amount' => '0.00', 'kg' => '0.000000', 'by_type' => self::emptyByType()];
            $weeks[$key]['amount'] = bcadd($weeks[$key]['amount'], $sale->total_amount, 2);
            $weeks[$key]['kg'] = bcadd($weeks[$key]['kg'], $sale->total_weight_kg, 6);
            self::add($weeks[$key]['by_type'][$type], $sale);
        }
        // Shares round once per sale and greenhouse, so their sum may differ from sales.amount by at most Rp 0,01 per greenhouse and sale.
        $shares = SaleShares::byGreenhouse($query);
        $byGreenhouse = array_map(fn ($m) => ['greenhouse_id' => $m->greenhouse_id, 'name' => $m->name, 'active' => (bool) $m->active,
            'amount' => $shares[$m->greenhouse_id]['amount'] ?? '0.00', 'kg' => $shares[$m->greenhouse_id]['kg'] ?? '0.000000',
            'count' => $shares[$m->greenhouse_id]['count'] ?? 0], $counted);

        return [
            'farm_season_id' => $farm->id,
            'name' => $farm->name,
            'date_range' => ['from' => $farm->start_date, 'until' => $until->format('Y-m-d'), 'running' => $running],
            'cost_sheet' => self::farmCostSheet($sheet, $counted, SeasonCostSheetService::variableByGreenhouse($farm->id, array_column($counted, 'greenhouse_id'))),
            'sales' => [...$all, 'by_type' => $byType],
            'by_greenhouse' => $byGreenhouse,
            'weekly' => self::weekly($weeks, $until),
        ];
    }

    /**
     * The farm-season cost block (revisi pengguna 11 Des 2026): the sheet's FC lines, FC per greenhouse, each counted greenhouse's
     * FC, VC and TC, and the farm totals. per_greenhouse keeps its keys for screens built before; its VC and TC are null.
     *
     * @param  list<object>  $counted  member rows with greenhouse_id and name
     * @param  array<string,string>  $vc  greenhouse id => VC
     */
    private static function farmCostSheet(array $sheet, array $counted, array $vc): array
    {
        $fc = $sheet['totals']['FC'];
        $fcLines = array_values(array_filter($sheet['lines'], fn ($line) => $line['cost_class'] === 'FC'));

        return ['id' => $sheet['id'], 'version' => $sheet['version'], 'vc_basis' => SeasonCostSheetService::VC_FROM_SPEND,
            'lines' => array_map(fn ($line) => ['name' => $line['name'], 'cost_class' => $line['cost_class'], 'amount' => $line['amount'], 'is_required' => $line['is_required']], $fcLines),
            'per_greenhouse' => ['fc' => $fc, 'vc' => null, 'tc' => null],
            'greenhouses' => array_map(fn ($m) => ['greenhouse_id' => $m->greenhouse_id, 'name' => $m->name, 'fc' => $fc,
                'vc' => $vc[$m->greenhouse_id] ?? '0.00', 'tc' => $fc === null ? null : bcadd($fc, $vc[$m->greenhouse_id] ?? '0.00', 2)], $counted),
            'farm' => self::farmFromSpend($fc, $vc, count($counted))];
    }

    private static function costSheet(array $sheet, int $count): array
    {
        $totals = $sheet['totals'];

        return ['id' => $sheet['id'], 'version' => $sheet['version'],
            'lines' => array_map(fn ($line) => ['name' => $line['name'], 'cost_class' => $line['cost_class'], 'amount' => $line['amount'], 'is_required' => $line['is_required']], $sheet['lines']),
            'per_greenhouse' => ['fc' => $totals['FC'], 'vc' => $totals['VC'], 'tc' => $totals['TC']],
            'farm' => self::farm($totals, $count)];
    }

    /** Continuous Monday weeks from the first sale to the end of the season range; empty while nothing was sold. */
    private static function weekly(array $weeks, CarbonImmutable $until): array
    {
        if ($weeks === []) {
            return [];
        }
        ksort($weeks);
        $first = $weeks[array_key_first($weeks)]['start'];
        $end = FieldReports::bucketStart($until, 'week');
        $last = $weeks[array_key_last($weeks)]['start'];
        if ($last->gt($end)) {
            $end = $last;
        }
        $out = [];
        for ($start = $first; $start->lte($end); $start = $start->addWeek()) {
            $key = $start->format('Y-m-d');
            $week = $weeks[$key] ?? ['amount' => '0.00', 'kg' => '0.000000', 'by_type' => self::emptyByType()];
            $out[] = ['key' => $key, 'label' => $start->day.' '.FieldReports::MONTHS[$start->month - 1], 'start' => $key,
                'amount' => $week['amount'], 'kg' => $week['kg'] ?? '0.000000', 'by_type' => $week['by_type']];
        }

        return $out;
    }
}
