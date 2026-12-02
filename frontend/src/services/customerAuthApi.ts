export interface CustomerAccount {
  id: string;
  fullName: string;
  username: string;
  email: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}
export interface CustomerLogin { customer: CustomerAccount; expiresAt: string }
export interface CustomerRegistration { fullName: string; username: string; email: string; password: string; confirmPassword: string }
export class CustomerAuthError extends Error {
  constructor(public status: number, message: string, public fields: Record<string, string> = {}) { super(message); }
}

async function request<T>(action: string, body?: unknown, guestToken?: string): Promise<T> {
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), 12000);
  try {
    const response = await fetch(`${(import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '')}/api/v1/customer/auth/${action}`, {
      method: body === undefined ? 'GET' : 'POST', credentials: 'include', signal: abort.signal,
      headers: { 'Content-Type': 'application/json', 'X-Customer-Request': '1', 'X-Request-ID': crypto.randomUUID(),
        ...(guestToken ? { Authorization: `Guest ${guestToken}` } : {}) },
      body: body === undefined ? undefined : JSON.stringify(body)
    });
    const data = await response.json().catch(() => null);
    if (!response.ok) throw new CustomerAuthError(response.status,
      typeof data?.message === 'string' ? data.message : 'Shop chưa thể xử lý yêu cầu. Bạn thử lại nhé.',
      data?.details && typeof data.details === 'object' ? data.details : {});
    if (response.status !== (action === 'register' ? 201 : 200)) throw new CustomerAuthError(502, 'Phản hồi tài khoản chưa hợp lệ. Bạn thử lại nhé.');
    if (!data || typeof data !== 'object') throw new CustomerAuthError(502, 'Phản hồi tài khoản chưa hợp lệ. Bạn thử lại nhé.');
    return data as T;
  } catch (error) {
    if (error instanceof CustomerAuthError) throw error;
    throw new CustomerAuthError(503, 'Chưa thể kết nối dịch vụ tài khoản. Bạn vui lòng thử lại sau nhé.');
  } finally { clearTimeout(timer); }
}
function account(value: unknown): CustomerAccount {
  const customer = value as CustomerAccount | null;
  if (!customer || typeof customer.id !== 'string' || !/^[0-9a-f-]{36}$/.test(customer.id)
    || typeof customer.fullName !== 'string' || !customer.fullName.trim()
    || typeof customer.username !== 'string' || !/^[a-z0-9][a-z0-9_.-]{2,29}$/.test(customer.username)
    || typeof customer.email !== 'string' || !customer.email.includes('@') || customer.active !== true
    || !Number.isFinite(Date.parse(customer.createdAt)) || !Number.isFinite(Date.parse(customer.updatedAt))) {
    throw new CustomerAuthError(502, 'Phản hồi tài khoản chưa hợp lệ. Bạn thử lại nhé.');
  }
  return customer;
}
export const customerAuthApi = {
  async register(body: CustomerRegistration): Promise<CustomerAccount> { return account(await request('register', body)); },
  async login(identifier: string, password: string): Promise<CustomerLogin> {
    const value = await request<CustomerLogin>('login', { identifier, password });
    return { ...value, customer: account(value.customer) };
  },
  async me(): Promise<CustomerLogin> {
    const value = await request<CustomerLogin>('me'); return { ...value, customer: account(value.customer) };
  },
  async logout(): Promise<void> {
    const value = await request<{ loggedOut: boolean }>('logout', {});
    if (value.loggedOut !== true) throw new CustomerAuthError(502, 'Chưa xác nhận được đăng xuất. Bạn thử lại nhé.');
  },
  async attachGuest(token: string): Promise<void> {
    const value = await request<{ attached: boolean }>('attach-guest', {}, token);
    if (value.attached !== true) throw new CustomerAuthError(502, 'Chưa xác nhận được phiên tư vấn. Bạn thử lại nhé.');
  }
};
