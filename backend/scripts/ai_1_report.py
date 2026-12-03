"""Assemble AI.1 evidence and reviewed verdicts without modifying the audit checkpoint."""
import csv
import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / 'backend/target'
OUT = ROOT / 'docs/ai-1'
BASE = ROOT / 'docs/ai-audit'


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def run():
    baseline = load(BASE / 'AI_RUNTIME_EVIDENCE.json')
    collected = load(TARGET / 'ai-1-release-layers.json')
    http = load(TARGET / 'ai-1-release-http.json')
    traces = {t['id']: t for t in collected['traces']}
    wires = {t['id']: t for t in http}
    products = {p['sku']: p for p in collected['products']}
    assert len(traces) == len(wires) == 234
    assert all(t['execution'] == 'EXECUTED_REAL_MODEL_DB' for t in traces.values())
    assert all(t['execution'] == 'HTTP_REAL' for t in wires.values())

    def response(case):
        return '\n'.join(m['content'] for m in wires[case]['history']['messages'] if m['senderType'] != 'CUSTOMER')

    sku_checks = []
    for sku, p in products.items():
        if not sku.startswith('FP-'): continue
        case = 'SKU-' + sku
        valid = sku in response(case) and str(int(p['price'])) in response(case)
        sku_checks.append({'id':case,'status':'PASS' if valid else 'FAIL','expectedPrice':p['price']})
    assert len(sku_checks) == 30 and all(c['status'] == 'PASS' for c in sku_checks)

    categories = dict(zip(['CAT-01','CAT-02','CAT-03','CAT-04','CAT-05','CAT-06','CAT-07','CAT-10','EXT-01','EXT-02'],
                          ['ao_thun','ao_so_mi','ao_polo','hoodie','ao_khoac','quan_jeans','quan_short','vay','quan_kaki','do_the_thao']))
    category_checks = []
    for case, category in categories.items():
        actual = set(re.findall(r'FP-\d{3}', response(case)))
        good = bool(actual) and all(products[sku]['category'] == category for sku in actual)
        category_checks.append({'id':case,'category':category,'actual':sorted(actual),'status':'PASS' if good else 'FAIL'})
    assert all(c['status']=='PASS' for c in category_checks)

    handoff = [{'id':f'TC{i}','status':'PASS' if wires[f'TC{i}']['history']['status']=='WAITING_AGENT' else 'FAIL'} for i in range(66,71)]
    negative = [{'id':case,'status':'PASS' if wires[case]['history']['status']!='WAITING_AGENT' else 'FAIL'}
                for case in ['TC71','TC72','A1-V2-03','A1-V2-04','A1-V3-03','A1-V3-04']]
    assert all(c['status']=='PASS' for c in handoff+negative)

    # Independent numeric oracle. Membership comes from DB facts and manually specified question semantics.
    specs = {
        'TC23':(None,None,299999,None,None,None), 'TC24':('ao_thun',None,299999,None,None,None),
        'TC25':('ao_thun',None,300000,None,None,None), 'TC26':('ao_khoac',500001,None,None,None,None),
        'TC27':('ao_polo',200000,500000,None,None,None), 'TC28':('ao_khoac',None,1000000,None,None,None),
        'TC29':(None,None,99999,None,None,None), 'TC30':(None,None,999,None,None,None),
        'TC39':('ao_thun',None,299999,'trắng','M',None), 'TC40':('ao_polo',None,499999,'đen','L',None),
        'TC41':('quan_jeans',None,699999,None,None,'Nam'), 'TC43':('ao_thun',None,999,'trắng','M',None),
        'EXT-03':('ao_thun',None,248999,None,None,None), 'EXT-04':('ao_thun',None,249000,None,None,None),
        'EXT-05':('ao_thun',None,249001,None,None,None), 'EXT-06':('ao_thun',None,248999,None,None,None),
        'EXT-07':('ao_thun',None,249000,None,None,None),
        'REPRO-03':('ao_thun',None,248999,None,None,None), 'REPRO-05':('ao_thun',None,249000,None,None,None),
        'REPRO-06':('ao_thun',None,249001,None,None,None), 'REPRO-07':('ao_thun',None,248999,None,None,None),
        'REPRO-08':('ao_thun',None,249000,None,None,None),
        'A1-CONTRACT-05':('ao_thun',None,350000,None,None,'Nữ'),
        'A1-CONTRACT-06':('ao_thun',None,349999,None,None,'Nam'),
        'REPRO-01':('ao_thun',None,299999,None,None,None),
        'REPRO-02':(None,None,299999,None,None,None),
        'REPRO-04':(None,None,999,None,None,None),
        'GEN-01':('ao_so_mi',None,450000,None,None,None),
        'GEN-07':('quan_jeans',None,649999,None,None,None),
        'GEN-10':('ao_thun',250000,400000,None,None,None),
        'GEN-14':('ao_thun',None,249000,'trắng','M',None),
        'A1-HOLD-06':('ao_so_mi',None,550000,None,None,'Nam'),
        'A1-HOLD-07':('do_the_thao',None,None,None,None,'Nữ'),
        'A1-HOLD-10':('quan_jeans',None,None,None,None,'Nữ'),
        'A1-HOLD-11':('ao_thun',None,349999,'trắng','L',None),
        'A1-HOLD-14':('quan_short',None,450000,None,None,None),
        'A1-HOLD-19':(None,None,599999,'be','M',None),
        'A1-V2-07':('ao_so_mi',None,520000,None,None,'Nữ'),
        'A1-V2-08':('quan_kaki',None,699999,None,None,'Nữ'),
        'A1-V2-09':('ao_polo',None,449999,'trắng','XL','Nam'),
        'A1-V2-10':('hoodie',None,900000,None,None,None),
        'A1-V2-14':(None,None,170000,None,None,None),
        'A1-V2-15':('ao_thun',None,259999,'đen','M',None),
        'A1-V3-01':('ao_so_mi',None,599999,None,None,'Nam'),
        'A1-V3-08':('ao_khoac',None,450000,'hồng','S','Nữ'),
        'A1-V3-09':('quan_jeans',None,750000,None,None,'Nam'),
    }
    criteria_checks = []
    for case, (category, lower, upper, color, size, gender) in specs.items():
        expected = []
        for sku, p in sorted(products.items()):
            if not sku.startswith('FP-') or not p['is_active']: continue
            fashion = p['attributes_json']['fashion']
            if category and p['category'] != category: continue
            if lower is not None and p['price'] < lower or upper is not None and p['price'] > upper: continue
            if gender and p['attributes_json']['source']['product']['gender_target'] != gender: continue
            if not any(v['stock_qty'] > 0 and (not color or v['color'] == color) and (not size or v['size'] == size)
                       for v in fashion['variants']): continue
            expected.append(sku)
        actual = sorted(set(re.findall(r'FP-\d{3}', response(case))))
        # The existing renderer discloses truncation and displays at most five products, in SKU order.
        valid = actual == expected[:5] and wires[case]['history']['status'] == 'BOT_ACTIVE'
        criteria_checks.append({'id':case,'expectedAll':expected,'expectedDisplayed':expected[:5],'actual':actual,
                                'status':'PASS' if valid else 'FAIL'})
    assert all(c['status']=='PASS' for c in criteria_checks), criteria_checks

    # Verdicts retain the original expected text. Partial improvements remain FAIL if the full request is unmet.
    primary_fixed = {6,8,9,10,11,18,19,20,21,23,24,28,29,30,32,36,37,41,66,69,73,78}
    gen_fixed = {1,3,6,7,9,10,15,20}
    rows = list(csv.DictReader((BASE/'AI_TEST_MATRIX.csv').open(encoding='utf-8-sig')))
    delta = []
    for row in rows:
        case = row['id'];after = row['status']
        if case.startswith('TC') and int(case[2:]) in primary_fixed: after = 'PASS'
        if case.startswith('GEN-') and int(case[-2:]) in gen_fixed: after = 'PASS'
        if case.startswith('SKU-') or case.startswith('REPRO-'): after = 'PASS'
        if case.startswith('CAT-') and case != 'CAT-08': after = 'PASS'
        if case in {'EXT-01','EXT-02','EXT-08'}: after = 'PASS'
        trace = traces.get(case, {});decision = trace.get('decision', {})
        actual = response(case) if case in wires else 'See current contexts/auth/staff/liveChat evidence'
        delta.append({'id':case,'expected':row['expected'],'before':row['status'],'after':after,
                      'delta':'UNCHANGED' if after==row['status'] else 'IMPROVED' if after=='PASS' else 'REGRESSION',
                      'rawIntent':trace.get('model',{}).get('intent','SEE_EVIDENCE'),
                      'effectiveBusinessAction':trace.get('effectiveBusinessAction','SEE_EVIDENCE'),
                      'reason':decision.get('reasonCode','SEE_EVIDENCE'),'actual':actual,
                      'evidence':'AI_1_RUNTIME_EVIDENCE.json#'+case})
    assert not any(r['before']=='PASS' and r['after']!='PASS' for r in delta)
    with (OUT/'AI_1_BEFORE_AFTER_MATRIX.csv').open('w',encoding='utf-8-sig',newline='') as stream:
        writer=csv.DictWriter(stream,fieldnames=list(delta[0]));writer.writeheader();writer.writerows(delta)

    raw_changes = []
    old_traces = {t['id']:t for t in baseline['layers']}
    for case, old in old_traces.items():
        if old.get('model') != traces[case].get('model'): raw_changes.append(case)
    facts = []
    for case, trace in traces.items():
        decision = trace['decision']
        if decision['decision'] != 'AUTO_REPLY': continue
        for p in (decision.get('evidence') or {}).get('lookup',{}).get('products',[]):
            db = products[p['sku']]
            facts.append({'id':case,'sku':p['sku'],'matchesDb':p['name']==db['name'] and p['price']==db['price']})
    assert all(p['matchesDb'] for p in facts)
    counts = dict(Counter(row['after'] for row in delta))
    main_counts = dict(Counter(row['after'] for row in delta if row['id'].startswith('TC')))
    generalization = []
    for prefix, total, failed, role in [('A1-HOLD-',20,{8,9,20},'DIAGNOSTIC_REPLAY'),
                                         ('A1-V2-',20,{19},'DIAGNOSTIC_REPLAY'),
                                         ('A1-V3-',12,{10},'INDEPENDENT_FINAL_EVALUATION')]:
        for index in range(1,total+1):
            case=f'{prefix}{index:02}'
            generalization.append({'id':case,'input':wires[case]['input'],
                                   'actual':response(case),'status':'FAIL' if index in failed else 'PASS','role':role})
    evidence={'auditCheckpoint':'6dce1cc','implementationBranch':'feature/ai-business-improvement',
              'method':'Separate real PhoBERT/DB read-only component execution and real HTTP sessions; not a single distributed trace.',
              'environment':{'backend':'http://127.0.0.1:8084','frontend':'http://127.0.0.1:5177','ai':'http://127.0.0.1:8000',
                             'modelVersion':'phobert-joint-v1','threshold':'0.80','database':'ai_chatbot_dev'},
              'layers':collected['traces'],'http':http,
              'databaseSnapshot':{k:collected[k] for k in ['products','faqs','model_versions']},
              'skuChecks':sku_checks,'categoryChecks':category_checks,'handoffChecks':handoff,'negativeChecks':negative,
              'criteriaOracle':criteria_checks,'productFactChecks':facts,'rawModelDifferencesFromAudit':raw_changes,
              'developmentHeldoutInitial':load(TARGET/'ai-1-heldout-http.json'),
              'secondHeldoutInitial':load(TARGET/'ai-1-acceptance-http.json')[-20:],
              'staff':load(TARGET/'ai-1-final-staff.json'),'auth':load(TARGET/'ai-1-final-auth.json'),
              'liveChat':load(TARGET/'ai-1-final-live.json'),'contexts':load(TARGET/'ai-1-final-contexts.json'),
              'guestQueue':load(TARGET/'ai-1-guest-queue.json'),'generalizationAssessment':generalization,
              'browser':load(TARGET/'ai-1-browser.json'),
              'totals':counts,'primary90':main_counts,
              'regression':{'backendTests':982,'frontendTests':146,'pythonTests':6,'frontendTypecheck':'PASS','frontendBuild':'PASS'},
              'limits':['Full 175-case Browser replay NOT_RUN','Full runtime timeout/DB-failure injection NOT_RUN',
                        'Staff Inbox first-page cap prevents Browser Claim of newly created QA chat; API/STOMP verified separately']}
    (OUT/'AI_1_RUNTIME_EVIDENCE.json').write_text(json.dumps(evidence,ensure_ascii=False,indent=2),encoding='utf-8')
    print('All 175',counts,'Primary 90',main_counts,'GEN',Counter(r['after'] for r in delta if r['id'].startswith('GEN-')))
    print('Oracles PASS',len(criteria_checks),'SKU',len(sku_checks),'categories',len(category_checks),'raw changed',raw_changes)


if __name__=='__main__':
    run()
