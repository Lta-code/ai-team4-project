import { fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CustomerAccountMenu, CustomerAuthProvider, useCustomerAuth } from './CustomerAuth';
import { CustomerAuthError, customerAuthApi } from '../services/customerAuthApi';
import { readStoredStaffSession, writeStoredStaffSession } from '../services/staffApiClient';

vi.mock('../services/customerAuthApi', async original => ({
  ...await original<typeof import('../services/customerAuthApi')>(),
  customerAuthApi: { me: vi.fn(), unifiedLogin: vi.fn(), logout: vi.fn(), attachGuest: vi.fn() }
}));
const a = { id: '00000001-1111-4111-8111-000000000001', fullName: 'Nguyễn Văn An', username: 'an.one', email: 'one@example.test', active: true, createdAt: '2026-12-03T00:00:00Z', updatedAt: '2026-12-03T00:00:00Z' };
const b = { ...a, id: '00000002-1111-4111-8111-000000000002', username: 'an.two', email: 'two@example.test' };
const staff = { token: 'st_' + 'A'.repeat(43), user: { id: a.id, email: 's@example.test', fullName: 'Staff', role: 'STAFF' as const } };
function Harness() {
  const value = useCustomerAuth();
  return <><CustomerAccountMenu /><output>{value.ready ? value.customer?.username ?? 'Guest' : 'Loading'}</output>
    <span data-testid="chat-epoch">{value.chatEpoch}</span>
    <button onClick={() => { void value.login('an.two', 'Password123'); }}>Đổi tài khoản kiểm thử</button></>;
}
beforeEach(() => { vi.clearAllMocks(); window.localStorage.clear(); vi.mocked(customerAuthApi.attachGuest).mockResolvedValue(undefined); });
describe('Customer session and Guest continuity', () => {
  it('restores verified session on refresh and preserves a valid Guest conversation and cart', async () => {
    window.localStorage.setItem('atelier_customer_identity', a.id);
    window.localStorage.setItem('ai_team4_cart_v1', '[{"variantSku":"P001-WHT-M"}]');
    window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({ conversationId: 'conversation-a', sessionToken: 'guest-a' }));
    vi.mocked(customerAuthApi.me).mockResolvedValue({ customer: a, expiresAt: '2026-12-03T02:00:00Z' });
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    expect(await screen.findByText('an.one', { selector: 'output' })).toBeVisible();
    expect(customerAuthApi.attachGuest).toHaveBeenCalledWith('guest-a');
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toContain('conversation-a');
    expect(window.localStorage.getItem('ai_team4_cart_v1')).toContain('P001-WHT-M');
    expect(customerAuthApi.unifiedLogin).not.toHaveBeenCalled();
  });
  it('switches same-full-name accounts by UUID and clears rejected prior history instead of attaching to another owner', async () => {
    window.localStorage.setItem('atelier_customer_identity', a.id);
    window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({ sessionToken: 'guest-a' }));
    vi.mocked(customerAuthApi.me).mockResolvedValue({ customer: a, expiresAt: 'later' });
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('an.one', { selector: 'output' });
    vi.mocked(customerAuthApi.unifiedLogin).mockResolvedValue({ role: 'CUSTOMER', customer: b, expiresAt: 'later' });
    vi.mocked(customerAuthApi.attachGuest).mockRejectedValue(new CustomerAuthError(403, 'Other owner'));
    fireEvent.click(screen.getByText('Đổi tài khoản kiểm thử'));
    await screen.findByText('an.two', { selector: 'output' });
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    expect(window.localStorage.getItem('atelier_customer_identity')).toBe(b.id);
    expect(screen.getByTestId('chat-epoch')).toHaveTextContent('1');
  });
  it('revokes through Backend before removing account/Guest state on logout', async () => {
    vi.mocked(customerAuthApi.me).mockResolvedValue({ customer: a, expiresAt: 'later' });
    vi.mocked(customerAuthApi.logout).mockResolvedValue(undefined);
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('an.one', { selector: 'output' });
    window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({ sessionToken: 'guest-a' }));
    fireEvent.click(screen.getByText('Đăng xuất'));
    await screen.findByText('Guest', { selector: 'output' });
    expect(customerAuthApi.logout).toHaveBeenCalledTimes(1);
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    expect(screen.getByRole('link', { name: 'Đăng nhập tài khoản' })).toBeVisible();
  });

  it('switches Customer to STAFF without retaining the former customer chat', async () => {
    vi.mocked(customerAuthApi.me).mockResolvedValue({ customer: a, expiresAt: 'later' });
    vi.mocked(customerAuthApi.unifiedLogin).mockResolvedValue({ role: 'STAFF', session: staff });
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('an.one', { selector: 'output' });
    window.sessionStorage.setItem('ai_chat_guest_session_v1', '{"sessionToken":"private-guest"}');
    window.localStorage.setItem('ai_team4_cart_v1', 'cart');
    fireEvent.click(screen.getByText('Đổi tài khoản kiểm thử'));
    await screen.findByText('Guest', { selector: 'output' });
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    expect(readStoredStaffSession()).toEqual(staff);
    expect(window.localStorage.getItem('ai_team4_cart_v1')).toBe('cart');
  });

  it('switches STAFF to CUSTOMER, submits the previous bearer and keeps the anonymous Guest chat', async () => {
    writeStoredStaffSession(staff);
    window.sessionStorage.setItem('ai_chat_guest_session_v1', '{"sessionToken":"anonymous-guest"}');
    vi.mocked(customerAuthApi.me).mockRejectedValue(new CustomerAuthError(401, 'Guest'));
    vi.mocked(customerAuthApi.unifiedLogin).mockResolvedValue({ role: 'CUSTOMER', customer: b, expiresAt: 'later' });
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('Guest', { selector: 'output' });
    fireEvent.click(screen.getByText('Đổi tài khoản kiểm thử'));
    await screen.findByText('an.two', { selector: 'output' });
    expect(customerAuthApi.unifiedLogin).toHaveBeenCalledWith('an.two', 'Password123', staff.token);
    expect(readStoredStaffSession()).toBeNull();
    expect(customerAuthApi.attachGuest).toHaveBeenCalledWith('anonymous-guest');
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toContain('anonymous-guest');
  });
  it('expired server session clears private Guest cache, while unavailable verification does not fabricate login', async () => {
    window.localStorage.setItem('atelier_customer_identity', a.id);
    window.sessionStorage.setItem('ai_chat_guest_session_v1', '{"sessionToken":"guest-a"}');
    vi.mocked(customerAuthApi.me).mockRejectedValue(new CustomerAuthError(401, 'Expired'));
    const view = render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('Guest', { selector: 'output' });
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    view.unmount();
    vi.mocked(customerAuthApi.me).mockRejectedValue(new CustomerAuthError(503, 'Offline'));
    render(<CustomerAuthProvider><Harness /></CustomerAuthProvider>);
    await screen.findByText('Guest', { selector: 'output' });
    expect(screen.queryByText('an.one', { selector: 'output' })).not.toBeInTheDocument();
  });
});
