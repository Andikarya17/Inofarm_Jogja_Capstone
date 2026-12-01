<?php

namespace App\Http\Controllers\V2;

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
}
