<?php

namespace Tests\Feature;

use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\FinanceTestCase;
use ZipArchive;

/** Musim kebun Fase 2: Keuangan, Excel and harvest summary per farm season. */
class FarmSeasonReportTest extends FinanceTestCase
{
    private string $farmId;

    /** @var array<string, array{gh: string, season: string}> */
    private array $gh = [];

    /** @var array<string, array{group: string, items: array<string, string>}> keyed "gh1:Golden" */
    private array $groups = [];

    private array $temp = [];

    protected function tearDown(): void
    {
        foreach ($this->temp as $file) {
            @unlink($file);
        }
        parent::tearDown();
    }

    /** Farm season "Musim Akhir 2026" with the given greenhouses (gh1, gh2, ...). */
    private function fixture(int $greenhouses = 2): void
    {
        $this->asUser($this->account());
        $ids = [];
        for ($n = 1; $n <= $greenhouses; $n++) {
            $ids['gh'.$n] = $this->createMaster('greenhouses', ['name' => 'GH '.$n])['id'];
        }
        $farm = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Akhir 2026', 'start_date' => '2026-10-20', 'notes' => null, 'greenhouse_ids' => array_values($ids)]))->assertCreated()->json('data');
        $this->farmId = $farm['id'];
        $seasons = array_column($farm['members'], 'season_id', 'greenhouse_id');
        foreach ($ids as $key => $id) {
            $this->gh[$key] = ['gh' => $id, 'season' => $seasons[$id]];
        }
    }

    /** One group of the variety in the greenhouse with one harvest of the given [quality, kg, fruit] rows. */
    private function harvest(string $key, string $variety, array $rows, string $sowing = '2026-10-21'): string
    {
        $name = $key.':'.$variety;
        if (! isset($this->groups[$name])) {
            $varietyId = $this->createMaster('varieties', ['greenhouse_id' => $this->gh[$key]['gh'], 'name' => $variety])['id'];
            $group = $this->createMaster('planting_groups', ['season_id' => $this->gh[$key]['season'], 'variety_id' => $varietyId,
                'name' => $variety, 'population' => 100, 'sowing_date' => $sowing, 'transplant_date' => '2026-10-25']);
            $this->groups[$name] = ['group' => $group['id'], 'items' => []];
        }
        $items = [];
        foreach ($rows as [$quality, $kg, $fruit]) {
            $id = (string) Str::uuid();
            $items[] = ['id' => $id, 'quality' => $quality, 'fruit_count' => $fruit, 'weight_kg' => $kg];
            $this->groups[$name]['items'][$quality] ??= $id;
        }
        $op = $this->operation('harvest', ['planting_group_id' => $this->groups[$name]['group'], 'occurred_at' => '2026-11-20T12:00:00+07:00', 'notes' => '', 'items' => $items]);
        $this->postJson('/api/v2/harvests', $op)->assertCreated();

        return $op['entity_id'];
    }

    private function line(string $name, string $kg, string $price): array
    {
        $item = $this->groups[$name]['items']['saleable'];

        return ['id' => (string) Str::uuid(), 'planting_group_id' => $this->groups[$name]['group'], 'grade_id' => DB::table('harvest_items')->where('id', $item)->value('grade_id'),
            'quantity_kg' => $kg, 'fruit_count' => null, 'price_per_kg' => $price, 'buyer_grade' => null];
    }

    private function sell(array $lines, string $type = 'retail'): array
    {
        return $this->postJson('/api/v2/sales', $this->operation('sale', ['farm_season_id' => $this->farmId, 'paid_at' => '2026-11-20T10:00:00+07:00',
            'payment_status' => 'paid', 'customer_type' => $type, 'customer_name' => 'Toko Sari', 'notes' => '', 'lines' => $lines]))->assertCreated()->json('data');
    }

    /** Cross-GH sale Rp 450.000 (GH1 200.000, GH2 250.000) and a GH1 sale Rp 100.000. */
    private function sales(): void
    {
        $this->harvest('gh1', 'Golden', [['saleable', '20', null]]);
        $this->harvest('gh2', 'Golden', [['saleable', '20', null]]);
        $this->sell([$this->line('gh1:Golden', '10', '20000'), $this->line('gh2:Golden', '10', '25000')]);
        $this->sell([$this->line('gh1:Golden', '5', '20000')], 'consumer');
    }

    private function farmCosts(string $fc, string $vc): array
    {
        $sheet = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$this->farmId)->assertOk()->json('data.0');
        $seen = [];
        $lines = array_map(function ($line) use ($fc, $vc, &$seen) {
            $first = ! isset($seen[$line['cost_class']]);
            $seen[$line['cost_class']] = true;

            return ['id' => $line['id'], 'name' => $line['name'], 'cost_class' => $line['cost_class'], 'is_required' => $line['is_required'],
                'amount' => $first ? ($line['cost_class'] === 'FC' ? $fc : $vc) : '0.00'];
        }, $sheet['lines']);

        return $this->patchJson('/api/v2/season-cost-sheets/'.$sheet['id'],
            $this->operation('season_cost_sheet', ['lines' => $lines], 'update', $sheet['id'], $sheet['version']))->assertOk()->json('data');
    }

    /** @return array<string,string> entry name => xml */
    private function unzip(string $bytes): array
    {
        $path = tempnam(sys_get_temp_dir(), 'xlsx');
        $this->temp[] = $path;
        file_put_contents($path, $bytes);
        $zip = new ZipArchive;
        $this->assertTrue($zip->open($path) === true);
        $entries = [];
        for ($i = 0; $i < $zip->numFiles; $i++) {
            $entries[$zip->getNameIndex($i)] = $zip->getFromIndex($i);
        }
        $zip->close();

        return $entries;
    }

    public function test_overview_by_farm_season_matches_line_shares(): void
    {
        $this->fixture();
        $this->sales();

        $data = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertOk()->json('data');

        $selected = $data['selected'];
        $this->assertSame($this->farmId, $selected['farm_season_id']);
        $this->assertSame('Musim Akhir 2026', $selected['name']);
        $this->assertSame('2026-10-20', $selected['date_range']['from']);
        $this->assertTrue($selected['date_range']['running']);
        $this->assertSame('550000.00', $selected['sales']['amount']);
        $this->assertSame('25.000000', $selected['sales']['kg']);
        $this->assertSame(2, $selected['sales']['count']);
        $this->assertSame('450000.00', $selected['sales']['by_type']['retail']['amount']);
        $this->assertSame('100000.00', $selected['sales']['by_type']['consumer']['amount']);
        $byGh = array_column($selected['by_greenhouse'], null, 'name');
        $this->assertSame(['GH 1', 'GH 2'], array_keys($byGh));
        $this->assertSame('300000.00', $byGh['GH 1']['amount']);
        $this->assertSame('15.000000', $byGh['GH 1']['kg']);
        $this->assertSame(2, $byGh['GH 1']['count']);
        $this->assertSame('250000.00', $byGh['GH 2']['amount']);
        $this->assertSame(1, $byGh['GH 2']['count']);
        $this->assertTrue($byGh['GH 2']['active']);
        $this->assertSame($this->gh['gh2']['gh'], $byGh['GH 2']['greenhouse_id']);
        $this->assertSame('550000.00', $selected['weekly'][0]['amount']);
        $this->assertSame(['id', 'name', 'start_date', 'status', 'greenhouse_count', 'fc', 'vc', 'tc', 'sales_amount', 'sales_kg'], array_keys($data['farm_seasons'][0]));
        $this->assertSame('running', $data['farm_seasons'][0]['status']);
        $this->assertSame('550000.00', $data['farm_seasons'][0]['sales_amount']);
        $this->assertSame(2, $data['farm_seasons'][0]['greenhouse_count']);

        // view=farm selects the running farm season; an unknown one is 404 and workers stay out.
        $this->assertSame($this->farmId, $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data.selected.farm_season_id'));
        $this->getJson('/api/v2/reports/season-overview?farm_season_id='.Str::uuid())->assertNotFound();
        $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId.'&sequence=1')->assertStatus(422);
        $this->asUser($this->account('worker'))->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertForbidden();
    }

    /**
     * Owner ruling 1 Dec 2026: finance counts active greenhouses only. A cross-GH sale counts in full while one of its lines is in
     * an active member greenhouse; a sale with every line in inactive greenhouses is left out, as a one-GH sale of an inactive GH.
     */
    public function test_inactive_greenhouses_leave_farm_season_finance(): void
    {
        $this->fixture(3);
        $this->farmCosts('3000000.00', '5000000.00');
        $this->harvest('gh1', 'Golden', [['saleable', '20', null]]);
        $this->harvest('gh2', 'Golden', [['saleable', '20', null]]);
        $this->harvest('gh3', 'Golden', [['saleable', '20', null]]);
        // A: GH1 200.000 + GH2 250.000; B: GH2 125.000 + GH3 50.000; C: GH3 30.000 alone.
        $this->sell([$this->line('gh1:Golden', '10', '20000'), $this->line('gh2:Golden', '10', '25000')]);
        $this->sell([$this->line('gh2:Golden', '5', '25000'), $this->line('gh3:Golden', '5', '10000')]);
        $this->sell([$this->line('gh3:Golden', '3', '10000')], 'consumer');
        $overview = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertOk()->json('data');

        DB::table('greenhouses')->where('id', $this->gh['gh3']['gh'])->update(['active' => false]);
        $data = $overview();
        $selected = $data['selected'];
        $this->assertSame('625000.00', $selected['sales']['amount']);
        $this->assertSame(2, $selected['sales']['count']);
        $this->assertSame('0.00', $selected['sales']['by_type']['consumer']['amount']);
        $this->assertSame(['GH 1', 'GH 2'], array_column($selected['by_greenhouse'], 'name'));
        $this->assertSame(['200000.00', '375000.00'], array_column($selected['by_greenhouse'], 'amount'));
        $this->assertSame('6000000.00', $selected['cost_sheet']['farm']['tc']);
        $this->assertSame([2, '6000000.00', '625000.00'], [$data['farm_seasons'][0]['greenhouse_count'], $data['farm_seasons'][0]['tc'], $data['farm_seasons'][0]['sales_amount']]);
        $this->assertSame('625000.00', $this->getJson('/api/v2/farm-seasons/'.$this->farmId)->assertOk()->json('data.sales_amount'));

        DB::table('greenhouses')->where('id', $this->gh['gh2']['gh'])->update(['active' => false]);
        $selected = $overview()['selected'];
        $this->assertSame(['450000.00', 1], [$selected['sales']['amount'], $selected['sales']['count']]);
        $this->assertSame(['GH 1'], array_column($selected['by_greenhouse'], 'name'));
        $this->assertSame('200000.00', $selected['by_greenhouse'][0]['amount']);
        $this->assertSame('3000000.00', $selected['cost_sheet']['farm']['tc']);
        $this->assertSame(1, $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$this->farmId)->assertOk()->json('data.0.greenhouse_count'));
        $page = $this->getJson('/api/v2/farm-seasons/'.$this->farmId)->assertOk()->json('data');
        $this->assertSame(['GH 1', 'GH 2', 'GH 3'], array_column($page['members'], 'greenhouse_name'));
        $this->assertSame('450000.00', $page['sales_amount']);

        // The workbook lists the counted sale's two lines (each naming its greenhouse) and totals 450.000.
        $entries = $this->unzip($this->get('/api/v2/reports/season-export?farm_season_id='.$this->farmId.'&parts=summary,sales')->assertOk()->getContent());
        $sales = $entries['xl/worksheets/sheet2.xml'];
        $this->assertMatchesRegularExpression('/<c r="A5"[^>]*><is><t[^>]*>Total<\/t>/', $sales);
        $this->assertMatchesRegularExpression('/<c r="L5"[^>]*><v>450000<\/v>/', $sales);
        $this->assertStringContainsString('1 GH', $entries['xl/worksheets/sheet1.xml']);
    }

    /**
     * Owner ruling 3 Dec 2026 ("musim selesai utuh"): a closed farm season counts every member, active or not, so its Keuangan,
     * list row, farm season page, cost sheet, workbook and frozen copy agree and stay put when a greenhouse is turned off later.
     * A running farm season keeps the 1 Dec rule (active greenhouses only), also after a reopen.
     */
    public function test_closed_farm_season_keeps_every_member_in_finance(): void
    {
        $this->fixture(3);
        $this->farmCosts('3000000.00', '5000000.00');
        $this->harvest('gh1', 'Golden', [['saleable', '20', null]]);
        $this->harvest('gh2', 'Golden', [['saleable', '20', null]]);
        $this->harvest('gh3', 'Golden', [['saleable', '20', null]]);
        $this->sell([$this->line('gh1:Golden', '10', '20000'), $this->line('gh2:Golden', '10', '25000')]);
        $this->sell([$this->line('gh2:Golden', '5', '25000'), $this->line('gh3:Golden', '5', '10000')]);
        $this->sell([$this->line('gh3:Golden', '3', '10000')], 'consumer');
        DB::table('greenhouses')->where('id', $this->gh['gh3']['gh'])->update(['active' => false]);
        $overview = fn () => $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertOk()->json('data');
        $this->assertSame('625000.00', $overview()['selected']['sales']['amount']);

        $farm = DB::table('farm_seasons')->where('id', $this->farmId)->first();
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/close', $this->operation('farm_season', ['notes' => null], 'close', $this->farmId, (int) $farm->version))->assertOk();
        $whole = function (array $finance) {
            $this->assertSame(['655000.00', 3], [$finance['sales']['amount'], $finance['sales']['count']]);
            $this->assertSame('30000.00', $finance['sales']['by_type']['consumer']['amount']);
            $this->assertSame(['GH 1', 'GH 2', 'GH 3'], array_column($finance['by_greenhouse'], 'name'));
            $this->assertSame(['200000.00', '375000.00', '80000.00'], array_column($finance['by_greenhouse'], 'amount'));
            $this->assertSame('9000000.00', $finance['cost_sheet']['farm']['tc']);
        };
        $snapshot = json_decode(DB::table('farm_season_archives')->where('farm_season_id', $this->farmId)->value('snapshot'), true);
        $whole($snapshot['finance']);
        $this->assertSame([true, true, false], array_column($snapshot['finance']['by_greenhouse'], 'active'));
        $this->assertCount(5, $snapshot['sales']);
        $this->assertCount(3, $snapshot['harvest']['greenhouses']);

        // Turning another greenhouse off after the close changes nothing in the closed season.
        DB::table('greenhouses')->where('id', $this->gh['gh2']['gh'])->update(['active' => false]);
        $data = $overview();
        $whole($data['selected']);
        // `active` is the greenhouse's state today; it labels the row and no longer decides whether a closed season counts it.
        $this->assertSame([true, false, false], array_column($data['selected']['by_greenhouse'], 'active'));
        $this->assertSame([3, '9000000.00', '655000.00'], [$data['farm_seasons'][0]['greenhouse_count'], $data['farm_seasons'][0]['tc'], $data['farm_seasons'][0]['sales_amount']]);
        $this->assertSame('655000.00', $this->getJson('/api/v2/farm-seasons/'.$this->farmId)->assertOk()->json('data.sales_amount'));
        $this->assertSame(3, $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$this->farmId)->assertOk()->json('data.0.greenhouse_count'));
        $entries = $this->unzip($this->get('/api/v2/reports/season-export?farm_season_id='.$this->farmId.'&parts=summary,sales')->assertOk()->getContent());
        $this->assertMatchesRegularExpression('/<c r="L8"[^>]*><v>655000<\/v>/', $entries['xl/worksheets/sheet2.xml']);
        $this->assertStringContainsString('3 GH', $entries['xl/worksheets/sheet1.xml']);

        // Reopened, the farm season runs again under the 1 Dec rule: only GH 1 is active, so only sale A (450.000) counts.
        $farm = DB::table('farm_seasons')->where('id', $this->farmId)->first();
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/reopen', $this->operation('farm_season', [], 'reopen', $this->farmId, (int) $farm->version))->assertOk();
        $selected = $overview()['selected'];
        $this->assertSame(['450000.00', 1], [$selected['sales']['amount'], $selected['sales']['count']]);
        $this->assertSame(['GH 1'], array_column($selected['by_greenhouse'], 'name'));
        $this->assertSame('3000000.00', $selected['cost_sheet']['farm']['tc']);
    }

    public function test_view_farm_prefers_latest_running_then_latest_closed(): void
    {
        $this->fixture(1);
        $gh2 = $this->createMaster('greenhouses', ['name' => 'GH 2']);
        $later = $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Awal 2027', 'start_date' => '2027-01-05', 'notes' => null, 'greenhouse_ids' => [$gh2['id']]]))->assertCreated()->json('data');

        $this->assertSame($later['id'], $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data.selected.farm_season_id'));

        $this->postJson('/api/v2/farm-seasons/'.$later['id'].'/close', $this->operation('farm_season', ['notes' => null], 'close', $later['id'], $later['version']))->assertOk();
        $data = $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data');
        $this->assertSame($this->farmId, $data['selected']['farm_season_id']);
        $this->assertSame(['closed', 'running'], array_column($data['farm_seasons'], 'status'));

        $farm = DB::table('farm_seasons')->where('id', $this->farmId)->first();
        $this->postJson('/api/v2/farm-seasons/'.$this->farmId.'/close', $this->operation('farm_season', ['notes' => null], 'close', $this->farmId, (int) $farm->version))->assertOk();
        $closed = $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data.selected');
        $this->assertSame($later['id'], $closed['farm_season_id']);
        $this->assertFalse($closed['date_range']['running']);
    }

    /**
     * Revisi pengguna 11 Des 2026: the sheet gives FC per greenhouse (times the members); VC is each greenhouse's own VC
     * spend, so TC differs per greenhouse. Sheet VC lines and FC spend do not count.
     */
    public function test_tc_is_sheet_fc_times_members_plus_each_greenhouse_vc_spend(): void
    {
        $this->fixture(3);
        $sheet = $this->farmCosts('3000000.00', '5000000.00');
        $line = fn (string $name) => collect($sheet['lines'])->firstWhere('name', $name)['id'];
        $paid = CarbonImmutable::now('Asia/Jakarta')->format('Y-m-d').'T10:00:00+07:00';
        $spend = fn (array $payload) => $this->postJson('/api/v2/expenses', $this->operation('expense',
            ['paid_at' => $paid, 'notes' => '', ...$payload]))->assertCreated();
        $spend(['greenhouse_id' => $this->gh['gh1']['gh'], 'cost_line_id' => $line('Benih'), 'amount' => '400000']);
        $spend(['greenhouse_id' => $this->gh['gh1']['gh'], 'cost_line_id' => $line('Nutrisi AB Mix'), 'amount' => '150000']);
        $spend(['greenhouse_id' => $this->gh['gh2']['gh'], 'cost_line_name' => 'Polybag', 'cost_class' => 'VC', 'amount' => '100000']);
        $spend(['greenhouse_id' => $this->gh['gh3']['gh'], 'cost_line_id' => $line('Tenaga kerja'), 'amount' => '50000']);

        $data = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertOk()->json('data');
        $costs = $data['selected']['cost_sheet'];

        $this->assertSame(['fc' => '3000000.00', 'vc' => null, 'tc' => null], $costs['per_greenhouse']);
        $this->assertSame(['FC'], array_values(array_unique(array_column($costs['lines'], 'cost_class'))));
        $this->assertSame([['GH 1', '550000.00', '3550000.00'], ['GH 2', '100000.00', '3100000.00'], ['GH 3', '0.00', '3000000.00']],
            array_map(fn ($g) => [$g['name'], $g['vc'], $g['tc']], $costs['greenhouses']));
        $this->assertSame(['fc' => '9000000.00', 'vc' => '650000.00', 'tc' => '9650000.00'], $costs['farm']);
        $this->assertSame('9650000.00', $data['farm_seasons'][0]['tc']);
        $this->assertSame(3, $data['farm_seasons'][0]['greenhouse_count']);
        $this->assertSame(['id', 'version', 'vc_basis', 'lines', 'per_greenhouse', 'greenhouses', 'farm'], array_keys($costs));
        // The sheet itself keeps its own totals, so report source hashes and audit rows do not move.
        $this->assertSame('8000000.00', $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$this->farmId)->assertOk()->json('data.0.totals.TC'));
    }

    public function test_old_sequence_overview_unchanged(): void
    {
        $this->context($this->account());

        $data = $this->getJson('/api/v2/reports/season-overview?sequence=1')->assertOk()->json('data');

        $this->assertSame(['sequences', 'selected'], array_keys($data));
        $this->assertSame(1, $data['selected']['sequence']);
        $this->assertSame(1, $data['sequences'][0]['sequence']);
        $this->assertArrayNotHasKey('farm_season_id', $data['selected']);
        $this->assertSame(['sequences', 'selected'], array_keys($this->getJson('/api/v2/reports/season-overview')->assertOk()->json('data')));
    }

    public function test_view_farm_without_farm_seasons_selects_nothing(): void
    {
        $this->asUser($this->account());

        $this->assertSame(['farm_seasons' => [], 'selected' => null], $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data'));
        $this->assertSame(0, DB::table('season_cost_sheets')->count());
    }

    public function test_overview_reads_do_not_switch_the_sheet_of_shared_season_numbers(): void
    {
        $manager = $this->account();
        $a = $this->context($manager);
        $b = $this->context($manager);
        $farms = DB::table('farm_seasons')->orderBy('name')->pluck('id', 'name')->all();
        $this->assertSame(['Musim sintetis', 'Musim sintetis (2)'], array_keys($farms));
        $this->assertSame([1, 1], DB::table('seasons')->orderBy('created_at')->pluck('sequence')->map(fn ($n) => (int) $n)->all());
        $filled = $this->standardCosts('7581100.00', '3430000.00');
        $preview = fn (array $ctx) => $this->postJson('/api/v2/season-reports/preview', ['season_id' => $ctx['season']['id'],
            'coverage' => ['costs' => 'complete', 'sales' => 'complete'], 'known_pending_count' => 0, 'requested_state' => 'provisional',
            'review_note' => 'Tinjauan sintetis'])->assertOk()->json();
        $before = [$preview($a)['cost_sheet']['id'], $preview($b)['cost_sheet']['id']];
        $this->assertSame([$filled['id'], $filled['id']], $before);

        // The list is read-only: only the selected farm season ensures (and here links) its sheet.
        $overview = $this->getJson('/api/v2/reports/season-overview?view=farm')->assertOk()->json('data');
        $this->assertSame($farms['Musim sintetis'], $overview['selected']['farm_season_id']);
        $this->assertSame($filled['id'], $overview['selected']['cost_sheet']['id']);
        // Revisi 11 Des 2026: farm-season Keuangan takes FC from the sheet and VC from spend (none here).
        $this->assertSame('7581100.00', $overview['farm_seasons'][0]['tc']);
        $this->assertNull($overview['farm_seasons'][1]['tc']);
        $this->assertSame(1, DB::table('season_cost_sheets')->count());
        $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farms['Musim sintetis'])->assertOk();

        $sheet = $this->getJson('/api/v2/season-cost-sheets?sequence=1')->assertOk()->json('data.0');
        $this->assertSame($filled['id'], $sheet['id']);
        $this->assertSame('11011100.00', $sheet['totals']['TC']);
        $this->assertSame($before, [$preview($a)['cost_sheet']['id'], $preview($b)['cost_sheet']['id']]);
        $totals = fn (array $p) => [$p['metrics']['FC']['value'], $p['metrics']['VC']['value'], $p['metrics']['TC']['value']];
        $valuesBefore = $totals($preview($b));

        // Selecting the second farm season on number 1 gives it its own sheet: a copy of sheet 1, so the totals do not move.
        // It starts a day before the first, so a copy of the previous farm season's sheet would be the blank lines instead.
        $first = DB::table('farm_seasons')->where('id', $farms['Musim sintetis'])->value('start_date');
        DB::table('farm_seasons')->where('id', $farms['Musim sintetis (2)'])->update(['start_date' => CarbonImmutable::parse($first)->subDay()->toDateString()]);
        $second = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$farms['Musim sintetis (2)'])->assertOk()->json('data.selected.cost_sheet');
        $this->assertNotSame($filled['id'], $second['id']);
        $this->assertSame($overview['selected']['cost_sheet']['lines'], $second['lines']);
        $after = $preview($b);
        $this->assertSame($second['id'], $after['cost_sheet']['id']);
        $this->assertSame($valuesBefore, $totals($after));
        $this->assertSame(['7581100.00', '3430000.00', '11011100.00'], $valuesBefore);
        $this->assertSame($filled['id'], $preview($a)['cost_sheet']['id']);
        $this->assertSame($filled['id'], $this->getJson('/api/v2/season-cost-sheets?sequence=1')->assertOk()->json('data.0.id'));
    }

    public function test_new_farm_season_sheet_copies_the_previous_farm_season_by_start_date(): void
    {
        // QA 10 Dec 2026 (P1-2): a farm season made in the app copied "sheet 1" of another farm season without saying so.
        $this->fixture(1);
        $this->farmCosts('3000000.00', '5000000.00');
        $first = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$this->farmId)->assertOk()->json('data.0');
        $make = function (string $name, string $start) {
            $gh = $this->createMaster('greenhouses', ['name' => 'GH '.$name]);

            return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
                ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => [$gh['id']]]))->assertCreated()->json('data');
        };
        $later = $make('Musim Awal 2027', '2027-01-05');
        $earliest = $make('Musim Awal 2026', '2026-01-05');

        $copy = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$later['id'])->assertOk()->json('data.0');
        $this->assertNotSame($first['id'], $copy['id']);
        $amounts = fn (array $sheet) => array_map(fn ($line) => [$line['name'], $line['cost_class'], $line['amount']], $sheet['lines']);
        $this->assertSame($amounts($first), $amounts($copy));
        $this->assertSame(['farm_season_id' => $this->farmId, 'name' => 'Musim Akhir 2026'], $copy['copied_from']);
        $overview = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$later['id'])->assertOk()->json('data.selected.cost_sheet');
        $this->assertSame($copy['copied_from'], $overview['copied_from']);

        // Nothing starts before it: the seven required lines, blank, not sheet 1 of the numbered list.
        $blank = $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$earliest['id'])->assertOk()->json('data.0');
        $this->assertNull($blank['sequence']);
        $this->assertCount(7, $blank['lines']);
        $this->assertSame([null], array_values(array_unique(array_column($blank['lines'], 'amount'))));
        $this->assertArrayNotHasKey('copied_from', $blank);

        // Saved by the manager, the sheet is theirs: the note goes away. The first farm season's own sheet never had one.
        $this->patchJson('/api/v2/season-cost-sheets/'.$copy['id'], $this->operation('season_cost_sheet', ['lines' => array_map(
            fn ($line) => array_intersect_key($line, array_flip(['id', 'name', 'cost_class', 'amount', 'is_required'])), $copy['lines'])],
            'update', $copy['id'], $copy['version']))->assertOk();
        $this->assertArrayNotHasKey('copied_from', $this->getJson('/api/v2/season-cost-sheets?farm_season_id='.$later['id'])->assertOk()->json('data.0'));
        $this->assertArrayNotHasKey('copied_from', $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$later['id'])->assertOk()->json('data.selected.cost_sheet'));
        $this->assertArrayNotHasKey('copied_from', $first);
        // The old per-greenhouse report of the new season reads the same sheet as Keuangan, not sheet 1.
        $preview = $this->postJson('/api/v2/season-reports/preview', ['season_id' => $later['members'][0]['season_id'],
            'coverage' => ['costs' => 'complete', 'sales' => 'complete'], 'known_pending_count' => 0, 'requested_state' => 'provisional',
            'review_note' => 'Tinjauan sintetis'])->assertOk()->json();
        $this->assertSame($copy['id'], $preview['cost_sheet']['id']);
    }

    public function test_farm_season_sheet_is_numbered_sheet_when_it_did_not_exist(): void
    {
        $this->fixture(1);
        $this->assertSame(0, DB::table('season_cost_sheets')->count());

        $selected = $this->getJson('/api/v2/reports/season-overview?farm_season_id='.$this->farmId)->assertOk()->json('data.selected');

        $sheet = $this->getJson('/api/v2/season-cost-sheets?sequence=1')->assertOk()->json('data.0');
        $this->assertSame($sheet['id'], $selected['cost_sheet']['id']);
        $this->assertSame($this->farmId, $sheet['farm_season_id']);
        $this->assertSame(1, DB::table('season_cost_sheets')->count());
    }

    public function test_export_by_farm_season_names_the_season(): void
    {
        $this->fixture();
        $this->sales();

        $response = $this->get('/api/v2/reports/season-export?farm_season_id='.$this->farmId.'&parts=summary,costs,sales');

        $response->assertOk();
        $this->assertMatchesRegularExpression('/^attachment; filename="inofarm-keuangan-musim-akhir-2026-\d{8}\.xlsx"$/', $response->headers->get('Content-Disposition'));
        $this->assertSame(hash('sha256', $response->getContent()), $response->headers->get('X-Content-SHA256'));
        $entries = $this->unzip($response->getContent());
        $sales = $entries['xl/worksheets/sheet3.xml'];
        $this->assertStringContainsString('Musim Akhir 2026 · diunduh', $sales);
        // Row 1 is the title, row 2 the header; the first sale line is row 3.
        $this->assertMatchesRegularExpression('/<c r="A3"[^>]*><is><t[^>]*>Musim Akhir 2026<\/t>/', $sales);
        // Each line names its own greenhouse, also inside the cross-GH sale (two GH 1 lines, one GH 2 line).
        $this->assertSame(2, preg_match_all('/<c r="C[345]"[^>]*><is><t[^>]*>GH 1<\/t>/', $sales));
        $this->assertSame(1, preg_match_all('/<c r="C[345]"[^>]*><is><t[^>]*>GH 2<\/t>/', $sales));
        $this->assertMatchesRegularExpression('/<c r="A6"[^>]*><is><t[^>]*>Total<\/t>/', $sales);
        $this->assertMatchesRegularExpression('/<c r="L6"[^>]*><v>550000<\/v>/', $sales);
        $summary = $entries['xl/worksheets/sheet1.xml'];
        $this->assertMatchesRegularExpression('/<c r="A3"[^>]*><is><t[^>]*>Musim Akhir 2026<\/t>/', $summary);
        $this->assertMatchesRegularExpression('/<c r="F3"[^>]*><v>300000<\/v>/', $summary);
        $this->assertMatchesRegularExpression('/<c r="F4"[^>]*><v>250000<\/v>/', $summary);
        $this->assertStringContainsString('2 GH', $summary);
        $this->assertMatchesRegularExpression('/<c r="A3"[^>]*><is><t[^>]*>Musim Akhir 2026<\/t>/', $entries['xl/worksheets/sheet2.xml']);

        $this->get('/api/v2/reports/season-export?farm_season_id='.Str::uuid().'&parts=summary')->assertNotFound();
        $this->get('/api/v2/reports/season-export?farm_season_id=x&parts=summary')->assertStatus(422);
        $this->get('/api/v2/reports/season-export?farm_season_id='.$this->farmId.'&sequence=1&parts=summary')->assertStatus(422);
    }

    public function test_export_needs_sequence_or_farm_season(): void
    {
        $this->fixture(1);

        $this->get('/api/v2/reports/season-export?parts=summary')->assertStatus(422);
        $this->get('/api/v2/reports/season-export?farm_season_id=&sequence=&parts=summary')->assertStatus(422);
    }

    public function test_export_all_farm_seasons_oldest_first(): void
    {
        $this->fixture(1);
        $gh2 = $this->createMaster('greenhouses', ['name' => 'GH 2']);
        $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
            ['name' => 'Musim Awal 2026!', 'start_date' => '2026-01-05', 'notes' => null, 'greenhouse_ids' => [$gh2['id']]]))->assertCreated();

        $response = $this->get('/api/v2/reports/season-export?farm_season_id=all&parts=summary');

        $response->assertOk();
        $this->assertMatchesRegularExpression('/filename="inofarm-keuangan-semua-musim-\d{8}\.xlsx"/', $response->headers->get('Content-Disposition'));
        $sheet = $this->unzip($response->getContent())['xl/worksheets/sheet1.xml'];
        $this->assertStringContainsString('Semua musim · diunduh', $sheet);
        $this->assertMatchesRegularExpression('/<c r="A3"[^>]*><is><t[^>]*>Musim Awal 2026!<\/t>/', $sheet);
        $this->assertMatchesRegularExpression('/<c r="A5"[^>]*><is><t[^>]*>Musim Akhir 2026<\/t>/', $sheet);
    }

    public function test_harvest_summary_splits_quality_per_greenhouse_and_variety(): void
    {
        $this->fixture();
        $this->harvest('gh1', 'Golden', [['saleable', '9.5', 20], ['defective', '0.7', 2]]);
        $this->harvest('gh1', 'Inthanon', [['saleable', '7.5', null], ['defective', '0.7', null]], '2026-10-23');
        $this->harvest('gh2', 'Golden', [['saleable', '3', null]]);
        $cancelled = $this->harvest('gh2', 'Golden', [['saleable', '50', 100]]);
        $this->postJson('/api/v2/harvests/'.$cancelled.'/cancel', $this->operation('harvest', ['reason' => 'Salah catat'], 'cancel', $cancelled, 1))->assertOk();
        $this->sell([$this->line('gh1:Golden', '4', '30000'), $this->line('gh2:Golden', '1', '30000')]);

        $data = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertOk()->json('data');

        $this->assertSame(['saleable_kg' => '20.000000', 'defective_kg' => '1.400000', 'unknown_kg' => '0.000000', 'fruit_count' => 22], $data['totals']);
        [$gh1, $gh2] = $data['greenhouses'];
        $this->assertSame($this->gh['gh1']['gh'], $gh1['greenhouse_id']);
        $this->assertSame('GH 1', $gh1['name']);
        $this->assertSame(['2026-10-21', '2026-10-23'], $gh1['sowing_dates']);
        $this->assertSame('open', $gh1['status']);
        $this->assertSame('17.000000', $gh1['saleable_kg']);
        $this->assertSame('1.400000', $gh1['defective_kg']);
        $this->assertSame('13.000000', $gh1['unsold_saleable_kg']);
        $this->assertSame('1.400000', $gh1['unsold_defective_kg']);
        $this->assertSame([
            ['name' => 'Golden', 'saleable_kg' => '9.500000', 'defective_kg' => '0.700000', 'unknown_kg' => '0.000000', 'fruit_count' => 22],
            ['name' => 'Inthanon', 'saleable_kg' => '7.500000', 'defective_kg' => '0.700000', 'unknown_kg' => '0.000000', 'fruit_count' => null],
        ], $gh1['varieties']);
        $this->assertSame('3.000000', $gh2['saleable_kg']);
        $this->assertSame('2.000000', $gh2['unsold_saleable_kg']);
        $this->assertSame('0.000000', $gh2['unsold_defective_kg']);
        $this->assertNull($gh2['varieties'][0]['fruit_count']);

        $this->getJson('/api/v2/farm-seasons/'.Str::uuid().'/harvest-summary')->assertNotFound();
        $this->asUser($this->account('worker'))->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertForbidden();
    }

    public function test_harvest_summary_counts_unclassified_rows_as_unknown(): void
    {
        $this->fixture(1);
        $this->harvest('gh1', 'Golden', [['saleable', '2', null]]);
        // A pre-20-Nov row with no quality falls back to its grade name; an unrelated grade stays unknown.
        $item = $this->groups['gh1:Golden']['items']['saleable'];
        DB::table('harvest_items')->where('id', $item)->update(['quality' => null]);
        $this->assertSame('2.000000', $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertOk()->json('data.totals.saleable_kg'));
        DB::table('harvest_items')->where('id', $item)->update(['grade_name' => 'Grade A']);

        $totals = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertOk()->json('data.totals');

        $this->assertSame(['saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '2.000000', 'fruit_count' => null], $totals);
    }

    /**
     * Fase 5 on the app database (2 Dec 2026): a greenhouse whose only harvest has no quality showed "Belum ada panen",
     * because unknown kg reached the season total but not the greenhouse row.
     */
    public function test_harvest_summary_keeps_unclassified_kg_on_its_greenhouse_and_variety(): void
    {
        $this->fixture(1);
        $this->harvest('gh1', 'Golden', [['saleable', '2', null]]);
        DB::table('harvest_items')->where('id', $this->groups['gh1:Golden']['items']['saleable'])->update(['quality' => null, 'grade_name' => 'Grade A']);

        $gh1 = $this->getJson('/api/v2/farm-seasons/'.$this->farmId.'/harvest-summary')->assertOk()->json('data.greenhouses.0');

        $this->assertSame('0.000000', $gh1['saleable_kg']);
        $this->assertSame('2.000000', $gh1['unknown_kg']);
        $this->assertSame([['name' => 'Golden', 'saleable_kg' => '0.000000', 'defective_kg' => '0.000000', 'unknown_kg' => '2.000000', 'fruit_count' => null]],
            $gh1['varieties']);
    }
}
