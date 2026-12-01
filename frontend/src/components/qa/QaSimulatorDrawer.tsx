import React, { useEffect, useRef } from 'react';
import {
  AlertTriangle,
  Copy,
  Cpu,
  Gauge,
  RotateCcw,
  ShieldOff,
  SlidersHorizontal,
  Wifi,
  WifiOff,
  X
} from 'lucide-react';
import type { ApiErrorResponse, MockNetworkFaultConfig } from '../../types/contracts';
import type { ApiMode } from '../../services/chatApiClient';

export interface QaSimulatorDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  apiMode: ApiMode;
  faultConfig: MockNetworkFaultConfig;
  onToggleFault: (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ) => void;
  onLatencyChange: (ms: number) => void;
  onResetMockData: () => void;
  hasLastAttempt: boolean;
  onTriggerIdempotencyReplay: () => void;
  onTriggerIdempotencyConflict: () => void;
  lastWidgetError: ApiErrorResponse | null;
}

export const QaSimulatorDrawer: React.FC<QaSimulatorDrawerProps> = ({
  isOpen,
  onClose,
  apiMode,
  faultConfig,
  onToggleFault,
  onLatencyChange,
  onResetMockData,
  hasLastAttempt,
  onTriggerIdempotencyReplay,
  onTriggerIdempotencyConflict,
  lastWidgetError
}) => {
  const isRealMode = apiMode === 'real';
  const closeBtnRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    if (!isOpen) {
      return;
    }
    closeBtnRef.current?.focus();

    const handleKeyDown = (event: KeyboardEvent): void => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, onClose]);

  if (!isOpen) {
    return null;
  }

  return (
    <aside
      id="qa-simulator-drawer"
      role="dialog"
      aria-modal="false"
      aria-label="Bảng công cụ giả lập kiểm thử QA"
      data-testid="qa-simulator-drawer"
      className="qa-drawer"
    >
      <div className="qa-drawer-header">
        <div className="header-icon-title">
          <SlidersHorizontal size={16} aria-hidden="true" />
          <strong>QA Fault &amp; Idempotency Simulator</strong>
          <span className={`mode-pill mode-pill-${apiMode}`}>
            {apiMode.toUpperCase()}
          </span>
        </div>
        <button
          ref={closeBtnRef}
          type="button"
          className="btn-secondary-xs"
          data-testid="qa-drawer-close"
          aria-label="Đóng bảng công cụ QA"
          onClick={onClose}
        >
          <X size={14} aria-hidden="true" /> Đóng (Esc)
        </button>
      </div>

      <div className="qa-drawer-section">
        <div className="qa-section-label">Giả lập lỗi mạng, ML &amp; Auth (chỉ chế độ MOCK):</div>
        <div className="fault-controls">
          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-ws"
            className={`fault-btn ${
              faultConfig.simulateWsDisconnected ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateWsDisconnected')}
          >
            {faultConfig.simulateWsDisconnected ? (
              <WifiOff size={14} aria-hidden="true" />
            ) : (
              <Wifi size={14} aria-hidden="true" />
            )}
            {faultConfig.simulateWsDisconnected
              ? 'WS: Đang ngắt (Bấm nối & Backfill)'
              : 'WS: Đang nối (/ws/chat)'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-ml"
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => onToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} aria-hidden="true" /> ML Service:{' '}
            {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-401"
            className={`fault-btn ${
              faultConfig.simulateSessionExpired ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateSessionExpired')}
          >
            <ShieldOff size={14} aria-hidden="true" /> Token:{' '}
            {faultConfig.simulateSessionExpired ? '401 Hết hạn' : 'Hợp lệ'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-429"
            className={`fault-btn ${
              faultConfig.simulateRateLimited ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateRateLimited')}
          >
            <Gauge size={14} aria-hidden="true" /> Rate Limit:{' '}
            {faultConfig.simulateRateLimited ? '429 Chặn' : 'Bình thường'}
          </button>

          <label className="latency-select">
            <Gauge size={13} aria-hidden="true" /> Độ trễ:
            <select
              aria-label="Độ trễ mạng giả lập"
              disabled={isRealMode}
              value={faultConfig.artificialLatencyMs}
              onChange={(e) => onLatencyChange(Number(e.target.value))}
            >
              <option value={0}>0ms</option>
              <option value={250}>250ms</option>
              <option value={1200}>1200ms (Test Claim Race)</option>
            </select>
          </label>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-reset-mock"
            className="btn-reset-all"
            onClick={onResetMockData}
          >
            <RotateCcw size={14} aria-hidden="true" /> Reset Mock Data
          </button>
        </div>
      </div>

      <div className="qa-drawer-section">
        <div className="qa-section-label">
          Kiểm thử Idempotency (<code>clientMessageId</code>):
        </div>
        <div className="fault-controls">
          <button
            type="button"
            className="btn-secondary-xs"
            data-testid="qa-idempotency-replay"
            disabled={isRealMode || !hasLastAttempt}
            onClick={onTriggerIdempotencyReplay}
          >
            <Copy size={12} aria-hidden="true" /> Replay cùng Key (200)
          </button>
          <button
            type="button"
            className="btn-secondary-xs"
            data-testid="qa-idempotency-conflict"
            disabled={isRealMode || !hasLastAttempt}
            onClick={onTriggerIdempotencyConflict}
          >
            <AlertTriangle size={12} aria-hidden="true" /> Conflict cùng Key (409)
          </button>
        </div>
      </div>

      {lastWidgetError && (
        <div
          className="global-error-strip"
          role="status"
          aria-live="polite"
          data-testid="qa-last-error"
        >
          Lỗi Widget gần nhất: <code>{lastWidgetError.code}</code> —{' '}
          {lastWidgetError.message}
        </div>
      )}
    </aside>
  );
};
