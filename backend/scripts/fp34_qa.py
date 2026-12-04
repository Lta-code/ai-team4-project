"""Bounded FP.3/4 real worker/history acceptance. Localhost only; no cleanup or credential persistence."""
import hashlib
import json
import os
from pathlib import Path
import secrets
import time
import uuid
from customer_auth_qa import Client, StompProbe

OUT = Path('target/fp34')
BASE = 'http://127.0.0.1:8080'


def run():
    OUT.mkdir(parents=True, exist_ok=True)
    rows, examples = [], []
    c = Client(BASE)
    catalog = c.request('/api/v1/products?page=0&pageSize=50')['products']
    products = {p['sku']: p for p in catalog}
    assert len(products) == 30
    p = products['FP-001']
    pair = next(v for v in p['attributes']['inventory']['variants'] if v['color'] == 'đen' and v['size'] == 'L')
    assert p['stockQty'] == 80 and float(p['price']) == 249000 and pair['stockQty'] == 17
    cid, auth = c.guest()
    private = dict(createdConversations=[cid])
    (OUT/'http-private.local.json').write_text(json.dumps(private), encoding='utf-8')

    def record(case, evidence):
        rows.append(dict(id=case, status='RUNTIME_PASS', evidence=evidence))
        (OUT/'http.local.json').write_text(json.dumps(dict(method='Real PhoBERT/Spring worker/PostgreSQL REST history',
            jarSha256=hashlib.sha256(Path('target/chatbot-backend-0.1.0.jar').read_bytes()).hexdigest(),
            results=rows, examples=examples), ensure_ascii=False, indent=2), encoding='utf-8')
        print(case, 'RUNTIME_PASS', flush=True)

    def ask(text, expected_status='BOT_ACTIVE'):
        key = str(uuid.uuid4())
        ack = c.send(cid, auth, text, key=key)
        for _ in range(80):
            page = c.request(f'/api/v1/conversations/{cid}/messages?afterSeq={ack["sequenceNo"]}&pageSize=10', auth=auth)
            replies = [m for m in page['messages'] if m['senderType'] != 'CUSTOMER']
            if replies:
                assert page['status'] == expected_status
                return replies[0], key, ack
            time.sleep(.15)
        raise AssertionError('Timed out awaiting actual worker reply')

    def card(message, sku):
        assert message['metadataVersion'] == 1 and message['replyKind'] == 'PRODUCT'
        found = next(p for p in message['suggestedProducts'] if p['sku'] == sku)
        expected = products[sku]
        assert found['name'] == expected['name'] and found['stockQty'] == expected['stockQty']
        assert float(found['price']) == float(expected['price'])
        return found

    first, first_key, first_ack = ask('Xem chi tiết FP-001')
    card(first, 'FP-001')
    assert all('FP-001' in q['message'] for q in first['quickReplyActions'])
    assert first['quickReplies'] == [q['message'] for q in first['quickReplyActions']]
    record('HTTP-01', 'Exact canonical card + legacy strings + typed actions; text facts retained')
    exact, _, _ = ask('Tìm áo thun đen size L dưới 300k')
    exact_card = card(exact, 'FP-001')
    assert len(exact['suggestedProducts']) == 1 and exact_card['matchedVariant'] == dict(color='đen', size='L', stockQty=17)
    examples.append(dict(input='Tìm áo thun đen size L dưới 300k', content=exact['content'], replyKind=exact['replyKind'],
                         sku='FP-001', price=exact_card['price'], total=exact_card['stockQty'], matchedVariant=exact_card['matchedVariant']))
    record('HTTP-02', '249000 VND; total80; exact đen/L17; BOT_ACTIVE')
    boundary, _, _ = ask('Tìm áo thun không quá 249k')
    wanted = {p['sku'] for p in catalog if p['category'] == 'ao_thun' and float(p['price']) <= 249000}
    assert {p['sku'] for p in boundary['suggestedProducts']} == wanted == {'FP-001', 'FP-002'}
    assert all(float(p['price']) <= 249000 for p in boundary['suggestedProducts'])
    record('HTTP-03', 'Inclusive249k: FP-001 + FP-002; no boundary violation')
    zero, _, _ = ask('FP-030 còn hàng không?')
    assert card(zero, 'FP-030')['stockQty'] == 0
    examples.append(dict(input='FP-030 còn hàng không?', content=zero['content'], sku='FP-030', stockQty=0, replyKind=zero['replyKind']))
    record('HTTP-04', 'FP-030 known zero; no unknown-to-zero coercion')
    for case, text in [('HTTP-05', 'Tìm áo thun dưới 1k'), ('HTTP-06', 'FP-999 giá bao nhiêu?')]:
        reply, _, _ = ask(text)
        assert not reply.get('suggestedProducts') and reply['content']
        record(case, 'Safe text; no fabricated cards or automatic relaxed query')
    greeting, _, _ = ask('Xin chào')
    assert greeting['replyKind'] == 'GENERAL' and not greeting['suggestedProducts'] and len(greeting['quickReplyActions']) == 3
    assert [q['message'] for q in greeting['quickReplyActions']] == ['Tìm áo thun', 'Tìm quần jeans nam', 'Tìm áo khoác dưới 500k']
    negated, _, _ = ask('Tôi không muốn gặp nhân viên')
    assert negated['content'] and not negated.get('suggestedProducts')
    examples.append(dict(input='Xin chào', content=greeting['content'], replyKind=greeting['replyKind'], quickReplyActions=greeting['quickReplyActions']))
    record('HTTP-07', 'Approved greeting +3 supported actions; negated handoff stays BOT_ACTIVE')

    suffix = uuid.uuid4().hex[:10]
    password = secrets.token_urlsafe(20)
    username = 'qa_fp34_' + suffix
    registered = c.request('/api/v1/customer/auth/register', dict(fullName='Khách QA FP34', username=username,
        email=username+'@example.test', password=password, confirmPassword=password), expected=201)
    c.request('/api/v1/auth/unified-login', dict(identifier=username, password=password))
    c.request('/api/v1/customer/auth/attach-guest', {}, auth)
    fresh = c.history(cid, auth)
    assert next(m for m in fresh['messages'] if m['messageId'] == first['messageId']) == first
    private['createdCustomer'] = registered['id']
    (OUT/'http-private.local.json').write_text(json.dumps(private), encoding='utf-8')
    record('HTTP-08', 'Unified Customer login + verified Guest attach; history keeps exact snapshot')
    before = c.history(cid, auth)
    replay = c.send(cid, auth, 'Xem chi tiết FP-001', key=first_key, expected=200)
    assert replay['messageId'] == first_ack['messageId'] and c.history(cid, auth)['messages'] == before['messages']
    record('HTTP-09', 'Retry same clientMessageId returns same ACK; no new BOT or modified snapshot')
    notice, _, _ = ask('Tôi muốn gặp nhân viên tư vấn', 'WAITING_AGENT')
    assert notice['senderType'] == 'SYSTEM' and not notice.get('suggestedProducts') and not notice.get('quickReplyActions')
    record('HTTP-10', 'Explicit human -> WAITING_AGENT; no new bot actions/cards')

    staff, admin = Client(BASE), Client(BASE)
    tokens = []
    try:
        for role, client in [('STAFF', staff), ('ADMIN', admin)]:
            login = client.request('/api/v1/auth/unified-login', dict(identifier=os.environ['QA_'+role+'_EMAIL'], password=os.environ['QA_'+role+'_PASSWORD']))
            tokens.append((client, 'Bearer '+login['accessToken']))
        st, ad = tokens[0][1], tokens[1][1]
        admin.request(f'/api/v1/staff/conversations/{cid}/claim', {}, ad, 403)
        admin.send(cid, ad, 'QA must be denied', staff=True, expected=403)
        seen = False
        for page in range(10):
            q = staff.request(f'/api/v1/staff/queue?page={page}&pageSize=50', auth=st)
            if any(row['conversationId'] == cid for row in q['conversations']): seen = True
            if not q['hasMore']: break
        assert seen
        staff.history(cid, st, staff=True, expected=403)
        staff.request(f'/api/v1/staff/conversations/{cid}/claim', {}, st)
        assigned = staff.history(cid, st, staff=True)
        assert next(m for m in assigned['messages'] if m['messageId'] == exact['messageId']) == exact
        staff.send(cid, st, 'QA FP34 Staff đã nhận snapshot.', staff=True)
        assert c.history(cid, auth)['messages'][-1]['senderType'] == 'STAFF'
        old_bot = sum(m['senderType'] == 'BOT' for m in assigned['messages'])
        c.send(cid, auth, 'QA FP34 khách đã nhận, FP-001 giá bao nhiêu?')
        time.sleep(1)
        final = staff.history(cid, st, staff=True)
        assert final['messages'][-1]['senderType'] == 'CUSTOMER' and sum(m['senderType'] == 'BOT' for m in final['messages']) == old_bot
        record('HTTP-11', 'FIFO queue sees Customer; ADMIN claim/reply403; Staff preclaim history403, claim200; snapshot history; bidirectional; no BOT after claim')
        outsider = Client(BASE)
        outsider.history(cid, auth, expected=404)
        assert c.request('/api/v1/products?page=0&pageSize=50')['products'] == catalog
        record('HTTP-12', 'Anonymous cannot read Customer-bound conversation even holding Guest token; catalog exactly unchanged')
    finally:
        for client, token in tokens:
            client.request('/api/v1/auth/logout', {}, token)
        c.request('/api/v1/customer/auth/logout', {})
    print('FP34 HTTP 12/12 RUNTIME_PASS; raw/private IDs remain ignored', flush=True)


def ws_check():
    """Focused check for the actual5173 Origin/proxy; not a substitute for browser acceptance."""
    import base64
    import socket
    from contextlib import closing

    class OriginProbe(StompProbe):
        def __init__(self, origin):
            self.socket = socket.create_connection(('127.0.0.1', 5173), timeout=5)
            self.reader = self.socket.makefile('rb')
            key = base64.b64encode(secrets.token_bytes(16)).decode()
            self.socket.sendall(('GET /ws/chat HTTP/1.1\r\nHost: 127.0.0.1:5173\r\nUpgrade: websocket\r\n'
                'Connection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Protocol: v12.stomp\r\n'
                'Sec-WebSocket-Key: '+key+'\r\nOrigin: '+origin+'\r\n\r\n').encode())
            assert b' 101 ' in self.reader.readline(), 'Actual5173 Origin must handshake101 via Vite proxy'
            while self.reader.readline() != b'\r\n': pass

    c = Client(BASE)
    cid, auth = c.guest()
    (OUT/'ws-private.local.json').write_text(json.dumps(dict(createdConversations=[cid])), encoding='utf-8')
    rows = []
    with closing(OriginProbe('http://127.0.0.1:5173')) as guest:
        guest.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:'+auth+'\n\n')
        assert guest.frame().startswith('CONNECTED\n')
        guest.send(f'SUBSCRIBE\nid:fp34-guest\ndestination:/user/queue/conversations/{cid}/messages\nack:auto\n\n')
        c.send(cid, auth, 'FP-001 giá bao nhiêu?')
        assert guest.frame().startswith('MESSAGE\n')
        for _ in range(40):
            page = c.history(cid, auth)
            bot = next((m for m in page['messages'] if m['senderType']=='BOT'), None)
            if bot: break
            time.sleep(.15)
        assert bot and bot['metadataVersion']==1 and bot['suggestedProducts'][0]['sku']=='FP-001'
        rows.append(dict(id='WS-01', status='RUNTIME_PASS', origin='http://127.0.0.1:5173',
                         evidence='101 + Guest CONNECTED1.2 + subscribed MESSAGE_CREATED + REST metadataVersion1'))
    staff = Client(BASE)
    login = staff.request('/api/v1/auth/unified-login', dict(identifier=os.environ['QA_STAFF_EMAIL'],password=os.environ['QA_STAFF_PASSWORD']))
    token = 'Bearer '+login['accessToken']
    try:
        with closing(OriginProbe('http://localhost:5173')) as probe:
            probe.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:'+token+'\n\n')
            assert probe.frame().startswith('CONNECTED\n')
            probe.send('SUBSCRIBE\nid:fp34-staff\ndestination:/user/queue/staff-events\nack:auto\n\n')
            c.request(f'/api/v1/conversations/{cid}/handoff', {}, auth, 202)
            found = False
            for _ in range(4):
                frame = probe.frame()
                if frame.startswith('MESSAGE\n'):
                    payload = json.loads(frame.split('\n\n',1)[1])
                    if payload.get('conversationId') == cid:
                        found = payload['type']=='CONVERSATION_UPDATED' and payload['status']=='WAITING_AGENT'
                        break
            assert found
            rows.append(dict(id='WS-02',status='RUNTIME_PASS',origin='http://localhost:5173',
                             evidence='101 + Staff CONNECTED1.2 + subscribed queue notification for own QA Handoff'))
    finally:
        staff.request('/api/v1/auth/logout', {}, token)
    (OUT/'ws.local.json').write_text(json.dumps(dict(method='Actual Vite5173 WebSocket proxy and Spring STOMP; not Browser PASS',results=rows),indent=2),encoding='utf-8')
    print('WS 2/2 RUNTIME_PASS; Guest/Staff CONNECTED and notifications; no source WS changes',flush=True)


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ws-only', action='store_true')
    ws_check() if parser.parse_args().ws_only else run()
