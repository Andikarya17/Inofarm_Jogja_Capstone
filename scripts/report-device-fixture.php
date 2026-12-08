<?php

// Synthetic fixture for the Laporan musim (Fase 3) emulator check, 9 December 2026, only in guarded MySQL inofarm_test.
// create: one manager, greenhouses A and B in one farm season started a week ago (C without any season), the standard
//         cost sheet filled, Nutrisi AB Mix spend over Semua GH, one asset in A, then the farm season closed, which
//         writes the frozen copy with spending. Written through the real API routes.
// verify: read-only SQL of the copy's spending and cost sheet totals, to compare with the screen and the PDF.
// cleanup: removes only rows owned by this fixture (manifest UUIDs, rows recorded by the fixture manager).

use App\Domain\Identity\EntityIdentity;
use App\Models\User;
use App\Support\TestDatabaseGuard;
use Illuminate\Contracts\Console\Kernel;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

putenv('APP_ENV=testing');
$_ENV['APP_ENV'] = $_SERVER['APP_ENV'] = 'testing';
require dirname(__DIR__).'/backend/vendor/autoload.php';
$app = require dirname(__DIR__).'/backend/bootstrap/app.php';
TestDatabaseGuard::install($app, required: true);
$app->make(Kernel::class)->bootstrap();
if (DB::getDatabaseName() !== 'inofarm_test') {
    throw new RuntimeException('Refusing: effective database is not inofarm_test.');
}
$path = dirname(__DIR__).'/tmp/report-device-fixture.json';
$mode = $argv[1] ?? 'create';

if ($mode === 'create') {
    if (is_file($path)) {
        throw new RuntimeException('Existing fixture manifest: inspect ownership before continuing.');
    }
    $fixture = (string) Str::uuid();
    $short = substr($fixture, 0, 6);
    $password = Str::random(24);
    $id = (string) Str::uuid();
    DB::transaction(fn () => app(EntityIdentity::class)->claim('users', $id));
    $manager = User::create(['public_id' => $id, 'name' => 'Laporan perangkat sintetis', 'email' => 'report-manager-'.$fixture.'@example.invalid',
        'password' => $password, 'role' => 'manager']);
    $token = $manager->createToken('fixture', ['finance-v2'])->plainTextToken;
    $http = $app->make(Illuminate\Contracts\Http\Kernel::class);
    $send = function (string $method, string $route, ?array $body) use ($http, $token): array {
        $request = Request::create('/api/v2/'.$route, $method, [], [], [], ['HTTP_AUTHORIZATION' => 'Bearer '.$token, 'HTTP_ACCEPT' => 'application/json',
            'CONTENT_TYPE' => 'application/json'], $body === null ? null : json_encode($body, JSON_THROW_ON_ERROR));
        $response = $http->handle($request);
        if ($response->getStatusCode() >= 300) {
            throw new RuntimeException("$method $route failed: ".$response->getStatusCode().' '.$response->getContent());
        }

        return json_decode($response->getContent(), true, flags: JSON_THROW_ON_ERROR)['data'];
    };
    $op = fn (string $type, string $action, ?int $base, array $payload, ?string $entity = null) => ['schema_version' => '2',
        'sync_epoch' => DB::table('sync_state')->where('id', 1)->value('epoch'), 'operation_id' => (string) Str::uuid(),
        'entity_id' => $entity ?? (string) Str::uuid(), 'entity_type' => $type, 'action' => $action, 'base_version' => $base, 'payload' => $payload];
    $greenhouses = [];
    foreach (['A', 'B', 'C'] as $letter) {
        $greenhouses[] = $send('POST', 'greenhouses', $op('greenhouses', 'create', null, ['name' => "GH $letter laporan $short"]))['id'];
    }
    $today = now('Asia/Jakarta')->format('Y-m-d');
    $farm = $send('POST', 'farm-seasons', $op('farm_season', 'create', null, ['name' => "Musim laporan $short", 'start_date' => now('Asia/Jakarta')->subWeek()->format('Y-m-d'), 'notes' => null,
        'greenhouse_ids' => [$greenhouses[0], $greenhouses[1]]]));
    $sheet = $send('GET', 'season-cost-sheets/'.$send('GET', 'season-cost-sheets?farm_season_id='.$farm['id'], null)[0]['id'], null);
    $amounts = ['Biaya penyusutan' => '500000.00', 'Sewa tanah' => '1000000.00', 'Tenaga kerja' => '2000000.00', 'Cocopeat/rockwool' => '300000.00',
        'Nutrisi AB Mix' => '400000.00', 'Nutrisi tambahan dan pestisida' => '200000.00', 'Benih' => '600000.00'];
    $lines = array_map(fn ($l) => ['id' => $l['id'], 'name' => $l['name'], 'cost_class' => $l['cost_class'], 'amount' => $amounts[$l['name']] ?? $l['amount'],
        'is_required' => $l['is_required']], $sheet['lines']);
    $sheet = $send('PATCH', 'season-cost-sheets/'.$sheet['id'], $op('season_cost_sheet', 'update', $sheet['version'], ['lines' => $lines], $sheet['id']));
    $nutrition = collect($sheet['lines'])->firstWhere('name', 'Nutrisi AB Mix')['id'];
    $spend = $op('expense', 'create', null, ['greenhouse_id' => $greenhouses[0], 'cost_line_id' => $nutrition, 'amount' => '450000',
        'paid_at' => $today.'T08:00:00+07:00', 'notes' => '', 'entry_batch_id' => (string) Str::uuid()]);
    $spend['payload']['split'] = [['greenhouse_id' => $greenhouses[0], 'expense_id' => $spend['entity_id']], ['greenhouse_id' => $greenhouses[1], 'expense_id' => (string) Str::uuid()]];
    $send('POST', 'expenses', $spend);
    $send('POST', 'expenses', $op('expense', 'create', null, ['greenhouse_id' => $greenhouses[0], 'cost_line_name' => 'Plastik mulsa', 'cost_class' => 'FC',
        'amount' => '50000', 'paid_at' => $today.'T08:30:00+07:00', 'notes' => '']));
    $send('POST', 'assets', $op('asset', 'create', null, ['greenhouse_id' => $greenhouses[0], 'name' => 'Mesin diesel', 'cost' => '1000000', 'residual' => '200000',
        'life_years' => 2, 'paid_at' => $today.'T09:00:00+07:00', 'notes' => '']));
    $version = $send('GET', 'farm-seasons/'.$farm['id'], null)['version'];
    $send('POST', 'farm-seasons/'.$farm['id'].'/close', $op('farm_season', 'close', $version, ['notes' => 'Panen selesai, uji perangkat'], $farm['id']));
    $manager->tokens()->delete();
    $manifest = ['database' => 'inofarm_test', 'fixture_id' => $fixture, 'short' => $short, 'base_url' => 'http://10.0.2.2:8001/api/v2/', 'password' => $password,
        'manager_id' => $manager->public_id, 'manager_email' => $manager->email, 'greenhouse_ids' => $greenhouses, 'farm_season_id' => $farm['id'],
        'season_name' => $farm['name'], 'sheet_id' => $sheet['id']];
    if (! is_dir(dirname($path))) {
        mkdir(dirname($path));
    }
    if (file_put_contents($path, json_encode($manifest, JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR), LOCK_EX) === false) {
        throw new RuntimeException('Manifest write failed');
    }
    echo 'Synthetic report fixture (1 manager, 3 greenhouses, closed farm season of A+B with spend and an asset) created only in inofarm_test; private manifest written.'.PHP_EOL;
    exit(0);
}

$f = json_decode(file_get_contents($path), true, flags: JSON_THROW_ON_ERROR);
if ($f['database'] !== 'inofarm_test' || ! Str::isUuid($f['fixture_id'])) {
    throw new RuntimeException('Invalid fixture manifest');
}
$manager = User::where('public_id', $f['manager_id'])->first();
if (! $manager || ! str_ends_with($manager->email, $f['fixture_id'].'@example.invalid')) {
    throw new RuntimeException('Fixture account ownership mismatch');
}
$greenhouses = $f['greenhouse_ids'];
if (DB::table('greenhouses')->whereIn('id', $greenhouses)->where('created_by', $manager->id)->count() !== 3) {
    throw new RuntimeException('Fixture greenhouse ownership mismatch');
}
$farmId = $f['farm_season_id'];
if (DB::table('seasons')->where('farm_season_id', $farmId)->whereNotIn('greenhouse_id', $greenhouses)->exists()) {
    throw new RuntimeException('The farm season holds greenhouses outside this fixture; refusing.');
}
$expenses = DB::table('expenses')->where('recorded_by', $manager->id)->pluck('id')->all();
$ghName = fn ($id) => ['A', 'B', 'C'][array_search($id, $greenhouses, true)] ?? $id;

if ($mode === 'verify') {
    $archive = DB::table('farm_season_archives')->where('farm_season_id', $farmId)->orderByDesc('closed_version')->first();
    $snapshot = json_decode($archive->snapshot, true, flags: JSON_THROW_ON_ERROR);
    $out = ['archive' => ['id' => $archive->id, 'closed_version' => $archive->closed_version, 'hash8' => substr($archive->snapshot_hash, 0, 8)],
        'spending' => $snapshot['spending'] ?? null, 'cost_sheet_farm' => $snapshot['finance']['cost_sheet']['farm'],
        'per_greenhouse' => $snapshot['finance']['cost_sheet']['per_greenhouse'], 'sales' => $snapshot['finance']['sales']['amount'],
        'sql_spend' => DB::table('cost_allocations')->whereIn('expense_id', $expenses)->where('record_state', 'active')->sum('amount'),
        'sql_depreciation' => DB::table('depreciation_allocations')->whereIn('greenhouse_id', $greenhouses)->where('record_state', 'active')->sum('amount'),
        'farm' => DB::table('farm_seasons')->where('id', $farmId)->first(['status', 'version'])];
    echo json_encode($out, JSON_PRETTY_PRINT).PHP_EOL;
    exit(0);
}
if ($mode !== 'cleanup') {
    throw new InvalidArgumentException('Use create|verify|cleanup');
}
DB::transaction(function () use ($manager, $greenhouses, $farmId, $expenses, $f) {
    DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
    $seasons = DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->pluck('id')->all();
    if (DB::table('planting_groups')->whereIn('season_id', $seasons)->exists() || DB::table('sales')->where('farm_season_id', $farmId)->exists()
        || DB::table('activities')->whereIn('season_id', $seasons)->exists()) {
        throw new RuntimeException('Unexpected records in fixture greenhouses; inspect before cleanup.');
    }
    $allocations = DB::table('cost_allocations')->whereIn('expense_id', $expenses)->pluck('id')->all();
    $assets = DB::table('assets')->where('recorded_by', $manager->id)->pluck('id')->all();
    $depreciation = DB::table('depreciation_allocations')->whereIn('asset_id', $assets)->pluck('id')->all();
    $balances = DB::table('expenses')->whereIn('id', $expenses)->pluck('balance_id')->filter()->all();
    $archives = DB::table('farm_season_archives')->where('farm_season_id', $farmId)->pluck('id')->all();
    $sheets = DB::table('season_cost_sheets')->where('farm_season_id', $farmId)->pluck('id')->all();
    $costLines = DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->pluck('id')->all();
    $registry = [...DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->pluck('entity_id')->all(), $manager->public_id, $farmId,
        ...$archives, ...$sheets, ...$costLines, ...$seasons, ...$expenses, ...$allocations, ...$balances, ...$assets, ...$depreciation, ...$greenhouses];
    DB::table('record_attachments')->whereIn('owner_id', $expenses)->exists() && throw new RuntimeException('Fixture expense has attachments; inspect.');
    DB::table('depreciation_allocations')->whereIn('id', $depreciation)->delete();
    DB::table('assets')->whereIn('id', $assets)->delete();
    DB::table('cost_allocations')->whereIn('id', $allocations)->delete();
    DB::table('expenses')->whereIn('id', $expenses)->delete();
    DB::table('seasons')->whereIn('id', $seasons)->delete();
    DB::table('farm_season_archives')->whereIn('id', $archives)->delete();
    DB::table('season_cost_lines')->whereIn('id', $costLines)->delete();
    DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
    DB::table('change_feed')->whereIn('entity_id', [$farmId, ...$archives, ...$sheets, ...$costLines, ...$expenses, ...$allocations, ...$assets, ...$depreciation])->delete();
    DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->delete();
    DB::table('farm_seasons')->where('id', $farmId)->delete();
    foreach (['varieties', 'units', 'materials', 'grades', 'expense_categories', 'greenhouse_assignments'] as $table) {
        $registry = [...$registry, ...DB::table($table)->whereIn('greenhouse_id', $greenhouses)->pluck('id')->all()];
        DB::table($table)->whereIn('greenhouse_id', $greenhouses)->delete();
    }
    DB::table('audit_logs')->where('actor_id', $manager->id)->delete();
    DB::table('sync_operations')->where('actor_id', $manager->id)->delete();
    DB::table('greenhouses')->whereIn('id', $greenhouses)->where('created_by', $manager->id)->delete();
    DB::table('entity_identities')->whereIn('entity_id', array_values(array_unique($registry)))->delete();
    $manager->tokens()->delete();
    $manager->delete();
    $left = DB::table('change_feed')->where(fn ($q) => $q->whereIn('entity_id', array_values(array_unique($registry)))->orWhereIn('greenhouse_id', $greenhouses))->count();
    if ($left !== 0) {
        throw new RuntimeException("change_feed still holds $left fixture rows; cleanup rolled back.");
    }
    echo 'change_feed rows left for this fixture: 0'.PHP_EOL;
});
unlink($path);
echo 'Only this synthetic report fixture (manager, 3 greenhouses, farm season, copies, cost sheet, assets, payments, depreciation) removed from inofarm_test.'.PHP_EOL;
