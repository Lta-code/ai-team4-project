import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  Headset,
  MessageSquare,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Send,
  ShoppingBag,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  MockNetworkFaultConfig,
  ProductDto,
  RestMessageDto,
  WidgetMessageItem
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MAX_BACKFILL_PAGES = 20;

export interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
  apiClient?: ChatApiClient;
}

interface StoredGuestSession {
  sessionId?: string;
  sessionToken: string;
  conversationId: string;
  status: ConversationState;
}

interface LastAttemptMeta {
  clientMessageId: string;
  content: string;
}

function defaultSenderName(senderType: RestMessageDto['senderType']): string {
  switch (senderType) {
    case 'CUSTOMER':
      return 'Bạn';
    case 'BOT':
      return 'Trợ lý AI';
    case 'STAFF':
      return 'Nhân viên tư vấn';
    case 'SYSTEM':
      return 'Hệ thống';
  }
}

function toAckedWidgetItem(msg: RestMessageDto): WidgetMessageItem {
  return {
    messageId: msg.messageId,
    conversationId: msg.conversationId,
    sequenceNo: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || defaultSenderName(msg.senderType),
    content: msg.content,
    createdAt: msg.createdAt,
    suggestedProducts: msg.suggestedProducts || [],
    quickReplies: msg.quickReplies || [],
    deliveryStatus: 'acked'
  };
}

export function mergeWidgetMessages(
  existing: WidgetMessageItem[],
  incoming: WidgetMessageItem[]
): WidgetMessageItem[] {
  const byId: Record<string, WidgetMessageItem> = {};

  for (const item of existing) {
    byId[item.messageId] = item;
  }

  for (const item of incoming) {
    if (item.deliveryStatus === 'acked' && item.clientMessageId) {
      const tempKey = `temp:${item.clientMessageId}`;
      if (byId[tempKey]) {
        delete byId[tempKey];
      }
    }
    const current = byId[item.messageId];
    if (
      current &&
      current.deliveryStatus === 'acked' &&
      item.deliveryStatus !== 'acked'
    ) {
      continue;
    }
    byId[item.messageId] = item;
  }

  return Object.values(byId).sort((a, b) => {
    const aAcked = a.deliveryStatus === 'acked';
    const bAcked = b.deliveryStatus === 'acked';
    if (aAcked && bAcked) {
      if (a.sequenceNo !== b.sequenceNo) {
        return a.sequenceNo - b.sequenceNo;
      }
      return a.createdAt.localeCompare(b.createdAt);
    }
    if (aAcked && !bAcked) {
      return -1;
    }
    if (!aAcked && bAcked) {
      return 1;
    }
    return a.createdAt.localeCompare(b.createdAt);
  });
}

function readStoredGuestSession(): StoredGuestSession | null {
  try {
    const raw = window.sessionStorage.getItem(GUEST_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StoredGuestSession>;
    if (
      parsed &&
      typeof parsed.sessionToken === 'string' &&
      parsed.sessionToken.length > 0 &&
      typeof parsed.conversationId === 'string' &&
      parsed.conversationId.length > 0
    ) {
      return {
        sessionId: parsed.sessionId,
        sessionToken: parsed.sessionToken,
        conversationId: parsed.conversationId,
        status: parsed.status || 'BOT_ACTIVE'
      };
    }
    return null;
  } catch (_err) {
    return null;
  }
}

function writeStoredGuestSession(session: StoredGuestSession): void {
  try {
    window.sessionStorage.setItem(GUEST_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

function clearStoredGuestSession(): void {
  try {
    window.sessionStorage.removeItem(GUEST_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

async function backfillAllPages(
  client: ChatApiClient,
  conversationId: string,
  token: string,
  startAfterSeq: number
): Promise<{
  messages: RestMessageDto[];
  latestSeq: number;
  status?: ConversationState;
}> {
  let cursor = startAfterSeq;
  let pages = 0;
  let latestStatus: ConversationState | undefined;
  const collected: RestMessageDto[] = [];

  while (pages < MAX_BACKFILL_PAGES) {
    const page = await client.getMessages(conversationId, token, cursor);
    if (page.status) {
      latestStatus = page.status;
    }
    for (const m of page.messages) {
      collected.push(m);
    }
    const maxInPage = page.messages.reduce(
      (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
      cursor
    );
    const nextCursor = Math.max(page.nextSeq, maxInPage);
    if (!page.hasMore || nextCursor <= cursor) {
      cursor = nextCursor;
      break;
    }
    cursor = nextCursor;
    pages += 1;
  }

  return {
    messages: collected,
    latestSeq: cursor,
    status: latestStatus
  };
}

function formatStateLabel(state: ConversationState): string {
  switch (state) {
    case 'BOT_ACTIVE':
      return 'BOT ĐANG HỖ TRỢ';
    case 'WAITING_AGENT':
      return 'CHỜ NHÂN VIÊN';
    case 'AGENT_ACTIVE':
      return 'NHÂN VIÊN ĐANG CHAT';
    case 'CLOSED':
      return 'ĐÃ ĐÓNG (CLOSED)';
  }
}

export const ChatWidget: React.FC<ChatWidgetProps> = ({
  faultConfig,
  syncRevision,
  onErrorNotice,
  apiClient = chatApiClient
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversationId, setConversationId] = useState<string>('');
  const [conversationStatus, setConversationStatus] =
    useState<ConversationState>('BOT_ACTIVE');
  const [messages, setMessages] = useState<WidgetMessageItem[]>([]);
  const [draftText, setDraftText] = useState<string>('');
  const [inputError, setInputError] = useState<string | null>(null);
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [sessionExpired, setSessionExpired] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);

  const conversationIdRef = useRef<string>('');
  const sessionTokenRef = useRef<string>('');
  const statusRef = useRef<ConversationState>('BOT_ACTIVE');
  const lastSeenSeqRef = useRef<number>(0);
  const prevWsDisconnectedRef = useRef<boolean>(faultConfig.simulateWsDisconnected);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    conversationIdRef.current = conversationId;
  }, [conversationId]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    statusRef.current = conversationStatus;
  }, [conversationStatus]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages]);

  const notifyError = useCallback(
    (payload: ApiErrorResponse): void => {
      setBannerError(payload);
      if (onErrorNotice) {
        onErrorNotice(payload);
      }
    },
    [onErrorNotice]
  );

  const handleSessionExpired = useCallback(
    (payload: ApiErrorResponse): void => {
      clearStoredGuestSession();
      setSessionExpired(true);
      setSessionToken('');
      setSyncNotice(null);
      notifyError(payload);
    },
    [notifyError]
  );

  const startFreshSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSessionExpired(false);
    setMessages([]);
    setLastAttempt(null);
    setDraftText('');
    lastSeenSeqRef.current = 0;

    try {
      const created = await apiClient.createGuestSession();
      const nextStatus: ConversationState = created.status || 'BOT_ACTIVE';
      setSessionToken(created.sessionToken);
      setConversationId(created.conversationId);
      setConversationStatus(nextStatus);
      writeStoredGuestSession({
        sessionId: created.sessionId,
        sessionToken: created.sessionToken,
        conversationId: created.conversationId,
        status: nextStatus
      });

      const initialPage = await backfillAllPages(
        apiClient,
        created.conversationId,
        created.sessionToken,
        0
      );
      if (initialPage.status) {
        setConversationStatus(initialPage.status);
        writeStoredGuestSession({
          sessionId: created.sessionId,
          sessionToken: created.sessionToken,
          conversationId: created.conversationId,
          status: initialPage.status
        });
      }
      setMessages(mergeWidgetMessages([], initialPage.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = initialPage.latestSeq;
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError]);

  const bootstrapSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSyncNotice(null);
    setSessionExpired(false);

    const saved = readStoredGuestSession();
    if (!saved) {
      await startFreshSession();
      return;
    }

    try {
      const loaded = await backfillAllPages(
        apiClient,
        saved.conversationId,
        saved.sessionToken,
        0
      );
      const effectiveStatus = loaded.status || saved.status || 'BOT_ACTIVE';
      setSessionToken(saved.sessionToken);
      setConversationId(saved.conversationId);
      setConversationStatus(effectiveStatus);
      writeStoredGuestSession({
        sessionId: saved.sessionId,
        sessionToken: saved.sessionToken,
        conversationId: saved.conversationId,
        status: effectiveStatus
      });
      setMessages(mergeWidgetMessages([], loaded.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = loaded.latestSeq;
      setLastAttempt(null);
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          setMessages([]);
          handleSessionExpired(err.payload);
        } else if (err.payload.code === 'NOT_FOUND' && apiClient.mode === 'mock') {
          clearStoredGuestSession();
          await startFreshSession();
          return;
        } else if (err.payload.code === 'FORBIDDEN') {
          setMessages([]);
          notifyError(err.payload);
        } else {
          setMessages([]);
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError, startFreshSession]);

  useEffect(() => {
    void bootstrapSession();
  }, [bootstrapSession, syncRevision]);

  useEffect(() => {
    if (!conversationId || !apiClient.subscribeEvents) {
      return;
    }
    return apiClient.subscribeEvents(conversationId, (update) => {
      if (update.reset) {
        void bootstrapSession();
        return;
      }
      if (faultRef.current.simulateWsDisconnected) {
        return;
      }
      if (update.status) {
        setConversationStatus(update.status);
        if (sessionTokenRef.current && conversationIdRef.current) {
          writeStoredGuestSession({
            sessionToken: sessionTokenRef.current,
            conversationId: conversationIdRef.current,
            status: update.status
          });
        }
      }
      if (update.message) {
        const acked = toAckedWidgetItem(update.message);
        setMessages((prev) => mergeWidgetMessages(prev, [acked]));
        if (acked.sequenceNo > lastSeenSeqRef.current) {
          lastSeenSeqRef.current = acked.sequenceNo;
        }
      }
    });
  }, [apiClient, bootstrapSession, conversationId]);

  const syncIncrementalBackfill = useCallback(
    async (reasonLabel: string): Promise<void> => {
      const targetConvId = conversationIdRef.current;
      const targetToken = sessionTokenRef.current;
      if (!targetConvId || !targetToken) {
        return;
      }
      const afterSeq = lastSeenSeqRef.current;
      try {
        const res = await backfillAllPages(apiClient, targetConvId, targetToken, afterSeq);
        if (res.status) {
          setConversationStatus(res.status);
          writeStoredGuestSession({
            sessionToken: targetToken,
            conversationId: targetConvId,
            status: res.status
          });
        }
        if (res.messages.length > 0) {
          setMessages((prev) =>
            mergeWidgetMessages(prev, res.messages.map(toAckedWidgetItem))
          );
          lastSeenSeqRef.current = res.latestSeq;
          setSyncNotice(
            `${reasonLabel}: Đồng bộ bù ${res.messages.length} tin nhắn mới (afterSeq=${afterSeq} -> #${res.latestSeq}).`
          );
        } else {
          setSyncNotice(`${reasonLabel}: Dữ liệu đang đồng bộ mới nhất.`);
        }
      } catch (err) {
        if (err instanceof ApiException) {
          if (err.payload.code === 'SESSION_EXPIRED') {
            handleSessionExpired(err.payload);
          } else {
            notifyError(err.payload);
          }
        }
      }
    },
    [apiClient, handleSessionExpired, notifyError]
  );

  useEffect(() => {
    const wasDisconnected = prevWsDisconnectedRef.current;
    const isNowConnected = !faultConfig.simulateWsDisconnected;
    prevWsDisconnectedRef.current = faultConfig.simulateWsDisconnected;

    if (wasDisconnected && isNowConnected && !sessionExpired) {
      void syncIncrementalBackfill('Đã khôi phục kết nối');
    }
  }, [faultConfig.simulateWsDisconnected, sessionExpired, syncIncrementalBackfill]);

  const dispatchSend = async (
    rawText: string,
    explicitClientMessageId?: string,
    isRetry = false,
    isIdempotencyProbe = false
  ): Promise<void> => {
    if (!conversationId || !sessionToken || sessionExpired) {
      return;
    }

    const trimmed = rawText.trim();
    if (!isRetry && !isIdempotencyProbe) {
      if (trimmed.length === 0) {
        setInputError('Vui lòng nhập nội dung tin nhắn (1–1000 ký tự).');
        return;
      }
      if (trimmed.length > MAX_MESSAGE_LENGTH) {
        setInputError(
          `Tin nhắn vượt quá giới hạn ${MAX_MESSAGE_LENGTH} ký tự (${trimmed.length}/${MAX_MESSAGE_LENGTH}).`
        );
        return;
      }
    }

    setInputError(null);
    setBannerError(null);
    if (!isIdempotencyProbe) {
      setSyncNotice(null);
    }

    const clientMessageId = explicitClientMessageId || generateClientMessageId();
    const tempMessageId = `temp:${clientMessageId}`;

    if (!isIdempotencyProbe) {
      const optimisticBubble: WidgetMessageItem = {
        messageId: tempMessageId,
        conversationId,
        sequenceNo: Number.MAX_SAFE_INTEGER,
        clientMessageId,
        senderType: 'CUSTOMER',
        senderName: 'Bạn',
        content: trimmed,
        createdAt: new Date().toISOString(),
        suggestedProducts: [],
        quickReplies: [],
        deliveryStatus: 'pending'
      };
      setMessages((prev) => mergeWidgetMessages(prev, [optimisticBubble]));
      if (!isRetry && rawText === draftText) {
        setDraftText('');
      }
    }

    try {
      const res = await apiClient.sendMessage(conversationId, sessionToken, {
        clientMessageId,
        content: trimmed
      });

      const ackedCustomer: WidgetMessageItem = {
        messageId: res.messageId,
        conversationId: res.conversationId || conversationId,
        sequenceNo: res.sequenceNo,
        clientMessageId: res.clientMessageId || clientMessageId,
        senderType: res.senderType || 'CUSTOMER',
        senderName: res.senderName || defaultSenderName(res.senderType || 'CUSTOMER'),
        content: res.content && res.content.length > 0 ? res.content : trimmed,
        createdAt: res.createdAt,
        suggestedProducts: res.suggestedProducts || [],
        quickReplies: res.quickReplies || [],
        deliveryStatus: 'acked'
      };

      const incomingBatch: WidgetMessageItem[] = [ackedCustomer];
      if (res.immediateReply) {
        incomingBatch.push(toAckedWidgetItem(res.immediateReply));
      }

      setMessages((prev) => mergeWidgetMessages(prev, incomingBatch));

      const maxAddedSeq = incomingBatch.reduce(
        (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
        lastSeenSeqRef.current
      );
      lastSeenSeqRef.current = maxAddedSeq;

      if (res.conversationStatus) {
        setConversationStatus(res.conversationStatus);
        writeStoredGuestSession({
          sessionToken,
          conversationId,
          status: res.conversationStatus
        });
      }

      setLastAttempt({ clientMessageId, content: trimmed });

      if (res.isReplay) {
        setSyncNotice(
          `Idempotency Replay (200 OK): clientMessageId "${clientMessageId}" trả lại tin cũ, không nhân đôi.`
        );
      } else if (res.mlFallbackError) {
        notifyError(res.mlFallbackError);
      }
    } catch (err) {
      if (!(err instanceof ApiException)) {
        return;
      }

      const code = err.payload.code;

      if (code === 'VALIDATION_ERROR') {
        setInputError(err.payload.message);
        setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
        return;
      }

      if (code === 'FORBIDDEN') {
        setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
        notifyError(err.payload);
        return;
      }

      if (!isIdempotencyProbe) {
        setMessages((prev) =>
          prev.map((m) =>
            m.messageId === tempMessageId
              ? Object.assign({}, m, {
                  deliveryStatus: 'failed' as const,
                  errorCode: code,
                  errorMessage: err.payload.message
                })
              : m
          )
        );
      }

      if (code === 'SESSION_EXPIRED') {
        handleSessionExpired(err.payload);
        return;
      }

      notifyError(err.payload);

      if (code === 'CONFLICT') {
        void syncIncrementalBackfill('Đồng bộ lại sau 409 CONFLICT');
      }
    }
  };

  const handleFormSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void dispatchSend(draftText);
  };

  const handleRetryMessage = (failedItem: WidgetMessageItem): void => {
    if (!failedItem.clientMessageId) {
      return;
    }
    void dispatchSend(failedItem.content, failedItem.clientMessageId, true, false);
  };

  const handleRequestHandoff = async (): Promise<void> => {
    if (!conversationId || !sessionToken || sessionExpired) {
      return;
    }
    setBannerError(null);
    try {
      const updated = await apiClient.requestHandoff(
        conversationId,
        sessionToken,
        'Khách hàng bấm nút Gặp nhân viên tư vấn trên Widget'
      );
      setConversationStatus(updated.status);
      writeStoredGuestSession({
        sessionToken,
        conversationId,
        status: updated.status
      });
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    }
  };

  const handleStartNewSessionClick = async (): Promise<void> => {
    clearStoredGuestSession();
    await startFreshSession();
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (lịch sử phiên cũ đã được tách sạch).');
  };

  const renderProductCard = (product: ProductDto): React.ReactElement => (
    <div key={product.id} className="product-card">
      <div className="product-card-header">
        <span className="product-code">
          <ShoppingBag size={13} /> {product.code}
        </span>
        <span className="product-price">{product.priceVnd.toLocaleString('vi-VN')}đ</span>
      </div>
      <div className="product-name">{product.name}</div>
      <div className="product-meta">
        <span>Size: {product.sizes.join(', ')}</span>
        <span>Màu: {product.colors.join(', ')}</span>
        <span>Tồn: {product.stockQty}</span>
      </div>
      <button
        type="button"
        className="btn-link-xs"
        disabled={sessionExpired || conversationStatus === 'CLOSED'}
        onClick={() => {
          void dispatchSend(`Xem chi tiết ${product.code}`);
        }}
      >
        Hỏi chi tiết {product.code}
      </button>
    </div>
  );

  const isOverLimit = draftText.length > MAX_MESSAGE_LENGTH;
  const currentSeqDisplay = lastSeenSeqRef.current;

  return (
    <section className="panel widget-panel">
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} />
            <div>
              <h2>Chat Widget Khách hàng (widget-web)</h2>
              <div className="sub-meta">
                Mode: <code>{apiClient.mode.toUpperCase()}</code> | Phiên:{' '}
                <code>{conversationId || 'chưa có'}</code> | seq:{' '}
                <code>#{currentSeqDisplay}</code>
              </div>
            </div>
          </div>
          <div className="header-badges">
            <span className={`state-badge state-${conversationStatus.toLowerCase()}`}>
              {formatStateLabel(conversationStatus)}
            </span>
            <span
              className={`ws-badge ${
                faultConfig.simulateWsDisconnected ? 'ws-offline' : 'ws-online'
              }`}
            >
              {faultConfig.simulateWsDisconnected ? (
                <>
                  <WifiOff size={13} /> WS DISCONNECTED
                </>
              ) : (
                <>
                  <Wifi size={13} /> WS CONNECTED
                </>
              )}
            </span>
          </div>
        </div>
        <div className="header-actions-row">
          <span className="token-note">
            Auth: <code>Authorization: Guest &lt;token&gt;</code> (lưu{' '}
            <code>sessionStorage</code>)
          </span>
          <div className="btn-group">
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void syncIncrementalBackfill('Đồng bộ thủ công');
              }}
              disabled={!conversationId || sessionExpired}
            >
              <RefreshCw size={12} /> Đồng bộ afterSeq
            </button>
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleStartNewSessionClick();
              }}
            >
              <PlusCircle size={12} /> Hội thoại mới
            </button>
          </div>
        </div>
      </header>

      {faultConfig.simulateWsDisconnected && (
        <div className="alert-banner alert-warning">
          <WifiOff size={15} />
          <span>
            Mất kết nối WebSocket (/ws/chat). Tin nhắn vẫn gửi qua REST và sẽ tự động bù
            bằng <code>afterSeq</code> khi có mạng lại.
          </span>
        </div>
      )}

      {syncNotice && (
        <div className="alert-banner alert-success">
          <CheckCircle2 size={15} />
          <span>{syncNotice}</span>
        </div>
      )}

      {bannerError && (
        <div className="alert-banner alert-error" role="alert">
          <AlertTriangle size={15} />
          <div className="banner-error-body">
            <div>
              <strong>[{bannerError.code}]</strong> {bannerError.message}{' '}
              <span className="req-id">(reqId: {bannerError.requestId})</span>
            </div>
            {(sessionExpired || bannerError.code === 'NOT_FOUND') && (
              <button
                type="button"
                className="btn-new-session"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={13} /> Bắt đầu phiên mới
              </button>
            )}
          </div>
        </div>
      )}

      <div className="messages-container">
        {isLoadingSession ? (
          <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
        ) : messages.length === 0 ? (
          <div className="empty-state">
            Chưa có tin nhắn nào. Hãy nhập câu hỏi bên dưới để bắt đầu.
          </div>
        ) : (
          messages.map((msg) => {
            const isRetryable =
              msg.deliveryStatus === 'failed' &&
              !sessionExpired &&
              conversationStatus !== 'CLOSED' &&
              msg.errorCode !== 'SESSION_EXPIRED' &&
              msg.errorCode !== 'NOT_FOUND' &&
              Boolean(msg.clientMessageId);

            return (
              <div
                key={msg.messageId}
                data-testid="chat-message"
                data-seq={msg.sequenceNo}
                data-status={msg.deliveryStatus}
                className={`msg-row msg-${msg.senderType.toLowerCase()} msg-delivery-${msg.deliveryStatus}`}
              >
                <div className="msg-bubble">
                  <div className="msg-meta">
                    <span className="msg-sender">
                      {msg.senderName || defaultSenderName(msg.senderType)}
                    </span>
                    <span className="msg-seq">
                      {msg.deliveryStatus === 'acked'
                        ? `seq #${msg.sequenceNo}`
                        : 'chờ cấp seq'}{' '}
                      • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                    </span>
                  </div>
                  <div className="msg-content">{msg.content}</div>

                  {msg.senderType === 'CUSTOMER' && (
                    <div className="delivery-status-row">
                      {msg.deliveryStatus === 'pending' && (
                        <span className="delivery-pill delivery-pending">
                          <Clock size={11} /> Đang gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'acked' && (
                        <span className="delivery-pill delivery-acked">
                          <CheckCircle2 size={11} /> Đã gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'failed' && (
                        <span className="delivery-pill delivery-failed">
                          <AlertTriangle size={11} /> Gửi thất bại
                        </span>
                      )}
                      {isRetryable && (
                        <button
                          type="button"
                          className="btn-retry-xs"
                          onClick={() => handleRetryMessage(msg)}
                        >
                          <RotateCcw size={11} /> Thử lại
                        </button>
                      )}
                    </div>
                  )}

                  {msg.suggestedProducts && msg.suggestedProducts.length > 0 && (
                    <div className="suggested-products-grid">
                      {msg.suggestedProducts.map(renderProductCard)}
                    </div>
                  )}
                  {msg.quickReplies && msg.quickReplies.length > 0 && (
                    <div className="quick-replies-wrap">
                      {msg.quickReplies.map((qr) => (
                        <button
                          key={qr}
                          type="button"
                          className="quick-reply-chip"
                          disabled={sessionExpired || conversationStatus === 'CLOSED'}
                          onClick={() => {
                            void dispatchSend(qr);
                          }}
                        >
                          {qr}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            );
          })
        )}
        <div ref={messagesEndRef} />
      </div>

      {apiClient.mode === 'mock' && (
        <div className="idempotency-bar">
          <span className="idem-label">
            Kiểm thử Idempotency (<code>clientMessageId</code>):
          </span>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={!lastAttempt || sessionExpired}
            onClick={() => {
              if (lastAttempt) {
                void dispatchSend(
                  lastAttempt.content,
                  lastAttempt.clientMessageId,
                  false,
                  true
                );
              }
            }}
          >
            <Copy size={12} /> Replay cùng Key (200)
          </button>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={!lastAttempt || sessionExpired}
            onClick={() => {
              if (lastAttempt) {
                const altered = `${lastAttempt.content} [nội dung khác]`;
                void dispatchSend(altered, lastAttempt.clientMessageId, false, true);
              }
            }}
          >
            <AlertTriangle size={12} /> Conflict cùng Key (409)
          </button>
        </div>
      )}

      <div className="composer-wrapper">
        {inputError && (
          <div
            className="input-inline-error"
            role="alert"
            data-testid="input-validation-error"
          >
            <AlertTriangle size={13} /> {inputError}
          </div>
        )}
        <form className="chat-composer" onSubmit={handleFormSubmit}>
          <input
            type="text"
            aria-label="Nội dung tin nhắn"
            className={`chat-input ${inputError || isOverLimit ? 'chat-input-invalid' : ''}`}
            placeholder={
              sessionExpired
                ? 'Phiên đã hết hạn — bấm "Bắt đầu phiên mới" để tiếp tục'
                : conversationStatus === 'CLOSED'
                  ? 'Hội thoại đã CLOSED — bấm "Hội thoại mới" để tạo phiên khác'
                  : 'Nhập câu hỏi (ví dụ: Tìm áo thun đen size L dưới 300k)...'
            }
            value={draftText}
            onChange={(e) => {
              setDraftText(e.target.value);
              if (inputError) {
                setInputError(null);
              }
            }}
            disabled={isLoadingSession || sessionExpired}
          />
          <span
            data-testid="char-counter"
            className={`char-counter ${isOverLimit ? 'char-counter-over' : ''}`}
          >
            {draftText.length}/{MAX_MESSAGE_LENGTH}
          </span>
          <button
            type="submit"
            className="btn-primary"
            disabled={isLoadingSession || sessionExpired}
          >
            <Send size={15} /> Gửi
          </button>
          <button
            type="button"
            className="btn-handoff"
            disabled={
              isLoadingSession ||
              sessionExpired ||
              !conversationId ||
              conversationStatus === 'CLOSED' ||
              conversationStatus === 'WAITING_AGENT' ||
              conversationStatus === 'AGENT_ACTIVE'
            }
            onClick={() => {
              void handleRequestHandoff();
            }}
          >
            <Headset size={15} /> Gặp nhân viên
          </button>
        </form>
      </div>
    </section>
  );
};
