import React, { useCallback, useState } from 'react';
import {
  AlertTriangle,
  Check,
  ClipboardList,
  HelpCircle,
  Lock,
  LogOut,
  Package,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldAlert,
  Users,
  Wifi,
  WifiOff,
  XCircle
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  IntentLabel,
  IntentPredictionDto,
  StaffAuthSession
} from '../../types/contracts';
import { ApiException } from '../../types/contracts';
import {
  type StaffApiClient,
  clearStoredStaffSession,
  readStoredStaffSession,
  staffApiClient,
  writeStoredStaffSession
} from '../../services/staffApiClient';
import type {
  StompConnectionHandle,
  StompSubscribeOptions
} from '../../services/stompClient';
import { useStaffQueue } from '../../hooks/useStaffQueue';
import { useAdminCatalog } from '../../hooks/useAdminCatalog';
import { AdminLogin } from './AdminLogin';
import { ProductManager } from './ProductManager';
import { FaqManager } from './FaqManager';
import { OrderManager } from './OrderManager';

export interface AdminDashboardProps {
  syncRevision: number;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  initialSession?: StaffAuthSession | null;
  onLogout?: () => void;
  onSessionExpired?: () => void;
  loggingOut?: boolean;
}

type AdminTab = 'QUEUE' | 'ORDERS' | 'PRODUCTS' | 'FAQS';

function formatIntentLabel(intent: IntentLabel | null): string {
  if (!intent) {
    return 'CHƯA PHÂN LOẠI';
  }
  const map: Record<IntentLabel, string> = {
    PRODUCT_SEARCH: 'PRODUCT_SEARCH (Tìm sản phẩm)',
    PRODUCT_INFO: 'PRODUCT_INFO (Chi tiết SP)',
    SHIPPING_POLICY: 'SHIPPING_POLICY (Giao hàng)',
    RETURN_POLICY: 'RETURN_POLICY (Đổi trả)',
    ORDER_STATUS: 'ORDER_STATUS (Tra cứu đơn hàng)',
    HUMAN_SUPPORT: 'HUMAN_SUPPORT (Gặp nhân viên)',
    OTHER: 'OTHER (Khác)'
  };
  return map[intent];
}

export const AdminDashboard: React.FC<AdminDashboardProps> = ({
  syncRevision,
  staffClient = staffApiClient,
  stompConnect,
  initialSession,
  onLogout,
  onSessionExpired,
  loggingOut
}) => {
  const [session, setSession] = useState<StaffAuthSession | null>(() =>
    initialSession !== undefined ? initialSession : readStoredStaffSession()
  );
  const [loginError, setLoginError] = useState<ApiErrorResponse | null>(null);
  const [isLoggingIn, setIsLoggingIn] = useState<boolean>(false);
  const [activeTab, setActiveTab] = useState<AdminTab>('QUEUE');
  const [staffReplyText, setStaffReplyText] = useState<string>('');

  const handleSessionExpired = useCallback((err: ApiErrorResponse): void => {
    if (onSessionExpired) { onSessionExpired(); return; }
    clearStoredStaffSession();
    setSession(null);
    setActiveTab('QUEUE');
    setLoginError(err);
  }, [onSessionExpired]);

  const queue = useStaffQueue({
    session,
    staffClient,
    stompConnect,
    syncRevision,
    onSessionExpired: handleSessionExpired
  });

  const catalog = useAdminCatalog({
    session,
    staffClient,
    syncRevision,
    onSessionExpired: handleSessionExpired
  });

  const handleLogin = async (email: string, password: string): Promise<void> => {
    setLoginError(null);
    setIsLoggingIn(true);
    try {
      const created = await staffClient.login({ email, password });
      writeStoredStaffSession(created);
      setSession(created);
      setActiveTab('QUEUE');
    } catch (err) {
      if (err instanceof ApiException) {
        setLoginError(err.payload);
      } else {
        setLoginError({
          code: 'ML_UNAVAILABLE',
          message: 'Không thể kết nối máy chủ đăng nhập.',
          requestId: `req_login_${Date.now()}`
        });
      }
    } finally {
      setIsLoggingIn(false);
    }
  };

  const handleLogout = (): void => {
    if (onLogout) { onLogout(); return; }
    clearStoredStaffSession();
    setSession(null);
    setActiveTab('QUEUE');
    setLoginError(null);
    queue.clearFeedback();
    catalog.clearFeedback();
  };

  if (!session) {
    return (
      <AdminLogin
        mode={staffClient.mode}
        onLogin={handleLogin}
        isSubmitting={isLoggingIn}
        error={loginError}
      />
    );
  }

  const isAdmin = session.user.role === 'ADMIN';
  const activeError = activeTab === 'QUEUE' ? queue.error || queue.historyError : catalog.error;
  const activeNotice = activeTab === 'QUEUE' ? queue.notice : catalog.notice;
  const isStaffWsOffline =
    queue.wsState === 'DISCONNECTED' || queue.wsState === 'RECONNECTING';

  const latestPrediction: IntentPredictionDto | null = (() => {
    for (let idx = queue.convMessages.length - 1; idx >= 0; idx -= 1) {
      if (queue.convMessages[idx].prediction !== null) {
        return queue.convMessages[idx].prediction;
      }
    }
    return null;
  })();

  const handleSendReplySubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await queue.sendReply(staffReplyText);
    if (ok) {
      setStaffReplyText('');
    }
  };

  return (
    <section
      aria-label="Bảng điều khiển Nhân viên và Quản trị"
      className="panel admin-panel"
    >
      <header className="panel-header admin-header">
        <div className="header-title-row">
          <div>
            <h2>Staff / Admin Console (admin-web)</h2>
            <div className="sub-meta">
              Tài khoản: <strong>{session.user.fullName}</strong> (
              <code>{session.user.email}</code>) | Quyền:{' '}
              <span
                className={`pill ${isAdmin ? 'pill-active' : 'pill-warning'}`}
                data-testid="staff-role-badge"
              >
                {session.user.role}
              </span>
            </div>
          </div>

          <div className="btn-group">
            <span
              data-testid="staff-ws-badge"
              className={`ws-badge ${
                queue.wsState === 'CONNECTED'
                  ? 'ws-online'
                  : queue.wsState === 'RECONNECTING' || queue.wsState === 'CONNECTING'
                    ? 'ws-reconnecting'
                    : 'ws-offline'
              }`}
            >
              {queue.wsState === 'CONNECTED' ? (
                <>
                  <Wifi size={12} aria-hidden="true" /> STOMP CONNECTED
                </>
              ) : (
                <>
                  <WifiOff size={12} aria-hidden="true" /> STOMP {queue.wsState}
                </>
              )}
            </span>

            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void queue.reloadQueue();
                if (isAdmin) {
                  void catalog.reloadCatalog();
                }
              }}
            >
              <RefreshCw size={12} aria-hidden="true" /> Làm mới
            </button>

            <button
              type="button"
              className="btn-danger-xs"
              data-testid="staff-logout-btn"
              onClick={handleLogout}
              disabled={loggingOut}
            >
              <LogOut size={12} aria-hidden="true" /> Đăng xuất
            </button>
          </div>
        </div>

        <nav aria-label="Điều hướng tab quản trị" className="admin-tabs">
          <button
            type="button"
            data-testid="admin-tab-queue"
            className={`tab-btn ${activeTab === 'QUEUE' ? 'active' : ''}`}
            onClick={() => {
              setActiveTab('QUEUE');
              catalog.clearFeedback();
            }}
          >
            <Users size={15} aria-hidden="true" /> Hàng đợi &amp; Chat (
            {queue.conversations.length})
          </button>

          <button
            type="button"
            data-testid="admin-tab-orders"
            className={`tab-btn ${activeTab === 'ORDERS' ? 'active' : ''}`}
            onClick={() => {
              setActiveTab('ORDERS');
              queue.clearFeedback();
              catalog.clearFeedback();
            }}
          >
            <ClipboardList size={15} aria-hidden="true" /> Đơn hàng
          </button>

          {isAdmin ? (
            <>
              <button
                type="button"
                data-testid="admin-tab-products"
                className={`tab-btn ${activeTab === 'PRODUCTS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('PRODUCTS');
                  queue.clearFeedback();
                }}
              >
                <Package size={15} aria-hidden="true" /> Sản phẩm (
                {catalog.products.length})
              </button>
              <button
                type="button"
                data-testid="admin-tab-faqs"
                className={`tab-btn ${activeTab === 'FAQS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('FAQS');
                  queue.clearFeedback();
                }}
              >
                <HelpCircle size={15} aria-hidden="true" /> FAQ ({catalog.faqs.length})
              </button>
            </>
          ) : (
            <span className="rbac-staff-note" data-testid="staff-rbac-notice">
              <Lock size={13} aria-hidden="true" /> Vai trò STAFF chỉ truy cập Hàng đợi
              &amp; Chat (CRUD Sản phẩm/FAQ yêu cầu ADMIN — 403 FORBIDDEN).
            </span>
          )}
        </nav>
      </header>

      {isStaffWsOffline && (
        <div
          className="alert-banner alert-warning"
          role="status"
          aria-live="polite"
          data-testid="staff-ws-disconnected-banner"
        >
          <WifiOff size={15} aria-hidden="true" />
          <span>
            <strong>[WS_DISCONNECTED]</strong> Mất kết nối STOMP của nhân viên. Hàng đợi
            sẽ tự động đồng bộ lại khi kết nối phục hồi hoặc bấm &quot;Làm mới&quot;.
          </span>
        </div>
      )}

      {activeError && (
        <div
          className="alert-banner alert-error"
          role="alert"
          aria-live="polite"
          data-testid="admin-error-banner"
        >
          <ShieldAlert size={16} aria-hidden="true" />
          <div>
            <strong>[{activeError.code}]</strong> {activeError.message}{' '}
            <span className="req-id">(reqId: {activeError.requestId})</span>
          </div>
        </div>
      )}

      {activeNotice && (
        <div
          className="alert-banner alert-success"
          role="status"
          aria-live="polite"
          data-testid="admin-success-banner"
        >
          <Check size={15} aria-hidden="true" />
          <span>{activeNotice}</span>
        </div>
      )}

      {activeTab === 'QUEUE' && (
        <div className="queue-layout">
          <aside aria-label="Danh sách hàng đợi hội thoại" className="queue-sidebar">
            <div className="filter-pills">
              {(
                staffClient.mode === 'real' ? ['WAITING_AGENT'] as const
                  : ['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const
              ).map((st: ConversationState | 'ALL') => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${queue.stateFilter === st ? 'active' : ''}`}
                  onClick={() => queue.setStateFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
            {queue.activeConversation && (
              <button type="button" className="queue-item"
                data-testid={`active-conversation-${queue.activeConversation.id}`}
                onClick={() => { void queue.selectConversation(queue.activeConversation!.id); }}>
                Đang xử lý: {queue.activeConversation.guestDisplayName}
                {queue.activeConversation.customer && <small> @{queue.activeConversation.customer.username}</small>}
              </button>
            )}
            <div className="queue-list" data-testid="staff-queue-list">
              {queue.conversations.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  data-testid={`queue-item-${c.id}`}
                  className={`queue-item ${
                    queue.selectedConvId === c.id ? 'selected' : ''
                  }`}
                  onClick={() => {
                    void queue.selectConversation(c.id);
                  }}
                >
                  <div className="queue-item-top">
                    <strong>{c.guestDisplayName}</strong>
                    {c.customer && <small>@{c.customer.username}</small>}
                    <span className={`state-badge state-${c.state.toLowerCase()}`}>
                      {c.state}
                    </span>
                  </div>
                  <div className="queue-item-preview">{c.lastMessagePreview}</div>
                  <div className="queue-item-bottom">
                    <span className="font-mono">
                      seq #{c.lastSeq}
                      {c.assignedStaffName ? ` • ${c.assignedStaffName}` : ''}
                    </span>
                    <div className="btn-group">
                      {c.lastDecision === 'HANDOFF' && (
                        <span className="safety-override-pill">HANDOFF</span>
                      )}
                      {c.unreadForStaff > 0 && (
                        <span className="unread-pill">{c.unreadForStaff} mới</span>
                      )}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          </aside>

          <div className="queue-detail">
            {queue.convDetail ? (
              <>
                <div className="detail-toolbar">
                  <div>
                    <strong>{queue.convDetail.guestDisplayName}</strong>
                    {queue.convDetail.customer && <small> @{queue.convDetail.customer.username}</small>}
                    {' '}<code>#{queue.convDetail.id.slice(0, 8)}</code> — Phụ trách:{' '}
                    <code data-testid="assigned-staff-name">
                      {queue.convDetail.assignedStaffName || 'Chưa gán'}
                    </code>
                  </div>
                  <div className="btn-group">
                    <button
                      type="button"
                      className="btn-claim"
                      data-testid="btn-claim-conversation"
                      disabled={queue.convDetail.state === 'CLOSED' || (staffClient.mode === 'real'
                        && (queue.isClaiming || session.user.role !== 'STAFF' || queue.convDetail.state !== 'WAITING_AGENT'))}
                      onClick={() => {
                        void queue.claimSelected();
                      }}
                    >
                      <Check size={14} aria-hidden="true" /> Nhận xử lý (Claim)
                    </button>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      data-testid="btn-return-to-bot"
                      disabled={queue.convDetail.state === 'CLOSED' || staffClient.mode === 'real'}
                      onClick={() => {
                        void queue.returnToBot();
                      }}
                    >
                      <RotateCcw size={14} aria-hidden="true" /> Trả về Bot
                    </button>
                    <button
                      type="button"
                      className="btn-danger-xs"
                      data-testid="btn-close-conversation"
                      disabled={queue.convDetail.state === 'CLOSED' || staffClient.mode === 'real'}
                      onClick={() => {
                        void queue.closeSelected();
                      }}
                    >
                      <XCircle size={14} aria-hidden="true" /> Đóng hội thoại
                    </button>
                  </div>
                </div>

                <div className="detail-body-split">
                  <div className="staff-chat-column">
                    <div
                      className="staff-messages-box"
                      role="log"
                      aria-live="polite"
                      aria-label="Tin nhắn trong hội thoại đang chọn"
                    >
                      {queue.convMessages.map((m) => (
                        <div
                          key={m.id}
                          className={`msg-row msg-${m.senderType.toLowerCase()}`}
                        >
                          <div className="msg-bubble">
                            <div className="msg-meta">
                              <span className="msg-sender">
                                {m.senderName}
                                {m.senderType === 'BOT' && (
                                  <span className="msg-ai-chip">AI</span>
                                )}
                                {m.senderType === 'STAFF' && (
                                  <span className="msg-staff-chip">Nhân viên</span>
                                )}
                              </span>
                              <span className="msg-seq">seq #{m.seq}</span>
                            </div>
                            <div className="msg-content">{m.content}</div>
                          </div>
                        </div>
                      ))}
                    </div>

                    {queue.replyValidationError && (
                      <div
                        className="input-inline-error"
                        role="alert"
                        aria-live="polite"
                        data-testid="staff-reply-error"
                      >
                        <AlertTriangle size={13} aria-hidden="true" />{' '}
                        {queue.replyValidationError}
                      </div>
                    )}

                    <form
                      className="staff-reply-form"
                      onSubmit={(e) => {
                        void handleSendReplySubmit(e);
                      }}
                    >
                      <input
                        type="text"
                        aria-label="Nội dung phản hồi của nhân viên"
                        data-testid="staff-reply-input"
                        placeholder={
                          queue.convDetail.state === 'AGENT_ACTIVE'
                            ? 'Nhập tin nhắn Staff gửi khách hàng rồi nhấn Enter...'
                            : 'Bấm "Nhận xử lý (Claim)" trước khi nhắn cho khách'
                        }
                        value={staffReplyText}
                        onChange={(e) => {
                          setStaffReplyText(e.target.value);
                          if (queue.replyValidationError) {
                            queue.clearReplyValidationError();
                          }
                        }}
                        disabled={queue.convDetail.state === 'CLOSED' || (staffClient.mode === 'real'
                          && queue.activeConversation?.id !== queue.convDetail.id)}
                      />
                      <button
                        type="submit"
                        className="btn-primary"
                        data-testid="staff-reply-submit"
                        disabled={queue.convDetail.state === 'CLOSED' || (staffClient.mode === 'real'
                          && queue.activeConversation?.id !== queue.convDetail.id)}
                      >
                        <Send size={14} aria-hidden="true" /> Gửi Staff
                      </button>
                    </form>
                  </div>

                  <aside
                    aria-label="Chi tiết phân loại AI và lịch sử bàn giao"
                    className="inspector-column"
                  >
                    <h4>AI Inspector</h4>
                    {latestPrediction ? (
                      <div className="inspector-card">
                        <div className="inspector-field">
                          <span className="inspector-label">Intent</span>
                          <span className="inspector-intent-badge">
                            {formatIntentLabel(latestPrediction.intent)}
                          </span>
                        </div>

                        <div className="confidence-meter">
                          <div className="inspector-field">
                            <span className="inspector-label">Confidence</span>
                            <code className="font-mono">
                              {(latestPrediction.confidence * 100).toFixed(0)}%
                            </code>
                          </div>
                          <div
                            className="confidence-track"
                            role="progressbar"
                            aria-label="Độ tin cậy dự đoán AI"
                            aria-valuenow={Math.round(latestPrediction.confidence * 100)}
                            aria-valuemin={0}
                            aria-valuemax={100}
                          >
                            <div
                              className={`confidence-fill ${
                                latestPrediction.confidence >= 0.75
                                  ? 'confidence-high'
                                  : latestPrediction.confidence >= 0.45
                                    ? 'confidence-mid'
                                    : 'confidence-low'
                              }`}
                              style={{
                                width: `${Math.min(
                                  100,
                                  Math.max(0, Math.round(latestPrediction.confidence * 100))
                                )}%`
                              }}
                            />
                          </div>
                        </div>

                        <div className="inspector-field">
                          <span className="inspector-label">Decision</span>
                          <span
                            className={`inspector-decision-badge decision-${latestPrediction.decision.toLowerCase()}`}
                          >
                            {latestPrediction.decision}
                          </span>
                        </div>

                        <div className="inspector-field">
                          <span className="inspector-label">Model Version</span>
                          <code className="font-mono">
                            {latestPrediction.modelVersion} ({latestPrediction.latencyMs}ms)
                          </code>
                        </div>

                        <div className="inspector-field">
                          <span className="inspector-label">Subtopic</span>
                          <code className="font-mono">
                            {latestPrediction.subtopic || 'null'}
                          </code>
                        </div>

                        <div className="inspector-field">
                          <span className="inspector-label">Safety Override</span>
                          <code className="font-mono">
                            {latestPrediction.safetyOverrideApplied
                              ? latestPrediction.safetyReason
                              : 'false'}
                          </code>
                        </div>

                        <div>
                          <span className="inspector-label">Extracted Slots</span>
                          <div className="slots-kv-grid">
                            <div className="slot-kv-card">
                              <span className="slot-kv-key">category</span>
                              <span className="slot-kv-val">
                                {latestPrediction.extractedSlots.category || '—'}
                              </span>
                            </div>
                            <div className="slot-kv-card">
                              <span className="slot-kv-key">maxPriceVnd</span>
                              <span className="slot-kv-val">
                                {latestPrediction.extractedSlots.maxPriceVnd !== null
                                  ? `${latestPrediction.extractedSlots.maxPriceVnd.toLocaleString('vi-VN')}đ`
                                  : '—'}
                              </span>
                            </div>
                            <div className="slot-kv-card">
                              <span className="slot-kv-key">size / color</span>
                              <span className="slot-kv-val">
                                {[
                                  latestPrediction.extractedSlots.size,
                                  latestPrediction.extractedSlots.color
                                ]
                                  .filter(Boolean)
                                  .join(' / ') || '—'}
                              </span>
                            </div>
                            <div className="slot-kv-card">
                              <span className="slot-kv-key">productCode</span>
                              <span className="slot-kv-val">
                                {latestPrediction.extractedSlots.productCode || '—'}
                              </span>
                            </div>
                          </div>
                        </div>
                      </div>
                    ) : (
                      <div className="empty-mini">
                        Chưa có tin nhắn khách được phân loại.
                      </div>
                    )}

                    <h4>Handoff Events Audit ({queue.handoffEvents.length})</h4>
                    <div className="audit-list">
                      {queue.handoffEvents.length === 0 ? (
                        <div className="empty-mini">Chưa có sự kiện chuyển tiếp.</div>
                      ) : (
                        queue.handoffEvents.map((ev) => (
                          <div key={ev.id} className="audit-item">
                            <div>
                              <strong>{ev.eventType}</strong> — {ev.actorName}
                            </div>
                            <div>{ev.reason}</div>
                          </div>
                        ))
                      )}
                    </div>
                  </aside>
                </div>
              </>
            ) : (
              <div className="empty-state">Không có hội thoại nào khớp bộ lọc.</div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'ORDERS' && (
        <OrderManager staffUserId={session.user.id} syncRevision={syncRevision} />
      )}

      {activeTab === 'PRODUCTS' && (
        <ProductManager
          products={catalog.products}
          isAdmin={isAdmin}
          onSave={catalog.saveProduct}
          onToggleActive={catalog.toggleProductActive}
        />
      )}

      {activeTab === 'FAQS' && (
        <FaqManager
          faqs={catalog.faqs}
          isAdmin={isAdmin}
          onSave={catalog.saveFaq}
          onToggleActive={catalog.toggleFaqActive}
        />
      )}
    </section>
  );
};
