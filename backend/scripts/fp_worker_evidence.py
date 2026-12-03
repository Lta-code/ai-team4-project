"""Correlate private HTTP QA ACKs with real worker predictions/logs; export no runtime IDs."""
from decimal import Decimal, ROUND_HALF_UP
import json
import os
import re
import subprocess
import uuid
from fp_verify import ROOT, TARGET


def run():
    private=json.loads((TARGET/'http-private.json').read_text(encoding='utf-8'))
    identifiers=','.join("'"+str(uuid.UUID(m['messageId']))+"'::uuid" for m in private['messages'])
    sql="""BEGIN READ ONLY; SELECT json_agg(json_build_object('messageId',p.message_id,
        'rawIntent',p.intent_code,'confidence',p.confidence::text,'decision',p.decision,'modelVersion',v.version))
        FROM public.intent_predictions p JOIN public.model_versions v ON v.id=p.model_version_id
        WHERE p.message_id=ANY(ARRAY[%s]); COMMIT;""" % identifiers
    result=subprocess.run([r'C:\Program Files\PostgreSQL\17\bin\psql.exe','-X','-w','-qAt','-v','ON_ERROR_STOP=1',
        '-h','127.0.0.1','-U','ai_chatbot_app','-d','ai_chatbot_dev'],input=sql,capture_output=True,text=True,encoding='utf-8',check=True,
        env=dict(os.environ,PGPASSWORD=os.environ['DB_PASSWORD'],PGCLIENTENCODING='UTF8'))
    predictions={p['messageId']:p for p in json.loads(result.stdout)}
    wires={w['id']:w for w in json.loads((TARGET/'http.json').read_text(encoding='utf-8'))['results']}
    traces={t['id']:t for t in json.loads((TARGET/'layers.json').read_text(encoding='utf-8'))['traces']}
    reasons={}
    for line in (TARGET/'backend-gte.stdout.log').read_text(encoding='utf-8',errors='replace').splitlines():
        match=re.search(r'messageId=([0-9a-f-]{36}).*decisionReason=([A-Z_]+)',line)
        if match:reasons[match[1]]=match[2]
    rows=[]
    for message in private['messages']:
        case=message['id'];wire=wires[case];pred=predictions.get(message['messageId'])
        if pred:
            value={k:v for k,v in pred.items() if k!='messageId'}
            value.update(id=case,execution='HTTP_WORKER_PERSISTED_PREDICTION',workerLogReason=reasons.get(message['messageId']))
            if case in traces:
                assert pred['decision']==traces[case]['decision']['decision'],case
                assert pred['rawIntent']==traces[case]['model']['intent'],case
            assert pred['modelVersion']=='phobert-joint-v1'
        else:
            assert wire['conversationStatus']=='WAITING_AGENT' and 'SYSTEM' in wire['senderTypes'],case
            value=dict(id=case,execution='HTTP_HANDOFF_WITHOUT_MODEL_PREDICTION',note='Explicit human requests may be handled before ML; no raw inference invented')
        rows.append(value)
    for case in ['IDENTITY-FP-005-080','IDENTITY-FP-016-300','IDENTITY-FP-030-580']:
        actual=next(r for r in rows if r['id']==case)
        raw=Decimal(str(traces[case]['model']['confidence'])).quantize(Decimal('0.00001'),rounding=ROUND_HALF_UP)
        assert Decimal(actual['confidence'])==raw and raw<Decimal('.80') and actual['decision']=='AUTO_REPLY'
    (TARGET/'worker.json').write_text(json.dumps(dict(method='Actual HTTP ACK -> PostgreSQL prediction -> worker log; IDs used privately and removed from export',
        separateReadOnlyInference=True,results=rows,predictions=len(predictions),cases=len(rows)),ensure_ascii=False,indent=2),encoding='utf-8')
    print('WORKER evidence',len(rows),'cases;',len(predictions),'real predictions; low-confidence original labels/scores preserved')


if __name__=='__main__':run()
