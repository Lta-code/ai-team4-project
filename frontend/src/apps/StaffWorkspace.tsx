import { useCallback, useEffect, useRef, useState } from 'react';
import { ChevronDown, Inbox, LogOut, RefreshCw, Settings2, ShoppingBag, Wifi, WifiOff } from 'lucide-react';
import type { StaffAuthSession, WsConnectionState } from '../types/contracts';
import type { StaffApiClient } from '../services/staffApiClient';
import type { StompSubscribeOptions, StompConnectionHandle } from '../services/stompClient';
import { useStaffQueue } from '../hooks/useStaffQueue';
import { StaffInbox } from '../components/staff/StaffInbox';
import { StaffOrders } from '../components/staff/StaffOrders';
import { Avatar } from '../components/staff/StaffUi';
import { QaSimulatorDrawer } from '../components/qa/QaSimulatorDrawer';
import { broadcastQaAction, getFaultConfig, readWidgetQaTelemetry, resetAllMockData, subscribeCrossTabStateSync,
  subscribeWidgetQaTelemetry, updateFaultConfig } from '../services/mockBackendService';
import '../styles/staff-workspace.css';

type StaffPage = 'INBOX' | 'ORDERS';
const pages = [
  { id: 'INBOX', label: 'Hộp thư tư vấn', icon: Inbox },
  { id: 'ORDERS', label: 'Đơn hàng', icon: ShoppingBag }
] as const;
const connection = {
  CONNECTED: { label: 'Kết nối trực tuyến', tone: 'success', icon: Wifi },
  CONNECTING: { label: 'Đang kết nối', tone: 'info', icon: Wifi },
  RECONNECTING: { label: 'Đang kết nối lại', tone: 'warning', icon: WifiOff },
  DISCONNECTED: { label: 'Mất kết nối trực tiếp', tone: 'warning', icon: WifiOff }
} satisfies Record<WsConnectionState, { label: string; tone: string; icon: typeof Wifi }>;

interface StaffWorkspaceProps {
  session: StaffAuthSession;
  staffClient: StaffApiClient;
  onLogout: () => void;
  onSessionExpired: () => void;
  loggingOut?: boolean;
  logoutError?: string;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
}

function StaffDeveloperDrawer({ mode, open, onClose }: { mode: StaffApiClient['mode']; open: boolean; onClose: () => void }) {
  const [fault, setFault] = useState(getFaultConfig);
  const [telemetry, setTelemetry] = useState(readWidgetQaTelemetry);

  useEffect(() => {
    if (!open) return;
    setFault(getFaultConfig());
    setTelemetry(readWidgetQaTelemetry());
    const stopState = subscribeCrossTabStateSync(() => setFault(getFaultConfig()));
    const stopTelemetry = subscribeWidgetQaTelemetry(setTelemetry);
    return () => { stopState(); stopTelemetry(); };
  }, [open]);

  return <QaSimulatorDrawer isOpen={open} apiMode={mode} onClose={onClose} faultConfig={fault}
      onToggleFault={key => setFault(updateFaultConfig({ [key]: !fault[key] }))}
      onLatencyChange={ms => setFault(updateFaultConfig({ artificialLatencyMs: ms }))}
      onResetMockData={() => { resetAllMockData(); setFault(getFaultConfig()); }}
      hasLastAttempt={telemetry.hasLastAttempt} lastWidgetError={telemetry.lastWidgetError}
      onTriggerIdempotencyReplay={() => broadcastQaAction('REPLAY')} onTriggerIdempotencyConflict={() => broadcastQaAction('CONFLICT')} />
}

export function StaffWorkspace({ session, staffClient, onLogout, onSessionExpired, loggingOut, logoutError, stompConnect }: StaffWorkspaceProps) {
  const [page, setPage] = useState<StaffPage>('INBOX');
  const [qaOpen, setQaOpen] = useState(false);
  const qaTrigger = useRef<HTMLButtonElement>(null);
  const closeQa = useCallback(() => { setQaOpen(false); qaTrigger.current?.focus(); }, []);
  const queue = useStaffQueue({ session, staffClient, onSessionExpired, stompConnect });
  const currentPage = pages.find(item => item.id === page)!;
  const TitleIcon = currentPage.icon;
  const status = connection[queue.wsState];
  const ConnectionIcon = status.icon;
  const name = session.user.fullName || session.user.email;

  useEffect(() => {
    const previous = document.title;
    document.title = 'Staff Workspace — ATELIER 4';
    return () => { document.title = previous; };
  }, []);

  return <div className="staff-workspace">
    <a className="sw-skip" href="#staff-main">Đến nội dung chính</a>
    <aside className="sw-rail" aria-label="Staff Workspace">
      <div className="sw-logo" title="ATELIER 4 — Staff Workspace" aria-label="ATELIER 4 Staff Workspace">A<span>4</span></div>
      <nav aria-label="Điều hướng nhân viên">
        {pages.map(({ id, label, icon: Icon }) => <button key={id} type="button" className="sw-rail-button" aria-current={page === id ? 'page' : undefined}
          aria-label={label} title={label} onClick={() => setPage(id)}><Icon size={21} aria-hidden="true" /></button>)}
      </nav>
      <div className="sw-rail-bottom">
        <button type="button" className="sw-rail-button" ref={qaTrigger} aria-label="Công cụ QA" title="Công cụ QA"
          aria-expanded={qaOpen} aria-controls={qaOpen ? 'qa-simulator-drawer' : undefined}
          onClick={() => qaOpen ? closeQa() : setQaOpen(true)}><Settings2 size={19} /></button>
        <span className="sw-rail-rule" />
        <div title={session.user.email}><Avatar name={name} className="sw-avatar-small" /></div>
        <button type="button" className="sw-rail-button" onClick={onLogout} title="Đăng xuất" aria-label="Đăng xuất khỏi Staff Workspace" disabled={loggingOut}><LogOut size={19} /></button>
      </div>
    </aside>

    <header className="sw-topbar">
      <div className="sw-topbar-title"><span>ATELIER 4</span><span className="sw-title-separator" aria-hidden="true" />
        <TitleIcon size={18} aria-hidden="true" /><h1>{currentPage.label}</h1></div>
      <div className="sw-topbar-tools">
        <span className={`sw-pill sw-tone-${status.tone}`} role="status" title="Kết nối tin nhắn trực tiếp"><ConnectionIcon size={15} aria-hidden="true" />{status.label}</span>
        {page === 'INBOX' && <button className="sw-icon-button" type="button" onClick={() => { void queue.reloadQueue(); }} disabled={queue.isLoading}
          title="Làm mới hàng đợi" aria-label="Làm mới hàng đợi"><RefreshCw size={17} className={queue.isLoading ? 'sw-spin' : undefined} /></button>}
        <details className="sw-account"><summary aria-label="Tài khoản nhân viên">
          <Avatar name={name} className="sw-avatar-small" /><span>{name}</span><ChevronDown size={14} aria-hidden="true" />
        </summary><div className="sw-dropdown"><strong>{name}</strong>{name !== session.user.email && <small>{session.user.email}</small>}
          <button type="button" onClick={onLogout} disabled={loggingOut}><LogOut size={15} aria-hidden="true" /> {loggingOut ? 'Đang đăng xuất…' : 'Đăng xuất'}</button>
        </div></details>
      </div>
    </header>
    <div className="sw-workarea">
      {logoutError && <div className="sw-alert" role="alert">{logoutError}</div>}
      <StaffInbox queue={queue} staffId={session.user.id} hidden={page !== 'INBOX'} />
      {page === 'ORDERS' && <StaffOrders staff={session.user} />}
    </div>
    <StaffDeveloperDrawer mode={staffClient.mode} open={qaOpen} onClose={closeQa} />
  </div>;
}
