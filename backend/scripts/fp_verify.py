"""FP.1/2 frozen oracle assertions. Does not call AI, mutate data or rewrite expected inputs."""
from collections import Counter
from decimal import Decimal
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / 'backend/target/fp12'


def check(case, content, decision, status=None, facts=None):
    e, errors = case['expected'], []
    if decision is not None and decision != e['decision']: errors.append('decision')
    if 'sku' in e and e['sku'] not in content: errors.append('identity')
    if 'skus' in e and sorted(set(re.findall(r'FP-\d{3}',content))) != e['skus']: errors.append('exact_membership')
    if status is not None and status != 'BOT_ACTIVE': errors.append('conversation_status')
    for key in ['contains', 'description', 'name', 'category']:
        if e.get(key) and e[key] not in content: errors.append(key)
    if e.get('price') is not None:
        values = re.findall(r'Giá ghi nhận: ([0-9.]+) VND', content)
        if not values or Decimal(values[0]) != Decimal(str(e['price'])): errors.append('price')
    stock = e.get('stock',e.get('total'))
    if stock is not None:
        values = re.findall(r'(?:Số lượng tồn ghi nhận|Tồn kho (?:của cặp màu–size|theo màu|theo size)): ([0-9]+)', content)
        if not values or int(values[0]) != stock: errors.append('stock')
    for key,label in [('colors','Màu của sản phẩm:'),('sizes','Size của sản phẩm:')]:
        if key in e:
            field = next((part for part in content.split('|') if label in part),'')
            if not field or any(v not in field for v in e[key]): errors.append(key)
    if case['group']=='ASK' and facts is not None and not {'STOCK','FASHION_SIZES','FASHION_COLORS'}.issubset(facts): errors.append('requested_facts')
    return dict(id=case['id'],group=case['group'],status='PASS' if not errors else 'FAIL',errors=errors)


def filters(frozen, traces):
    rows=[]
    for case, (category, lower, upper, color, size, gender) in frozen['filterSpecs'].items():
        expected=[]
        for p in frozen['products']:
            a=p['attributes_json']
            if category and p['category']!=category: continue
            if lower is not None and p['price']<lower or upper is not None and p['price']>upper: continue
            if gender and a['source']['product']['gender_target']!=gender: continue
            if not any(v['stock_qty']>0 and (not color or v['color']==color) and (not size or v['size']==size)
                       for v in a['fashion']['variants']): continue
            expected.append(p['sku'])
        t=traces['BASE-'+case]
        actual=sorted(set(re.findall(r'FP-\d{3}',t.get('renderer',{}).get('content') or '')))
        rows.append(dict(id=case,expectedAll=expected,expectedDisplayed=expected[:5],actual=actual,
                         status='PASS' if actual==expected[:5] else 'FAIL'))
    return rows


def main():
    frozen=json.loads((TARGET/'frozen.json').read_text(encoding='utf-8'))
    raw=json.loads((TARGET/'layers.json').read_text(encoding='utf-8'))
    traces={x['id']:x for x in raw['traces']}
    rows=[]
    for case in frozen['cases']:
        t=traces.get(case['id'],{})
        d=t.get('decision',{})
        rows.append(check(case,t.get('renderer',{}).get('content') or '',d.get('decision'),
                          facts=d.get('evidence',{}).get('requestedFacts',[]) if d.get('evidence') else []))
    held=[]
    for case in json.loads((ROOT/'backend/src/test/resources/fp12-final-heldout.json').read_text(encoding='utf-8')):
        t=traces.get(case['id'],{})
        held.append(check(case,t.get('renderer',{}).get('content') or '',t.get('decision',{}).get('decision')))
    result=dict(method='READ_ONLY_REAL_MODEL_SPRING_POSTGRES; not HTTP worker E2E',cases=rows,filters=filters(frozen,traces),
                finalHeldOut=held,
                executionErrors=[dict(id=t['id'],errorType=t.get('errorType')) for t in traces.values() if t.get('execution')!='EXECUTED_REAL_MODEL_DB'])
    (TARGET/'read-only-verdicts.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps(dict(groups={g:dict(Counter(x['status'] for x in rows if x['group']==g)) for g in sorted({x['group'] for x in rows})},
                          filters=dict(Counter(x['status'] for x in result['filters'])),failures=[x for x in rows if x['status']!='PASS'],
                          finalHeldOut=dict(Counter(x['status'] for x in held)),heldOutFailures=[x for x in held if x['status']!='PASS'],
                          executionErrors=result['executionErrors']),ensure_ascii=False,indent=2))


if __name__ == '__main__':main()
