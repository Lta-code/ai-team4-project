import { useCallback, useEffect, useRef, useState } from 'react';
import { LayoutDashboard, SlidersHorizontal } from 'lucide-react';
import type { MockNetworkFaultConfig, StaffAuthSession } from '../types/contracts';
import type { StaffApiClient } from '../services/staffApiClient';
import {
  broadcastQaAction,
  getFaultConfig,
  readWidgetQaTelemetry,
  resetAllMockData,
  subscribeCrossTabStateSync,
  subscribeWidgetQaTelemetry,
  updateFaultConfig,
  type WidgetQaTelemetry
} from '../services/mockBackendService';
import { getApiMode } from '../services/chatApiClient';
import { AdminDashboard } from '../components/admin/AdminDashboard';
import { QaSimulatorDrawer } from '../components/qa/QaSimulatorDrawer';

interface AdminAppProps {
  session?: StaffAuthSession;
  staffClient?: StaffApiClient;
  onLogout?: () => void;
  onSessionExpired?: () => void;
  loggingOut?: boolean;
}

export function AdminApp({ session, staffClient, onLogout, onSessionExpired, loggingOut }: AdminAppProps = {}) {
  const apiMode = staffClient?.mode ?? getApiMode();
  const [isQaOpen, setIsQaOpen] = useState<boolean>(false);
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [widgetTelemetry, setWidgetTelemetry] = useState<WidgetQaTelemetry>(() =>
    readWidgetQaTelemetry()
  );

  const qaToggleRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    const unsubState = subscribeCrossTabStateSync(() => {
      setFaultConfig(getFaultConfig());
      setSyncRevision((prev) => prev + 1);
    });
    const unsubTelemetry = subscribeWidgetQaTelemetry((telemetry) => {
      setWidgetTelemetry(telemetry);
    });
    return () => {
      unsubState();
      unsubTelemetry();
    };
  }, []);

  const handleToggleFault = (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ): void => {
    const updated = updateFaultConfig({ [key]: !faultConfig[key] });
    setFaultConfig(updated);
  };

  const handleLatencyChange = (ms: number): void => {
    const updated = updateFaultConfig({ artificialLatencyMs: ms });
    setFaultConfig(updated);
  };

  const handleResetMockData = (): void => {
    resetAllMockData();
    setFaultConfig(getFaultConfig());
    setWidgetTelemetry({ hasLastAttempt: false, lastWidgetError: null });
    setSyncRevision((prev) => prev + 1);
  };

  const handleCloseQaDrawer = useCallback((): void => {
    setIsQaOpen(false);
    qaToggleRef.current?.focus();
  }, []);

  return (
    <div className="app-shell">
      <header className="editorial-topbar">
        <div className="editorial-topbar-inner">
          <div className="brand-mark">
            <span className="brand-icon-box" aria-hidden="true">
              <LayoutDashboard size={15} />
            </span>
            <span>{session?.user.role === 'STAFF' ? 'Staff Portal' : 'Admin Portal'} — ATELIER 4</span>
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </div>

          <div className="topbar-actions">
            <button
              ref={qaToggleRef}
              type="button"
              className={`qa-toggle-btn ${isQaOpen ? 'active' : ''}`}
              data-testid="qa-drawer-toggle"
              aria-expanded={isQaOpen}
              aria-controls="qa-simulator-drawer"
              aria-label={isQaOpen ? 'Đóng bảng kiểm thử QA' : 'Mở bảng kiểm thử QA'}
              onClick={() => setIsQaOpen((prev) => !prev)}
            >
              <SlidersHorizontal size={14} aria-hidden="true" />
              {isQaOpen ? 'Ẩn QA Tools' : 'QA Tools'}
            </button>
          </div>
        </div>
      </header>

      <QaSimulatorDrawer
        isOpen={isQaOpen}
        onClose={handleCloseQaDrawer}
        apiMode={apiMode}
        faultConfig={faultConfig}
        onToggleFault={handleToggleFault}
        onLatencyChange={handleLatencyChange}
        onResetMockData={handleResetMockData}
        hasLastAttempt={widgetTelemetry.hasLastAttempt}
        onTriggerIdempotencyReplay={() => broadcastQaAction('REPLAY')}
        onTriggerIdempotencyConflict={() => broadcastQaAction('CONFLICT')}
        lastWidgetError={widgetTelemetry.lastWidgetError}
      />

      <main className="workspace-container">
        <div className="workspace-grid mode-admin_only">
          <AdminDashboard syncRevision={syncRevision} initialSession={session} staffClient={staffClient}
            onLogout={onLogout} onSessionExpired={onSessionExpired} loggingOut={loggingOut} />
        </div>
      </main>
    </div>
  );
}

export default AdminApp;
