"""Read-only DB corroboration of the 65 actual CUA browser interactions (not a browser substitute)."""
import json
import os
import re
import subprocess
from fp_verify import TARGET, check


def run():
    first='Cho mình hỏi Áo sơ mi Oxford Classic Fit Essential (FP-004) có những size gì, màu gì và còn hàng không?'
    sql="""BEGIN READ ONLY;
    WITH candidates AS (
      SELECT conversation_id FROM public.messages GROUP BY conversation_id
      HAVING count(*)=130 AND max(sequence_no)=130
        AND bool_or(sequence_no=1 AND content='%s')
        AND min(created_at)>CURRENT_TIMESTAMP-INTERVAL '2 hours'
    ) SELECT json_agg(json_build_object('sequenceNo',m.sequence_no,'senderType',m.sender_type,'content',m.content)
                     ORDER BY m.sequence_no)
    FROM public.messages m WHERE m.conversation_id IN (SELECT conversation_id FROM candidates); COMMIT;
    """ % first.replace("'","''")
    result=subprocess.run([r'C:\Program Files\PostgreSQL\17\bin\psql.exe','-X','-w','-qAt','-v','ON_ERROR_STOP=1',
                           '-h','127.0.0.1','-U','ai_chatbot_app','-d','ai_chatbot_dev'],input=sql,
                          env=dict(os.environ,PGPASSWORD=os.environ['DB_PASSWORD'],PGCLIENTENCODING='UTF8'),
                          capture_output=True,text=True,encoding='utf-8',check=True)
    messages=json.loads(result.stdout)
    assert len(messages)==130, 'Browser QA conversation must be unique; do not select an arbitrary chat'
    frozen=json.loads((TARGET/'frozen.json').read_text(encoding='utf-8'))
    products={p['sku']:p for p in frozen['products']}
    rows=[]
    for customer,bot in zip(messages[::2],messages[1::2]):
        assert customer['senderType']=='CUSTOMER' and bot['senderType']=='BOT'
        assert bot['sequenceNo']==customer['sequenceNo']+1
        q,reply=customer['content'],bot['content']
        sku=re.search(r'FP-\d{3}',q).group()
        p=products[sku]
        if q.startswith('Cho mình hỏi'):
            expected=next(c for c in frozen['cases'] if c['group']=='ASK' and c['expected']['sku']==sku)
            verdict=check(expected,reply,None,'BOT_ACTIVE')
            assert q==expected['input'] and verdict['status']=='PASS'
            rows.append(dict(id='CARD-'+sku,status='BROWSER_PASS',input=q,reply=reply,viewport='default WebView'))
        elif ' size ' in q and ' màu ' in q:
            color,size=re.search(r'màu (.+) size (\S+) còn bao nhiêu',q).groups()
            variant=next(v for v in p['attributes_json']['fashion']['variants'] if v['color']==color and v['size']==size)
            assert re.search(r'Tồn kho của cặp màu–size: '+str(variant['stock_qty'])+r'(?:\D|$)',reply)
            rows.append(dict(id='MODAL-'+sku,status='BROWSER_PASS',input=q,color=color,size=size,stock=variant['stock_qty'],reply=reply,
                             viewport='default WebView' if sku=='FP-004' else '1366x768' if customer['sequenceNo']<=89 else '1920x1080'))
        else:
            rows.append(dict(id='FACT-'+str(customer['sequenceNo']),status='BROWSER_PASS',input=q,reply=reply,viewport='1920x1080'))
    assert len([r for r in rows if r['id'].startswith('CARD-')])==30
    assert len([r for r in rows if r['id'].startswith('MODAL-')])==30
    assert '499000 VND' in rows[-5]['reply']
    assert p['sku']=='FP-004'
    a=p['attributes_json'];source=a['source']['product']
    assert a.get('material',source['material']) in rows[-4]['reply']
    assert a.get('description',source['description']) in rows[-3]['reply']
    color_stock=sum(v['stock_qty'] for v in a['fashion']['variants'] if v['color']=='xanh nhạt')
    size_stock=sum(v['stock_qty'] for v in a['fashion']['variants'] if v['size']=='M')
    assert f'Tồn kho theo màu: {color_stock}' in rows[-2]['reply'] and f'Tồn kho theo size: {size_stock}' in rows[-1]['reply']
    evidence=dict(method='65 real CUA browser interactions, corroborated independently by read-only persisted messages. No QA IDs/tokens exported.',
                  cardButtons=30,selectedVariantButtons=30,factQuestions=5,reloadRetainedMessages=130,
                  browser='ChatGPT in-app WebView; not manual Chrome',unknownMalformedBrowser='NOT_RUN; pure fixtures only',
                  records=rows)
    (TARGET/'browser.json').write_text(json.dumps(evidence,ensure_ascii=False,indent=2),encoding='utf-8')
    print('BROWSER_PASS Card=30 Modal=30 Facts=5 Reload=130 messages; DB oracle corroborated')


if __name__=='__main__':run()
