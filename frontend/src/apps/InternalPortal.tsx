import { useCallback, useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { ApiException, type StaffAuthSession, type StaffRole } from '../types/contracts';
import { roleRoutes } from '../services/authRoutes';
import { clearStoredStaffSession, createStaffApiClient, readStoredStaffSession, staffSessionApi } from '../services/staffApiClient';
import { AdminApp } from './AdminApp';
import { StaffWorkspace } from './StaffWorkspace';

const realStaffClient = createStaffApiClient('real');
type InternalDestination = '/login' | '/staff4' | '/admin4';

function replaceRoute(path: InternalDestination): void { window.location.replace(path); }
function sessionEnded(error: unknown): boolean { return error instanceof ApiException && error.httpStatus === 401; }

export function InternalPortal({ role, redirect = replaceRoute }: { role: StaffRole; redirect?: (path: InternalDestination) => void }) {
  const [session, setSession] = useState<StaffAuthSession | null>(null);
  const [error, setError] = useState('');
  const [loggingOut, setLoggingOut] = useState(false);
  const logoutPending = useRef(false);
  const checkVersion = useRef(0);

  const leave = useCallback(() => {
    checkVersion.current++;
    clearStoredStaffSession();
    setSession(null);
    redirect('/login');
  }, [redirect]);

  const verify = useCallback(async () => {
    const version = ++checkVersion.current;
    setError('');
    const cached = readStoredStaffSession();
    if (!cached) { leave(); return; }
    try {
      const verified = await staffSessionApi.verify(cached);
      if (version !== checkVersion.current) return;
      if (verified.user.role !== role) { redirect(roleRoutes[verified.user.role]); return; }
      setSession(verified);
    } catch (failure) {
      if (version !== checkVersion.current) return;
      if (sessionEnded(failure)) leave();
      else setError('Chưa thể xác minh phiên đăng nhập. Vui lòng thử lại.');
    }
  }, [leave, redirect, role]);

  useEffect(() => {
    void verify();
    const hide = (event: PageTransitionEvent) => {
      if (event.persisted) {
        checkVersion.current++;
        flushSync(() => setSession(null));
      }
    };
    const restore = (event: PageTransitionEvent) => { if (event.persisted) void verify(); };
    window.addEventListener('pagehide', hide);
    window.addEventListener('pageshow', restore);
    return () => {
      checkVersion.current++;
      window.removeEventListener('pagehide', hide);
      window.removeEventListener('pageshow', restore);
    };
  }, [verify]);

  async function logout() {
    if (!session || logoutPending.current) return;
    logoutPending.current = true;
    setLoggingOut(true);
    setError('');
    try {
      await staffSessionApi.logout(session);
      leave();
    } catch (failure) {
      if (sessionEnded(failure)) leave();
      else setError('Chưa thể đăng xuất. Vui lòng thử lại.');
    } finally {
      logoutPending.current = false;
      setLoggingOut(false);
    }
  }

  if (!session) return error
    ? <main><p role="alert">{error}</p><button type="button" onClick={() => { void verify(); }}>Thử lại</button></main>
    : <p role="status">Đang kiểm tra phiên đăng nhập…</p>;

  if (session.user.role === 'STAFF') return <StaffWorkspace key={session.user.id} session={session}
    staffClient={realStaffClient} onSessionExpired={leave} onLogout={() => { void logout(); }} loggingOut={loggingOut} logoutError={error} />;

  return <>
    {error && <p role="alert">{error}</p>}
    <AdminApp session={session} staffClient={realStaffClient} onSessionExpired={leave}
      onLogout={() => { void logout(); }} loggingOut={loggingOut} />
  </>;
}
