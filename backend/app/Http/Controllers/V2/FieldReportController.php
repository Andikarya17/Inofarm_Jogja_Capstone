<?php

namespace App\Http\Controllers\V2;

use App\Domain\Finance\FarmFeasibility;
use App\Domain\Finance\FieldReports;
use App\Domain\Finance\SeasonExport;
use App\Domain\Finance\SeasonOverview;
use App\Domain\Sync\ScopedRead;
use App\Http\Controllers\Controller;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Http\Request;

final class FieldReportController extends Controller
{
    public function cashFlow(Request $request, FieldReports $reports)
    {
        $input = $request->validate(['from' => 'required|date_format:Y-m', 'until' => 'required|date_format:Y-m',
            'greenhouse_id' => 'nullable|uuid', 'format' => 'sometimes|in:json,csv']);
        $months = CarbonImmutable::parse($input['from'].'-01')->diffInMonths(CarbonImmutable::parse($input['until'].'-01'), false);
        abort_unless($months >= 0 && $months < 24, 422, 'Rentang bulan harus urut dan paling lama 24 bulan.');
        $report = app(ScopedRead::class)->run($request, fn (User $actor) => $reports->cashFlow($actor, $input['from'], $input['until'], $input['greenhouse_id'] ?? null));
        if (($input['format'] ?? 'json') === 'csv') {
            return response($reports->cashFlowCsv($report), 200, ['Content-Type' => 'text/csv; charset=UTF-8',
                'Content-Disposition' => 'attachment; filename="inofarm-cash-flow-'.$input['from'].'-'.$input['until'].'.csv"']);
        }

        return ['data' => $report];
    }

    public function income(Request $request, FieldReports $reports)
    {
        $input = $request->validate(['granularity' => 'required|in:week,month,year', 'from' => 'required|date_format:Y-m-d',
            'until' => 'required|date_format:Y-m-d|after_or_equal:from', 'greenhouse_id' => 'nullable|uuid']);

        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $reports->income($actor, $input['granularity'], $input['from'], $input['until'], $input['greenhouse_id'] ?? null)]);
    }

    public function seasonOverview(Request $request, SeasonOverview $overview)
    {
        $input = $request->validate(['sequence' => 'nullable|integer|min:1|prohibits:farm_season_id,view',
            'farm_season_id' => ['nullable', OperationInput::UUID], 'view' => 'nullable|in:farm']);
        // Musim kebun (Dec 2026): farm_season_id or view=farm reads per farm season; the numbered shape stays until Fase 4.
        if (isset($input['farm_season_id']) || ($input['view'] ?? null) === 'farm') {
            return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $overview->buildFarm($actor, $input['farm_season_id'] ?? null)]);
        }

        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $overview->build($actor, isset($input['sequence']) ? (int) $input['sequence'] : null)]);
    }

    public function farmFeasibility(Request $request, FarmFeasibility $feasibility)
    {
        $input = $request->validate([
            // The bounds are what a MySQL DATE can hold once up to 30 years are added.
            'base_date' => 'nullable|date_format:Y-m-d|after_or_equal:1000-01-01|before_or_equal:9900-12-31',
            'horizon_years' => 'sometimes|integer|min:1|max:30',
            'rate_percent' => ['nullable', 'string', 'regex:/^(?:0|[1-9][0-9]?|100)(?:\.[0-9]{1,4})?$/D',
                fn ($attribute, $value, $fail) => is_numeric($value) && $value > 100 ? $fail('Bunga paling besar 100 persen.') : null],
            'projection' => ['nullable', 'string', 'regex:/^-?(?:0|[1-9][0-9]{0,17})(?:\.[0-9]{1,2})?$/D'],
        ]);

        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $feasibility->build($actor, $input['base_date'] ?? null,
            (int) ($input['horizon_years'] ?? 5), $input['rate_percent'] ?? null, $input['projection'] ?? null)]);
    }

    public function seasonExport(Request $request, SeasonExport $export)
    {
        $input = $request->validate(['sequence' => ['required_without:farm_season_id', 'prohibits:farm_season_id', 'regex:/^(all|[1-9][0-9]{0,8})$/'],
            'farm_season_id' => ['nullable', 'regex:/^(all|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$/D'], 'parts' => 'required|string']);
        $parts = array_values(array_unique(explode(',', $input['parts'])));
        abort_if(array_diff($parts, SeasonExport::PARTS) !== [], 422, 'Bagian ekspor tidak dikenal.');
        $farm = $input['farm_season_id'] ?? null;
        $file = app(ScopedRead::class)->run($request, fn (User $actor) => $farm !== null
            ? $export->buildFarm($actor, $farm === 'all' ? null : $farm, $parts)
            : $export->build($actor, $input['sequence'] === 'all' ? null : (int) $input['sequence'], $parts));
        $name = 'inofarm-keuangan-'.($farm !== null ? $file['label'] : 'musim-'.$file['label']).'-'.CarbonImmutable::now('Asia/Jakarta')->format('Ymd').'.xlsx';

        return response($file['bytes'], 200, ['Content-Type' => 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'Content-Length' => (string) strlen($file['bytes']), 'Content-Disposition' => 'attachment; filename="'.$name.'"',
            'Cache-Control' => 'private, no-store, max-age=0', 'Pragma' => 'no-cache', 'X-Content-Type-Options' => 'nosniff',
            'X-Content-SHA256' => hash('sha256', $file['bytes'])]);
    }

    public function compare(Request $request, FieldReports $reports)
    {
        $input = $request->validate(['season_ids' => 'required|array|min:1|max:10', 'season_ids.*' => 'required|uuid|distinct']);

        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $reports->compareSeasons($actor, array_values($input['season_ids']))]);
    }

    public function materialUsage(Request $request, string $id, FieldReports $reports)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => $reports->materialUsage($actor, $id)]);
    }
}
