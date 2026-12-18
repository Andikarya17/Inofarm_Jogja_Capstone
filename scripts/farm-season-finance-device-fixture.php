<?php

// Synthetic fixture for FarmSeasonFinanceDeviceTest (Fase 4 Android: sale across greenhouses, Keuangan, Ringkasan panen,
// Riwayat per musim), only in guarded MySQL inofarm_test.
// create: one manager, two greenhouses in one farm season, a Golden group in each with one harvest (A: Layak 10 kg +
//         Cacat 1 kg, B: Layak 14,2 kg). Written through the real API routes, so every row has its audit and feed.
// verify: read-only SQL of what the device did. cleanup: removes only rows owned by this fixture (manifest UUIDs).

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
$path = dirname(__DIR__).'/tmp/farm-season-finance-device-fixture.json';
$mode = $argv[1] ?? 'create';

if ($mode === 'create') {
    if (is_file($path)) {
        throw new RuntimeException('Existing fixture manifest: inspect ownership before continuing.');
    }
    $fixture = (string) Str::uuid();
    $short = substr($fixture, 0, 6);
    $password = Str::random(40);
    $id = (string) Str::uuid();
    DB::transaction(fn () => app(EntityIdentity::class)->claim('users', $id));
    $manager = User::create(['public_id' => $id, 'name' => 'Keuangan perangkat sintetis', 'email' => 'farm-finance-manager-'.$fixture.'@example.invalid',
        'password' => $password, 'role' => 'manager']);
    $token = $manager->createToken('fixture', ['finance-v2'])->plainTextToken;
    $http = $app->make(Illuminate\Contracts\Http\Kernel::class);
    $call = function (string $route, string $type, array $payload) use ($http, $token): array {
        $op = ['schema_version' => '2', 'sync_epoch' => DB::table('sync_state')->where('id', 1)->value('epoch'), 'operation_id' => (string) Str::uuid(),
            'entity_id' => (string) Str::uuid(), 'entity_type' => $type, 'action' => 'create', 'base_version' => null, 'payload' => $payload];
        $request = Request::create('/api/v2/'.$route, 'POST', [], [], [], ['HTTP_AUTHORIZATION' => 'Bearer '.$token, 'HTTP_ACCEPT' => 'application/json',
            'CONTENT_TYPE' => 'application/json'], json_encode($op, JSON_THROW_ON_ERROR));
        $response = $http->handle($request);
        if ($response->getStatusCode() >= 300) {
            throw new RuntimeException("POST $route failed: ".$response->getStatusCode().' '.$response->getContent());
        }

        return json_decode($response->getContent(), true, flags: JSON_THROW_ON_ERROR)['data'];
    };
    $greenhouses = [];
    foreach (['A', 'B'] as $letter) {
        $greenhouses[] = $call('greenhouses', 'greenhouses', ['name' => "GH $letter uang $short"])['id'];
    }
    $farm = $call('farm-seasons', 'farm_season', ['name' => "Musim uang $short", 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => $greenhouses]);
    $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
    $groups = [];
    $harvests = [];
    foreach ($greenhouses as $index => $gh) {
        $variety = $call('varieties', 'varieties', ['greenhouse_id' => $gh, 'name' => 'Golden'])['id'];
        $group = $call('planting-groups', 'planting_groups', ['season_id' => $seasons[$gh], 'variety_id' => $variety, 'name' => 'Golden',
            'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25'])['id'];
        $items = $index === 0
            ? [['id' => (string) Str::uuid(), 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '10.000'],
                ['id' => (string) Str::uuid(), 'quality' => 'defective', 'fruit_count' => null, 'weight_kg' => '1.000']]
            : [['id' => (string) Str::uuid(), 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '14.200']];
        $harvests[] = $call('harvests', 'harvest', ['planting_group_id' => $group, 'occurred_at' => '2026-11-20T12:00:00+07:00', 'notes' => '', 'items' => $items])['id'];
        $groups[] = $group;
    }
    $manager->tokens()->delete();
    $manifest = ['database' => 'inofarm_test', 'fixture_id' => $fixture, 'short' => $short, 'base_url' => 'http://10.0.2.2:8001/api/v2/', 'password' => $password,
        'manager_id' => $manager->public_id, 'manager_email' => $manager->email, 'greenhouse_ids' => $greenhouses, 'farm_season_id' => $farm['id'],
        'season_name' => $farm['name'], 'season_ids' => array_values(array_map(fn ($gh) => $seasons[$gh], $greenhouses)), 'group_ids' => $groups, 'harvest_ids' => $harvests];
    if (! is_dir(dirname($path))) {
        mkdir(dirname($path));
    }
    if (file_put_contents($path, json_encode($manifest, JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR), LOCK_EX) === false) {
        throw new RuntimeException('Manifest write failed');
    }
    echo 'Synthetic fixture (1 manager, 2 greenhouses, 1 farm season, 2 harvests) created only in inofarm_test; private manifest written.'.PHP_EOL;
    echo 'ARG '.base64_encode(json_encode($manifest, JSON_THROW_ON_ERROR)).PHP_EOL;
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
if (DB::table('greenhouses')->whereIn('id', $greenhouses)->where('created_by', $manager->id)->count() !== 2) {
    throw new RuntimeException('Fixture greenhouse ownership mismatch');
}
$farmId = $f['farm_season_id'];
if (DB::table('seasons')->where('farm_season_id', $farmId)->whereNotIn('greenhouse_id', $greenhouses)->exists()) {
    throw new RuntimeException('The farm season holds greenhouses outside this fixture; refusing.');
}
// Sales recorded by this manager in the fixture's farm season.
$sales = DB::table('sales')->where('recorded_by', $manager->id)->where('farm_season_id', $farmId)->pluck('id')->all();

if ($mode === 'verify') {
    $out = ['sales' => DB::table('sales')->whereIn('id', $sales)->orderBy('created_at')->get(['id', 'greenhouse_id', 'season_id', 'farm_season_id', 'record_state',
        'total_amount', 'total_weight_kg', 'version', 'payment_status', 'paid_at', 'settled_at', 'down_payment'])->map(fn ($s) => (array) $s)->all()];
    $out['per_greenhouse'] = DB::table('sale_lines')->whereIn('sale_id', $sales)->join('sales', 'sales.id', '=', 'sale_lines.sale_id')
        ->where('sales.record_state', 'active')->groupBy('sale_lines.greenhouse_id')
        ->select('sale_lines.greenhouse_id', DB::raw('SUM(sale_lines.exact_amount) as exact'), DB::raw('SUM(sale_lines.quantity_kg) as kg'))->get()
        ->map(fn ($r) => ['greenhouse' => array_search($r->greenhouse_id, $greenhouses, true), 'exact' => $r->exact, 'kg' => $r->kg])->all();
    $out['lines'] = DB::table('sale_lines')->whereIn('sale_id', $sales)->orderBy('sale_id')->get(['sale_id', 'greenhouse_id', 'quantity_kg', 'price_per_kg'])
        ->map(fn ($r) => ['sale' => $r->sale_id, 'greenhouse' => array_search($r->greenhouse_id, $greenhouses, true), 'kg' => $r->quantity_kg, 'price' => $r->price_per_kg])->all();
    $out['farm_status'] = DB::table('farm_seasons')->where('id', $farmId)->value('status');
    $out['archive_count'] = DB::table('farm_season_archives')->where('farm_season_id', $farmId)->count();
    $out['audit'] = DB::table('audit_logs')->where('entity_type', 'sale')->whereIn('entity_id', $sales)->orderBy('id')->pluck('action')->all();
    echo json_encode($out, JSON_PRETTY_PRINT).PHP_EOL;
    exit(0);
}
if ($mode !== 'cleanup') {
    throw new InvalidArgumentException('Use create|verify|cleanup');
}
DB::transaction(function () use ($manager, $greenhouses, $farmId, $sales, $f) {
    DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
    $seasons = DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->pluck('id')->all();
    $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
    $harvests = DB::table('harvests')->whereIn('planting_group_id', $groups)->pluck('id')->all();
    $items = DB::table('harvest_items')->whereIn('harvest_id', $harvests)->pluck('id')->all();
    $lines = DB::table('sale_lines')->whereIn('sale_id', $sales)->pluck('id')->all();
    $saleItems = DB::table('sale_items')->whereIn('sale_id', $sales)->pluck('id')->all();
    if (DB::table('activities')->where(fn ($q) => $q->whereIn('planting_group_id', $groups)->orWhereIn('season_id', $seasons))->exists()
        || DB::table('sale_items')->whereIn('harvest_item_id', $items)->whereNotIn('sale_id', $sales)->exists()) {
        throw new RuntimeException('Unexpected records in fixture greenhouses; inspect before cleanup.');
    }
    $archives = DB::table('farm_season_archives')->where('farm_season_id', $farmId)->pluck('id')->all();
    $sheets = DB::table('season_cost_sheets')->where('farm_season_id', $farmId)->pluck('id')->all();
    $costLines = DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->pluck('id')->all();
    $registry = [...DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->pluck('entity_id')->all(), $manager->public_id, $farmId,
        ...$archives, ...$sheets, ...$costLines, ...$seasons, ...$groups, ...$harvests, ...$items, ...$sales, ...$lines, ...$saleItems, ...$greenhouses];
    // Children of the fixture's harvests: their reference snapshots and any review rows.
    DB::table('harvest_reference_snapshots')->whereIn('harvest_id', $harvests)->delete();
    DB::table('harvest_reviews')->whereIn('harvest_id', $harvests)->delete();
    DB::table('sale_items')->whereIn('id', $saleItems)->delete();
    DB::table('sale_lines')->whereIn('id', $lines)->delete();
    DB::table('sales')->whereIn('id', $sales)->delete();
    DB::table('harvest_items')->whereIn('id', $items)->delete();
    DB::table('harvests')->whereIn('id', $harvests)->delete();
    DB::table('greenhouses')->whereIn('id', $greenhouses)->update(['running_group_id' => null]);
    DB::table('planting_groups')->whereIn('id', $groups)->delete();
    DB::table('seasons')->whereIn('id', $seasons)->delete();
    DB::table('farm_season_archives')->whereIn('id', $archives)->delete();
    DB::table('season_cost_lines')->whereIn('id', $costLines)->delete();
    DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
    DB::table('change_feed')->whereIn('entity_id', [$farmId, ...$archives, ...$sheets, ...$costLines, ...$sales])->delete();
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
echo 'Only this synthetic fixture (manager, 2 greenhouses, farm season, harvests, sales) removed from inofarm_test.'.PHP_EOL;
