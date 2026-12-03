"""Local HTTP/STOMP hotfix acceptance. Credentials stay in environment/memory; no deletes.

Use --fill-queue to create the minimum Guest QA sessions needed to exceed 50 waiting.
Every created conversation is recorded for deliberate, backed-up soft cleanup afterwards.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
import json
import os
from pathlib import Path
import re
from threading import Barrier
import time
import uuid

from customer_auth_qa import Client, StompProbe


def run(base, output, fill_queue=False):
    rows, created = [], []
    output.parent.mkdir(parents=True, exist_ok=True)

    def check(case, passed, evidence):
        rows.append(dict(id=case, status='RUNTIME_PASS' if passed else 'FAIL', evidence=evidence))
        output.write_text(json.dumps(dict(baseUrl=base, results=rows, createdConversations=created),
                                     ensure_ascii=False, indent=2), encoding='utf-8')
        print(case, rows[-1]['status'], flush=True)
        assert passed, case

    def new_guest(client):
        cid, token = client.guest()
        created.append(cid)
        output.write_text(json.dumps(dict(baseUrl=base, results=rows, createdConversations=created),
                                     ensure_ascii=False, indent=2), encoding='utf-8')
        return cid, token

    def actor(role):
        client = Client(base)
        value = client.request('/api/v1/auth/unified-login',
            dict(identifier=os.environ['QA_' + role + '_EMAIL'], password=os.environ['QA_' + role + '_PASSWORD']))
        assert value['role'] == ('STAFF' if role.startswith('STAFF') else role)
        return client, 'Bearer ' + value['accessToken']

    def queue(client, token):
        all_rows, pages = [], []
        for page in range(1000):
            value = client.request(f'/api/v1/staff/queue?page={page}&pageSize=50', auth=token)
            all_rows.extend(value['conversations'])
            pages.append(dict(page=page, count=len(value['conversations']), hasMore=value['hasMore']))
            if not value['hasMore']:
                return all_rows, pages
        raise AssertionError('Queue pagination limit reached')

    def reply(client, cid, token, text):
        ack = client.send(cid, token, text)
        for _ in range(60):
            history = client.history(cid, token)
            if any(int(m['sequenceNo']) > int(ack['sequenceNo']) for m in history['messages']):
                return ack, history
            time.sleep(.2)
        raise AssertionError('Worker reply timed out')

    negatives = ['Tôi chưa cần gặp nhân viên', 'Tôi không cần gặp nhân viên', 'Tôi chưa muốn gặp nhân viên',
                 'Đừng chuyển tôi sang nhân viên', 'Tôi chỉ muốn AI tư vấn thôi',
                 "Bạn tôi nói 'tôi muốn gặp nhân viên', tôi muốn tìm áo thun"]
    for i, text in enumerate(negatives, 1):
        guest = Client(base)
        cid, token = new_guest(guest)
        ack, history = reply(guest, cid, token, text)
        check(f'NEG-FRESH-{i:02}', history['status'] == 'BOT_ACTIVE'
              and all(m['senderType'] != 'SYSTEM' for m in history['messages']),
              dict(input=text, conversationId=cid, customerMessageId=ack['messageId'], history=history))
        reply(guest, cid, token, 'Xin chào shop')
        ack, history = reply(guest, cid, token, text)
        check(f'NEG-MULTI-{i:02}', history['status'] == 'BOT_ACTIVE'
              and all(m['senderType'] != 'SYSTEM' for m in history['messages']),
              dict(conversationId=cid, customerMessageId=ack['messageId'], history=history))

    staff, staff_token = actor('STAFF')
    other, other_token = actor('STAFF2')
    admin, admin_token = actor('ADMIN')
    with closing(StompProbe(base)) as socket:
        socket.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:' + staff_token + '\n\n')
        connected = socket.frame()
        socket.send('SUBSCRIBE\nid:queue\ndestination:/user/queue/staff-events\n\n')
        # The existing strict STOMP contract intentionally does not support receipts.
        time.sleep(.2)
        guest = Client(base)
        cid, token = new_guest(guest)
        guest.request(f'/api/v1/conversations/{cid}/handoff', {}, token, 202)
        event = socket.frame()
        data = json.loads(event.split('\n\n', 1)[1].rstrip('\0'))
        all_rows, pages = queue(staff, staff_token)
        check('QUEUE-EVENT-HANDOFF', connected.startswith('CONNECTED')
              and data == dict(type='CONVERSATION_UPDATED', conversationId=cid, status='WAITING_AGENT')
              and any(r['conversationId'] == cid for r in all_rows),
              dict(conversationId=cid, frame=event, pages=pages, persistedBeforeNotification=True))
        admin.request(f'/api/v1/staff/conversations/{cid}/claim', {}, admin_token, 403)
        staff.request(f'/api/v1/staff/conversations/{cid}/claim', {}, staff_token)
        event = socket.frame()
        data = json.loads(event.split('\n\n', 1)[1].rstrip('\0'))
        check('QUEUE-EVENT-CLAIM', data['conversationId'] == cid and data['status'] == 'AGENT_ACTIVE'
              and not any(r['conversationId'] == cid for r in queue(staff, staff_token)[0]), dict(frame=event))
        other.request(f'/api/v1/staff/conversations/{cid}/claim', {}, other_token, 409)
        other.history(cid, other_token, True, expected=403)
        other.send(cid, other_token, 'QA không có quyền', True, expected=403)
        key = str(uuid.uuid4())
        first = staff.send(cid, staff_token, 'QA Staff hỗ trợ sau cleanup.', True, key=key)
        duplicate = staff.send(cid, staff_token, 'QA Staff hỗ trợ sau cleanup.', True, key=key, expected=200)
        sent = guest.send(cid, token, 'QA Customer phản hồi sau Claim.')
        time.sleep(3.5)
        history = guest.history(cid, token)
        staff_history = staff.history(cid, staff_token, True)
        check('LIVE-ACL-DEDUP', history['status'] == 'AGENT_ACTIVE' and first['messageId'] == duplicate['messageId']
              and any(m['messageId'] == first['messageId'] for m in history['messages'])
              and any(m['messageId'] == sent['messageId'] for m in staff_history['messages'])
              and sum(m['clientMessageId'] == key for m in history['messages']) == 1
              and not any(m['senderType'] == 'BOT' for m in history['messages']),
              dict(conversationId=cid, history=history, otherStaffClaim=409, otherStaffHistoryReply=403, adminClaim=403))

    with closing(StompProbe(base)) as reconnected:
        reconnected.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:' + staff_token + '\n\n')
        connected = reconnected.frame()
        reconnected.send('SUBSCRIBE\nid:queue2\ndestination:/user/queue/staff-events\n\n')
        time.sleep(.2)
        race_guest = Client(base)
        race, auth = new_guest(race_guest)
        race_guest.request(f'/api/v1/conversations/{race}/handoff', {}, auth, 202)
        event = reconnected.frame()
        check('QUEUE-RECONNECT', connected.startswith('CONNECTED')
              and race in event, dict(conversationId=race, frame=event))
        ready = Barrier(2, timeout=5)

        def claim(actor):
            client, bearer = actor
            ready.wait()
            try:
                client.request(f'/api/v1/staff/conversations/{race}/claim', {}, bearer)
                return 200
            except AssertionError as failure:
                if 'got 409 ' in str(failure): return 409
                raise

        with ThreadPoolExecutor(max_workers=2) as executor:
            codes = list(executor.map(claim, [(staff, staff_token), (other, other_token)]))
        check('CLAIM-RACE', sorted(codes) == [200, 409], dict(conversationId=race, responses=codes))

    for i, text in enumerate(['Tôi muốn gặp nhân viên', 'Tôi muốn liên hệ nhân viên',
                              'Tôi không muốn nói chuyện với bot nữa', 'Đơn của tôi giao sai sản phẩm, tôi khiếu nại'], 1):
        guest = Client(base)
        cid, token = new_guest(guest)
        ack, history = reply(guest, cid, token, text)
        check(f'HANDOFF-VALID-{i:02}', history['status'] == 'WAITING_AGENT'
              and any(m['senderType'] == 'SYSTEM' for m in history['messages']),
              dict(conversationId=cid, input=text, customerMessageId=ack['messageId'], history=history))
    if fill_queue:
        all_rows, _ = queue(staff, staff_token)
        for _ in range(max(0, 52 - len(all_rows))):
            guest = Client(base)
            cid, token = new_guest(guest)
            guest.request(f'/api/v1/conversations/{cid}/handoff', {}, token, 202)
        all_rows, pages = queue(staff, staff_token)
        check('QUEUE-OVER-50', len(all_rows) >= 52 and len(pages) > 1
              and len({r['conversationId'] for r in all_rows}) == len(all_rows),
              dict(count=len(all_rows), pages=pages, lastConversationId=all_rows[-1]['conversationId']))
    for client, bearer in [(staff, staff_token), (other, other_token), (admin, admin_token)]:
        client.request('/api/v1/auth/logout', {}, bearer)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='http://127.0.0.1:8081')
    parser.add_argument('--output', type=Path, default=Path('target/handoff-queue-http.json'))
    parser.add_argument('--fill-queue', action='store_true')
    args = parser.parse_args()
    if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d{1,5}', args.base_url):
        parser.error('Local demo only')
    run(args.base_url, args.output, args.fill_queue)
