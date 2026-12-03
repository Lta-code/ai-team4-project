"""Local HTTP QA for unified login. Prompts privately for real Staff/Admin if requested.

Creates test customers and conversations. Internal login may rotate sessions for the
accounts entered. Evidence contains statuses and role names only.
"""
import argparse
from contextlib import closing
import getpass
import json
from pathlib import Path
import re
import secrets
import time
import uuid

from customer_auth_qa import Client, StompProbe


LOGIN = '/api/v1/auth/unified-login'
INTERNAL_ME = '/api/v1/auth/me'
CUSTOMER = '/api/v1/customer/auth/'
QUEUE = '/api/v1/staff/queue?page=0&pageSize=100'


def run(base, output, with_staff):
    results = []
    output.parent.mkdir(parents=True, exist_ok=True)

    def check(case, condition, evidence):
        results.append({'id': case, 'status': 'PASS' if condition else 'FAIL', 'evidence': evidence})
        output.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
        print(case, results[-1]['status'], flush=True)
        assert condition, case

    browser = Client(base)
    isolated = Client(base)
    suffix = uuid.uuid4().hex[:12]
    password = ' ' + secrets.token_urlsafe(16) + ' '
    profiles = [{'fullName': 'Khách QA GĐ7.1', 'username': f'qa7_{suffix}_{key}', 'email': f'qa7_{suffix}_{key}@example.test',
                 'password': password, 'confirmPassword': password} for key in ['a', 'b']]
    for profile in profiles:
        browser.request(CUSTOMER + 'register', {**profile, 'role': 'ADMIN'}, expected=400)
        browser.request(CUSTOMER + 'register', {**profile, 'role': 'STAFF'}, expected=400)
    a, b = [browser.request(CUSTOMER + 'register', profile, expected=201) for profile in profiles]
    guest, guest_auth = browser.guest()

    def login(identifier, secret, role, previous=None):
        value = browser.request(LOGIN, {'identifier': identifier, 'password': secret}, auth=previous)
        assert value.get('role') == role, 'Incorrect authenticated role'
        if role == 'CUSTOMER':
            assert 'accessToken' not in value and 'HttpOnly' in browser.cookie_flags and 'SameSite=Strict' in browser.cookie_flags
        else:
            assert value.get('tokenType') == 'Bearer' and 'customer' not in value
            assert not browser.cookie_flags or 'Max-Age=0' in browser.cookie_flags, 'Only an expired cookie may be returned'
            assert not any(c.name == 'atelier_customer' for c in browser.jar), 'Customer cookie must be cleared'
        return value

    def reject(identifier, secret):
        value = browser.request(LOGIN, {'identifier': identifier, 'password': secret}, expected=401)
        assert not browser.cookie_flags and not {'role', 'accessToken', 'customer'} & value.keys()
        return value['message']

    def customer_cookie():
        return next(c.value for c in browser.jar if c.name == 'atelier_customer')

    def customer_cookie_revoked(cookie):
        isolated.request(CUSTOMER + 'me', expected=401, headers={'Cookie': 'atelier_customer=' + cookie})

    def connect(socket, authorization):
        socket.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:' + authorization + '\n\n')
        assert socket.frame().startswith('CONNECTED'), 'Current session must connect'

    check('LOGIN-01', login(profiles[0]['username'].upper(), password, 'CUSTOMER')['customer']['id'] == a['id'],
          '201 register, role injection 400, case-normalized username login 200 and HttpOnly cookie')
    browser.request(CUSTOMER + 'attach-guest', {}, guest_auth)
    browser.history(guest, guest_auth)
    browser.request(INTERNAL_ME, expected=401)
    browser.request(QUEUE, expected=401)
    check('LOGIN-02', reject(profiles[0]['email'], 'incorrect-password') == reject('missing_' + suffix, 'incorrect-password'),
          'Incorrect password and missing account have the same public error; Customer cookie grants no internal access')
    previous_customer = customer_cookie()
    browser.request(CUSTOMER + 'logout', {})
    customer_cookie_revoked(previous_customer)
    check('SWITCH-01', login(profiles[1]['email'].upper(), password, 'CUSTOMER')['customer']['id'] == b['id'],
          'Customer A logout and cookie revocation, Customer B case-normalized email login')
    browser.history(guest, guest_auth, expected=401)
    browser.request(CUSTOMER + 'attach-guest', {}, guest_auth, expected=403)
    fresh, fresh_auth = browser.guest()
    previous_customer = customer_cookie()
    socket = StompProbe(base, previous_customer)
    try:
        connect(socket, fresh_auth)
        if with_staff:
            staff_email = input('STAFF email: ').strip()
            staff_password = getpass.getpass('STAFF password: ')
            admin_email = input('ADMIN email: ').strip()
            admin_password = getpass.getpass('ADMIN password: ')
            for internal in [staff_email, admin_email]:
                data = {**profiles[0], 'username': 'reserved_' + uuid.uuid4().hex[:12], 'email': internal.upper()}
                browser.request(CUSTOMER + 'register', data, expected=409)
                assert reject(internal, 'incorrect-password') == reject('missing_' + suffix, 'incorrect-password')
            check('LOGIN-03', True, 'STAFF/ADMIN wrong password is generic; Customer registration with either reserved email fails (409)')

            staff = 'Bearer ' + login(staff_email.upper(), staff_password, 'STAFF')['accessToken']
            customer_cookie_revoked(previous_customer)
            browser.history(fresh, fresh_auth, expected=401)
            socket.send(f'SUBSCRIBE\nid:old\ndestination:/user/queue/conversations/{fresh}/messages\n\n')
            assert 'SESSION_EXPIRED' in socket.frame(), 'Revoked Customer socket can no longer subscribe'
            browser.request('/api/v1/admin/products?page=0&pageSize=50', auth=staff, expected=403)
            browser.request('/api/v1/admin/faqs?page=0&pageSize=50', auth=staff, expected=403)
            browser.request(QUEUE, auth=staff)
            check('SWITCH-02', browser.request(INTERNAL_ME, auth=staff)['role'] == 'STAFF',
                  'CUSTOMER → STAFF revokes old cookie/Guest access and old socket rights; STAFF queue 200, Admin APIs 403')

            with closing(StompProbe(base)) as staff_socket:
                connect(staff_socket, staff)
                admin = 'Bearer ' + login(admin_email.upper(), admin_password, 'ADMIN', staff)['accessToken']
                staff_socket.send('SUBSCRIBE\nid:old\ndestination:/user/queue/staff-events\n\n')
                assert 'UNAUTHENTICATED' in staff_socket.frame(), 'Old Staff socket must be revoked after role switch'
            browser.request(INTERNAL_ME, auth=staff, expected=401)
            browser.request(INTERNAL_ME, auth=admin)
            browser.request('/api/v1/admin/products?page=0&pageSize=50', auth=admin)
            browser.request('/api/v1/admin/faqs?page=0&pageSize=50', auth=admin)
            chat, auth = browser.guest()
            browser.request(f'/api/v1/conversations/{chat}/handoff', {}, auth, 202)
            browser.request(f'/api/v1/staff/conversations/{chat}/claim', {}, admin, 403)
            browser.history(chat, admin, True, expected=403)
            browser.send(chat, admin, 'QA', True, expected=403)
            with closing(StompProbe(base)) as admin_socket:
                connect(admin_socket, admin)
                admin_socket.send(f'SUBSCRIBE\nid:chat\ndestination:/user/queue/conversations/{chat}/messages\n\n')
                assert 'FORBIDDEN' in admin_socket.frame(), 'Admin must not subscribe to Staff history stream'
            check('SWITCH-03', True, 'STAFF → ADMIN revokes old bearer/socket; Product/FAQ listing works; Claim, History, Reply and cross-role SUBSCRIBE denied')

            login(profiles[0]['email'], password, 'CUSTOMER', admin)
            browser.request(INTERNAL_ME, auth=admin, expected=401)
            browser.history(chat, auth)
            browser.request(CUSTOMER + 'attach-guest', {}, auth)
            check('SWITCH-04', browser.history(chat, auth)['status'] == 'WAITING_AGENT',
                  'ADMIN → CUSTOMER revokes old bearer and preserves unowned Guest handoff')

            staff_client = Client(base)
            reissued = 'Bearer ' + staff_client.request(LOGIN, {'identifier': staff_email, 'password': staff_password})['accessToken']
            page = staff_client.request(QUEUE, auth=reissued)
            while not any(row['conversationId'] == chat for row in page['conversations']) and page['hasMore']:
                page = staff_client.request(f"/api/v1/staff/queue?page={page['page'] + 1}&pageSize=100", auth=reissued)
            row = next(row for row in page['conversations'] if row['conversationId'] == chat)
            assert row['customer']['id'] == a['id'], 'Incorrect Staff queue identity'
            staff_client.request(f'/api/v1/staff/conversations/{chat}/claim', {}, reissued)
            staff_client.send(chat, reissued, 'Nhân viên đang hỗ trợ.', True)
            browser.send(chat, auth, 'Cảm ơn nhân viên.')
            time.sleep(3.5)
            history = staff_client.history(chat, reissued, True)
            check('LIVE-01', history['customer']['id'] == a['id'] and history['status'] == 'AGENT_ACTIVE'
                  and {'CUSTOMER', 'STAFF'} <= {m['senderType'] for m in history['messages']}
                  and not any(m['senderType'] == 'BOT' for m in history['messages'])
                  and any(m['senderType'] == 'STAFF' for m in browser.history(chat, auth)['messages']),
                  'Assigned history identifies Customer; Claim and both directions work without BOT after Claim')
            staff_client.request('/api/v1/auth/logout', {}, reissued)
            staff_client.request(INTERNAL_ME, auth=reissued, expected=401)
            check('LOGOUT-01', True, 'Staff logout revokes bearer on Backend')
        else:
            browser.request(CUSTOMER + 'logout', {})
            customer_cookie_revoked(previous_customer)
            socket.send(f'SUBSCRIBE\nid:old\ndestination:/user/queue/conversations/{fresh}/messages\n\n')
            check('LOGOUT-01', 'SESSION_EXPIRED' in socket.frame(), 'Customer cookie and existing socket rights revoked')
    finally:
        socket.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='http://127.0.0.1:8081')
    parser.add_argument('--output', type=Path, default=Path('target/unified-login-runtime.json'))
    parser.add_argument('--with-staff', action='store_true')
    args = parser.parse_args()
    if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d{1,5}', args.base_url):
        parser.error('Only local demo origins allowed')
    run(args.base_url, args.output, args.with_staff)
