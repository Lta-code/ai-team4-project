import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { customerAuthApi } from './customerAuthApi';

const fetchMock = vi.fn();
const customer = { id: '00000001-1111-4111-8111-000000000001', fullName: 'Nguyễn Văn An', username: 'an.qa', email: 'an@example.test',
  active: true, createdAt: '2026-12-03T00:00:00Z', updatedAt: '2026-12-03T00:00:00Z' };
const body = { fullName: customer.fullName, username: customer.username, email: customer.email, password: ' Password123 ', confirmPassword: ' Password123 ' };
function respond(data: unknown, status = 200) { fetchMock.mockResolvedValueOnce({ ok: status >= 200 && status < 300, status, json: async () => data }); }
beforeEach(() => { vi.stubGlobal('fetch', fetchMock); fetchMock.mockReset(); });
afterEach(() => vi.unstubAllGlobals());
describe('Customer REST authentication contract', () => {
  it('sends only identifier/password and previous bearer to the common endpoint', async () => {
    const previous = 'st_' + 'A'.repeat(43);
    const next = 'st_' + 'B'.repeat(43);
    respond({ role: 'ADMIN', staffId: customer.id, email: 'admin@example.test', accessToken: next,
      tokenType: 'Bearer', expiresAt: '2026-12-03T02:00:00Z' });
    await expect(customerAuthApi.unifiedLogin('admin@example.test', ' Password123 ', previous))
      .resolves.toMatchObject({ role: 'ADMIN', session: { token: next, user: { role: 'ADMIN' } } });
    const [url, options] = fetchMock.mock.calls[0];
    expect(url).toMatch(/\/api\/v1\/auth\/unified-login$/);
    expect(options.headers.Authorization).toBe(`Bearer ${previous}`);
    expect(options.credentials).toBe('include');
    expect(JSON.parse(options.body)).toEqual({ identifier: 'admin@example.test', password: ' Password123 ' });
  });

  it('rejects unknown roles and mixed credential contracts', async () => {
    const expiresAt = '2026-12-03T02:00:00Z';
    respond({ role: 'OWNER', customer, expiresAt });
    await expect(customerAuthApi.unifiedLogin('an.qa', 'Password123')).rejects.toMatchObject({ status: 502 });
    respond({ role: 'CUSTOMER', customer, expiresAt, accessToken: 'st_' + 'A'.repeat(43) });
    await expect(customerAuthApi.unifiedLogin('an.qa', 'Password123')).rejects.toMatchObject({ status: 502 });
  });
  it('requires actual 201 for registration and sends no client-selected role', async () => {
    respond(customer, 201);
    await expect(customerAuthApi.register(body)).resolves.toEqual(customer);
    const [, options] = fetchMock.mock.calls[0];
    expect(JSON.parse(options.body)).toEqual(body);
    expect(options.credentials).toBe('include');
    expect(options.headers['X-Customer-Request']).toBe('1');
    respond(customer, 200);
    await expect(customerAuthApi.register(body)).rejects.toMatchObject({ status: 502 });
  });
  it('preserves server validation/conflict errors and never manufactures an account', async () => {
    respond({ message: 'Tên tài khoản đã tồn tại', details: { username: 'Đã tồn tại' } }, 409);
    await expect(customerAuthApi.register(body)).rejects.toMatchObject({ status: 409, fields: { username: 'Đã tồn tại' } });
    respond({ customer: { ...customer, id: '' } });
    await expect(customerAuthApi.me()).rejects.toMatchObject({ status: 502 });
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'));
    await expect(customerAuthApi.login('an.qa', 'Password123')).rejects.toMatchObject({ status: 503 });
  });
  it('requires actual logout/attach acknowledgements and supplies only the verified Guest credential', async () => {
    respond({ loggedOut: false });
    await expect(customerAuthApi.logout()).rejects.toMatchObject({ status: 502 });
    respond({ attached: true });
    await customerAuthApi.attachGuest('synthetic-guest');
    expect(fetchMock.mock.calls[1][1].headers.Authorization).toBe('Guest synthetic-guest');
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({});
    respond({ attached: false });
    await expect(customerAuthApi.attachGuest('synthetic-guest')).rejects.toMatchObject({ status: 502 });
  });
});
