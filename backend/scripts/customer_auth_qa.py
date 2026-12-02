"""Real local HTTP QA; creates uniquely named demo accounts/chats, never deletes data.

Only public IDs/statuses are written. Passwords/cookies/tokens remain in memory.
Use --with-staff to enter STAFF/ADMIN credentials privately in your terminal.
"""
import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
import getpass
import hashlib
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import re
import secrets
import socket
import struct
import subprocess
import time
import uuid
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener
from urllib.parse import urlsplit


class StompProbe:
    """Small dependency-free local test client; never logs CONNECT credentials."""
    def __init__(self, base, cookie=None):
        endpoint = urlsplit(base)
        self.socket = socket.create_connection((endpoint.hostname, endpoint.port), timeout=5)
        self.reader = self.socket.makefile('rb')
        key = base64.b64encode(secrets.token_bytes(16)).decode()
        headers = [f'GET /ws/chat HTTP/1.1', f'Host: {endpoint.netloc}', 'Upgrade: websocket', 'Connection: Upgrade',
                   f'Sec-WebSocket-Key: {key}', 'Sec-WebSocket-Version: 13', 'Sec-WebSocket-Protocol: v12.stomp',
                   'Origin: http://127.0.0.1:8080']
        if cookie:
            headers.append('Cookie: atelier_customer=' + cookie)
        self.socket.sendall(('\r\n'.join(headers) + '\r\n\r\n').encode())
        assert b' 101 ' in self.reader.readline(), 'WebSocket handshake must return 101'
        while self.reader.readline() != b'\r\n':
            pass

    def send(self, frame):
        data = (frame + '\0').encode()
        mask = secrets.token_bytes(4)
        length = len(data)
        prefix = bytes([0x81, 0x80 | length]) if length < 126 else bytes([0x81, 0x80 | 126]) + struct.pack('!H', length)
        self.socket.sendall(prefix + mask + bytes(byte ^ mask[i % 4] for i, byte in enumerate(data)))

    def frame(self):
        first = self.reader.read(2)
        assert len(first) == 2 and first[0] & 0xF in (1, 2), 'Expected a STOMP data frame'
        length = first[1] & 127
        if length == 126:
            length = struct.unpack('!H', self.reader.read(2))[0]
        if length == 127:
            length = struct.unpack('!Q', self.reader.read(8))[0]
        assert length < 65536, 'Unexpectedly large test response'
        return self.reader.read(length).decode().strip('\n\0')

    def close(self):
        self.reader.close()
        self.socket.close()


class Client:
    def __init__(self, base):
        self.base, self.jar = base, CookieJar()
        self.http = build_opener(HTTPCookieProcessor(self.jar))
        self.cookie_flags = ''

    def request(self, path, body=None, auth=None, expected=200, headers=None):
        hdr = {'Content-Type': 'application/json', 'X-Request-ID': str(uuid.uuid4()), 'X-Customer-Request': '1'}
        if auth:
            hdr['Authorization'] = auth
        hdr.update(headers or {})
        req = Request(self.base + path, None if body is None else json.dumps(body).encode(), hdr)
        try:
            response = self.http.open(req, timeout=20)
        except HTTPError as error:
            response = error
        with response:
            status = response.code
            value = json.load(response)
            cookie = response.headers.get('Set-Cookie', '')
            self.cookie_flags = ';'.join(cookie.split(';')[1:])
        assert status == expected, f'{path}: expected {expected}, got {status} ({value.get("code")})'
        return value

    def guest(self):
        value = self.request('/api/v1/guest-sessions', {}, expected=201)
        return value['conversationId'], 'Guest ' + value['sessionToken']

    def history(self, chat, auth, staff=False, expected=200):
        return self.request(f'/api/v1/{"staff/" if staff else ""}conversations/{chat}/messages?afterSeq=0&pageSize=100', auth=auth, expected=expected)

    def send(self, chat, auth, text, staff=False, key=None, expected=201):
        return self.request(f'/api/v1/{"staff/" if staff else ""}conversations/{chat}/messages',
                            {'clientMessageId': key or str(uuid.uuid4()), 'content': text}, auth, expected)


def run(base, output, with_staff, database_checks=False):
    results = []
    output.parent.mkdir(parents=True, exist_ok=True)

    def check(name, condition, evidence):
        results.append({'id': name, 'status': 'PASS' if condition else 'FAIL', 'evidence': evidence})
        output.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
        print(name, results[-1]['status'], flush=True)
        assert condition, name

    suffix, password = uuid.uuid4().hex[:12], ' ' + secrets.token_urlsafe(16) + ' '
    a, b, guest = Client(base), Client(base), Client(base)
    bodies = [{'fullName': 'Nguyễn Văn An', 'username': f'qa_{suffix}_{x}', 'email': f'{suffix}_{x}@example.test',
               'password': password, 'confirmPassword': password} for x in ['a', 'b']]
    accounts = [client.request('/api/v1/customer/auth/register', body, expected=201) for client, body in zip([a, b], bodies)]
    check('AUTH-01', accounts[0]['id'] != accounts[1]['id'] and accounts[0]['fullName'] == accounts[1]['fullName']
          and all('password' not in json.dumps(row).lower() for row in accounts), {'customers': accounts})
    a.request('/api/v1/customer/auth/me', expected=401)
    check('AUTH-02', not list(a.jar), 'Registration does not log in or set cookie')
    a.request('/api/v1/customer/auth/register', {**bodies[0], 'username': bodies[0]['username'].upper(), 'email': f'other_{suffix}@example.test'}, expected=409)
    a.request('/api/v1/customer/auth/register', {**bodies[1], 'username': 'other_' + suffix, 'email': bodies[0]['email'].upper()}, expected=409)
    a.request('/api/v1/customer/auth/register', {**bodies[0], 'role': 'ADMIN'}, expected=400)
    a.request('/api/v1/customer/auth/register', {**bodies[0], 'confirmPassword': 'wrong'}, expected=400)
    a.request('/api/v1/customer/auth/register', {**bodies[0], 'email': 'bad'}, expected=400)
    check('AUTH-03', True, 'Case-insensitive duplicate username/email:409; role injection and invalid input:400')
    race = {**bodies[0], 'username': 'race_' + suffix, 'email': f'race_{suffix}@example.test'}

    def concurrent_register(_):
        c = Client(base)
        try:
            c.request('/api/v1/customer/auth/register', race, expected=201)
            return 201
        except AssertionError as error:
            if 'got 409 ' in str(error):
                return 409
            raise
    with ThreadPoolExecutor(max_workers=2) as pool:
        statuses = list(pool.map(concurrent_register, [0, 1]))
    check('AUTH-04', sorted(statuses) == [201, 409], {'concurrentRegisterStatuses': statuses})
    # Possession of an existing Guest token is required before association.
    chat, auth = a.guest()
    a.send(chat, auth, 'Xin chào shop')
    before = a.history(chat, auth)
    login = a.request('/api/v1/customer/auth/login', {'identifier': bodies[0]['username'].upper(), 'password': password})
    flags = a.cookie_flags
    check('AUTH-05', login['customer']['id'] == accounts[0]['id'] and 'HttpOnly' in flags and 'SameSite=Strict' in flags,
          'Username login; password whitespace preserved; HttpOnly + SameSite=Strict cookie, no token in JSON')
    a.request('/api/v1/customer/auth/attach-guest', {}, auth)
    after = a.history(chat, auth)
    check('OWN-01', {m['messageId'] for m in before['messages']} <= {m['messageId'] for m in after['messages']},
          {'conversationId': chat, 'preservedGuestHistory': True})
    me = a.request('/api/v1/customer/auth/me')
    a.request('/api/v1/customer/auth/me?customerId=' + accounts[1]['id'], expected=400)
    a.request('/api/v1/customer/auth/attach-guest', {}, 'Guest ' + 'A' * 43, expected=403)
    check('OWN-02', me['customer']['id'] == accounts[0]['id'], 'Identity from cookie; spoofed identity and unowned Guest rejected')
    b.request('/api/v1/customer/auth/login', {'identifier': bodies[1]['email'].upper(), 'password': password})
    chat_b, auth_b = b.guest()
    b.history(chat_b, auth_b)
    b.history(chat, auth, expected=404)
    a.history(chat_b, auth_b, expected=404)
    guest.history(chat, auth, expected=404)
    b.request('/api/v1/customer/auth/attach-guest', {}, auth, expected=403)
    check('OWN-03', chat != chat_b, {'separateConversations': [chat, chat_b], 'crossAccountAndAnonymousHistory': 404})
    failed = a.request('/api/v1/customer/auth/login', {'identifier': bodies[0]['username'], 'password': 'incorrect-password'}, expected=401)
    unknown = a.request('/api/v1/customer/auth/login', {'identifier': 'missing_' + suffix, 'password': 'incorrect-password'}, expected=401)
    a.request('/api/v1/customer/auth/logout', {}, headers={'Origin': 'https://other.example'}, expected=403)
    check('AUTH-06', failed['message'] == unknown['message'], 'Generic bad credentials; untrusted Origin forbidden')
    old_cookie = next(c.value for c in a.jar if c.name == 'atelier_customer')
    a.request('/api/v1/customer/auth/login', {'identifier': bodies[1]['username'], 'password': password})
    Client(base).request('/api/v1/customer/auth/me', expected=401, headers={'Cookie': 'atelier_customer=' + old_cookie})
    a.request('/api/v1/customer/auth/attach-guest', {}, auth, expected=403)
    # Revoking account A expires its bound Guest credential even if a browser kept the raw token.
    a.history(chat, auth, expected=401)
    check('OWN-04', a.request('/api/v1/customer/auth/me')['customer']['id'] == accounts[1]['id'],
          'Same-browser account switch revokes previous cookie and denies previous conversation')
    current_cookie = next(c.value for c in a.jar if c.name == 'atelier_customer')
    a.request('/api/v1/customer/auth/logout', {})
    a.request('/api/v1/customer/auth/me', expected=401)
    Client(base).request('/api/v1/customer/auth/me', expected=401, headers={'Cookie': 'atelier_customer=' + current_cookie})
    Client(base).request('/api/v1/staff/queue?page=0&pageSize=50', auth='Bearer ' + current_cookie, expected=401)
    check('AUTH-07', not list(a.jar), 'Logout revokes DB session; replay denied; customer token cannot become STAFF')
    # Guest flow still works without any account.
    guest_chat, guest_auth = guest.guest()
    guest.request(f'/api/v1/conversations/{guest_chat}/handoff', {}, guest_auth, 202)
    check('GUEST-01', guest.history(guest_chat, guest_auth)['status'] == 'WAITING_AGENT', {'conversationId': guest_chat})

    if with_staff:
        staff_client = Client(base)

        def staff_login(role):
            email = input(role + ' email: ')
            secret = getpass.getpass(role + ' password: ')
            value = staff_client.request('/api/v1/auth/login', {'email': email, 'password': secret})
            assert value['role'] == role, 'Wrong role'
            return 'Bearer ' + value['accessToken']
        staff, admin = staff_login('STAFF'), staff_login('ADMIN')
        # Re-login A for a fresh authenticated Guest session, while B remains logged in.
        a.request('/api/v1/customer/auth/login', {'identifier': bodies[0]['username'], 'password': password})
        chat_a, auth_a = a.guest()
        for client, cid, token in [(a, chat_a, auth_a), (b, chat_b, auth_b)]:
            client.request(f'/api/v1/conversations/{cid}/handoff', {}, token, 202)
        rows = []
        page = 0
        while True:
            value = staff_client.request(f'/api/v1/staff/queue?page={page}&pageSize=100', auth=staff)
            rows.extend(value['conversations'])
            if not value['hasMore']:
                break
            page += 1
        identities = [next(r['customer'] for r in rows if r['conversationId'] == cid) for cid in [chat_a, chat_b]]
        check('STAFF-01', [i['id'] for i in identities] == [c['id'] for c in accounts]
              and identities[0]['fullName'] == identities[1]['fullName'] and identities[0]['username'] != identities[1]['username'],
              {'queueCustomerIdentities': identities})
        staff_client.request(f'/api/v1/staff/conversations/{guest_chat}/claim', {}, admin, 403)
        staff_client.history(guest_chat, staff, True, expected=403)
        staff_client.request(f'/api/v1/staff/conversations/{guest_chat}/claim', {}, staff)
        guest.send(guest_chat, guest_auth, 'Đang trao đổi với nhân viên trước đăng nhập')
        before = staff_client.history(guest_chat, staff, True)
        guest.request('/api/v1/customer/auth/login', {'identifier': bodies[0]['username'], 'password': password})
        guest.request('/api/v1/customer/auth/attach-guest', {}, guest_auth)
        after = staff_client.history(guest_chat, staff, True)
        check('STAFF-02', after['customer']['id'] == accounts[0]['id'] and after['status'] == 'AGENT_ACTIVE'
              and {m['messageId'] for m in before['messages']} <= {m['messageId'] for m in after['messages']},
              {'conversationId': guest_chat, 'customer': after['customer'], 'state': after['status'], 'historyPreserved': True})
        staff_client.send(guest_chat, staff, 'ATELIER 4 đã nhận diện đúng khách hàng.', True)
        key = str(uuid.uuid4())
        first = guest.send(guest_chat, guest_auth, 'Tôi tiếp tục cuộc hội thoại sau đăng nhập', key=key)
        duplicate = guest.send(guest_chat, guest_auth, 'Tôi tiếp tục cuộc hội thoại sau đăng nhập', key=key, expected=200)
        time.sleep(3.5)
        page = guest.history(guest_chat, guest_auth)
        staff_page = staff_client.history(guest_chat, staff, True)
        check('STAFF-03', page['status'] == 'AGENT_ACTIVE' and any(m['senderType'] == 'STAFF' for m in page['messages'])
              and first['messageId'] == duplicate['messageId'] and sum(m['clientMessageId'] == key for m in staff_page['messages']) == 1
              and not any(m['senderType'] == 'BOT' and int(m['sequenceNo']) > int(first['sequenceNo']) for m in page['messages']),
              {'conversationId': guest_chat, 'adminClaim': 403, 'staffClaim': 200, 'bidirectional': True, 'duplicateCount': 1, 'botAfterClaim': False})

    cookie = next(c.value for c in b.jar if c.name == 'atelier_customer')
    owned, anonymous = StompProbe(base, cookie), StompProbe(base)
    try:
        connect = 'CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:' + auth_b + '\n\n'
        owned.send(connect)
        connected = owned.frame()
        anonymous.send(connect)
        forbidden = anonymous.frame()
        check('WS-01', connected.startswith('CONNECTED') and 'version:1.2' in connected
              and forbidden.startswith('ERROR') and 'FORBIDDEN' in forbidden,
              {'authorizedFrame': 'CONNECTED version:1.2', 'missingCustomerCookie': 'ERROR FORBIDDEN'})
        b.request('/api/v1/customer/auth/logout', {})
        owned.send(f'SUBSCRIBE\nid:owned\ndestination:/user/queue/conversations/{chat_b}/messages\n\n')
        expired = owned.frame()
        check('WS-02', expired.startswith('ERROR') and 'SESSION_EXPIRED' in expired,
              'Existing socket cannot subscribe after customer logout/revocation')
    finally:
        owned.close()
        anonymous.close()

    if database_checks:
        # Uses the existing runtime role. No UPDATE to account status or schema/ACL changes.
        # A separate short-lived test session verifies expiry without waiting the production 2h TTL.
        if not os.getenv('DB_PASSWORD'):
            raise RuntimeError('DB_PASSWORD must already be configured locally; never put it on the command line')
        psql = Path(os.getenv('PSQL_PATH', r'C:\Program Files\PostgreSQL\17\bin\psql.exe'))
        env = {**os.environ, 'PGPASSWORD': os.environ['DB_PASSWORD']}

        def sql(statement):
            result = subprocess.run([str(psql), '-X', '-w', '-h', '127.0.0.1', '-U', 'ai_chatbot_app', '-d', 'ai_chatbot_dev',
                                     '-tA', '-v', 'ON_ERROR_STOP=1', '-c', statement], env=env, capture_output=True, text=True)
            if result.returncode:
                raise RuntimeError('Local QA SQL failed; database details deliberately omitted')
            return result.stdout.strip()

        cid = str(uuid.UUID(accounts[0]['id']))
        hashed = sql(f"SELECT password_hash LIKE '$2%' AND length(password_hash)=60 FROM public.customers WHERE id='{cid}'")
        check('DB-01', hashed == 't', 'Real stored password is a 60-character BCrypt hash; hash is not printed')
        token = 'cu_' + secrets.token_urlsafe(32)
        digest = hashlib.sha256(token.encode()).hexdigest()
        sql(f"INSERT INTO public.customer_login_sessions(customer_id,token_hash,expires_at) VALUES ('{cid}','{digest}',CURRENT_TIMESTAMP+interval '2 seconds')")
        short_session = Client(base)
        short_session.request('/api/v1/customer/auth/me', headers={'Cookie': 'atelier_customer=' + token})
        time.sleep(2.2)
        short_session.request('/api/v1/customer/auth/me', expected=401, headers={'Cookie': 'atelier_customer=' + token})
        check('AUTH-08', True, 'Real PostgreSQL fixture session: /me 200 before expiry, 401 after expiry (2s fixture, production TTL unchanged)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='http://127.0.0.1:8081')
    parser.add_argument('--output', type=Path, default=Path('target/customer-auth-runtime.json'))
    parser.add_argument('--with-staff', action='store_true')
    parser.add_argument('--database-checks', action='store_true', help='Optional local runtime-role checks; requires existing DB_PASSWORD env')
    args = parser.parse_args()
    if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d{1,5}', args.base_url):
        parser.error('Only local demo origins allowed')
    run(args.base_url, args.output, args.with_staff, args.database_checks)
