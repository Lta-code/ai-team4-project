import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { flushSync } from 'react-dom';
import { customerAuthApi, CustomerAuthError, type CustomerAccount, type AccountRole } from '../services/customerAuthApi';
import { clearStoredStaffSession, readStoredStaffSession, writeStoredStaffSession } from '../services/staffApiClient';

const GUEST_KEY = 'ai_chat_guest_session_v1';
const IDENTITY_KEY = 'atelier_customer_identity';
interface AuthContextValue {
  customer: CustomerAccount | null;
  ready: boolean;
  chatEpoch: number;
  login: (identifier: string, password: string) => Promise<AccountRole>;
  logout: () => Promise<void>;
}
const AuthContext = createContext<AuthContextValue>({ customer: null, ready: true, chatEpoch: 0,
  login: async () => { throw new CustomerAuthError(503, 'Dịch vụ tài khoản chưa sẵn sàng.'); }, logout: async () => {} });
export function useCustomerAuth(): AuthContextValue { return useContext(AuthContext); }

export function CustomerAuthProvider({ children, onLoggedOut }: { children: ReactNode; onLoggedOut?: () => void }) {
  const [customer, setCustomer] = useState<CustomerAccount | null>(null);
  const [ready, setReady] = useState(false);
  const [chatEpoch, setChatEpoch] = useState(0);
  const generation = useRef(0);
  const mutating = useRef(false);
  const priorIdentity = useRef(window.localStorage.getItem(IDENTITY_KEY));
  const commit = useCallback((next: CustomerAccount | null, resetGuest = false) => {
    const changedAccount = priorIdentity.current !== null && priorIdentity.current !== (next?.id ?? null);
    if (resetGuest || changedAccount) {
      window.sessionStorage.removeItem(GUEST_KEY); setChatEpoch(n => n + 1);
    }
    priorIdentity.current = next?.id ?? null;
    if (next) window.localStorage.setItem(IDENTITY_KEY, next.id);
    else window.localStorage.removeItem(IDENTITY_KEY);
    setCustomer(next); setReady(true);
  }, []);
  const attach = useCallback(async () => {
    let token: string | undefined;
    try { token = JSON.parse(window.sessionStorage.getItem(GUEST_KEY) || 'null')?.sessionToken; } catch { /* Invalid local cache is discarded by ChatWidget. */ }
    if (!token) return false;
    try { await customerAuthApi.attachGuest(token); return false; }
    catch (error) {
      if (error instanceof CustomerAuthError && (error.status === 403 || error.status === 404)) return true;
      throw error;
    }
  }, []);
  const refresh = useCallback(async () => {
    if (mutating.current) return;
    const current = ++generation.current;
    try {
      const result = await customerAuthApi.me();
      if (current !== generation.current) return;
      const reset = await attach();
      if (current === generation.current) commit(result.customer, reset);
    } catch (error) {
      if (current !== generation.current) return;
      if (error instanceof CustomerAuthError && error.status === 401) commit(null);
      else setReady(true);
    }
  }, [attach, commit]);
  useEffect(() => {
    void refresh();
    const onStorage = (event: StorageEvent) => {
      if (event.key === IDENTITY_KEY && !mutating.current) {
        setCustomer(null);
        setReady(false);
        void refresh();
      }
    };
    const onFocus = () => { void refresh(); };
    const onPageHide = (event: PageTransitionEvent) => {
      if (event.persisted && priorIdentity.current) {
        generation.current++;
        flushSync(() => { setCustomer(null); setReady(false); });
      }
    };
    const onPageShow = (event: PageTransitionEvent) => { if (event.persisted) void refresh(); };
    window.addEventListener('storage', onStorage); window.addEventListener('focus', onFocus);
    window.addEventListener('pagehide', onPageHide); window.addEventListener('pageshow', onPageShow);
    return () => {
      generation.current++;
      window.removeEventListener('storage', onStorage); window.removeEventListener('focus', onFocus);
      window.removeEventListener('pagehide', onPageHide); window.removeEventListener('pageshow', onPageShow);
    };
  }, [refresh]);
  const login = useCallback(async (identifier: string, password: string) => {
    if (mutating.current) throw new CustomerAuthError(409, 'Đang xử lý yêu cầu tài khoản.');
    mutating.current = true;
    generation.current++;
    try {
      const result = await customerAuthApi.unifiedLogin(identifier, password, readStoredStaffSession()?.token);
      clearStoredStaffSession();
      if (result.role === 'CUSTOMER') {
        // Auth succeeded. An unavailable attachment is retried on the next session refresh.
        const reset = await attach().catch(() => false);
        commit(result.customer, reset);
      } else {
        writeStoredStaffSession(result.session);
        commit(null);
      }
      return result.role;
    } finally {
      mutating.current = false;
    }
  }, [attach, commit]);
  const logout = useCallback(async () => {
    if (mutating.current) return;
    mutating.current = true;
    generation.current++;
    try {
      await customerAuthApi.logout();
      commit(null, true);
      onLoggedOut?.();
    } finally {
      mutating.current = false;
    }
  }, [commit, onLoggedOut]);
  return <AuthContext.Provider value={{ customer, ready, chatEpoch, login, logout }}>{children}</AuthContext.Provider>;
}

export function CustomerAccountMenu() {
  const { customer, logout, ready } = useCustomerAuth();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  if (!customer) return <a className="btn-ghost" href="/login" aria-label="Đăng nhập tài khoản">Đăng nhập</a>;
  return <details className="atelier-account-menu">
    <summary aria-label="Tài khoản khách hàng">{customer.fullName}</summary>
    <div className="atelier-account-popover">
      <strong>{customer.fullName}</strong><span>@{customer.username}</span><span>{customer.email}</span>
      <button type="button" className="btn-ghost" disabled={!ready || busy} onClick={() => {
        if (busy) return; setBusy(true); setError('');
        void logout().catch((e: Error) => setError(e.message)).finally(() => setBusy(false));
      }}>{busy ? 'Đang đăng xuất…' : 'Đăng xuất'}</button>
      {error && <small role="alert">{error}</small>}
    </div>
  </details>;
}
