import { useEffect, useState } from 'react';
import {
  Columns,
  Cpu,
  Gauge,
  LayoutDashboard,
  MessageSquare,
  RotateCcw,
  ShieldOff,
  Wifi,
  WifiOff
} from 'lucide-react';
import type { ApiErrorResponse, MockNetworkFaultConfig } from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { getApiMode } from './services/chatApiClient';
import { ChatWidget } from './components/ChatWidget';
import { AdminDashboard } from './components/AdminDashboard';

type ViewMode = 'SPLIT' | 'WIDGET_ONLY' | 'ADMIN_ONLY';

export default function App() {
  const apiMode = getApiMode();
  const isRealMode = apiMode === 'real';
  const [viewMode, setViewMode] = useState<ViewMode>('SPLIT');
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);

  useEffect(() => {
    setFaultConfig(getFaultConfig());
  }, [syncRevision]);

  const handleToggleFault = (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ): void => {
    const nextValue = !faultConfig[key];
    const patch: Partial<MockNetworkFaultConfig> = {};
    patch[key] = nextValue;
    const updated = updateFaultConfig(patch);
    setFaultConfig(updated);
  };

  const handleLatencyChange = (ms: number): void => {
    const updated = updateFaultConfig({ artificialLatencyMs: ms });
    setFaultConfig(updated);
  };

  const handleResetMockData = (): void => {
    resetAllMockData();
    setFaultConfig(getFaultConfig());
    setLastWidgetError(null);
    setSyncRevision((prev) => prev + 1);
  };

  return (
    <div className="app-shell">
      <header className="top-simulator-bar">
        <div className="brand-block">
          <h1>
            AI Team 4 — Tuần 2 Widget REST Client & Prototype (TV3: Lê Trí Anh){' '}
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </h1>
          <p>
            {isRealMode
              ? 'Chat Widget đang gọi REST thật (/api/v1/...) qua Vite proxy; Admin Console tạm dùng Mock W1 đến Tuần 4.'
              : 'Chế độ Mock cục bộ (VITE_API_MODE=mock) chuẩn hóa theo REST Mục 8.'}
          </p>
        </div>

        <div className="view-mode-switch">
          <button
            type="button"
            className={`mode-btn ${viewMode === 'SPLIT' ? 'active' : ''}`}
            onClick={() => setViewMode('SPLIT')}
          >
            <Columns size={14} /> Song song (Widget + Admin)
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'WIDGET_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('WIDGET_ONLY')}
          >
            <MessageSquare size={14} /> Chỉ Chat Widget
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'ADMIN_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('ADMIN_ONLY')}
          >
            <LayoutDashboard size={14} /> Chỉ Admin Console
          </button>
        </div>

        <div className="fault-controls">
          <button
            type="button"
            className={`fault-btn ${
              faultConfig.simulateWsDisconnected ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateWsDisconnected')}
          >
            {faultConfig.simulateWsDisconnected ? (
              <WifiOff size={14} />
            ) : (
              <Wifi size={14} />
            )}
            {faultConfig.simulateWsDisconnected
              ? 'WS: Đang ngắt (Bấm để nối & Backfill)'
              : 'WS: Đang nối (/ws/chat)'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => handleToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} /> ML Service: {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${
              faultConfig.simulateSessionExpired ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateSessionExpired')}
          >
            <ShieldOff size={14} /> Token:{' '}
            {faultConfig.simulateSessionExpired ? '401 Hết hạn' : 'Hợp lệ'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${
              faultConfig.simulateRateLimited ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateRateLimited')}
          >
            <Gauge size={14} /> Rate Limit:{' '}
            {faultConfig.simulateRateLimited ? '429 Chặn' : 'Bình thường'}
          </button>

          <label className="latency-select">
            <Gauge size={13} /> Độ trễ:
            <select
              disabled={isRealMode}
              value={faultConfig.artificialLatencyMs}
              onChange={(e) => handleLatencyChange(Number(e.target.value))}
            >
              <option value={0}>0ms</option>
              <option value={250}>250ms</option>
              <option value={1200}>1200ms (Test Claim Race)</option>
            </select>
          </label>

          <button
            type="button"
            disabled={isRealMode}
            className="btn-reset-all"
            onClick={handleResetMockData}
          >
            <RotateCcw size={14} /> Reset Mock Data
          </button>
        </div>

        {lastWidgetError && (
          <div className="global-error-strip">
            Lỗi Widget gần nhất: <code>{lastWidgetError.code}</code> —{' '}
            {lastWidgetError.message}
          </div>
        )}
      </header>

      <main className={`workspace-grid mode-${viewMode.toLowerCase()}`}>
        {(viewMode === 'SPLIT' || viewMode === 'WIDGET_ONLY') && (
          <ChatWidget
            faultConfig={faultConfig}
            syncRevision={syncRevision}
            onErrorNotice={(err) => setLastWidgetError(err)}
          />
        )}
        {(viewMode === 'SPLIT' || viewMode === 'ADMIN_ONLY') && (
          <AdminDashboard syncRevision={syncRevision} />
        )}
      </main>
    </div>
  );
}
