import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CustomerAuthPage, validateRegistration } from './CustomerAuthPage';
import { customerAuthApi, CustomerAuthError } from '../services/customerAuthApi';
import { navigateCustomer } from './CustomerPortal';

const login = vi.fn();
vi.mock('./CustomerAuth', () => ({ useCustomerAuth: () => ({ login }) }));
vi.mock('./CustomerPortal', () => ({ navigateCustomer: vi.fn() }));
vi.mock('../services/customerAuthApi', async original => {
  const actual = await original<typeof import('../services/customerAuthApi')>();
  return { ...actual, customerAuthApi: { register: vi.fn() } };
});
const body = { fullName: 'Nguyễn Văn An', username: 'an.qa', email: 'an@example.test', password: 'Password123', confirmPassword: 'Password123' };
const account = { id: '00000001-1111-4111-8111-000000000001', fullName: body.fullName, username: body.username, email: body.email,
  active: true, createdAt: '2026-12-03T00:00:00Z', updatedAt: '2026-12-03T00:00:00Z' };
function fill() {
  for (const [label, value] of [['Họ và tên', body.fullName], ['Tên tài khoản', body.username], ['Email', body.email], ['Mật khẩu', body.password], ['Xác nhận mật khẩu', body.confirmPassword]]) {
    fireEvent.change(screen.getByLabelText(label, { exact: true }), { target: { value } });
  }
}
beforeEach(() => { vi.clearAllMocks(); window.history.replaceState(null, '', '/register'); });
afterEach(() => vi.useRealTimers());

describe('Customer authentication form', () => {
  it('validates required/email/username/password/confirmation before sending', () => {
    expect(Object.keys(validateRegistration({ ...body, fullName: '', username: 'a@b', email: 'wrong', password: 'short', confirmPassword: 'other' })))
      .toEqual(expect.arrayContaining(['fullName', 'username', 'email', 'password', 'confirmPassword']));
    render(<CustomerAuthPage mode="register" />);
    fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' }));
    expect(customerAuthApi.register).not.toHaveBeenCalled();
    expect(screen.getAllByRole('alert').length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Tiếp tục với Google' })).toBeDisabled();
    expect(screen.getByText('Google — Sắp ra mắt')).toBeVisible();
  });
  it('shows success only after 201-equivalent service confirmation and navigates exactly after 10 seconds', async () => {
    vi.useFakeTimers(); vi.mocked(customerAuthApi.register).mockResolvedValue(account);
    render(<CustomerAuthPage mode="register" />); fill();
    await act(async () => { fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' })); });
    expect(screen.getByRole('dialog', { name: 'Đăng ký thành công!' })).toBeVisible();
    expect(login).not.toHaveBeenCalled();
    expect(customerAuthApi.register).toHaveBeenCalledTimes(1);
    await act(async () => { vi.advanceTimersByTime(9999); });
    expect(navigateCustomer).not.toHaveBeenCalled();
    await act(async () => { vi.advanceTimersByTime(1); });
    expect(navigateCustomer).toHaveBeenCalledTimes(1);
    expect(navigateCustomer).toHaveBeenCalledWith('/login', 'an.qa');
  });
  it('does not double submit and cleans up the success timer on unmount', async () => {
    vi.useFakeTimers(); let resolve!: (value: typeof account) => void;
    vi.mocked(customerAuthApi.register).mockReturnValue(new Promise(r => { resolve = r; }));
    const view = render(<CustomerAuthPage mode="register" />); fill();
    fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' }));
    fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' }));
    expect(customerAuthApi.register).toHaveBeenCalledTimes(1);
    expect(screen.getByRole('button', { name: 'Đang xử lý…' })).toBeDisabled();
    await act(async () => { resolve(account); });
    view.unmount();
    await act(async () => { vi.advanceTimersByTime(11000); });
    expect(navigateCustomer).not.toHaveBeenCalled();
  });
  it('handles duplicate or unavailable backend without showing false success', async () => {
    vi.mocked(customerAuthApi.register).mockRejectedValue(new CustomerAuthError(409, 'Tên tài khoản đã được sử dụng.'));
    render(<CustomerAuthPage mode="register" />); fill();
    fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('đã được sử dụng');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument(); expect(navigateCustomer).not.toHaveBeenCalled();
  });
  it('immediate login action never transfers password and closes the countdown', async () => {
    vi.useFakeTimers(); vi.mocked(customerAuthApi.register).mockResolvedValue(account);
    const view = render(<CustomerAuthPage mode="register" />); fill();
    await act(async () => { fireEvent.submit(screen.getByRole('form', { name: 'Đăng ký tài khoản' })); });
    fireEvent.click(screen.getByRole('button', { name: 'Đăng nhập ngay' }));
    expect(navigateCustomer).toHaveBeenCalledWith('/login', 'an.qa');
    expect(JSON.stringify(vi.mocked(navigateCustomer).mock.calls)).not.toContain(body.password);
    view.unmount();
    await act(async () => { vi.advanceTimersByTime(11000); });
    expect(navigateCustomer).toHaveBeenCalledTimes(1);
  });
  it.each([['CUSTOMER', '/client4'], ['STAFF', '/staff4'], ['ADMIN', '/admin4']])(
    'login retains password whitespace and routes verified %s to %s', async (role, path) => {
    login.mockResolvedValue(role);
    render(<CustomerAuthPage mode="login" />);
    fireEvent.change(screen.getByLabelText('Tên tài khoản hoặc email'), { target: { value: 'AN.QA' } });
    fireEvent.change(screen.getByLabelText('Mật khẩu', { exact: true }), { target: { value: ' Password123 ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Hiện mật khẩu' }));
    expect(screen.getByLabelText('Mật khẩu', { exact: true })).toHaveAttribute('type', 'text');
    fireEvent.submit(screen.getByRole('form', { name: 'Đăng nhập tài khoản' }));
    await waitFor(() => expect(navigateCustomer).toHaveBeenCalledWith(path));
    expect(login).toHaveBeenCalledWith('AN.QA', ' Password123 ');
  });
});
