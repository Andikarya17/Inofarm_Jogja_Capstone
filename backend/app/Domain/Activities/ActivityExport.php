<?php

namespace App\Domain\Activities;

use App\Domain\Contracts\DomainFailure;
use App\Domain\Identity\GreenhouseAccess;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

final class ActivityExport
{
    // MySQL stores UTC. Use the same local calendar for the window, filters and displayed rows.
    private const DAY = 'COALESCE(a.spray_date, DATE(DATE_ADD(a.occurred_at, INTERVAL 7 HOUR)))';

    public function __construct(private GreenhouseAccess $access) {}

    /** Called inside ScopedRead. Release the global sync lock before rendering XML. */
    public function read(User $actor, array $input, bool $preview): array
    {
        $this->access->manager($actor);
        $gh = $this->access->require($actor, $input['greenhouse_id']);
        $season = DB::table('seasons as s')->leftJoin('farm_seasons as f', 's.farm_season_id', '=', 'f.id')
            ->where('s.id', $input['season_id'])->where('s.greenhouse_id', $gh->id)
            ->first(['s.id', 's.name', 's.start_date', 's.status', 's.end_date', 'f.closed_at']) ?? abort(404);

        $today = CarbonImmutable::today('Asia/Jakarta')->toDateString();
        $end = $season->closed_at ? CarbonImmutable::parse($season->closed_at, 'UTC')->setTimezone('Asia/Jakarta')->toDateString()
            : ($season->status === 'closed' ? $season->end_date : null);
        $base = DB::table('activities as a')->where('a.season_id', $season->id)->where('a.record_state', 'active')
            ->whereRaw(self::DAY.' <= ?', [$today]);
        $bounds = (clone $base)->selectRaw('MIN('.self::DAY.') AS earliest, MAX('.self::DAY.') AS latest')->first();
        $start = min($season->start_date, $bounds->earliest ?? $season->start_date);
        $end = min($today, max($end ?? $today, $bounds->latest ?? $start));
        $from = $input['from'] ?? $start;
        $to = $input['to'] ?? $end;
        abort_if($from < $start || $to > $end || $from > $to, 422, 'Pilih rentang tanggal dalam musim yang dipilih.');

        $base->whereBetween(DB::raw(self::DAY), [$from, $to]);
        $excluded = (clone $base)->whereExists(ActivityReviewService::current('invalid', 'a'))->count();
        $base->whereNotExists(ActivityReviewService::current('invalid', 'a'));
        // A notes-only entry can later be expanded. Suppress only an exact copy on another eligible section.
        $base->where(function ($query) use ($from, $to) {
            $query->where('a.activity_type', '!=', 'general')->orWhereNull('a.entry_batch_id')
                ->orWhereNotNull('a.observations')->orWhere('a.work_state', 'skipped')
                ->orWhereNotExists(function ($other) use ($from, $to) {
                    $other->selectRaw('1')->from('activities as b')->whereColumn('b.season_id', 'a.season_id')
                        ->whereColumn('b.entry_batch_id', 'a.entry_batch_id')->whereColumn('b.occurred_at', 'a.occurred_at')
                        ->whereRaw('BINARY b.notes = BINARY a.notes')->where('b.activity_type', '!=', 'general')
                        ->where('b.record_state', 'active')->whereNotExists(ActivityReviewService::current('invalid', 'b'))
                        ->whereBetween(DB::raw(str_replace('a.', 'b.', self::DAY)), [$from, $to]);
                });
        });
        $count = (clone $base)->count();
        $clean = static fn ($s) => mb_strcut(preg_replace('~[\\\\/:*?"<>|\x00-\x1F]+~u', '-', $s), 0, 80);
        $filename = 'Riwayat Kegiatan - '.$clean($gh->name).' - '.$clean($season->name)." - $from sd $to.xlsx";
        $meta = compact('filename', 'from', 'to', 'count', 'excluded') + ['window_start' => $start, 'window_end' => $end];
        if ($preview) {
            return $meta;
        }
        if (! $count) {
            throw new DomainFailure('activity_export_empty', 'Tidak ada kegiatan pada periode ini.', 422);
        }

        // Read only preceding phase values. These are context, never extra activities or preview counts.
        $stages = new ExportStage(DB::table('planting_groups')->where('season_id', $season->id)->count() > 1);
        $prior = DB::table('activities as a')->where('a.season_id', $season->id)
            ->where('a.activity_type', 'stage')->where('a.record_state', 'active')->where('a.work_state', 'completed')
            ->where('a.occurred_at', '<', CarbonImmutable::parse($from, 'Asia/Jakarta')->utc())
            ->whereNotExists(ActivityReviewService::current('invalid', 'a'))
            ->orderBy('a.occurred_at')->orderBy('a.created_at')->orderBy('a.id')
            ->get(['a.planting_group_id', 'a.actual_stage']);
        foreach ($prior as $phase) {
            $stages->observe($phase->planting_group_id, ExportStage::label($phase->actual_stage));
        }

        $materials = DB::table('activity_materials as am')
            ->joinSub((clone $base)->select('a.id'), 'selected', 'selected.id', '=', 'am.activity_id')
            ->join('materials as m', 'm.id', '=', 'am.material_id')->leftJoin('units as u', 'u.id', '=', 'am.unit_id')
            ->orderBy('am.id')->get(['am.activity_id', 'm.name', 'am.quantity', 'u.name as unit'])->groupBy('activity_id');
        $rows = $base->leftJoin('planting_groups as g', 'a.planting_group_id', '=', 'g.id')
            ->leftJoin('activity_reference_snapshots as r', fn ($join) => $join->on('r.activity_id', 'a.id')->on('r.activity_version', 'a.version'))
            ->selectRaw(self::DAY." as day, JSON_EXTRACT(r.body, '$.age') as age")
            ->addSelect(['a.id', 'a.planting_group_id', 'a.occurred_at', 'a.activity_type', 'a.work_state', 'a.skipped_reason', 'a.notes',
                'a.manual_ec', 'a.manual_ppm', 'a.manual_ph', 'a.actual_stage', 'a.age_basis', 'a.age_day',
                'a.spray_period', 'a.observations', 'g.name as group_name'])
            ->orderBy('day')->orderByRaw('a.spray_date IS NOT NULL AND a.spray_date <> DATE(DATE_ADD(a.occurred_at, INTERVAL 7 HOUR))')
            ->orderBy('a.occurred_at')->orderByRaw("a.activity_type = 'stage' DESC")
            ->orderByRaw("(JSON_UNQUOTE(JSON_EXTRACT(a.observations, '$.measurement_moment')) <=> 'after_injection')")
            ->orderBy('a.created_at')->orderBy('a.id')->get();
        $title = "Riwayat kegiatan · $gh->name · $season->name · $from sd $to";

        return compact('meta', 'title', 'rows', 'materials', 'stages');
    }
}
