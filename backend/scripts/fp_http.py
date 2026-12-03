"""FP.1/2 HTTP worker acceptance on the single running demo Backend. No credentials persisted."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re
import time
from customer_auth_qa import Client
from fp_verify import TARGET, check
from fp_verify import ROOT


def run(base, regression=False):
    frozen=json.loads((TARGET/'frozen.json').read_text(encoding='utf-8'))
    layers=json.loads((TARGET/'read-only-verdicts.json').read_text(encoding='utf-8'))
    trace_inputs=json.loads((TARGET/'inputs.json').read_text(encoding='utf-8'))
    by_id={x['id']:x['input'] for x in trace_inputs}
    client=Client(base)
    catalog=client.request('/api/v1/products?page=0&pageSize=50')['products']
    assert len(catalog)==30 and all('inventory' in p['attributes'] for p in catalog), 'Backend must load FP.2 before worker QA'
    for p in frozen['products']:
        actual=next(a for a in catalog if a['sku']==p['sku'])
        assert actual['stockQty']==sum(v['stock_qty'] for v in p['attributes_json']['fashion']['variants'])
    cid, auth=client.guest()
    # Private local IDs retained only in ignored target; never persist guest credentials.
    private=dict(baseUrl=base,createdConversations=[cid],messages=[])
    def save_private():
        (TARGET/'http-private.json').write_text(json.dumps(private),encoding='utf-8')
    save_private()
    results=[]
    started=time.monotonic()
    cases=frozen['cases']+[dict(id='FILTER-'+x['id'],group='FILTER',input=by_id['BASE-'+x['id']],expected=x)
                           for x in layers['filters']]
    cases += json.loads((ROOT/'backend/src/test/resources/fp12-final-heldout.json').read_text(encoding='utf-8'))
    if regression:
        # Transport/component parity is separate from the retained business verdicts of the old 175-case audit.
        source=json.loads((TARGET/'layers.json').read_text(encoding='utf-8'))
        cases += [dict(id=t['id'],group='BASE_PARITY',input=t['input'],expected=dict(
            decision=t['decision']['decision'],content=t.get('renderer',{}).get('content'))) for t in source['traces'] if t['id'].startswith('BASE-')]
    for case in cases:
        ack=client.send(cid,auth,case['input'])
        private['messages'].append(dict(id=case['id'],conversationId=cid,messageId=ack['messageId']))
        page=None
        for _ in range(120):
            page=client.request(f'/api/v1/conversations/{cid}/messages?afterSeq={ack["sequenceNo"]}&pageSize=10',auth=auth)
            replies=[m for m in page['messages'] if m['senderType']!='CUSTOMER']
            if replies:break
            time.sleep(.1)
        content='\n'.join(m['content'] for m in page['messages'] if m['senderType']!='CUSTOMER')
        if case['group']=='BASE_PARITY':
            wanted=case['expected']
            passed=page['status']=='WAITING_AGENT' and any(m['senderType']=='SYSTEM' for m in page['messages']) if wanted['decision']=='HANDOFF' else page['status']=='BOT_ACTIVE' and content==wanted['content']
            verdict=dict(id=case['id'],group='BASE_PARITY',status='PASS' if passed else 'FAIL',errors=[] if passed else ['worker_component_parity'],
                         businessVerdict='See retained 175-case matrix; parity alone is not business acceptance')
        elif case['group']=='FILTER':
            actual=sorted(set(re.findall(r'FP-\d{3}',content)))
            errors=[] if actual==case['expected']['expectedDisplayed'] and page['status']=='BOT_ACTIVE' else ['filter']
            verdict=dict(id=case['id'],group='FILTER',status='PASS' if not errors else 'FAIL',errors=errors)
        else:
            # REST does not expose decision reason. Assert the actual grounded reply/status, never borrow a trace reason.
            verdict=check(case,content,None,page['status'])
        verdict.update(input=case['input'],content=content,conversationStatus=page['status'],
                       execution='HTTP_REAL_WORKER',senderTypes=[m['senderType'] for m in page['messages']],
                       ackHttp=201,historyHttp=200)
        results.append(verdict)
        (TARGET/'http.json').write_text(json.dumps(dict(baseUrl=base,results=results,elapsedSeconds=round(time.monotonic()-started,2)),
                                                 ensure_ascii=False,indent=2),encoding='utf-8')
        if len(results)%30==0 or verdict['status']=='FAIL':print(case['id'],verdict['status'],len(results),flush=True)
        if len(results)%30==0:save_private()
        if page['status']!='BOT_ACTIVE':
            cid,auth=client.guest()
            private['createdConversations'].append(cid)
            save_private()
    save_private()
    print(json.dumps({g:dict(Counter(x['status'] for x in results if x['group']==g)) for g in sorted({x['group'] for x in results})}))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url',default='http://127.0.0.1:8080')
    parser.add_argument('--regression',action='store_true')
    args=parser.parse_args()
    if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d{1,5}',args.base_url):parser.error('Local demo only')
    run(args.base_url,args.regression)
