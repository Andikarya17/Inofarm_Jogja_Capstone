<?php

namespace App\Http\Controllers\V2;

use App\Domain\Cultivation\FarmSeasonArchive;
use App\Domain\Cultivation\FarmSeasonHarvestSummary;
use App\Domain\Cultivation\FarmSeasonService;
use App\Domain\Sync\ScopedRead;
use App\Http\Controllers\Controller;
use App\Models\User;
use Illuminate\Http\Request;

final class FarmSeasonController extends Controller
{
    public function index(Request $request)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonService::class)->list($actor)]);
    }

    public function show(Request $request, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonService::class)->show($actor, $id)]);
    }

    public function harvestSummary(Request $request, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonHarvestSummary::class)->build($actor, $id)]);
    }

    public function closeCheck(Request $request, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonArchive::class)->closeCheck($actor, $id)]);
    }

    public function archives(Request $request, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonArchive::class)->list($actor, $id)]);
    }

    public function archive(Request $request, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => ['data' => app(FarmSeasonArchive::class)->show($actor, $id)]);
    }

    public function archiveXlsx(Request $request, string $id)
    {
        $file = app(ScopedRead::class)->run($request, fn (User $actor) => app(FarmSeasonArchive::class)->xlsx($actor, $id));

        return self::download($file, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
    }

    public function archivePdf(Request $request, string $id)
    {
        $file = app(ScopedRead::class)->run($request, fn (User $actor) => app(FarmSeasonArchive::class)->pdf($actor, $id));

        return self::download($file, 'application/pdf');
    }

    /** @param array{bytes: string, name: string} $file */
    private static function download(array $file, string $mime)
    {
        return response($file['bytes'], 200, ['Content-Type' => $mime,
            'Content-Length' => (string) strlen($file['bytes']), 'Content-Disposition' => 'attachment; filename="'.$file['name'].'"',
            'Cache-Control' => 'private, no-store, max-age=0', 'Pragma' => 'no-cache', 'X-Content-Type-Options' => 'nosniff',
            'X-Content-SHA256' => hash('sha256', $file['bytes'])]);
    }

    public function store(Request $request)
    {
        $op = OperationInput::read($request, 'farm_season', 'create', [
            'name' => ['required', 'string', 'max:150', 'regex:/\S/u'],
            'start_date' => 'required|date_format:Y-m-d',
            'notes' => 'present|nullable|string|max:1000',
            'greenhouse_ids' => 'required|array|min:1|max:100',
            'greenhouse_ids.*' => ['required', OperationInput::UUID, 'distinct'],
        ]);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function update(Request $request, string $id)
    {
        $op = OperationInput::read($request, 'farm_season', 'update', [
            'name' => ['required', 'string', 'max:150', 'regex:/\S/u'],
            'start_date' => 'required|date_format:Y-m-d',
            'notes' => 'present|nullable|string|max:1000',
            'reason' => OperationInput::reasonRule($request, 'required|string|max:1000'),
        ], $id);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function addMembers(Request $request, string $id)
    {
        $op = OperationInput::read($request, 'farm_season', 'add_members', [
            'greenhouse_ids' => 'required|array|min:1|max:100',
            'greenhouse_ids.*' => ['required', OperationInput::UUID, 'distinct'],
        ], $id);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function removeMember(Request $request, string $id, string $greenhouseId)
    {
        $op = OperationInput::read($request, 'farm_season', 'remove_member', [
            'reason' => OperationInput::reasonRule($request, 'required|string|max:1000'),
        ], $id);
        $op['greenhouse_id'] = $greenhouseId;
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function close(Request $request, string $id)
    {
        $op = OperationInput::read($request, 'farm_season', 'close', [
            'notes' => 'present|nullable|string|max:1000',
        ], $id);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function destroy(Request $request, string $id)
    {
        $op = OperationInput::read($request, 'farm_season', 'delete', [
            'reason' => OperationInput::reasonRule($request, 'sometimes|nullable|string|max:1000'),
        ], $id);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }

    public function reopen(Request $request, string $id)
    {
        $op = OperationInput::read($request, 'farm_season', 'reopen', [
            'reason' => OperationInput::reasonRule($request, 'required|string|max:1000'),
        ], $id);
        $result = app(FarmSeasonService::class)->mutate($request->user(), $op);

        return response()->json($result['body'], $result['status']);
    }
}
