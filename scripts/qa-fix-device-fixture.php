<?php

// Synthetic fixture for the emulator check of the QA alur penuh fixes (10 December 2026), only in guarded MySQL inofarm_test.
// create: one manager, greenhouses A and B in one farm season started 30 days ago (C without any season), the standard cost
//         sheet filled, one asset in A, Layak and Cacat harvests in A and B, one Perorangan sale of Cacat from A, then the
//         farm season closed (Salinan ke-1 and automatic depreciation). Written through the real API routes.
// verify: read-only SQL of the farm seasons, copies, automatic depreciation and cost sheets, to compare with the screen.
// cleanup: removes only rows owned by this fixture (its manager, its greenhouses and every farm season holding them).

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
$path = dirname(__DIR__).'/tmp/qa-fix-device-fixture.json';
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
    $manager = User::create(['public_id' => $id, 'name' => 'QA perbaikan sintetis', 'email' => 'qa-fix-manager-'.$fixture.'@example.invalid',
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
        $greenhouses[] = $send('POST', 'greenhouses', $op('greenhouses', 'create', null, ['name' => "GH $letter QA $short"]))['id'];
    }
    $now = now('Asia/Jakarta');
    $farm = $send('POST', 'farm-seasons', $op('farm_season', 'create', null, ['name' => "Musim QA $short", 'start_date' => $now->copy()->subDays(30)->format('Y-m-d'),
        'notes' => null, 'greenhouse_ids' => [$greenhouses[0], $greenhouses[1]]]));
    $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
    $sheet = $send('GET', 'season-cost-sheets?farm_season_id='.$farm['id'], null)[0];
    $amounts = ['Biaya penyusutan' => '500000.00', 'Sewa tanah' => '1000000.00', 'Tenaga kerja' => '2000000.00', 'Cocopeat/rockwool' => '300000.00',
        'Nutrisi AB Mix' => '400000.00', 'Nutrisi tambahan dan pestisida' => '200000.00', 'Benih' => '600000.00'];
    $lines = array_map(fn ($l) => ['id' => $l['id'], 'name' => $l['name'], 'cost_class' => $l['cost_class'], 'amount' => $amounts[$l['name']] ?? $l['amount'],
        'is_required' => $l['is_required']], $sheet['lines']);
    $sheet = $send('PATCH', 'season-cost-sheets/'.$sheet['id'], $op('season_cost_sheet', 'update', $sheet['version'], ['lines' => $lines], $sheet['id']));
    $send('POST', 'assets', $op('asset', 'create', null, ['greenhouse_id' => $greenhouses[0], 'name' => 'Pompa QA', 'cost' => '1000000', 'residual' => '200000',
        'life_years' => 2, 'paid_at' => $now->copy()->subDays(29)->format('Y-m-d').'T09:00:00+07:00', 'notes' => '']));
    $groups = [];
    $cacat = null;
    foreach ([[$greenhouses[0], '20.000', '5.000'], [$greenhouses[1], '10.000', '3.000']] as $index => [$gh, $layak, $defective]) {
        $variety = $send('POST', 'varieties', $op('varieties', 'create', null, ['greenhouse_id' => $gh, 'name' => 'Inthanon']))['id'];
        $group = $send('POST', 'planting-groups', $op('planting_groups', 'create', null, ['season_id' => $seasons[$gh], 'variety_id' => $variety, 'name' => 'Inthanon',
            'population' => 100, 'sowing_date' => $now->copy()->subDays(29)->format('Y-m-d'), 'transplant_date' => $now->copy()->subDays(20)->format('Y-m-d')]))['id'];
        $defectiveItem = (string) Str::uuid();
        $send('POST', 'harvests', $op('harvest', 'create', null, ['planting_group_id' => $group, 'occurred_at' => $now->copy()->subDays(3)->format('Y-m-d').'T12:00:00+07:00',
            'notes' => '', 'items' => [['id' => (string) Str::uuid(), 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => $layak],
                ['id' => $defectiveItem, 'quality' => 'defective', 'fruit_count' => null, 'weight_kg' => $defective]]]));
        $groups[] = $group;
        if ($index === 0) {
            $cacat = ['group' => $group, 'grade' => DB::table('harvest_items')->where('id', $defectiveItem)->value('grade_id')];
        }
    }
    $send('POST', 'sales', $op('sale', 'create', null, ['farm_season_id' => $farm['id'], 'paid_at' => $now->copy()->subDays(2)->format('Y-m-d').'T10:00:00+07:00',
        'payment_status' => 'paid', 'customer_type' => 'consumer', 'customer_name' => '', 'notes' => '', 'lines' => [['id' => (string) Str::uuid(),
            'planting_group_id' => $cacat['group'], 'grade_id' => $cacat['grade'], 'quantity_kg' => '2', 'fruit_count' => null, 'price_per_kg' => '15000', 'buyer_grade' => null]]]));
    $version = $send('GET', 'farm-seasons/'.$farm['id'], null)['version'];
    $send('POST', 'farm-seasons/'.$farm['id'].'/close', $op('farm_season', 'close', $version, ['notes' => 'Uji perbaikan QA'], $farm['id']));
    $manager->tokens()->delete();
    $manifest = ['database' => 'inofarm_test', 'fixture_id' => $fixture, 'short' => $short, 'base_url' => 'http://10.0.2.2:8000/api/v2/', 'password' => $password,
        'manager_id' => $manager->public_id, 'manager_email' => $manager->email, 'greenhouse_ids' => $greenhouses, 'farm_season_id' => $farm['id'],
        'season_name' => $farm['name'], 'sheet_id' => $sheet['id']];
    if (! is_dir(dirname($path))) {
        mkdir(dirname($path));
    }
    if (file_put_contents($path, json_encode($manifest, JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR), LOCK_EX) === false) {
        throw new RuntimeException('Manifest write failed');
    }
    echo 'Synthetic QA fix fixture (1 manager, 3 greenhouses, closed farm season of A+B with harvests, a Cacat sale and an asset) created only in inofarm_test; private manifest written.'.PHP_EOL;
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
// Every farm season holding a fixture greenhouse: the closed one and any made on the emulator.
$farms = DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->whereNotNull('farm_season_id')->distinct()->pluck('farm_season_id')->all();
if (DB::table('seasons')->whereIn('farm_season_id', $farms)->whereNotIn('greenhouse_id', $greenhouses)->exists()) {
    throw new RuntimeException('A farm season holds greenhouses outside this fixture; refusing.');
}

if ($mode === 'verify') {
    $out = [];
    foreach ($farms as $farmId) {
        $farm = DB::table('farm_seasons')->where('id', $farmId)->first(['name', 'start_date', 'status', 'version']);
        $sheet = DB::table('season_cost_sheets')->where('farm_season_id', $farmId)->first(['id', 'sequence', 'version']);
        $created = $sheet ? DB::table('audit_logs')->where('entity_type', 'season_cost_sheet')->where('entity_id', $sheet->id)->where('action', 'create')->value('changes') : null;
        $out[$farm->name] = ['status' => $farm->status, 'version' => $farm->version, 'start' => $farm->start_date,
            'archives' => DB::table('farm_season_archives')->where('farm_season_id', $farmId)->orderBy('closed_version')->get(['id', 'closed_version', 'snapshot_hash'])
                ->map(fn ($a) => ['id' => $a->id, 'closed_version' => $a->closed_version, 'hash8' => substr($a->snapshot_hash, 0, 8)])->all(),
            'sheet' => $sheet ? ['id' => $sheet->id, 'sequence' => $sheet->sequence, 'version' => $sheet->version,
                'tc_lines' => DB::table('season_cost_lines')->where('sheet_id', $sheet->id)->where('active', true)->sum('amount'),
                'blank_lines' => DB::table('season_cost_lines')->where('sheet_id', $sheet->id)->where('active', true)->whereNull('amount')->count(),
                'source' => $created ? (json_decode($created, true)['source'] ?? null) : null] : null,
            'depreciation' => DB::table('depreciation_allocations as d')->join('seasons as s', 's.id', '=', 'd.season_id')->where('s.farm_season_id', $farmId)
                ->where('d.origin', 'auto')->groupBy('d.record_state')->selectRaw('d.record_state, COUNT(*) AS n, CAST(SUM(d.amount) AS CHAR) AS amount')->get()->all()];
    }
    echo json_encode($out, JSON_PRETTY_PRINT).PHP_EOL;
    exit(0);
}
if ($mode !== 'cleanup') {
    throw new InvalidArgumentException('Use create|verify|cleanup');
}
DB::transaction(function () use ($manager, $greenhouses, $farms) {
    DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
    $seasons = DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->pluck('id')->all();
    $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
    $harvests = DB::table('harvests')->whereIn('planting_group_id', $groups)->pluck('id')->all();
    $items = DB::table('harvest_items')->whereIn('harvest_id', $harvests)->pluck('id')->all();
    $sales = DB::table('sales')->whereIn('farm_season_id', $farms)->pluck('id')->all();
    if (DB::table('sales')->whereIn('id', $sales)->where('recorded_by', '!=', $manager->id)->exists()
        || DB::table('sale_items')->whereIn('harvest_item_id', $items)->whereNotIn('sale_id', $sales)->exists()) {
        throw new RuntimeException('Unexpected records in fixture greenhouses; inspect before cleanup.');
    }
    $lines = DB::table('sale_lines')->whereIn('sale_id', $sales)->pluck('id')->all();
    $saleItems = DB::table('sale_items')->whereIn('sale_id', $sales)->pluck('id')->all();
    $activities = DB::table('activities')->whereIn('season_id', $seasons)->pluck('id')->all();
    $expenses = DB::table('expenses')->where('recorded_by', $manager->id)->pluck('id')->all();
    $allocations = DB::table('cost_allocations')->whereIn('expense_id', $expenses)->pluck('id')->all();
    $assets = DB::table('assets')->where('recorded_by', $manager->id)->pluck('id')->all();
    $depreciation = DB::table('depreciation_allocations')->whereIn('asset_id', $assets)->pluck('id')->all();
    $balances = DB::table('expenses')->whereIn('id', $expenses)->pluck('balance_id')->filter()->all();
    $archives = DB::table('farm_season_archives')->whereIn('farm_season_id', $farms)->pluck('id')->all();
    $sheets = DB::table('season_cost_sheets')->whereIn('farm_season_id', $farms)->pluck('id')->all();
    $costLines = DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->pluck('id')->all();
    $registry = [...DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->pluck('entity_id')->all(), $manager->public_id, ...$farms,
        ...$archives, ...$sheets, ...$costLines, ...$seasons, ...$groups, ...$harvests, ...$items, ...$sales, ...$lines, ...$saleItems, ...$activities,
        ...$expenses, ...$allocations, ...$balances, ...$assets, ...$depreciation, ...$greenhouses];
    DB::table('activity_materials')->whereIn('activity_id', $activities)->delete();
    DB::table('activity_reference_snapshots')->whereIn('activity_id', $activities)->delete();
    DB::table('activity_reviews')->whereIn('activity_id', $activities)->delete();
    DB::table('activities')->whereIn('id', $activities)->delete();
    DB::table('harvest_reference_snapshots')->whereIn('harvest_id', $harvests)->delete();
    DB::table('harvest_reviews')->whereIn('harvest_id', $harvests)->delete();
    DB::table('sale_items')->whereIn('id', $saleItems)->delete();
    DB::table('sale_lines')->whereIn('id', $lines)->delete();
    DB::table('sales')->whereIn('id', $sales)->delete();
    DB::table('harvest_items')->whereIn('id', $items)->delete();
    DB::table('harvests')->whereIn('id', $harvests)->delete();
    DB::table('depreciation_allocations')->whereIn('id', $depreciation)->delete();
    DB::table('assets')->whereIn('id', $assets)->delete();
    DB::table('cost_allocations')->whereIn('id', $allocations)->delete();
    DB::table('expenses')->whereIn('id', $expenses)->delete();
    DB::table('greenhouses')->whereIn('id', $greenhouses)->update(['running_group_id' => null]);
    DB::table('planting_groups')->whereIn('id', $groups)->delete();
    DB::table('seasons')->whereIn('id', $seasons)->delete();
    DB::table('farm_season_archives')->whereIn('id', $archives)->delete();
    DB::table('season_cost_lines')->whereIn('id', $costLines)->delete();
    DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
    DB::table('change_feed')->whereIn('entity_id', array_values(array_unique($registry)))->delete();
    DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->delete();
    DB::table('farm_seasons')->whereIn('id', $farms)->delete();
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
echo 'Only this synthetic QA fix fixture (manager, 3 greenhouses, its farm seasons, copies, sheets, harvests, sales, asset, depreciation) removed from inofarm_test.'.PHP_EOL;
