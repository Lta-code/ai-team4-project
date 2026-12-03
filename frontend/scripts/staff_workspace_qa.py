"""Run Staff workflow checks against the local Spring Boot/PostgreSQL/PhoBERT stack."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
import getpass
import json
from pathlib import Path
import re
import secrets
import sys
from threading import Barrier
import time
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'backend' / 'scripts'))
from customer_auth_qa import Client, StompProbe


def run(base, output):
    evidence = []
    output.parent.mkdir(parents=True, exist_ok=True)

    def check(case, result, observation):
        evidence.append({'id': case, 'status': 'PASS' if result else 'FAIL', 'evidence': observation})
        output.write_text(json.dumps(evidence, ensure_ascii=False, indent=2), encoding='utf-8')
        print(case, evidence[-1]['status'], flush=True)
        assert result, case

    def staff_login(label, expected):
        client = Client(base)
        value = client.request('/api/v1/auth/unified-login', {'identifier': input(label + ' email: '),
                               'password': getpass.getpass(label + ' password: ')})
        assert value['role'] == expected
        return client, 'Bearer ' + value['accessToken']

    staff, staff_token = staff_login('STAFF01', 'STAFF')
    other, other_token = staff_login('STAFF02', 'STAFF')
    admin, admin_token = staff_login('ADMIN', 'ADMIN')
    customer = Client(base)
    suffix = uuid.uuid4().hex[:12]
    username = 'qa_staff_' + suffix
    password = secrets.token_urlsafe(24)
    body = {'fullName': 'Khách kiểm thử GĐ7.2', 'username': username, 'email': username + '@example.test',
            'password': password, 'confirmPassword': password}
    account = customer.request('/api/v1/customer/auth/register', body, expected=201)
    customer.request('/api/v1/auth/unified-login', {'identifier': username, 'password': password})
    chat, guest = customer.guest()
    customer.send(chat, guest, 'Xin chào shop')
    for _ in range(30):
        history = customer.history(chat, guest)
        if any(message['senderType'] == 'BOT' for message in history['messages']):
            break
        time.sleep(.3)
    check('WORKSPACE-01', any('ATELIER 4' in m['content'] and m['senderType'] == 'BOT' for m in history['messages']),
          {'conversationId': chat, 'verifiedRole': 'CUSTOMER', 'actualBotReply': True})

    customer.request(f'/api/v1/conversations/{chat}/handoff', {}, guest, 202)
    queue = []
    page = 0
    while True:
        result = staff.request(f'/api/v1/staff/queue?page={page}&pageSize=100', auth=staff_token)
        queue.extend(result['conversations'])
        if not result['hasMore']:
            break
        page += 1
    item = next((row for row in queue if row['conversationId'] == chat), None)
    check('WORKSPACE-02', item and item['customer']['id'] == account['id'] and item['customer']['username'] == username,
          {'conversationId': chat, 'visibleInQueue': True, 'identityMatches': True})

    staff.history(chat, staff_token, True, expected=403)
    admin.request(f'/api/v1/staff/conversations/{chat}/claim', {}, admin_token, 403)
    admin.history(chat, admin_token, True, expected=403)
    admin.send(chat, admin_token, 'QA', True, expected=403)
    staff.request('/api/v1/admin/products?page=0&pageSize=10', auth=staff_token, expected=403)
    staff.request('/api/v1/admin/faqs?page=0&pageSize=10', auth=staff_token, expected=403)
    admin.request('/api/v1/admin/products?page=0&pageSize=10', auth=admin_token)
    admin.request('/api/v1/admin/faqs?page=0&pageSize=10', auth=admin_token)
    customer.request('/api/v1/staff/queue?page=0&pageSize=50', expected=401)
    staff.request(f'/api/v1/staff/conversations/{chat}/claim', {}, staff_token)
    other.history(chat, other_token, True, expected=403)
    other.send(chat, other_token, 'QA không có quyền', True, expected=403)
    check('WORKSPACE-03', staff.history(chat, staff_token, True)['customer']['id'] == account['id'],
          {'claim': 200, 'otherStaffReadAndReply': 403, 'adminClaimHistoryReply': 403, 'staffProductAndFaq': 403})

    with closing(StompProbe(base)) as socket:
        socket.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:' + other_token + '\n\n')
        assert socket.frame().startswith('CONNECTED')
        socket.send(f'SUBSCRIBE\nid:qa\ndestination:/user/queue/conversations/{chat}/messages\n\n')
        check('WORKSPACE-04', 'FORBIDDEN' in socket.frame(), 'STAFF02 cannot subscribe to STAFF01 conversation')

    key = str(uuid.uuid4())
    reply = staff.send(chat, staff_token, 'Nhân viên ATELIER 4 đang hỗ trợ bạn.', True, key=key)
    retry = staff.send(chat, staff_token, 'Nhân viên ATELIER 4 đang hỗ trợ bạn.', True, key=key, expected=200)
    guest_reply = customer.send(chat, guest, 'Cảm ơn bạn, tôi muốn hỏi về mẫu áo.')
    time.sleep(3.5)
    visible = {m['messageId'] for m in customer.history(chat, guest)['messages']}
    history = staff.history(chat, staff_token, True)['messages']
    check('WORKSPACE-05', reply['messageId'] == retry['messageId'] and reply['messageId'] in visible
          and sum(m['clientMessageId'] == key for m in history) == 1 and any(m['messageId'] == guest_reply['messageId'] for m in history)
          and all(m['senderType'] != 'BOT' for m in history if int(m['sequenceNo']) > int(reply['sequenceNo'])),
          {'bothDirections': True, 'duplicateCount': 1, 'botAfterClaim': False})

    race_chat, race_guest = customer.guest()
    customer.request(f'/api/v1/conversations/{race_chat}/handoff', {}, race_guest, 202)
    ready = Barrier(2, timeout=5)

    def claim(actor):
        client, token = actor
        ready.wait()
        try:
            client.request(f'/api/v1/staff/conversations/{race_chat}/claim', {}, token)
            return 200
        except AssertionError as failure:
            if 'got 409 ' in str(failure):
                return 409
            raise

    actors = [(staff, staff_token), (other, other_token)]
    with ThreadPoolExecutor(max_workers=2) as executor:
        codes = list(executor.map(claim, actors))
    check('WORKSPACE-06', sorted(codes) == [200, 409], {'conversationId': race_chat, 'simultaneousClaimResponses': codes})
    for (actor, token), code in zip(actors, codes):
        actor.history(race_chat, token, True, expected=200 if code == 200 else 403)
    for actor, token in [*actors, (admin, admin_token)]:
        actor.request('/api/v1/auth/logout', {}, token)
        actor.request('/api/v1/auth/me', auth=token, expected=401)
    customer.request('/api/v1/customer/auth/logout', {})
    check('WORKSPACE-07', True, 'Only the claim winner can read history; all test bearers were revoked')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='http://127.0.0.1:8081')
    parser.add_argument('--output', type=Path, default=Path('backend/target/staff-workspace-runtime.json'))
    args = parser.parse_args()
    if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d{1,5}', args.base_url):
        parser.error('Only local demo origins allowed')
    run(args.base_url, args.output)
