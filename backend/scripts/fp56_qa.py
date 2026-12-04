"""FP.5/6: max18 distinct worker scenarios; localhost, no cleanup, no credential persistence."""
import hashlib
import json
import os
from pathlib import Path
import time
import uuid
from customer_auth_qa import Client, StompProbe

OUT=Path('target/fp56')
BASE='http://127.0.0.1:8080'

def run():
    OUT.mkdir(parents=True,exist_ok=True)
    c=Client(BASE)
    catalog=c.request('/api/v1/products?page=0&pageSize=50')['products']
    products={p['sku']:p for p in catalog}
    rows=[];examples=[]
    def card(m,sku):
        result=next(p for p in m.get('suggestedProducts',[]) if p['sku']==sku)
        actual=products[sku]
        assert result['name']==actual['name'] and float(result['price'])==float(actual['price']) and result['stockQty']==actual['stockQty']
        return result
    questions=[
        'Tôi cao 1m75, nặng 70kg, mặc áo thun size gì?',
        'Tôi cao 1m70, nặng 65 cân.',
        'Tôi cao 5m, nặng 70kg, mặc áo thun size gì?',
        'So sánh FP-001 và FP-002.',
        'FP-001 và FP-002 cái nào rẻ hơn?',
        'So sánh FP-001.',
        'Tìm áo thun đen size L dưới 300k.',
        'Tìm áo thun dưới 150k.',
        'Tìm áo thun tuyệt đối không quá 150k.',
        'Tìm áo thun dưới 1k.',
        'FP-030 còn hàng không?',
        'FP-999 giá bao nhiêu?',
        'Shop bán những loại quần nào?',
        'Tôi có thể đổi size không?',
        'Tôi có được kiểm hàng trước khi nhận không?',
        'Cảm ơn bạn nhé.',
        'Tôi không cần gặp nhân viên.',
        'Tôi muốn gặp nhân viên tư vấn.'
    ]
    for i,text in enumerate(questions,1):
        cid,auth=c.guest();key=str(uuid.uuid4());ack=c.send(cid,auth,text,key=key)
        m=None;history=None
        for _ in range(100):
            history=c.history(cid,auth)
            replies=[x for x in history['messages'] if x['senderType']!='CUSTOMER']
            if replies: m=replies[-1];break
            time.sleep(.2)
        assert m is not None, f'HTTP-{i:02d} worker timeout'
        try:
            content=m['content'];cards=m.get('suggestedProducts') or []
            assert history['status']==('WAITING_AGENT' if i==18 else 'BOT_ACTIVE')
            if i==1:
                assert all(x in content for x in ['175 cm','70 kg','tham khảo','SYNTHETIC_DEMO_GUIDELINE'])
                assert cards and card(m,'FP-001')
            elif i==2: assert 'loại trang phục' in content and not cards
            elif i==3: assert 'kiểm tra lại' in content and not cards
            elif i in (4,5):
                assert len(cards)==2 and {p['sku'] for p in cards}=={'FP-001','FP-002'}
                card(m,'FP-001');card(m,'FP-002')
                difference=abs(float(products['FP-001']['price'])-float(products['FP-002']['price']))
                assert str(int(difference))+' VND' in content
                assert 'FP-002 rẻ hơn FP-001' in content
            elif i==6: assert 'hai' in content and not cards
            elif i==7:
                pair=card(m,'FP-001')['matchedVariant'];assert len(cards)==1 and pair==dict(color='đen',size='L',stockQty=17)
                assert c.send(cid,auth,text,key=key,expected=200)['messageId']==ack['messageId']
                assert c.history(cid,auth)['messages']==history['messages']
            elif i==8:
                assert 'Sản phẩm thay thế để tham khảo' in content and 'vượt ngưỡng ngân sách' in content
                for p in cards:
                    card(m,p['sku']);gap=float(p['price'])-150000
                    assert 0<=gap<=30000 and p['category']=='ao_thun' and p['stockQty']>0
                assert cards
            elif i in (9,10,12): assert not cards
            elif i==11: assert card(m,'FP-030')['stockQty']==0 and '0' in content
            elif i==13:
                for category in {p['category'] for p in catalog if p['category'].startswith('quan_')}:
                    label={'quan_jeans':'quần jeans','quan_kaki':'quần kaki','quan_short':'quần short'}[category]
                    assert label in content
                assert 'áo thun' not in content and not cards
            elif i==14: assert all(x in content for x in ['7 ngày','nguyên nhãn','chưa qua sử dụng']) and not cards and 'mã đơn' not in content
            elif i==15: assert 'chưa có thông tin' in content and not cards
            elif i==16: assert 'rất vui' in content and not cards
            elif i==17: assert not cards
            elif i==18:
                assert m['senderType']=='SYSTEM' and not cards
                staff=Client(BASE);admin=Client(BASE)
                st=staff.request('/api/v1/auth/unified-login',dict(identifier=os.environ['QA_STAFF_EMAIL'],password=os.environ['QA_STAFF_PASSWORD']))
                ad=admin.request('/api/v1/auth/unified-login',dict(identifier=os.environ['QA_ADMIN_EMAIL'],password=os.environ['QA_ADMIN_PASSWORD']))
                st='Bearer '+st['accessToken'];ad='Bearer '+ad['accessToken']
                try:
                    found=False
                    for page in range(20):
                        q=staff.request(f'/api/v1/staff/queue?page={page}&pageSize=50',auth=st)
                        found|=any(x['conversationId']==cid for x in q['conversations'])
                        if not q['hasMore']:break
                    assert found
                    admin.request(f'/api/v1/staff/conversations/{cid}/claim',{},ad,403)
                    staff.history(cid,st,staff=True,expected=403)
                    staff.request(f'/api/v1/staff/conversations/{cid}/claim',{},st)
                    staff.send(cid,st,'QA FP56 staff response',staff=True)
                    assert c.history(cid,auth)['messages'][-1]['senderType']=='STAFF'
                    c.send(cid,auth,'QA FP56 customer response FP-001 giá bao nhiêu?')
                    time.sleep(.8)
                    h=staff.history(cid,st,staff=True)
                    assert h['status']=='AGENT_ACTIVE' and h['messages'][-1]['senderType']=='CUSTOMER' and not any(x['senderType']=='BOT' for x in h['messages'])
                    # Two real STOMP connections and assigned conversation message notifications.
                    probes=[]
                    try:
                        for token in (auth,st):
                            ws=StompProbe(BASE);probes.append(ws)
                            ws.send(f'CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:{token}\nheart-beat:0,0\n\n')
                            assert ws.frame().startswith('CONNECTED')
                            ws.send(f'SUBSCRIBE\nid:qa-fp56\ndestination:/user/queue/conversations/{cid}/messages\nack:auto\n\n')
                        time.sleep(.3)
                        sent=staff.send(cid,st,'QA FP56 notification smoke',staff=True)
                        for ws in probes:
                            frame=ws.frame()
                            assert frame.startswith('MESSAGE') and sent['messageId'] in frame
                    finally:
                        for ws in probes:ws.close()
                finally:
                    for client,token in [(staff,st),(admin,ad)]:client.request('/api/v1/auth/logout',{},token)
            for p in cards:card(m,p['sku'])
            rows.append(dict(id=f'HTTP-{i:02d}',status='RUNTIME_PASS'))
            if i in (1,4,7,8,14):examples.append(dict(input=text,content=content,metadataVersion=m.get('metadataVersion'),replyKind=m.get('replyKind'),suggestedProducts=cards))
            print(f'HTTP-{i:02d} RUNTIME_PASS',flush=True)
        except Exception:
            rows.append(dict(id=f'HTTP-{i:02d}',status='FAIL',content=m['content'],replyKind=m.get('replyKind')))
            print(f'HTTP-{i:02d} FAIL',flush=True)
        (OUT/'http.local.json').write_text(json.dumps(dict(jarSha256=hashlib.sha256(Path('target/chatbot-backend-0.1.0.jar').read_bytes()).hexdigest(),results=rows,examples=examples),ensure_ascii=False,indent=2),encoding='utf-8')
    assert all(r['status']=='RUNTIME_PASS' for r in rows),'See compact local HTTP results'

if __name__=='__main__':run()
