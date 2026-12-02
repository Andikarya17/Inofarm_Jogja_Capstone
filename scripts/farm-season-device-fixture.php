<?php

// Synthetic fixture for FarmSeasonBackendDeviceTest (Fase 3 Android musim kebun), only in guarded MySQL inofarm_test.
// create: one manager and three active greenhouses with no season. verify: read-only checks of what the device did.
// cleanup: removes only rows owned by this fixture's manager and greenhouses, found by the manifest's UUIDs.

use App\Domain\Cultivation\MasterService;
use App\Domain\Identity\EntityIdentity;
use App\Models\User;
use App\Support\TestDatabaseGuard;
use Illuminate\Contracts\Console\Kernel;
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
$path = dirname(__DIR__).'/tmp/farm-season-device-fixture.json';
$mode = $argv[1] ?? 'create';

if ($mode === 'create') {
    if (is_file($path)) {
        throw new RuntimeException('Existing farm season fixture manifest: inspect ownership before continuing.');
    }
    $fixture = DB::transaction(function () {
        DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
        $fixture = (string) Str::uuid();
        $short = substr($fixture, 0, 6);
        $password = Str::random(40);
        $id = (string) Str::uuid();
        app(EntityIdentity::class)->claim('users', $id);
        $manager = User::create(['public_id' => $id, 'name' => 'Musim perangkat sintetis', 'email' => 'farm-season-manager-'.$fixture.'@example.invalid',
            'password' => $password, 'role' => 'manager']);
        $epoch = DB::table('sync_state')->where('id', 1)->value('epoch');
        $op = fn ($kind, $payload) => ['schema_version' => '2', 'sync_epoch' => $epoch, 'operation_id' => (string) Str::uuid(), 'entity_id' => (string) Str::uuid(),
            'entity_type' => $kind, 'action' => 'create', 'base_version' => null, 'payload' => $payload];
        $greenhouses = [];
        foreach (['A', 'B', 'C'] as $letter) {
            $greenhouses[] = app(MasterService::class)->mutate($manager, 'greenhouses', $op('greenhouses', ['name' => "GH $letter uji $short"]))['body']['data']['id'];
        }

        return ['database' => 'inofarm_test', 'fixture_id' => $fixture, 'short' => $short, 'base_url' => 'http://10.0.2.2:8001/api/v2/', 'password' => $password,
            'manager_id' => $manager->public_id, 'manager_email' => $manager->email, 'greenhouse_ids' => $greenhouses,
            'season_name' => "Musim perangkat $short"];
    });
    if (! is_dir(dirname($path))) {
        mkdir(dirname($path));
    }
    if (file_put_contents($path, json_encode($fixture, JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR), LOCK_EX) === false) {
        throw new RuntimeException('Manifest write failed');
    }
    echo 'Synthetic farm season fixture (1 manager, 3 greenhouses) created only in inofarm_test; private manifest written.'.PHP_EOL;
    echo 'ARG '.base64_encode(json_encode($fixture, JSON_THROW_ON_ERROR)).PHP_EOL;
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
// Farm seasons this manager created (farm-level rows carry no greenhouse, so the audit row is the owner proof).
$farmIds = DB::table('audit_logs')->whereIn('entity_type', ['farm_season', 'farm_seasons'])->where('action', 'create')->where('actor_id', $manager->id)->pluck('entity_id')->all();
$farmIds = array_values(array_unique([...$farmIds, ...DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->whereNotNull('farm_season_id')->pluck('farm_season_id')->all()]));
// Only seasons made by this manager whose members are all fixture greenhouses.
foreach ($farmIds as $farmId) {
    if (DB::table('seasons')->where('farm_season_id', $farmId)->whereNotIn('greenhouse_id', $greenhouses)->exists()) {
        throw new RuntimeException('A farm season holds greenhouses outside this fixture; refusing.');
    }
}

if ($mode === 'verify') {
    $farm = DB::table('farm_seasons')->where('name', $f['season_name'])->first();
    $out = ['farm_season' => $farm ? ['id' => $farm->id, 'status' => $farm->status, 'version' => $farm->version, 'start_date' => $farm->start_date] : null];
    if ($farm) {
        $members = DB::table('seasons')->where('farm_season_id', $farm->id)->orderBy('greenhouse_id')->get(['id', 'greenhouse_id', 'status', 'version']);
        $out['members'] = $members->map(fn ($m) => ['greenhouse' => array_search($m->greenhouse_id, $greenhouses, true), 'status' => $m->status, 'version' => $m->version])->all();
        $out['planting_groups'] = DB::table('planting_groups')->whereIn('season_id', $members->pluck('id'))->count();
        $out['archives'] = DB::table('farm_season_archives')->where('farm_season_id', $farm->id)->get(['closed_version', 'closed_at'])->all();
        $out['running_group_set'] = DB::table('greenhouses')->whereIn('id', $greenhouses)->whereNotNull('running_group_id')->count();
        $out['audit_actions'] = DB::table('audit_logs')->whereIn('entity_type', ['farm_season', 'farm_seasons'])->where('entity_id', $farm->id)->orderBy('id')->pluck('action')->all();
    }
    echo json_encode($out, JSON_PRETTY_PRINT).PHP_EOL;
    exit(0);
}
if ($mode !== 'cleanup') {
    throw new InvalidArgumentException('Use create|verify|cleanup');
}
DB::transaction(function () use ($manager, $greenhouses, $farmIds) {
    DB::table('sync_state')->where('id', 1)->lockForUpdate()->first();
    $seasons = DB::table('seasons')->whereIn('greenhouse_id', $greenhouses)->pluck('id')->all();
    $groups = DB::table('planting_groups')->whereIn('season_id', $seasons)->pluck('id')->all();
    $archives = DB::table('farm_season_archives')->whereIn('farm_season_id', $farmIds)->pluck('id')->all();
    $registry = [...DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->pluck('entity_id')->all(), $manager->public_id,
        ...$farmIds, ...$archives, ...$seasons, ...$groups, ...$greenhouses];
    $activities = DB::table('activities')->where(fn ($q) => $q->whereIn('planting_group_id', $groups)->orWhereIn('season_id', $seasons))->pluck('id')->all();
    if ($activities !== [] || DB::table('harvests')->whereIn('planting_group_id', $groups)->exists()) {
        throw new RuntimeException('Unexpected records in fixture greenhouses; inspect before cleanup.');
    }
    DB::table('greenhouses')->whereIn('id', $greenhouses)->update(['running_group_id' => null]);
    DB::table('planting_groups')->whereIn('id', $groups)->delete();
    DB::table('seasons')->whereIn('id', $seasons)->delete();
    DB::table('farm_season_archives')->whereIn('id', $archives)->delete();
    // A cost sheet is made the first time the season's costs are read (archive at close); its lines go first.
    $sheets = DB::table('season_cost_sheets')->whereIn('farm_season_id', $farmIds)->pluck('id')->all();
    $lines = DB::table('season_cost_lines')->whereIn('sheet_id', $sheets)->pluck('id')->all();
    $registry = [...$registry, ...$sheets, ...$lines];
    DB::table('season_cost_lines')->whereIn('id', $lines)->delete();
    DB::table('season_cost_sheets')->whereIn('id', $sheets)->delete();
    // Farm-level feed rows (greenhouse_id null): the season, its archives and its cost sheet and lines.
    DB::table('change_feed')->whereIn('entity_id', [...$farmIds, ...$archives, ...$sheets, ...$lines])->delete();
    DB::table('change_feed')->whereIn('greenhouse_id', $greenhouses)->delete();
    DB::table('farm_seasons')->whereIn('id', $farmIds)->delete();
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
echo 'Only this synthetic farm season fixture (manager, 3 greenhouses, their seasons, groups and archives) removed from inofarm_test.'.PHP_EOL;
