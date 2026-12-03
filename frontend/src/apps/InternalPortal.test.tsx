import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiException, type StaffAuthSession } from '../types/contracts';
import { readStoredStaffSession, staffSessionApi, writeStoredStaffSession } from '../services/staffApiClient';
import { InternalPortal } from './InternalPortal';

vi.mock('../services/staffApiClient', async original => ({
  ...await original<typeof import('../services/staffApiClient')>(),
  staffSessionApi: { verify: vi.fn(), logout: vi.fn() }
}));
vi.mock('./AdminApp', () => ({
  AdminApp: ({ session, onLogout }: { session: StaffAuthSession; onLogout: () => void }) =>
    <div><h1>{session.user.role} workspace</h1><button onClick={onLogout}>Đăng xuất</button></div>
}));
vi.mock('./StaffWorkspace', () => ({
  StaffWorkspace: () => <h1>STAFF workspace</h1>
}));
const staff: StaffAuthSession = { token: 'st_' + 'A'.repeat(43), user: { id: 'staff-a', email: 's@example.test', fullName: 'Staff', role: 'STAFF' } };
const admin: StaffAuthSession = { ...staff, user: { ...staff.user, role: 'ADMIN' } };
const expired = new ApiException(401, { code: 'SESSION_EXPIRED', message: 'Hết hạn', requestId: 'qa' });

describe('Internal role guard', () => {
  beforeEach(() => vi.resetAllMocks());

  it('sends direct unauthenticated visits to login', () => {
    const redirect = vi.fn();
    render(<InternalPortal role="ADMIN" redirect={redirect} />);
    expect(redirect).toHaveBeenCalledWith('/login');
    expect(staffSessionApi.verify).not.toHaveBeenCalled();
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });

  it('restores a previous login on refresh without another credential prompt', async () => {
    writeStoredStaffSession(staff);
    vi.mocked(staffSessionApi.verify).mockResolvedValue(staff);
    const redirect = vi.fn();
    const view = render(<InternalPortal role="STAFF" redirect={redirect} />);
    expect(await screen.findByRole('heading', { name: 'STAFF workspace' })).toBeVisible();
    view.unmount();
    render(<InternalPortal role="STAFF" redirect={redirect} />);
    expect(await screen.findByRole('heading', { name: 'STAFF workspace' })).toBeVisible();
    expect(redirect).not.toHaveBeenCalled();
  });

  it('checks the actual server role instead of trusting cached ADMIN', async () => {
    writeStoredStaffSession(admin);
    vi.mocked(staffSessionApi.verify).mockResolvedValue(staff);
    const redirect = vi.fn();
    render(<InternalPortal role="ADMIN" redirect={redirect} />);
    await waitFor(() => expect(redirect).toHaveBeenCalledWith('/staff4'));
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });

  it('revokes before clearing session, and Back cannot restore the workspace', async () => {
    writeStoredStaffSession(admin);
    vi.mocked(staffSessionApi.verify).mockResolvedValue(admin);
    vi.mocked(staffSessionApi.logout).mockResolvedValue(undefined);
    const redirect = vi.fn();
    render(<InternalPortal role="ADMIN" redirect={redirect} />);
    expect(await screen.findByRole('heading', { name: 'ADMIN workspace' })).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Đăng xuất' }));
    await waitFor(() => expect(redirect).toHaveBeenCalledWith('/login'));
    expect(staffSessionApi.logout).toHaveBeenCalledWith(admin);
    expect(readStoredStaffSession()).toBeNull();
    await act(async () => { window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true })); });
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
    expect(staffSessionApi.verify).toHaveBeenCalledTimes(1);
  });

  it('clears an expired bearer without mounting the workspace', async () => {
    writeStoredStaffSession(staff);
    vi.mocked(staffSessionApi.verify).mockRejectedValue(expired);
    const redirect = vi.fn();
    render(<InternalPortal role="STAFF" redirect={redirect} />);
    await waitFor(() => expect(redirect).toHaveBeenCalledWith('/login'));
    expect(readStoredStaffSession()).toBeNull();
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });
});
