<?php

// Synthetic fixture for the Kelayakan kebun (Fase 4) emulator check, 9 December 2026, only in guarded MySQL inofarm_test.
// create:  the spec's example farm one year earlier, so both data years are past on the real clock: Pompa Rp10 jt (2024),
//          farm seasons 2024 and 2025 of GH1+GH2 with TC per GH Rp4 jt (penyusutan Rp500 rb), sales Rp9 jt and Rp12 jt,
//          Selang Rp2 jt (2025). Written through the real API routes. Needs an empty inofarm_test.
// verify:  read-only SQL of assets, sales and cost sheets, to compare with the screen.
// cleanup: rebuilds inofarm_test, only after checking that nothing but this fixture's rows is in it.

use App\Domain\Identity\EntityIdentity;
use App\Models\User;
use App\Support\TestDatabaseGuard;
use Carbon\Carbon;
use Carbon\CarbonImmutable;
use Illuminate\Contracts\Console\Kernel;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Artisan;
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
$path = dirname(__DIR__).'/tmp/feasibility-device-fixture.json';
$mode = $argv[1] ?? 'create';

if ($mode === 'create') {
    if (is_file($path) || DB::table('users')->exists() || DB::table('greenhouses')->exists()) {
        throw new RuntimeException('inofarm_test is not empty or a manifest exists: inspect before continuing.');
    }
    $password = Str::random(16);
    $id = (string) Str::uuid();
    DB::transaction(fn () => app(EntityIdentity::class)->claim('users', $id));
    $manager = User::create(['public_id' => $id, 'name' => 'Kelayakan sintetis', 'email' => 'layak@example.invalid', 'password' => $password, 'role' => 'manager']);
    $http = $app->make(Illuminate\Contracts\Http\Kernel::class);
    $token = '';
    $at = function (string $wib) use ($manager, &$token): void {
        $now = CarbonImmutable::parse($wib, 'Asia/Jakarta');
        Carbon::setTestNow($now);
        CarbonImmutable::setTestNow($now);
        $token = $manager->createToken('fixture', ['finance-v2'])->plainTextToken;
    };
    $send = function (string $method, string $route, ?array $body = null) use ($http, &$token, $app): array {
        $app['auth']->forgetGuards();
        $request = Request::create('/api/v2/'.$route, $method, [], [], [], ['HTTP_AUTHORIZATION' => 'Bearer '.$token, 'HTTP_ACCEPT' => 'application/json',
            'CONTENT_TYPE' => 'application/json'], $body === null ? null : json_encode($body, JSON_THROW_ON_ERROR));
        $response = $http->handle($request);
        if ($response->getStatusCode() >= 300) {
            throw new RuntimeException("$method $route failed: ".$response->getStatusCode().' '.$response->getContent());
        }

        return json_decode($response->getContent(), true, flags: JSON_THROW_ON_ERROR)['data'];
    };
    $op = fn (string $type, array $payload, string $action = 'create', ?string $entity = null, ?int $base = null) => ['schema_version' => '2',
        'sync_epoch' => DB::table('sync_state')->where('id', 1)->value('epoch'), 'operation_id' => (string) Str::uuid(),
        'entity_id' => $entity ?? (string) Str::uuid(), 'entity_type' => $type, 'action' => $action, 'base_version' => $base, 'payload' => $payload];

    $at('2024-01-05 08:00');
    $gh = $variety = [];
    foreach (['GH1', 'GH2'] as $name) {
        $gh[$name] = $send('POST', 'greenhouses', $op('greenhouses', ['name' => $name]))['id'];
        $variety[$name] = $send('POST', 'varieties', $op('varieties', ['greenhouse_id' => $gh[$name], 'name' => 'Golden']))['id'];
    }
    $buy = function (string $greenhouse, string $name, string $cost, string $day) use ($at, $send, $op, $gh): void {
        $at($day.' 08:05');
        $send('POST', 'assets', $op('asset', ['greenhouse_id' => $gh[$greenhouse], 'name' => $name, 'cost' => $cost, 'residual' => '0',
            'life_years' => 5, 'paid_at' => $day.'T08:00:00+07:00', 'notes' => '']));
    };
    $season = function (string $name, int $year, string $price) use ($at, $send, $op, $gh, $variety): array {
        $start = $year.'-02-01';
        $at($start.' 08:00');
        $farm = $send('POST', 'farm-seasons', $op('farm_season', ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => array_values($gh)]));
        $sheet = $send('GET', 'season-cost-sheets?farm_season_id='.$farm['id'])[0];
        $amounts = ['Biaya penyusutan' => '500000.00', 'Sewa tanah' => '1000000.00', 'Tenaga kerja' => '1500000.00', 'Cocopeat/rockwool' => '300000.00',
            'Nutrisi AB Mix' => '400000.00', 'Nutrisi tambahan dan pestisida' => '100000.00', 'Benih' => '200000.00'];
        $lines = array_map(fn ($line) => ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'], 'is_required' => $line['is_required'],
            'amount' => $amounts[$line['name']] ?? $line['amount']], $sheet['lines']);
        $send('PATCH', 'season-cost-sheets/'.$sheet['id'], $op('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']));
        $season = array_column($farm['members'], 'season_id', 'greenhouse_id')[$gh['GH1']];
        $group = $send('POST', 'planting-groups', $op('planting_groups', ['season_id' => $season, 'variety_id' => $variety['GH1'], 'name' => 'Golden',
            'population' => 100, 'sowing_date' => $start, 'transplant_date' => $start]))['id'];
        $item = (string) Str::uuid();
        $send('POST', 'harvests', $op('harvest', ['planting_group_id' => $group, 'occurred_at' => $start.'T07:00:00+07:00', 'notes' => '',
            'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '100']]]));
        $at($year.'-04-10 09:05');
        $send('POST', 'sales', $op('sale', ['farm_season_id' => $farm['id'], 'paid_at' => $year.'-04-10T09:00:00+07:00', 'payment_status' => 'paid',
            'customer_type' => 'retail', 'customer_name' => 'Toko', 'notes' => '', 'lines' => [['id' => (string) Str::uuid(), 'planting_group_id' => $group,
                'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'), 'quantity_kg' => '1', 'fruit_count' => null,
                'price_per_kg' => $price, 'buyer_grade' => null]]]));
        $at($year.'-06-01 10:00');
        $send('POST', 'farm-seasons/'.$farm['id'].'/close', $op('farm_season', ['notes' => null], 'close', $farm['id'],
            $send('GET', 'farm-seasons/'.$farm['id'])['version']));

        return $farm;
    };
    $buy('GH1', 'Pompa', '10000000', '2024-01-10');
    $season('Musim 1', 2024, '9000000');
    $season('Musim 2', 2025, '12000000');
    $buy('GH2', 'Selang', '2000000', '2025-03-01');
    $manager->tokens()->delete();
    if (! is_dir(dirname($path))) {
        mkdir(dirname($path));
    }
    file_put_contents($path, json_encode(['database' => 'inofarm_test', 'manager_id' => $id, 'manager_email' => $manager->email, 'password' => $password,
        'greenhouse_ids' => array_values($gh)], JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR), LOCK_EX);
    echo 'Synthetic feasibility fixture created only in inofarm_test; private manifest written.'.PHP_EOL;
    exit(0);
}

$f = json_decode(file_get_contents($path), true, flags: JSON_THROW_ON_ERROR);
if ($mode === 'verify') {
    echo json_encode([
        'assets' => DB::table('assets')->where('record_state', 'active')->orderBy('in_service_date')->get(['name', 'in_service_date', 'cost']),
        'sales' => DB::table('sales')->where('record_state', 'active')->orderBy('paid_at')->get(['paid_at', 'total_amount']),
        'cost_per_gh' => DB::table('season_cost_lines')->join('season_cost_sheets', 'season_cost_sheets.id', '=', 'season_cost_lines.sheet_id')
            ->join('farm_seasons', 'farm_seasons.id', '=', 'season_cost_sheets.farm_season_id')->where('season_cost_lines.active', true)
            ->groupBy('farm_seasons.name')->get([DB::raw('farm_seasons.name'), DB::raw('sum(season_cost_lines.amount) as tc'),
                DB::raw("sum(case when season_cost_lines.name = 'Biaya penyusutan' then season_cost_lines.amount else 0 end) as penyusutan")]),
        'greenhouses' => DB::table('greenhouses')->count(),
    ], JSON_PRETTY_PRINT).PHP_EOL;
    exit(0);
}
if ($mode !== 'cleanup') {
    throw new InvalidArgumentException('Use create|verify|cleanup');
}
$others = DB::table('users')->where('public_id', '!=', $f['manager_id'])->count() + DB::table('greenhouses')->whereNotIn('id', $f['greenhouse_ids'])->count();
if ($others !== 0) {
    throw new RuntimeException("inofarm_test holds $others rows that are not this fixture's; refusing to rebuild.");
}
Artisan::call('migrate:fresh', ['--force' => true]);
unlink($path);
echo 'inofarm_test rebuilt; fixture removed.'.PHP_EOL;
