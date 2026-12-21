<?php

namespace Tests\Feature;

use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;

class OpenApiParityTest extends FinanceTestCase
{
    private function specification(): array
    {
        return json_decode(file_get_contents(base_path('../contracts/v2/openapi.json')), true, flags: JSON_THROW_ON_ERROR);
    }

    /** Audit BE-07: this history was published with the sale shape. */
    public function test_cost_sheet_history_uses_the_cost_sheet_shape(): void
    {
        $this->asUser($this->account());
        $gh = $this->createMaster('greenhouses', ['name' => 'GH'])['id'];
        $farms = [];
        foreach (['2026-01-01', '2026-06-01'] as $start) {
            $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season', ['name' => $start, 'start_date' => $start, 'greenhouse_ids' => [$gh], 'notes' => null]))->assertCreated()->json('data');
            $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$farm['id'])->assertOk()->json('data.0');
            $farms[] = $sheet['id'];
            if (count($farms) === 1) {
                $lines = array_map(fn ($line) => [...array_diff_key($line, ['sort_order' => 1]), 'amount' => '1000.00'], $sheet['lines']);
                $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'], $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk();
                $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => ''], 'close', $farm['id'], $farm['version']))->assertOk();
            }
        }
        $schemas = $this->specification()['components']['schemas'];
        $entry = $schemas[basename($schemas['SeasonCostSheetAuditPage']['properties']['data']['items']['$ref'])];
        $changes = $entry['properties']['changes'];
        $sheetSchema = $schemas[basename($changes['properties']['after']['$ref'])];
        $rows = array_merge(...array_map(fn ($id) => $this->getJson('/api/v2/season-cost-sheets/'.$id.'/audit')->assertOk()->json('data'), $farms));
        $this->assertContains('update', array_column($rows, 'action'));
        $this->assertCount(1, array_filter($rows, fn ($row) => isset($row['changes']['source'])));
        foreach ($rows as $row) {
            $this->assertEqualsCanonicalizing($entry['required'], array_keys($row));
            $this->assertContains($row['action'], $entry['properties']['action']['enum']);
            $this->assertSame([], array_diff(array_keys($row['changes']), array_keys($changes['properties'])));
            foreach (array_filter([$row['changes']['before'], $row['changes']['after']]) as $sheet) {
                $this->assertSame([], array_diff($sheetSchema['required'], array_keys($sheet)));
                $this->assertSame([], array_diff(array_keys($sheet), array_keys($sheetSchema['properties'])));
            }
            if (isset($row['changes']['source'])) {
                $this->assertEqualsCanonicalizing($changes['properties']['source']['required'], array_keys($row['changes']['source']));
            }
        }
    }

    public function test_published_operations_cover_runtime_routes_in_both_directions(): void
    {
        $runtime = [];
        foreach (app('router')->getRoutes() as $route) {
            if (! str_starts_with($route->uri(), 'api/v2/')) {
                continue;
            }
            $paths = [substr($route->uri(), strlen('api/v2'))];
            foreach ($route->wheres as $parameter => $constraint) {
                if ($parameter === 'id' || $parameter === 'greenhouseId') {
                    continue;
                }
                $expanded = [];
                foreach ($paths as $path) {
                    foreach (explode('|', $constraint) as $value) {
                        $expanded[] = str_replace('{'.$parameter.'}', $value, $path);
                    }
                }
                $paths = $expanded;
            }
            foreach (array_diff($route->methods(), ['HEAD']) as $method) {
                foreach ($paths as $path) {
                    $runtime[] = $method.' '.$path;
                }
            }
        }
        $published = [];
        foreach ($this->specification()['paths'] as $path => $operations) {
            foreach ($operations as $method => $operation) {
                if (! in_array($method, ['get', 'post', 'patch', 'put', 'delete'], true)) {
                    continue;
                }
                foreach (str_contains($path, '{format}') ? ['pdf', 'csv'] : [''] as $format) {
                    $expanded = str_replace('{format}', $format, $path);
                    $published[] = strtoupper($method).' '.$expanded;
                    $url = '/api/v2'.str_replace(['{id}', '{greenhouseId}'], ['11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222'], $expanded);
                    $matched = app('router')->getRoutes()->match(Request::create($url, strtoupper($method)));
                    $this->assertContains('api', $matched->gatherMiddleware());
                }
                foreach ($operation['responses'] as $status => $response) {
                    if ((int) $status >= 200 && (int) $status < 300 && (int) $status !== 204) {
                        $this->assertNotEmpty($response['content'] ?? null, strtoupper($method).' '.$path);
                    }
                }
            }
        }
        sort($runtime);
        sort($published);
        $this->assertSame($runtime, $published);
    }

    public function test_master_reference_and_account_responses_match_published_shapes(): void
    {
        $ctx = $this->context($this->account());
        $resources = ['greenhouses', 'seasons', 'planting-groups', 'varieties'];
        foreach (['materials', 'units'] as $resource) {
            $this->createMaster($resource, ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Sintetis', 'dimension' => 'mass']);
            $resources[] = $resource;
        }
        foreach (['grades', 'expense_categories'] as $resource) {
            $this->createMaster($resource, ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Sintetis']);
            $resources[] = str_replace('_', '-', $resource);
        }
        $this->createMaster('schedules', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'measurement', 'planned_at' => '2026-11-10T08:00:00+07:00', 'notes' => '']);
        $this->createMaster('targets', ['planting_group_id' => $ctx['group']['id'], 'activity_type' => 'measurement', 'parameter' => 'manual_ec', 'unit' => 'mS/cm',
            'effective_from' => '2026-11-01T00:00:00+07:00', 'effective_until' => null, 'target_value' => null, 'minimum' => '1', 'maximum' => '2', 'tolerance' => null]);
        array_push($resources, 'assignments', 'schedules', 'targets', 'users');
        $spec = $this->specification();
        $created = $this->postJson('/api/v2/users', $this->operation('users', [
            'greenhouse_id' => $ctx['gh']['id'], 'name' => 'Pekerja sintetis', 'email' => 'contract-worker@example.invalid',
            'role' => 'worker', 'password' => 'contract-fixture-password',
        ]))->assertCreated()->json();
        $this->assertShape($created, $spec['components']['schemas']['AccountReceipt'], $spec);
        $this->assertArrayNotHasKey('password', $created['data']);
        foreach ($resources as $resource) {
            $route = '/'.$resource;
            $body = $this->getJson('/api/v2'.$route.'?greenhouse_id='.$ctx['gh']['id'])->assertOk()->json();
            $schema = $spec['paths'][$route]['get']['responses']['200']['content']['application/json']['schema'];
            $this->assertShape($body, $schema, $spec);
            $this->assertNotEmpty($body['data'], $resource);
        }
    }

    public function test_farm_season_responses_match_published_shapes(): void
    {
        $spec = $this->specification();
        $this->asUser($this->account());
        $a = $this->createMaster('greenhouses', ['name' => 'GH Kontrak A']);
        $b = $this->createMaster('greenhouses', ['name' => 'GH Kontrak B']);
        $created = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Kontrak', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$a['id'], $b['id']]]))->assertCreated()->json();
        $this->assertShape($created, $spec['components']['schemas']['FarmSeasonReceipt'], $spec);
        $id = $created['data']['id'];
        $this->assertShape($this->getJson('/api/v2/farm-seasons')->assertOk()->json(), $spec['components']['schemas']['FarmSeasonList'], $spec);
        $this->assertShape($this->getJson('/api/v2/farm-seasons/'.$id)->assertOk()->json(), $spec['components']['schemas']['FarmSeasonOne'], $spec);
        $removed = $this->postJson('/api/v2/farm-seasons/'.$id.'/members/'.$b['id'].'/remove', $this->operation('farm_season', [], 'remove_member', $id, 1))->assertOk()->json();
        $this->assertArrayHasKey('removed_greenhouse_id', $removed['data']);
        $this->assertShape($removed, $spec['components']['schemas']['FarmSeasonReceipt'], $spec);
        $closed = $this->postJson('/api/v2/farm-seasons/'.$id.'/close', $this->operation('farm_season', ['notes' => null], 'close', $id, $removed['data']['version']))->assertOk()->json();
        $this->assertArrayHasKey('close_notes', $closed['data']);
        $this->assertShape($closed, $spec['components']['schemas']['FarmSeasonReceipt'], $spec);
    }

    public function test_cross_greenhouse_sale_matches_published_shape(): void
    {
        $spec = $this->specification();
        $this->asUser($this->account());
        $groups = [];
        foreach (['GH Kontrak A', 'GH Kontrak B'] as $name) {
            $groups[] = $this->createMaster('greenhouses', ['name' => $name]);
        }
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Kontrak', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => array_column($groups, 'id')]))->assertCreated()->json('data');
        $lines = [];
        foreach ($farm['members'] as $member) {
            $variety = $this->createMaster('varieties', ['greenhouse_id' => $member['greenhouse_id'], 'name' => 'Golden']);
            $group = $this->createMaster('planting_groups', ['season_id' => $member['season_id'], 'variety_id' => $variety['id'],
                'name' => 'Golden', 'population' => 100, 'sowing_date' => '2026-10-21', 'transplant_date' => '2026-10-25']);
            $item = (string) Str::uuid();
            $this->postJson('/api/v2/harvests', $this->operation('harvest', ['planting_group_id' => $group['id'], 'occurred_at' => '2026-11-20T12:00:00+07:00', 'notes' => '',
                'items' => [['id' => $item, 'quality' => 'saleable', 'fruit_count' => null, 'weight_kg' => '5']]]))->assertCreated();
            $lines[] = ['id' => (string) Str::uuid(), 'planting_group_id' => $group['id'],
                'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
                'quantity_kg' => '1', 'fruit_count' => null, 'price_per_kg' => '30000', 'buyer_grade' => null];
        }
        $created = $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $farm['id'], 'paid_at' => '2026-11-21T10:00:00+07:00',
            'payment_status' => 'paid', 'customer_type' => 'retail', 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines]))->assertCreated()->json();
        $this->assertNull($created['data']['greenhouse_id']);
        $this->assertShape($created, $spec['components']['schemas']['SaleReceipt'], $spec);
        $this->assertShape($this->getJson('/api/v2/sales?farm_season_id='.$farm['id'])->assertOk()->json(),
            $spec['paths']['/sales']['get']['responses']['200']['content']['application/json']['schema'], $spec);

        // Musim kebun reports: the live shapes of the Fase 2 routes and response variants.
        $schemas = $spec['components']['schemas'];
        $overview = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farm['id'])->assertOk()->json();
        $this->assertShape($overview, $schemas['FarmSeasonOverviewReport'], $spec);
        $this->assertNotNull($overview['data']['selected']);
        $this->assertShape($this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json(), $schemas['FarmSeasonOverviewReport'], $spec);
        $this->assertShape($this->getJson('/api/v2/reports/season-overview?sequence=1')->assertOk()->json(), $schemas['SeasonOverviewReport'], $spec);
        $anyOf = $spec['paths']['/reports/season-overview']['get']['responses']['200']['content']['application/json']['schema']['anyOf'];
        $this->assertSame(['#/components/schemas/SeasonOverviewReport', '#/components/schemas/FarmSeasonOverviewReport'], array_column($anyOf, '$ref'));
        $this->assertShape($this->getJson('/api/v2/farm-seasons/'.$farm['id'].'/harvest-summary')->assertOk()->json(), $schemas['FarmSeasonHarvestSummaryOne'], $spec);
        $this->assertShape($this->getJson('/api/v2/farm-seasons/'.$farm['id'].'/close-check')->assertOk()->json(), $schemas['FarmSeasonCloseCheckOne'], $spec);
        $this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $farm['id'], $farm['version']))->assertOk();
        $list = $this->getJson('/api/v2/farm-seasons/'.$farm['id'].'/archives')->assertOk()->json();
        $this->assertShape($list, $schemas['FarmSeasonArchiveList'], $spec);
        $this->assertCount(1, $list['data']);
        $archive = $this->getJson('/api/v2/farm-season-archives/'.$list['data'][0]['id'])->assertOk()->json();
        $this->assertShape($archive, $schemas['FarmSeasonArchiveOne'], $spec);
        $this->assertNotEmpty($archive['data']['snapshot']['sales']);
        $xlsx = $this->get('/api/v2/farm-season-archives/'.$list['data'][0]['id'].'/xlsx')->assertOk();
        $this->assertSame('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', $xlsx->headers->get('Content-Type'));
        $this->assertSame(hash('sha256', $xlsx->getContent()), $xlsx->headers->get('X-Content-SHA256'));
        $this->assertArrayHasKey('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            $spec['paths']['/farm-season-archives/{id}/xlsx']['get']['responses']['200']['content']);
    }

    public function test_delete_and_customer_responses_match_published_shapes(): void
    {
        $spec = $this->specification();
        $this->asUser($this->account());
        $gh = $this->createMaster('greenhouses', ['name' => 'GH Kontrak']);
        $material = $this->createMaster('materials', ['greenhouse_id' => $gh['id'], 'name' => 'Bahan kontrak', 'dimension' => 'mass']);
        $deleted = $this->postJson('/api/v2/materials/'.$material['id'].'/delete', $this->operation('materials', [], 'delete', $material['id'], 1))->assertOk()->json();
        $this->assertShape($deleted, $spec['components']['schemas']['DeleteReceipt'], $spec);

        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Kontrak', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => [$gh['id']]]))->assertCreated()->json('data');
        $this->patchJson('/api/v2/greenhouses/'.$gh['id'], $this->operation('greenhouses', ['name' => 'GH Kontrak', 'active' => false, 'reason' => null],
            'update', $gh['id'], (int) DB::table('greenhouses')->where('id', $gh['id'])->value('version')))->assertOk();
        $refused = $this->postJson('/api/v2/greenhouses/'.$gh['id'].'/delete', $this->operation('greenhouses', [], 'delete', $gh['id'],
            (int) DB::table('greenhouses')->where('id', $gh['id'])->value('version')))->assertConflict()->json();
        $this->assertShape($refused, $spec['components']['schemas']['Error'], $spec);
        $kindCount = $spec['components']['schemas']['Error']['properties']['reasons']['items']['oneOf'][2];
        foreach ($refused['reasons'] as $reason) {
            $this->assertShape($reason, $kindCount, $spec);
        }
        $this->assertShape($this->postJson('/api/v2/farm-seasons/'.$farm['id'].'/delete', $this->operation('farm_season', [], 'delete', $farm['id'], $farm['version']))
            ->assertOk()->json(), $spec['components']['schemas']['DeleteReceipt'], $spec);

        $this->postJson('/api/v2/customers/import', ['dry_run' => false, 'type' => 'consumer', 'rows' => [['row' => 2, 'name' => 'Pembeli kontrak', 'whatsapp' => null]]])->assertOk();
        $page = $this->getJson('/api/v2/customers?include_inactive=1')->assertOk()->json();
        $this->assertShape($page, $spec['components']['schemas']['CustomerPage'], $spec);
        $customer = $page['data'][0];
        $updated = $this->patchJson('/api/v2/customers/'.$customer['id'], $this->operation('customer', ['name' => 'Pembeli kontrak', 'whatsapp' => null,
            'type' => 'consumer', 'record_state' => 'cancelled'], 'update', $customer['id'], $customer['version']))->assertOk()->json();
        $this->assertShape($updated, $spec['components']['schemas']['CustomerReceipt'], $spec);
    }

    public function test_farm_feasibility_response_matches_published_shape(): void
    {
        $spec = $this->specification();
        $this->asUser($this->account());
        $schema = fn () => $spec['paths']['/reports/farm-feasibility']['get']['responses']['200']['content']['application/json']['schema'];
        $empty = $this->getJson('/api/v2/reports/farm-feasibility')->assertOk()->json();
        $this->assertFalse($empty['data']['has_data']);
        $this->assertShape($empty, $schema(), $spec);
        $gh = $this->createMaster('greenhouses', ['name' => 'GH Kontrak']);
        $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Kontrak', 'start_date' => '2025-02-01', 'notes' => null, 'greenhouse_ids' => [$gh['id']]]))->assertCreated();
        $this->postJson('/api/v2/assets', $this->operation('asset', ['greenhouse_id' => $gh['id'], 'name' => 'Pompa kontrak', 'cost' => '1000000',
            'residual' => '0', 'life_years' => 5, 'paid_at' => '2025-03-01T08:00:00+07:00', 'notes' => '']))->assertCreated();
        // One past year (incomplete cost sheet, so a reason) and one projected year.
        $full = $this->getJson('/api/v2/reports/farm-feasibility?base_date=2025-01-01&horizon_years=2&rate_percent=6&projection=5000000')->assertOk()->json();
        $this->assertNotEmpty($full['data']['initial']['assets']);
        $this->assertNotEmpty($full['data']['years'][0]['farm_seasons']);
        $this->assertNotEmpty($full['data']['years'][0]['reasons']);
        $this->assertShape($full, $schema(), $spec);
    }

    private function assertShape(mixed $value, array $schema, array $spec): void
    {
        if (isset($schema['$ref'])) {
            $name = basename($schema['$ref']);
            $this->assertShape($value, $spec['components']['schemas'][$name], $spec);
            return;
        }
        if (isset($schema['anyOf'])) {
            if ($value === null) {
                $this->assertContains(['type' => 'null'], $schema['anyOf']);
                return;
            }
            $this->assertShape($value, $schema['anyOf'][0], $spec);
            return;
        }
        if (isset($schema['enum'])) {
            $this->assertContains($value, $schema['enum']);
        }
        if (array_key_exists('const', $schema)) {
            $this->assertSame($schema['const'], $value);
        }
        if (($schema['type'] ?? null) === 'object') {
            $this->assertIsArray($value);
            foreach ($schema['required'] ?? [] as $key) {
                $this->assertArrayHasKey($key, $value);
            }
            foreach ($value as $key => $item) {
                if (($schema['additionalProperties'] ?? null) === true && ! isset($schema['properties'][$key])) {
                    continue;
                }
                $this->assertArrayHasKey($key, $schema['properties']);
                $this->assertShape($item, $schema['properties'][$key], $spec);
            }
        } elseif (($schema['type'] ?? null) === 'array') {
            $this->assertIsArray($value);
            foreach ($value as $item) {
                $this->assertShape($item, $schema['items'], $spec);
            }
        } elseif (($schema['type'] ?? null) === 'integer') {
            $this->assertIsInt($value);
        } elseif (($schema['type'] ?? null) === 'boolean') {
            $this->assertIsBool($value);
        } elseif (($schema['type'] ?? null) === 'string') {
            $this->assertIsString($value);
            if (isset($schema['pattern'])) {
                $this->assertMatchesRegularExpression('~'.$schema['pattern'].'~', $value);
            }
        }
    }
}
