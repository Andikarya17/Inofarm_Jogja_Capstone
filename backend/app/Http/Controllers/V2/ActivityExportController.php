<?php

namespace App\Http\Controllers\V2;

use App\Domain\Activities\ActivityExport;
use App\Domain\Activities\ActivityExportRows;
use App\Domain\Sync\ScopedRead;
use App\Models\User;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\HeaderUtils;

final class ActivityExportController
{
    public function preview(Request $request)
    {
        return response()->json(['data' => $this->read($request, true)], 200, ['Cache-Control' => 'private, no-store']);
    }

    public function download(Request $request)
    {
        $snapshot = $this->read($request, false);
        $bytes = ActivityExportRows::render($snapshot);

        return response($bytes, 200, [
            'Content-Type' => 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'Content-Length' => (string) strlen($bytes),
            'Content-Disposition' => HeaderUtils::makeDisposition('attachment', $snapshot['meta']['filename'], 'riwayat-kegiatan.xlsx'),
            'Cache-Control' => 'private, no-store',
            'X-Content-SHA256' => hash('sha256', $bytes),
        ]);
    }

    private function read(Request $request, bool $preview): array
    {
        $input = $request->validate(['greenhouse_id' => 'required|uuid', 'season_id' => 'required|uuid',
            'from' => 'sometimes|date_format:Y-m-d', 'to' => 'sometimes|date_format:Y-m-d']);

        return app(ScopedRead::class)->run($request, fn (User $actor) => app(ActivityExport::class)->read($actor, $input, $preview));
    }
}
