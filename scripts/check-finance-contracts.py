"""Read-only v2 JSON Schema/fixture/reference check; requires jsonschema in authoring runtime."""
import hashlib
from decimal import Decimal
import base64
import json
from pathlib import Path

from jsonschema import Draft202012Validator
from contract_formats import wire_formats

root = Path(__file__).resolve().parents[1] / 'contracts' / 'v2'
schema = json.loads((root / 'activity-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(schema)
fixture = json.loads((root / 'fixtures/activity-operation.json').read_text(encoding='utf-8'))
validator = Draft202012Validator(schema, format_checker=wire_formats)
validator.validate(fixture['operation'])
measurement = json.loads((root / 'fixtures/measurement-operation.json').read_text(encoding='utf-8'))
validator.validate(measurement['operation'])
assert hashlib.sha256(json.dumps(measurement['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == measurement['canonical_sha256']
for key in ('manual_ec', 'manual_ppm'):
    for invalid in (None, '', 'NaN', '-1', '1,2', '1e2', 1.25, '0.0000001'):
        if key == 'manual_ppm' and invalid is None:
            continue
        sample = json.loads(json.dumps(measurement['operation']))
        sample['payload'][key] = invalid
        assert not validator.is_valid(sample), (key, invalid)
# Inofarm 20 Nov 2026: EC is required, PPM is optional (null or absent).
sample = json.loads(json.dumps(measurement['operation']))
del sample['payload']['manual_ec']
assert not validator.is_valid(sample), 'manual_ec'
for ppm in (None, 'absent'):
    sample = json.loads(json.dumps(measurement['operation']))
    if ppm == 'absent':
        del sample['payload']['manual_ppm']
    else:
        sample['payload']['manual_ppm'] = None
    validator.validate(sample)
# Greenhouse entry form (17 Nov 2026): typed HSS/HST, spray per variety, spray material by name, optional dose.
entry = json.loads((root / 'fixtures/activity-entry-operation.json').read_text(encoding='utf-8'))
validator.validate(entry['operation'])
assert hashlib.sha256(json.dumps(entry['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == entry['canonical_sha256']
for path, invalid in ((('age_basis',), 'umur'), (('age_day',), 0), (('spray_period',), 'malam'), (('materials', 0, 'unit_id'), 'ml')):
    sample = json.loads(json.dumps(entry['operation']))
    target = sample['payload']
    for key in path[:-1]:
        target = target[key]
    target[path[-1]] = invalid
    assert not validator.is_valid(sample), (path, invalid)
sample = json.loads(json.dumps(entry['operation']))
sample['payload']['materials'] = [{'unit_id': None, 'quantity': None}]
assert not validator.is_valid(sample), 'material needs an id or a name'
sample = json.loads(json.dumps(entry['operation']))
del sample['payload']['planting_group_id'], sample['payload']['season_id']
assert not validator.is_valid(sample), 'activity needs a group or a season'
print('Greenhouse entry activity fixture, typed age, spray name and optional dose: PASS')
canonical = json.dumps(fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(canonical.encode()).hexdigest() == fixture['canonical_sha256']
api = json.loads((root / 'openapi.json').read_text(encoding='utf-8'))
assert api['openapi'] == '3.1.1'

def inspect(value):
    if isinstance(value, dict):
        if '$ref' in value:
            ref = value['$ref']
            if ref.startswith('#/'):
                target = api
                for key in ref[2:].split('/'):
                    target = target[key]
            else:
                assert (root / ref).is_file(), ref
                Draft202012Validator.check_schema(json.loads((root / ref).read_text(encoding='utf-8')))
        for child in value.values():
            inspect(child)
    elif isinstance(value, list):
        for child in value:
            inspect(child)

inspect(api)
for suffix in ('', '/preview'):
    export = api['paths']['/reports/activity-export' + suffix]['get']
    assert {p['name'] for p in export['parameters'] if p['required']} == {'greenhouse_id', 'season_id'}
    assert {'200', '401', '403', '404', '422'} <= export['responses'].keys()
    mime = 'application/json' if suffix else 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    assert mime in export['responses']['200']['content']
for name, definition in api['components']['schemas'].items():
    Draft202012Validator.check_schema(definition)
for path, operations in api['paths'].items():
    for method, operation in operations.items():
        if method not in ('get', 'post', 'patch', 'put', 'delete'):
            continue
        for status, response in operation['responses'].items():
            if status.startswith('2') and status != '204':
                assert response.get('content'), (method, path, status)
print('OpenAPI component schemas and non-empty success response contracts: PASS')
unicode_fixture = json.loads((root / 'fixtures/canonical-unicode.json').read_text(encoding='utf-8'))
unicode_canonical = json.dumps(unicode_fixture['value'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(unicode_canonical.encode()).hexdigest() == unicode_fixture['canonical_sha256']
harvest_schema = json.loads((root / 'harvest-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(harvest_schema)
harvest_validator = Draft202012Validator(harvest_schema, format_checker=wire_formats)
harvest_fixture = json.loads((root / 'fixtures/harvest-operation.json').read_text(encoding='utf-8'))
harvest_validator.validate(harvest_fixture['operation'])
harvest_canonical = json.dumps(harvest_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(harvest_canonical.encode()).hexdigest() == harvest_fixture['canonical_sha256']
for invalid in ('2', 1.5, True, -1, 2147483648):
    sample = json.loads(json.dumps(harvest_fixture['operation']))
    sample['payload']['items'][0]['fruit_count'] = invalid
    assert not harvest_validator.is_valid(sample)
for invalid in (1.5, 'NaN', '1,5', '1e2'):
    sample = json.loads(json.dumps(fixture['operation']))
    sample['payload']['manual_ph'] = invalid
    assert not validator.is_valid(sample)
for kind in ('expense', 'cost-allocation'):
    financial_schema = json.loads((root / f'{kind}-operation.schema.json').read_text(encoding='utf-8'))
    Draft202012Validator.check_schema(financial_schema)
    financial_validator = Draft202012Validator(financial_schema, format_checker=wire_formats)
    financial_fixture = json.loads((root / f'fixtures/{kind}-operation.json').read_text(encoding='utf-8'))
    financial_validator.validate(financial_fixture['operation'])
    body = json.dumps(financial_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
    assert hashlib.sha256(body.encode()).hexdigest() == financial_fixture['canonical_sha256']
    for invalid in (None, 0, 1.25, True, '', '-0', '-1', '1e2', '1,00', '1.001', '1000000000000000000'):
        sample = json.loads(json.dumps(financial_fixture['operation']))
        sample['payload']['amount'] = invalid
        assert not financial_validator.is_valid(sample), (kind, invalid)
attachment_schema = json.loads((root / 'attachment-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(attachment_schema)
attachment_validator = Draft202012Validator(attachment_schema, format_checker=wire_formats)
attachment_fixture = json.loads((root / 'fixtures/attachment-operation.json').read_text(encoding='utf-8'))
attachment_validator.validate(attachment_fixture['operation'])
binary = base64.b64decode(attachment_fixture['fixture_file_base64'], validate=True)
assert len(binary) == attachment_fixture['operation']['payload']['bytes']
assert hashlib.sha256(binary).hexdigest() == attachment_fixture['operation']['payload']['sha256']
encoded = json.dumps(attachment_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(encoded.encode()).hexdigest() == attachment_fixture['canonical_sha256']
for field, invalid in [('bytes', 1.5), ('bytes', True), ('bytes', 0), ('bytes', 33554433), ('owner_version', '1'), ('owner_type', 'activity'), ('original_name', '../bad.png')]:
    sample = json.loads(json.dumps(attachment_fixture['operation']))
    sample['payload'][field] = invalid
    assert not attachment_validator.is_valid(sample), (field, invalid)
print('PASS: activity/harvest/expense/allocation/attachment schemas, binary and operation goldens, typed rejection and local OpenAPI refs')
sale_schema = json.loads((root / 'sale-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(sale_schema)
sale_validator = Draft202012Validator(sale_schema, format_checker=wire_formats)
sale = json.loads((root / 'fixtures/sale-operation.json').read_text(encoding='utf-8'))
sale_validator.validate(sale['operation'])
encoded = json.dumps(sale['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(encoded.encode()).hexdigest() == sale['canonical_sha256']
for key, value in [('quantity_kg', '0'), ('quantity_kg', '0.000000'), ('quantity_kg', 1.5), ('price_per_kg', '1e2'), ('price_per_kg', '0.0000001')]:
    invalid = json.loads(json.dumps(sale['operation']))
    invalid['payload']['items'][0][key] = value
    assert not sale_validator.is_valid(invalid), (key, value)
print('PASS: paid-sale schema and independent multiline HALF_UP operation golden')

sale_lines = json.loads((root / 'fixtures/sale-lines-retail.json').read_text(encoding='utf-8'))
sale_validator.validate(sale_lines['operation'])
encoded = json.dumps(sale_lines['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False)
assert hashlib.sha256(encoded.encode()).hexdigest() == sale_lines['canonical_sha256']
total = sum(Decimal(l['quantity_kg']) * Decimal(l['price_per_kg']) for l in sale_lines['operation']['payload']['lines'])
assert f'{total:.2f}' == sale_lines['expected']['total_amount']
both = json.loads(json.dumps(sale['operation']))
both['payload']['lines'] = sale_lines['operation']['payload']['lines']
assert not sale_validator.is_valid(both), 'items and lines are mutually exclusive'
neither = json.loads(json.dumps(sale_lines['operation']))
del neither['payload']['lines']
assert not sale_validator.is_valid(neither), 'one of items or lines is required'
for key, value in [('fruit_count', 0), ('fruit_count', 1.5), ('quantity_kg', '0'), ('buyer_grade', 'D')]:
    invalid = json.loads(json.dumps(sale_lines['operation']))
    invalid['payload']['lines'][0][key] = value
    assert not sale_validator.is_valid(invalid), (key, value)
nullable = json.loads(json.dumps(sale_lines['operation']))
nullable['payload']['lines'][0]['fruit_count'] = None
sale_validator.validate(nullable)
print('PASS: sale lines retail fixture, items/lines exclusivity and fruit_count rules')

# Musim kebun (1 Dec 2026): a sale names its farm season or, from older clients, one greenhouse season; never both.
farm_sale = json.loads(json.dumps(sale_lines['operation']))
farm_sale['payload']['farm_season_id'] = farm_sale['payload'].pop('season_id')
sale_validator.validate(farm_sale)
both_seasons = json.loads(json.dumps(farm_sale))
both_seasons['payload']['season_id'] = farm_sale['payload']['farm_season_id']
assert not sale_validator.is_valid(both_seasons), 'farm_season_id and season_id are mutually exclusive'
no_season = json.loads(json.dumps(farm_sale))
del no_season['payload']['farm_season_id']
assert not sale_validator.is_valid(no_season), 'one of farm_season_id or season_id is required'
print('PASS: sale farm_season_id/season_id exclusivity')

# Response timestamps are normalized to UTC by services; operation input rules stay strict.
for resource in ['ExpensePublic', 'SalePublic']:
    timestamp = Draft202012Validator(api['components']['schemas'][resource]['properties']['paid_at'], format_checker=wire_formats)
    for value in ['2026-10-30T01:00:00.000000Z', '2026-10-30T01:00:00Z', '2026-10-30T08:00:00+07:00']:
        timestamp.validate(value)
    for value in ['2026-10-30T01:00:00', '2026-13-30T01:00:00Z', 'not-a-date', 123]:
        assert not timestamp.is_valid(value), (resource, value)
print('PASS: public payment UTC/fractional/offset timestamps and malformed rejections; request rules unchanged')

# FIN12 additive request + actual server public snapshot fixture.
report_schema=json.loads((root/'season-report-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(report_schema)
report_fixture=json.loads((root/'fixtures/season-report-operation.json').read_text(encoding='utf-8'))
Draft202012Validator(report_schema,format_checker=wire_formats).validate(report_fixture['operation'])
assert hashlib.sha256(json.dumps(report_fixture['operation'],sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==report_fixture['canonical_sha256']
public=json.loads((root/'fixtures/season-report-public.json').read_text(encoding='utf-8'))
for name,body in [('SeasonReportPreview',public['preview']),('SeasonReportReceipt',public['receipt'])]:
    Draft202012Validator({'$ref':'#/components/schemas/'+name,'components':api['components']},format_checker=wire_formats).validate(body)
assert hashlib.sha256(json.dumps(public['full'],sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==public['receipt']['data']['snapshot_hash']
# Formula v2 (standard costs): the cost fields are required; v1 snapshots above stay valid without them.
preview=Draft202012Validator({'$ref':'#/components/schemas/SeasonReportPreview','components':api['components']},format_checker=wire_formats)
v2=json.loads(json.dumps(public['preview']))|{'formula_version':'season-standard-cost-rational-half-up-v2'}
assert not preview.is_valid(v2)
v2|={'cost_basis':'standard','cost_sheet':None,'cost_gaps':['Benih']}
v2['source_counts']['allocations']=0
preview.validate(v2)
print('FIN12 request and actual report snapshot contracts: PASS')

# FIN13 separate typed DTOs preserve the narrower published FIN12 schemas.
for kind in ['investment-scenario','investment-report']:
    schema=json.loads((root/f'{kind}-operation.schema.json').read_text(encoding='utf-8'))
    Draft202012Validator.check_schema(schema)
    fixture=json.loads((root/f'fixtures/{kind}-operation.json').read_text(encoding='utf-8'))
    validator=Draft202012Validator(schema,format_checker=wire_formats)
    validator.validate(fixture['operation'])
    assert hashlib.sha256(json.dumps(fixture['operation'],sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==fixture['canonical_sha256']
    for key,value in [('horizon_years','2'),('horizon_years',True),('horizon_years',101),('initial_outlay',1.5),('initial_outlay','-1'),('discount_rate','-1.00000000'),('discount_rate','1e-2') ] if kind=='investment-scenario' else [('expected_scenario_version','1'),('expected_scenario_version',True),('expected_sources_hash','bad')]:
        invalid=json.loads(json.dumps(fixture['operation']));invalid['payload'][key]=value
        assert not validator.is_valid(invalid),(kind,key,value)
public=json.loads((root/'fixtures/investment-report-public.json').read_text(encoding='utf-8'))
for name,body in [('InvestmentReportPreview',public['preview']),('InvestmentReportReceipt',public['receipt']),('InvestmentScenarioPublic',public['scenario'])]+[('InvestmentReportSource',s) for s in public['full']['sources']]:
    Draft202012Validator({'$ref':'#/components/schemas/'+name,'components':api['components']},format_checker=wire_formats).validate(body)
assert hashlib.sha256(json.dumps(public['full'],sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==public['receipt']['data']['snapshot_hash']
assert hashlib.sha256(json.dumps({k:public['full'][k] for k in ['scope','sources']},sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==public['receipt']['data']['sources_hash']
print('FIN13 request goldens, actual scenario/report/source DTOs, independent frozen hashes: PASS')

# FIN15 immutable historical envelope and explicit missing-receipt outcome.
recovery=json.loads((root/'fixtures/recovery-review.json').read_text(encoding='utf-8'))
for name,body in [('RecoveryReviewRequest',recovery['request']),('RecoveryReceiptReview',recovery['missing_response'])]:
    Draft202012Validator({'$ref':'#/components/schemas/'+name,'components':api['components']},format_checker=wire_formats).validate(body)
assert hashlib.sha256(json.dumps(recovery['request']['operation'],sort_keys=True,separators=(',', ':'),ensure_ascii=False).encode()).hexdigest()==recovery['operation_sha256']==recovery['missing_response']['request_hash']
review_validator=Draft202012Validator({'$ref':'#/components/schemas/RecoveryReviewRequest','components':api['components']},format_checker=wire_formats)
for path,value in [('sync_epoch','bad'),('actor_id','client-cannot-select-actor')]:
    sample=json.loads(json.dumps(recovery['request']));sample[path]=value
    assert not review_validator.is_valid(sample)
print('FIN15 historical envelope hash, typed review/missing-receipt schema and forged actor rejection: PASS')

status_validator=Draft202012Validator({'$ref':'#/components/schemas/SyncStatusPublic','components':api['components']},format_checker=wire_formats)
status={'schema_version':'2','sync_epoch':'11111111-1111-4111-8111-111111111111','user':{'id':'22222222-2222-4222-8222-222222222222','name':'Akun sintetis','role':'worker','version':1}}
status_validator.validate(status)
for key,value in [('role','owner'),('id','invalid'),('version',0),('password','forbidden')]:
    bad=json.loads(json.dumps(status));bad['user'][key]=value
    assert not status_validator.is_valid(bad)
print('FIN16 sync profile: public identity, role, version and credential exclusion PASS')

review_schema = json.loads((root / 'activity-review-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(review_schema)
review_validator = Draft202012Validator(review_schema, format_checker=wire_formats)
review_operation = {
    **fixture['operation'],
    'entity_type': 'activity_review',
    'payload': {'activity_id': fixture['operation']['entity_id'], 'activity_version': 1,
                'decision': 'invalid', 'reason': 'Periksa satuan.'},
}
review_validator.validate(review_operation)
for patch in ({'activity_version': '1'}, {'reason': '   '}, {'reason': None}, {'decision': 'pending'}, {'reviewer_id': review_operation['entity_id']}):
    assert not review_validator.is_valid({**review_operation, 'payload': {**review_operation['payload'], **patch}}), patch
assert not review_validator.is_valid({**review_operation, 'base_version': 1})
harvest_review_schema = json.loads((root / 'harvest-review-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(harvest_review_schema)
harvest_review = json.loads((root / 'fixtures/harvest-review-operation.json').read_text(encoding='utf-8'))
harvest_review_validator = Draft202012Validator(harvest_review_schema, format_checker=wire_formats)
harvest_review_validator.validate(harvest_review['operation'])
encoded = json.dumps(harvest_review['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()
assert hashlib.sha256(encoded).hexdigest() == harvest_review['canonical_sha256']
for patch in ({'harvest_version': '1'}, {'reason': ' '}, {'decision': 'pending'}, {'reviewer_id': review_operation['entity_id']}):
    operation = harvest_review['operation']
    assert not harvest_review_validator.is_valid({**operation, 'payload': {**operation['payload'], **patch}}), patch
review_validator.validate({**review_operation, 'payload': {'activity_id': fixture['operation']['entity_id'], 'activity_version': 1, 'decision': 'valid'}})
print('PG1 review envelope, parent revision, required reason and forged reviewer checks: PASS')

# 21 Nov 2026: one standard cost sheet per season number for the whole farm.
cost_schema = json.loads((root / 'season-cost-sheet-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(cost_schema)
cost_validator = Draft202012Validator(cost_schema, format_checker=wire_formats)
cost_fixture = json.loads((root / 'fixtures/season-cost-sheet-operation.json').read_text(encoding='utf-8'))
cost_validator.validate(cost_fixture['operation'])
assert hashlib.sha256(json.dumps(cost_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == cost_fixture['canonical_sha256']
for patch in ({'action': 'create'}, {'base_version': None}, {'entity_type': 'expense'}):
    assert not cost_validator.is_valid({**cost_fixture['operation'], **patch}), patch
for invalid in (0, 1.5, '1,00', '1.001', '-1', ''):
    sample = json.loads(json.dumps(cost_fixture['operation']))
    sample['payload']['lines'][0]['amount'] = invalid
    assert not cost_validator.is_valid(sample), invalid
short = json.loads(json.dumps(cost_fixture['operation']))
short['payload']['lines'] = short['payload']['lines'][:6]
assert not cost_validator.is_valid(short)
print('Standard cost sheet envelope, blank-is-not-zero amounts and minimum required lines: PASS')

# 25 Nov 2026: consumer (individual) price list per variety and quality.
price_schema = json.loads((root / 'consumer-price-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(price_schema)
price_validator = Draft202012Validator(price_schema, format_checker=wire_formats)
price_fixture = json.loads((root / 'fixtures/consumer-price-operation.json').read_text(encoding='utf-8'))
price_validator.validate(price_fixture['operation'])
assert hashlib.sha256(json.dumps(price_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == price_fixture['canonical_sha256']
update = {**price_fixture['operation'], 'action': 'update', 'base_version': 1, 'payload': {**price_fixture['operation']['payload'], 'record_state': 'inactive'}}
price_validator.validate(update)
for patch in ({'action': 'update'}, {'base_version': 1}, {'action': 'update', 'base_version': None}, {'entity_type': 'customer'}):
    assert not price_validator.is_valid({**price_fixture['operation'], **patch}), patch
for invalid in (25000, '-1', '1,5', '1.1234567', '', None):
    sample = json.loads(json.dumps(price_fixture['operation']))
    sample['payload']['price_per_kg'] = invalid
    assert not price_validator.is_valid(sample), invalid
for patch in ({'quality': 'grade_a'}, {'variety_name': ' '}, {'record_state': 'cancelled'}):
    sample = json.loads(json.dumps(price_fixture['operation']))
    sample['payload'].update(patch)
    assert not price_validator.is_valid(sample), patch
print('Consumer price envelope, non-negative decimal strings and create/update base_version: PASS')

# 1 Dec 2026: farm season (musim kebun) envelope and actions.
farm_schema = json.loads((root / 'farm-season-operation.schema.json').read_text(encoding='utf-8'))
Draft202012Validator.check_schema(farm_schema)
farm_validator = Draft202012Validator(farm_schema, format_checker=wire_formats)
farm_fixture = json.loads((root / 'fixtures/farm-season-operation.json').read_text(encoding='utf-8'))
farm_validator.validate(farm_fixture['operation'])
assert hashlib.sha256(json.dumps(farm_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == farm_fixture['canonical_sha256']
farm_ids = farm_fixture['operation']['payload']['greenhouse_ids']
for action, payload in (('update', {'name': 'Musim Akhir 2026', 'start_date': '2026-10-20', 'notes': None, 'reason': None}), ('add_members', {'greenhouse_ids': farm_ids}),
                        ('remove_member', {'reason': None}), ('close', {'notes': None}), ('reopen', {'reason': 'Salah tutup'})):
    farm_validator.validate({**farm_fixture['operation'], 'action': action, 'base_version': 1, 'payload': payload})
for patch in ({'action': 'update'}, {'base_version': 1}, {'entity_type': 'seasons'}, {'action': 'close', 'base_version': 1, 'payload': {'notes': None, 'name': 'x'}},
              {'action': 'close', 'base_version': 1, 'payload': {}}, {'payload': {**farm_fixture['operation']['payload'], 'greenhouse_ids': []}},
              # Extra payload keys the server's per-action rules reject.
              {'action': 'reopen', 'base_version': 1, 'payload': {'reason': None, 'start_date': '2026-10-20'}},
              {'action': 'remove_member', 'base_version': 1, 'payload': {'notes': None}}, {'action': 'add_members', 'base_version': 1, 'payload': {'greenhouse_ids': farm_ids, 'notes': None}}):
    assert not farm_validator.is_valid({**farm_fixture['operation'], **patch}), patch
print('Farm season envelope, per-action payloads and create/update base_version: PASS')

spend_schema = json.loads((root / 'expense-operation.schema.json').read_text(encoding='utf-8'))
spend_validator = Draft202012Validator(spend_schema, format_checker=wire_formats)
for name in ('expense-spend-operation', 'expense-spend-batch-operation'):
    spend_fixture = json.loads((root / f'fixtures/{name}.json').read_text(encoding='utf-8'))
    spend_validator.validate(spend_fixture['operation'])
    assert hashlib.sha256(json.dumps(spend_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == spend_fixture['canonical_sha256'], name
one = json.loads((root / 'fixtures/expense-spend-operation.json').read_text(encoding='utf-8'))['operation']
batch = json.loads((root / 'fixtures/expense-spend-batch-operation.json').read_text(encoding='utf-8'))['operation']
legacy = json.loads((root / 'fixtures/expense-operation.json').read_text(encoding='utf-8'))['operation']
assert spend_validator.is_valid(legacy)
line = one['payload']['cost_line_id']
for patch in ({'category_id': legacy['payload']['category_id']}, {'cost_line_name': 'Lain', 'cost_class': 'VC'}, {'cost_line_id': None}, {'payment_kind': 'operating'}, {'split': batch['payload']['split']},
              {'entry_batch_id': 'x'}, {'entry_batch_id': batch['payload']['entry_batch_id']}):
    assert not spend_validator.is_valid({**one, 'payload': {**one['payload'], **patch}}), patch
for patch in ({'cost_class': 'XX'}, {'cost_line_name': ' '}, {'cost_line_name': 'x' * 151}, {'cost_line_id': line},
              {'split': batch['payload']['split'][:1]}, {'split': [{**batch['payload']['split'][0], 'extra': 1}, batch['payload']['split'][1]]}):
    assert not spend_validator.is_valid({**batch, 'payload': {**batch['payload'], **patch}}), patch
no_batch = {k: v for k, v in batch['payload'].items() if k != 'entry_batch_id'}
assert not spend_validator.is_valid({**batch, 'payload': no_batch})
assert spend_validator.is_valid({**one, 'action': 'cancel', 'base_version': 1, 'payload': {'whole_batch': True, 'reason': 'Salah catat'}})
assert not spend_validator.is_valid({**one, 'action': 'cancel', 'base_version': 1, 'payload': {'whole_batch': 'ya'}})
upd = {k: v for k, v in one['payload'].items()}
assert spend_validator.is_valid({**one, 'action': 'update', 'base_version': 1, 'payload': {**upd, 'reason': 'Koreksi'}})
assert not spend_validator.is_valid({**one, 'action': 'update', 'base_version': 1, 'payload': {**upd, 'entry_batch_id': batch['payload']['entry_batch_id']}})
print('Expense spend envelope, cost line xor typed line, batch split and whole_batch cancel: PASS')

asset_schema = json.loads((root / 'asset-operation.schema.json').read_text(encoding='utf-8'))
asset_validator = Draft202012Validator(asset_schema, format_checker=wire_formats)
for name in ('asset-purchase-operation', 'asset-purchase-batch-operation'):
    asset_fixture = json.loads((root / f'fixtures/{name}.json').read_text(encoding='utf-8'))
    asset_validator.validate(asset_fixture['operation'])
    assert hashlib.sha256(json.dumps(asset_fixture['operation'], sort_keys=True, separators=(',', ':'), ensure_ascii=False).encode()).hexdigest() == asset_fixture['canonical_sha256'], name
buy = json.loads((root / 'fixtures/asset-purchase-operation.json').read_text(encoding='utf-8'))['operation']
buy_batch = json.loads((root / 'fixtures/asset-purchase-batch-operation.json').read_text(encoding='utf-8'))['operation']
old_asset = {**buy, 'payload': {'expense_id': buy['entity_id'], 'name': 'Pompa', 'cost': '100.00', 'residual': '0.00', 'life_years': 3,
                                'in_service_date': '2026-01-01', 'usage_basis': 'Manual'}}
assert asset_validator.is_valid(old_asset)
for patch in ({'expense_id': buy['entity_id']}, {'life_years': 0}, {'life_years': 101}, {'name': ' '}, {'cost': '1e2'}, {'residual': '-1'},
              {'paid_at': '2026-12-08'}, {'in_service_date': '2026-12-08'}, {'split': buy_batch['payload']['split']}, {'entry_batch_id': buy_batch['payload']['entry_batch_id']}):
    assert not asset_validator.is_valid({**buy, 'payload': {**buy['payload'], **patch}}), patch
for patch in ({'split': buy_batch['payload']['split'][:1]}, {'split': [{**buy_batch['payload']['split'][0], 'expense_id': buy['entity_id']}, buy_batch['payload']['split'][1]]}):
    assert not asset_validator.is_valid({**buy_batch, 'payload': {**buy_batch['payload'], **patch}}), patch
assert not asset_validator.is_valid({**buy_batch, 'payload': {k: v for k, v in buy_batch['payload'].items() if k != 'entry_batch_id'}})
buy_update = {**buy['payload'], 'reason': 'Koreksi nota'}
assert asset_validator.is_valid({**buy, 'action': 'update', 'base_version': 1, 'payload': buy_update})
assert not asset_validator.is_valid({**buy, 'action': 'update', 'base_version': 1, 'payload': {**buy_update, 'split': buy_batch['payload']['split']}})
assert asset_validator.is_valid({**buy, 'action': 'cancel', 'base_version': 1, 'payload': {'whole_batch': True}})
assert not asset_validator.is_valid({**buy, 'action': 'cancel', 'base_version': 1, 'payload': {'whole_batch': 'ya'}})
print('Asset purchase envelope, split and whole_batch cancel: PASS')
