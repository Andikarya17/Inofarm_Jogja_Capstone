<?php

namespace App\Domain\Cultivation;

use App\Domain\Contracts\CanonicalJson;
use App\Domain\Finance\FieldReports;
use App\Domain\Finance\SaleShares;
use App\Domain\Finance\SeasonExport;
use App\Domain\Finance\SeasonOverview;
use App\Domain\Finance\SeasonWorkbook;
use App\Domain\Finance\XlsxNumber;
use App\Domain\Identity\EntityIdentity;
use App\Domain\Identity\GreenhouseAccess;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

/**
 * Close-check and the frozen copy (salinan beku) written at every close of a farm season. Archive rows are only ever
 * inserted: no code updates or deletes them. The xlsx of an archive reads its snapshot alone. Plain queries (rule C).
 */
final class FarmSeasonArchive
{
    public function __construct(private GreenhouseAccess $access, private FarmSeasonHarvestSummary $harvest, private SeasonOverview $overview) {}

    /** Read-only: no cost sheet is ensured. Lists every member, inactive greenhouses too; only finance leaves those out. */
    public function closeCheck(User $actor, string $farmSeasonId): array
    {
        $this->access->manager($actor);
        DB::table('farm_seasons')->where('id', $farmSeasonId)->exists() || abort(404, 'Data tidak ditemukan.');

        return [...$this->warnings($farmSeasonId, $this->harvest->build($actor, $farmSeasonId)), 'unpaid_sales' => $this->unpaidSales($farmSeasonId)];
    }

    public function unpaidSales(string $farmSeasonId): array
    {
        return DB::table('sales')->where('farm_season_id', $farmSeasonId)->where('record_state', 'active')->where('payment_status', 'unpaid')
            ->orderBy('paid_at')->orderBy('id')->get(['id', 'customer_name', 'paid_at', 'total_amount', 'down_payment'])
            ->map(fn ($sale) => ['sale_id' => $sale->id, 'customer_name' => $sale->customer_name,
                'paid_at' => CarbonImmutable::parse($sale->paid_at, 'UTC')->toISOString(), 'total_amount' => $sale->total_amount,
                'down_payment' => $sale->down_payment])->all();
    }
    private function warnings(string $farmSeasonId, array $harvest): array
    {
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.farm_season_id', $farmSeasonId)
            ->orderBy('greenhouses.name')->orderBy('seasons.id')->get(['seasons.id', 'seasons.greenhouse_id', 'greenhouses.name', 'greenhouses.running_group_id']);
        $seasonIds = $members->pluck('id')->all() ?: [''];
        $open = DB::table('planting_groups')->whereIn('season_id', $seasonIds)->where('active', true)->whereNull('harvest_completion')
            ->groupBy('season_id')->selectRaw('season_id, COUNT(*) AS n')->pluck('n', 'season_id');
        $groupSeason = DB::table('planting_groups')->whereIn('season_id', $seasonIds)->pluck('season_id', 'id');
        $unfinished = [];
        $running = [];
        foreach ($members as $m) {
            if (($open[$m->id] ?? 0) > 0) {
                $unfinished[] = ['greenhouse_id' => $m->greenhouse_id, 'name' => $m->name, 'open_groups' => (int) $open[$m->id]];
            }
            if ($m->running_group_id !== null && ($groupSeason[$m->running_group_id] ?? null) === $m->id) {
                $running[] = ['greenhouse_id' => $m->greenhouse_id, 'name' => $m->name];
            }
        }
        $unsold = [];
        foreach ($harvest['greenhouses'] as $gh) {
            if (bccomp($gh['unsold_saleable_kg'], '0', 6) > 0 || bccomp($gh['unsold_defective_kg'], '0', 6) > 0) {
                $unsold[] = ['greenhouse_id' => $gh['greenhouse_id'], 'name' => $gh['name'], 'saleable_kg' => $gh['unsold_saleable_kg'],
                    'defective_kg' => $gh['unsold_defective_kg']];
            }
        }

        return ['unfinished_greenhouses' => $unfinished, 'unsold' => $unsold, 'running_periods' => $running];
    }

    /**
     * The farm season as it is at close. `sales` (active paid sale lines) is kept so the archive xlsx needs nothing live.
     * Finance is taken while still open, so its date range is set to the closing day. Finance and `sales` count every member,
     * inactive greenhouses too, as Keuangan of a closed farm season does (owner ruling 3 Dec 2026, "musim selesai utuh").
     */
    public function snapshot(string $farmSeasonId, User $actor, ?CarbonImmutable $closedAt = null, ?string $closeNotes = null): array
    {
        $closedAt ??= CarbonImmutable::now('UTC');
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->first() ?? abort(404, 'Data tidak ditemukan.');
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.farm_season_id', $farmSeasonId)
            ->orderBy('greenhouses.name')->orderBy('seasons.id')->get(['seasons.id', 'seasons.greenhouse_id', 'greenhouses.name']);
        $seasonIds = $members->pluck('id')->all() ?: [''];
        $groups = DB::table('planting_groups')->join('varieties', 'varieties.id', '=', 'planting_groups.variety_id')->whereIn('planting_groups.season_id', $seasonIds)
            ->where('planting_groups.active', true)->orderBy('planting_groups.sowing_date')->orderBy('varieties.name')->orderBy('planting_groups.id')
            ->get(['planting_groups.season_id', 'planting_groups.sowing_date', 'planting_groups.population', 'varieties.name'])->groupBy('season_id');
        $harvest = $this->harvest->build($actor, $farmSeasonId);
        $finance = $this->overview->buildFarm($actor, $farmSeasonId, closing: true)['selected'];
        $finance['date_range'] = [...$finance['date_range'], 'until' => $closedAt->setTimezone('Asia/Jakarta')->format('Y-m-d'), 'running' => false];
        $activities = DB::table('activities')->join('seasons', 'seasons.id', '=', 'activities.season_id')->whereIn('activities.season_id', $seasonIds)
            ->where('activities.record_state', 'active')->groupBy('seasons.greenhouse_id', 'activities.activity_type')
            ->orderBy('seasons.greenhouse_id')->orderBy('activities.activity_type')
            ->selectRaw('seasons.greenhouse_id, activities.activity_type, COUNT(*) AS n')->get();
        $sales = SaleShares::counted(DB::table('sales'), closing: true)->join('sale_lines', 'sale_lines.sale_id', '=', 'sales.id')->leftJoin('greenhouses', 'greenhouses.id', '=', 'sale_lines.greenhouse_id')
            ->where('sales.farm_season_id', $farmSeasonId)->where('sales.record_state', 'active')->where('sales.payment_status', 'paid')->where('sale_lines.active', true)
            ->orderBy('sales.paid_at')->orderBy('sale_lines.created_at')->orderBy('sale_lines.id')
            ->get(['sales.id', 'sales.paid_at', 'greenhouses.name as greenhouse', 'sales.customer_name', 'sales.customer_type', 'sale_lines.variety_name',
                'sale_lines.grade_name', 'sale_lines.buyer_grade', 'sale_lines.quantity_kg', 'sale_lines.fruit_count', 'sale_lines.price_per_kg', 'sale_lines.exact_amount']);

        return [
            'farm_season' => ['id' => $farm->id, 'name' => $farm->name, 'start_date' => $farm->start_date, 'closed_at' => $closedAt->utc()->toISOString(),
                'closed_by_name' => $actor->name, 'notes' => $farm->notes],
            'greenhouses' => $members->map(fn ($m) => ['id' => $m->greenhouse_id, 'name' => $m->name,
                'groups' => ($groups[$m->id] ?? collect())->map(fn ($g) => ['variety_name' => $g->name, 'sowing_date' => $g->sowing_date, 'population' => (int) $g->population])->values()->all(),
            ])->values()->all(),
            'harvest' => $harvest,
            'finance' => $finance,
            'sales' => $sales->map(fn ($l) => ['sale_id' => $l->id, 'paid_at' => CarbonImmutable::parse($l->paid_at, 'UTC')->toISOString(), 'greenhouse_name' => $l->greenhouse,
                'customer_name' => $l->customer_name, 'customer_type' => $l->customer_type, 'variety_name' => $l->variety_name, 'grade_name' => $l->grade_name,
                'buyer_grade' => $l->buyer_grade, 'quantity_kg' => (string) $l->quantity_kg, 'fruit_count' => $l->fruit_count === null ? null : (int) $l->fruit_count,
                'price_per_kg' => (string) $l->price_per_kg, 'amount' => bcadd((string) $l->exact_amount, '0.005', 2)])->values()->all(),
            'activities' => $activities->map(fn ($a) => ['greenhouse_id' => $a->greenhouse_id, 'type' => $a->activity_type, 'count' => (int) $a->n])->values()->all(),
            'warnings' => $this->warnings($farmSeasonId, $harvest),
            'close_notes' => $closeNotes,
        ];
    }

    /**
     * Uang keluar nyata (Fase 3): what was really paid, only as a comparison to the standard cost; it never enters TC.
     * Every member counts, inactive greenhouses too. Read after this close's depreciation is booked.
     */
    public function spending(string $farmSeasonId, CarbonImmutable $closedAt): array
    {
        $farm = DB::table('farm_seasons')->where('id', $farmSeasonId)->first() ?? abort(404, 'Data tidak ditemukan.');
        $members = DB::table('seasons')->join('greenhouses', 'greenhouses.id', '=', 'seasons.greenhouse_id')->where('seasons.farm_season_id', $farmSeasonId)
            ->orderBy('greenhouses.name')->orderBy('seasons.id')->get(['seasons.id', 'seasons.greenhouse_id', 'greenhouses.name']);
        $ghIds = $members->pluck('greenhouse_id')->all() ?: [''];
        // Same rows as SeasonCostSheetService::recorded: automatic allocations of active spend payments of this farm season.
        $spend = DB::table('cost_allocations')->join('expenses', 'expenses.id', '=', 'cost_allocations.expense_id')
            ->where('cost_allocations.origin', 'auto')->where('cost_allocations.record_state', 'active')->where('expenses.record_state', 'active')
            ->where('expenses.farm_season_id', $farmSeasonId)->whereIn('expenses.greenhouse_id', $ghIds)
            ->groupBy('expenses.greenhouse_id', 'expenses.cost_line_name', 'expenses.cost_class')
            ->selectRaw("expenses.greenhouse_id, COALESCE(expenses.cost_line_name, 'Lainnya') AS name, expenses.cost_class, SUM(cost_allocations.amount) AS total")->get();
        $depreciation = DB::table('depreciation_allocations')->where('record_state', 'active')->whereIn('season_id', $members->pluck('id')->all() ?: [''])
            ->groupBy('greenhouse_id')->selectRaw('greenhouse_id, SUM(amount) AS total')->pluck('total', 'greenhouse_id');
        // Paid dates are WIB days: from the start day to the closing day, both included.
        $from = CarbonImmutable::parse($farm->start_date, 'Asia/Jakarta')->startOfDay()->utc();
        $until = $closedAt->setTimezone('Asia/Jakarta')->startOfDay()->addDay()->utc();
        $bought = DB::table('expenses')->where('record_state', 'active')->where('asset_purchase', true)->whereIn('greenhouse_id', $ghIds)
            ->where('paid_at', '>=', $from)->where('paid_at', '<', $until)
            ->groupBy('greenhouse_id')->selectRaw('greenhouse_id, SUM(amount) AS total')->pluck('total', 'greenhouse_id');

        $lines = [];
        $perGh = [];
        foreach ($spend as $row) {
            $key = $row->cost_class.'|'.$row->name;
            $lines[$key] = ['name' => $row->name, 'cost_class' => $row->cost_class, 'amount' => bcadd($lines[$key]['amount'] ?? '0', (string) $row->total, 2)];
            $perGh[$row->greenhouse_id] = bcadd($perGh[$row->greenhouse_id] ?? '0', (string) $row->total, 2);
        }
        $lines = array_values($lines);
        usort($lines, fn ($a, $b) => [$a['cost_class'], $a['name'] === 'Lainnya', $a['name']] <=> [$b['cost_class'], $b['name'] === 'Lainnya', $b['name']]);
        $totals = ['spend' => '0.00', 'depreciation' => '0.00', 'assets_bought' => '0.00'];
        $greenhouses = [];
        foreach ($members->unique('greenhouse_id') as $m) {
            $row = ['greenhouse_id' => $m->greenhouse_id, 'name' => $m->name, 'spend' => bcadd($perGh[$m->greenhouse_id] ?? '0', '0', 2),
                'depreciation' => bcadd((string) ($depreciation[$m->greenhouse_id] ?? '0'), '0', 2),
                'assets_bought' => bcadd((string) ($bought[$m->greenhouse_id] ?? '0'), '0', 2)];
            foreach ($totals as $k => $v) {
                $totals[$k] = bcadd($v, $row[$k], 2);
            }
            $greenhouses[] = $row;
        }

        return ['lines' => $lines, 'greenhouses' => $greenhouses, 'totals' => $totals];
    }

    /** Inserts the archive in the caller's transaction, after the close with the farm season's new version. The hash is over the canonical form, so it survives MySQL's JSON key order. */
    public function write(string $farmSeasonId, User $actor, int $closedVersion, CarbonImmutable $closedAt, array $snapshot): void
    {
        $id = (string) Str::uuid();
        app(EntityIdentity::class)->claim('farm_season_archive', $id);
        DB::table('farm_season_archives')->insert(['id' => $id, 'farm_season_id' => $farmSeasonId, 'closed_version' => $closedVersion,
            'snapshot' => json_encode($snapshot, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES),
            'snapshot_hash' => CanonicalJson::hash($snapshot), 'closed_by' => $actor->id, 'closed_at' => $closedAt->utc()]);
    }

    /** Newest close first. */
    public function list(User $actor, string $farmSeasonId): array
    {
        $this->access->manager($actor);
        DB::table('farm_seasons')->where('id', $farmSeasonId)->exists() || abort(404, 'Data tidak ditemukan.');

        return DB::table('farm_season_archives as a')->join('users', 'users.id', '=', 'a.closed_by')->where('a.farm_season_id', $farmSeasonId)
            ->orderByDesc('a.closed_version')->get(['a.id', 'a.closed_version', 'a.closed_at', 'users.name', 'a.snapshot_hash'])
            ->map(fn ($a) => ['id' => $a->id, 'closed_version' => (int) $a->closed_version, 'closed_at' => self::iso($a->closed_at),
                'closed_by_name' => $a->name, 'snapshot_hash' => $a->snapshot_hash])->all();
    }

    public function show(User $actor, string $id): array
    {
        $this->access->manager($actor);
        $a = DB::table('farm_season_archives')->where('id', $id)->first() ?? abort(404, 'Data tidak ditemukan.');

        // closed_version is the farm season's version (the first close is 2); copy_number is what a person counts: 1, 2, ...
        $copy = DB::table('farm_season_archives')->where('farm_season_id', $a->farm_season_id)->where('closed_version', '<=', $a->closed_version)->count();

        return ['id' => $a->id, 'farm_season_id' => $a->farm_season_id, 'closed_version' => (int) $a->closed_version, 'copy_number' => $copy, 'closed_at' => self::iso($a->closed_at),
            'snapshot_hash' => $a->snapshot_hash, 'snapshot' => json_decode($a->snapshot, true, 512, JSON_THROW_ON_ERROR)];
    }

    /** @return array{bytes: string, name: string} built from the snapshot only */
    public function xlsx(User $actor, string $id): array
    {
        $archive = $this->show($actor, $id);
        $s = $archive['snapshot'];
        $closed = CarbonImmutable::parse($s['farm_season']['closed_at'])->setTimezone('Asia/Jakarta');
        $title = $s['farm_season']['name'].' · ditutup '.$closed->day.' '.FieldReports::MONTHS[$closed->month - 1].' '.$closed->format('Y H.i').' WIB';
        $sheets = [];
        foreach ([['Ringkasan per GH', SeasonExport::summary([$s['finance']])], ['Panen per varietas', self::harvestRows($s['harvest'])],
            ['Daftar penjualan', self::salesRows($s)]] as [$name, [$body, $bold]]) {
            $sheets[] = ['name' => $name, 'rows' => [[$title], ...$body], 'bold' => array_map(fn (int $i) => $i + 2, $bold)];
        }

        return ['bytes' => SeasonWorkbook::render($sheets),
            'name' => 'inofarm-arsip-'.SeasonExport::slug($s['farm_season']['name']).'-v'.$archive['closed_version'].'.xlsx'];
    }

    /** @return array{bytes: string, name: string} Laporan musim, built from the snapshot only */
    public function pdf(User $actor, string $id): array
    {
        $archive = $this->show($actor, $id);

        return ['bytes' => app(FarmSeasonReportPdf::class)->pdf($archive),
            'name' => 'inofarm-laporan-'.SeasonExport::slug($archive['snapshot']['farm_season']['name']).'-v'.$archive['closed_version'].'.pdf'];
    }

    private static function harvestRows(array $harvest): array
    {
        $rows = [['GH', 'Varietas', 'Layak (kg)', 'Cacat (kg)', 'Buah']];
        foreach ($harvest['greenhouses'] as $gh) {
            foreach ($gh['varieties'] as $v) {
                $rows[] = [$gh['name'], $v['name'], XlsxNumber::of($v['saleable_kg']), XlsxNumber::of($v['defective_kg']), XlsxNumber::of($v['fruit_count'])];
            }
        }
        $t = $harvest['totals'];
        $bold = [count($rows)];
        $rows[] = ['Total', null, XlsxNumber::of($t['saleable_kg']), XlsxNumber::of($t['defective_kg']), XlsxNumber::of($t['fruit_count'])];

        return [$rows, $bold];
    }

    private static function salesRows(array $s): array
    {
        $m = XlsxNumber::money(...);
        $rows = [['Musim', 'Tanggal', 'GH', 'Pembeli', 'Tipe', 'Varietas', 'Kualitas', 'Grade', 'kg', 'Buah', 'Harga/kg (Rp)', 'Total (Rp)']];
        foreach ($s['sales'] as $l) {
            $date = CarbonImmutable::parse($l['paid_at'])->setTimezone('Asia/Jakarta');
            $rows[] = [$s['farm_season']['name'], $date->day.' '.FieldReports::MONTHS[$date->month - 1].' '.$date->format('Y'), $l['greenhouse_name'], $l['customer_name'] ?: null,
                SeasonExport::TYPES[$l['customer_type']] ?? 'Tanpa tipe', $l['variety_name'], SeasonExport::quality($l['grade_name']), $l['buyer_grade'],
                XlsxNumber::of($l['quantity_kg']), XlsxNumber::of($l['fruit_count']), $m($l['price_per_kg']), $m($l['amount'])];
        }
        $bold = [count($rows)];
        $rows[] = ['Total', ...array_fill(0, 10, null), $m($s['finance']['sales']['amount'])];

        return [$rows, $bold];
    }

    private static function iso(string $at): string
    {
        return CarbonImmutable::parse($at, 'UTC')->toISOString();
    }
}
