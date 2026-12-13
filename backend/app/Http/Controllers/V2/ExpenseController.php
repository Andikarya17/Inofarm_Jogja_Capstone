<?php

namespace App\Http\Controllers\V2;

use App\Domain\Cultivation\MasterService;
use App\Domain\Finance\CostAllocationService;
use App\Domain\Finance\ExpenseBalance;
use App\Domain\Finance\ExpenseService;
use App\Domain\Finance\SpendService;
use App\Domain\Sync\AcceptedSnapshot;
use App\Domain\Sync\ScopedRead;
use App\Http\Controllers\Controller;
use App\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

final class ExpenseController extends Controller
{
    private function service(string $financeResource): ExpenseService|CostAllocationService
    {
        return $financeResource === 'expenses' ? app(ExpenseService::class) : app(CostAllocationService::class);
    }

    private function kind(string $financeResource): string
    {
        return $financeResource === 'expenses' ? 'expense' : 'cost_allocation';
    }

    public function index(Request $request, string $financeResource)
    {
        $input = $request->validate(['greenhouse_id' => 'nullable|uuid', 'season_id' => 'nullable|uuid', 'expense_id' => 'nullable|uuid',
            'record_state' => 'nullable|in:active,cancelled', 'from' => 'nullable|date_format:Y-m-d',
            'until' => 'nullable|date_format:Y-m-d'.($request->filled('from') ? '|after_or_equal:from' : ''),
            'limit' => 'sometimes|integer|min:1|max:100', 'cursor' => 'nullable|string|max:512']);

        return app(ScopedRead::class)->run($request, function (User $actor) use ($financeResource, $input) {
            $q = $this->service($financeResource)->scope($actor);
            $expenses = app(ExpenseService::class)->scope($actor);
            if (isset($input['greenhouse_id'])) {
                $expenses->where('greenhouse_id', $input['greenhouse_id']);
            }
            if ($financeResource === 'expenses') {
                if (isset($input['expense_id'])) {
                    $q->where('id', $input['expense_id']);
                }
                if (isset($input['greenhouse_id'])) {
                    $q->where('greenhouse_id', $input['greenhouse_id']);
                }
                if (isset($input['season_id'])) {
                    $q->whereIn('id', DB::table('cost_allocations')->where('season_id', $input['season_id'])->where('record_state', 'active')->select('expense_id'));
                }
            } else {
                $q->whereIn('expense_id', $expenses->select('id'));
                foreach (['season_id', 'expense_id'] as $key) {
                    if (isset($input[$key])) {
                        $q->where($key, $input[$key]);
                    }
                }
            }
            if (isset($input['record_state'])) {
                $q->where('record_state', $input['record_state']);
            }
            $date = $financeResource === 'expenses' ? 'paid_at' : 'created_at';
            if (isset($input['from'])) {
                $q->where($date, '>=', CarbonImmutable::parse($input['from'], 'Asia/Jakarta')->utc()->format('Y-m-d H:i:s'));
            }
            if (isset($input['until'])) {
                $q->where($date, '<', CarbonImmutable::parse($input['until'], 'Asia/Jakarta')->addDay()->utc()->format('Y-m-d H:i:s'));
            }
            $page = $q->orderByDesc($date)->orderByDesc('id')->cursorPaginate((int) ($input['limit'] ?? 50));

            return ['data' => collect($page->items())->map(fn ($row) => app(AcceptedSnapshot::class)->read($this->kind($financeResource), $row)),
                'next_cursor' => $page->nextCursor()?->encode()];
        });
    }

    public function show(Request $request, string $financeResource, string $id)
    {
        return app(ScopedRead::class)->run($request, fn (User $actor) => app(AcceptedSnapshot::class)->read($this->kind($financeResource), $this->service($financeResource)->scope($actor)->where('id', $id)->first() ?? abort(404)));
    }

    public function availability(Request $request, string $id)
    {
        $input = $request->validate(['split_season_ids' => 'sometimes|array|min:1|max:20', 'split_season_ids.*' => 'required|uuid|distinct']);

        return app(ScopedRead::class)->run($request, function (User $actor) use ($id, $input) {
            $data = app(ExpenseBalance::class)->publicRow(app(ExpenseService::class)->scope($actor)->where('id', $id)->first() ?? abort(404));
            if (isset($input['split_season_ids'])) {
                $seasons = array_values($input['split_season_ids']);
                abort_unless(app(MasterService::class)->scope($actor, 'seasons')->whereIn('id', $seasons)->count() === count($seasons), 404);
                $data['even_split'] = ExpenseBalance::evenSplit($data['available_amount'], $seasons);
            }

            return ['data' => $data];
        });
    }

    public function store(Request $request, string $financeResource)
    {
        return $this->perform($request, $financeResource, 'create');
    }

    public function update(Request $request, string $financeResource, string $id)
    {
        return $this->perform($request, $financeResource, 'update', $id);
    }

    public function cancel(Request $request, string $financeResource, string $id)
    {
        return $this->perform($request, $financeResource, 'cancel', $id);
    }

    public function audit(Request $request, string $financeResource, string $id)
    {
        $input = $request->validate(['cursor' => 'nullable|integer|min:0', 'limit' => 'sometimes|integer|min:1|max:100']);

        return app(ScopedRead::class)->run($request, function (User $actor) use ($financeResource, $id, $input) {
            $this->service($financeResource)->scope($actor)->where('id', $id)->first() ?? abort(404);
            $limit = (int) ($input['limit'] ?? 50);
            $rows = DB::table('audit_logs')->where('entity_type', $this->kind($financeResource))->where('entity_id', $id)
                ->where('id', '>', $input['cursor'] ?? 0)->orderBy('id')->limit($limit + 1)->get();

            return ['data' => $rows->take($limit)->map(function ($row) {
                $actor = User::findOrFail($row->actor_id);

                return ['id' => $row->id, 'actor_id' => $actor->public_id, 'actor_name' => $actor->name, 'action' => $row->action,
                    'version' => $row->version, 'reason' => $row->reason, 'changes' => json_decode($row->changes, true, flags: JSON_THROW_ON_ERROR),
                    'server_at' => CarbonImmutable::parse($row->server_at, 'UTC')->toISOString()];
            })->values(), 'next_cursor' => $rows->count() > $limit ? (string) $rows[$limit - 1]->id : null];
        });
    }

    private function perform(Request $request, string $financeResource, string $action, ?string $id = null)
    {
        $payload = $request->input('payload');
        $expenses = $financeResource === 'expenses';
        // Belanja (8 Dec 2026): a create naming a cost sheet line, and every correction or cancel of a row saved that way,
        // goes to SpendService. The row decides before the rules: a spend row accepts FC/VC, a category row refuses it.
        $spendRow = $expenses && $action !== 'create' && $id !== null && SpendService::isSpendRow($id);
        $spend = $spendRow || ($expenses && $action === 'create' && is_array($payload) && SpendService::isSpendPayload($payload));
        // An old row corrected with spend keys reaches ExpenseService, which names the problem instead of a missing category.
        $legacyWithSpendKeys = ! $spend && $action !== 'create' && is_array($payload)
            && array_intersect_key($payload, array_flip(['cost_line_id', 'cost_line_name', 'cost_class'])) !== [];
        $oldShape = $spend || $legacyWithSpendKeys ? 'sometimes' : 'required';
        $spendClass = $spend || $legacyWithSpendKeys ? 'sometimes' : 'prohibited';
        // Batch fields belong to a spend create only; an old-shape payload carrying them is refused, not silently dropped.
        $onlySpendCreate = $spend && $action === 'create' ? 'sometimes' : 'prohibited';
        $rules = $action === 'cancel' ? ($expenses ? ['whole_batch' => 'sometimes|boolean'] : []) : ($expenses ? [
            'greenhouse_id' => ['required', OperationInput::UUID], 'category_id' => [$oldShape, OperationInput::UUID],
            'paid_at' => ['required', 'date_format:Y-m-d\TH:i:sP', ...($spend ? [] : [OperationInput::notFuture('Tanggal pembayaran')])], 'amount' => 'required|string|max:30',
            'payment_kind' => $oldShape.'|in:operating,asset_acquisition', 'notes' => 'present|string|max:2000',
            'cost_line_id' => ['sometimes', OperationInput::UUID], 'cost_line_name' => ['sometimes', 'filled', 'string', 'max:150', 'regex:/\S/u'],
            'cost_class' => $spendClass.'|in:FC,VC', 'entry_batch_id' => [$onlySpendCreate, OperationInput::UUID],
            'split' => $onlySpendCreate.'|array|min:2|max:20', 'split.*' => 'array:greenhouse_id,expense_id',
            'split.*.greenhouse_id' => ['required', OperationInput::UUID, 'distinct'], 'split.*.expense_id' => ['required', OperationInput::UUID, 'distinct'],
        ] : ['expense_id' => ['required', OperationInput::UUID], 'season_id' => ['required', OperationInput::UUID],
            'amount' => 'required|string|max:30', 'cost_class' => 'required|in:FC,VC', 'allocation_basis' => ['required', 'string', 'max:2000', 'regex:/\S/u']]);
        if ($action !== 'create') {
            $rules['reason'] = OperationInput::reasonRule($request, ['required', 'string', 'max:1000', 'regex:/\S/u']);
        }
        $service = $spend ? app(SpendService::class) : $this->service($financeResource);
        $result = $service->mutate($request->user(), OperationInput::read($request, $this->kind($financeResource), $action, $rules, $id));

        return response()->json($result['body'], $result['status']);
    }
}
