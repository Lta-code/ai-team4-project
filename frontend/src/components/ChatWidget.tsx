import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  Headset,
  MessageSquare,
  PlusCircle,
  RefreshCw,
  Send,
  ShoppingBag,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  MessageDto,
  MockNetworkFaultConfig,
  ProductDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  createNewGuestSession,
  generateClientMessageId,
  getMessagesAfterSeq,
  initOrRestoreGuestSession,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from '../services/mockBackendService';

interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
}

interface LastAttemptMeta {
  clientMessageId: string;
  content: string;
}

function mergeSortedMessages(existing: MessageDto[], incoming: MessageDto[]): MessageDto[] {
  const byId: Record<string, MessageDto> = {};
  for (const m of existing) {
    byId[m.id] = m;
  }
  for (const m of incoming) {
    byId[m.id] = m;
  }
  return Object.values(byId).sort((a, b) => a.seq - b.seq);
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
  onErrorNotice
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversation, setConversation] = useState<ConversationSummaryDto | null>(null);
  const [messages, setMessages] = useState<MessageDto[]>([]);
  const [draftText, setDraftText] = useState<string>('');
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [isSending, setIsSending] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);

  const conversationRef = useRef<ConversationSummaryDto | null>(null);
  const sessionTokenRef = useRef<string>('');
  const lastSeenSeqRef = useRef<number>(0);
  const prevWsDisconnectedRef = useRef<boolean>(faultConfig.simulateWsDisconnected);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    conversationRef.current = conversation;
  }, [conversation]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages]);

  const loadSession = async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setSyncNotice(null);
    try {
      const initRes = await initOrRestoreGuestSession();
      setSessionToken(initRes.session.sessionToken);
      setConversation(initRes.conversation);
      setMessages(initRes.messages);
      const maxSeq = initRes.messages.reduce((max, m) => (m.seq > max ? m.seq : max), 0);
      lastSeenSeqRef.current = maxSeq;
      setLastAttempt(null);
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    } finally {
      setIsLoadingSession(false);
    }
  };

  useEffect(() => {
    void loadSession();
  }, [syncRevision]);

  useEffect(() => {
    const unsubscribe = subscribeRealtime((event) => {
      if (event.type === 'STORE_RESET') {
        void loadSession();
        return;
      }
      const activeConv = conversationRef.current;
      if (!activeConv || event.conversationId !== activeConv.id) {
        return;
      }
      if (faultRef.current.simulateWsDisconnected) {
        return;
      }
      if (event.conversation) {
        setConversation(event.conversation);
      }
      if (event.message) {
        const incoming = event.message;
        setMessages((prev) => mergeSortedMessages(prev, [incoming]));
        if (incoming.seq > lastSeenSeqRef.current) {
          lastSeenSeqRef.current = incoming.seq;
        }
      }
    });
    return unsubscribe;
  }, []);

  useEffect(() => {
    const wasDisconnected = prevWsDisconnectedRef.current;
    const isNowConnected = !faultConfig.simulateWsDisconnected;
    prevWsDisconnectedRef.current = faultConfig.simulateWsDisconnected;

    if (wasDisconnected && isNowConnected && conversationRef.current && sessionTokenRef.current) {
      const targetConvId = conversationRef.current.id;
      const targetToken = sessionTokenRef.current;
      const afterSeq = lastSeenSeqRef.current;

      void (async () => {
        try {
          const backfill = await getMessagesAfterSeq(targetConvId, targetToken, afterSeq);
          setConversation(backfill.conversation);
          if (backfill.missedMessages.length > 0) {
            setMessages((prev) => mergeSortedMessages(prev, backfill.missedMessages));
            lastSeenSeqRef.current = backfill.latestSeq;
            setSyncNotice(
              `Đã khôi phục WebSocket (/ws/chat): Đồng bộ bù ${backfill.missedMessages.length} tin nhắn bị lỡ (afterSeq=${afterSeq} -> #${backfill.latestSeq}).`
            );
          } else {
            setSyncNotice('Đã khôi phục WebSocket (/ws/chat): Dữ liệu đang đồng bộ mới nhất.');
          }
        } catch (err) {
          if (err instanceof MockApiException) {
            setBannerError(err.payload);
          }
        }
      })();
    }
  }, [faultConfig.simulateWsDisconnected]);

  const handleSendMessage = async (
    customText?: string,
    explicitClientMessageId?: string
  ): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    const textToSend = customText !== undefined ? customText : draftText;
    const clientMsgId = explicitClientMessageId || generateClientMessageId();

    setIsSending(true);
    setBannerError(null);
    if (!explicitClientMessageId) {
      setSyncNotice(null);
    }

    try {
      const res = await sendCustomerMessage(conversation.id, {
        sessionToken,
        clientMessageId: clientMsgId,
        content: textToSend
      });

      setConversation(res.conversation);
      const addedList: MessageDto[] = [res.customerMessage];
      if (res.immediateReplyMessage) {
        addedList.push(res.immediateReplyMessage);
      }
      setMessages((prev) => mergeSortedMessages(prev, addedList));
      const latestAddedSeq = addedList.reduce((max, m) => (m.seq > max ? m.seq : max), 0);
      if (latestAddedSeq > lastSeenSeqRef.current) {
        lastSeenSeqRef.current = latestAddedSeq;
      }

      setLastAttempt({
        clientMessageId: clientMsgId,
        content: textToSend.trim()
      });

      if (customText === undefined && !explicitClientMessageId) {
        setDraftText('');
      }

      if (res.isDuplicateReplay) {
        setSyncNotice(
          `Idempotency Replay (200 OK): clientMessageId "${clientMsgId}" trả lại bản ghi cũ, không tạo tin trùng.`
        );
      } else if (res.mlFallbackError) {
        setBannerError(res.mlFallbackError);
        if (onErrorNotice) {
          onErrorNotice(res.mlFallbackError);
        }
      }
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
        if (onErrorNotice) {
          onErrorNotice(err.payload);
        }
      }
    } finally {
      setIsSending(false);
    }
  };

  const handleManualSyncBackfill = async (): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    setBannerError(null);
    try {
      const afterSeq = lastSeenSeqRef.current;
      const res = await getMessagesAfterSeq(conversation.id, sessionToken, afterSeq);
      setConversation(res.conversation);
      if (res.missedMessages.length > 0) {
        setMessages((prev) => mergeSortedMessages(prev, res.missedMessages));
        lastSeenSeqRef.current = res.latestSeq;
      }
      setSyncNotice(
        `Manual Backfill hoàn tất: tìm thấy ${res.missedMessages.length} tin nhắn sau seq #${afterSeq}.`
      );
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    }
  };

  const handleRequestHandoff = async (): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    setBannerError(null);
    try {
      const updated = await requestHumanHandoff(conversation.id, {
        sessionToken,
        reason: 'Khách hàng bấm nút Gặp nhân viên tư vấn trên Widget'
      });
      setConversation(updated);
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    }
  };

  const handleStartNewConversation = async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (sessionStorage đã cập nhật token mới).');
    try {
      const fresh = await createNewGuestSession();
      setSessionToken(fresh.session.sessionToken);
      setConversation(fresh.conversation);
      setMessages(fresh.messages);
      lastSeenSeqRef.current = 1;
      setLastAttempt(null);
      setDraftText('');
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    } finally {
      setIsLoadingSession(false);
    }
  };

  const handleFormSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void handleSendMessage();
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
        onClick={() => {
          void handleSendMessage(`Xem chi tiết ${product.code}`);
        }}
      >
        Hỏi chi tiết {product.code}
      </button>
    </div>
  );

  return (
    <section className="panel widget-panel">
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} />
            <div>
              <h2>Chat Widget Khách hàng (widget-web)</h2>
              <div className="sub-meta">
                Phiên: <code>{conversation ? conversation.id : '...'}</code> | seq:{' '}
                <code>#{conversation ? conversation.lastSeq : 0}</code>
              </div>
            </div>
          </div>
          <div className="header-badges">
            {conversation && (
              <span className={`state-badge state-${conversation.state.toLowerCase()}`}>
                {formatStateLabel(conversation.state)}
              </span>
            )}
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
            Token lưu an toàn trong <code>sessionStorage</code> (ẩn khỏi URL)
          </span>
          <div className="btn-group">
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleManualSyncBackfill();
              }}
              disabled={!conversation}
            >
              <RefreshCw size={12} /> Đồng bộ afterSeq
            </button>
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleStartNewConversation();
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
            Mất kết nối WebSocket (/ws/chat). Tin nhắn nhân viên gửi lúc này sẽ được lưu trên
            server và tự động bù bằng <code>afterSeq</code> khi có mạng lại.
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
        <div className="alert-banner alert-error">
          <AlertTriangle size={15} />
          <div>
            <strong>[{bannerError.code}]</strong> {bannerError.message}{' '}
            <span className="req-id">(reqId: {bannerError.requestId})</span>
          </div>
        </div>
      )}

      <div className="messages-container">
        {isLoadingSession ? (
          <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
        ) : (
          messages.map((msg) => (
            <div
              key={msg.id}
              className={`msg-row msg-${msg.senderType.toLowerCase()}`}
            >
              <div className="msg-bubble">
                <div className="msg-meta">
                  <span className="msg-sender">{msg.senderName}</span>
                  <span className="msg-seq">
                    seq #{msg.seq} • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                  </span>
                </div>
                <div className="msg-content">{msg.content}</div>
                {msg.suggestedProducts.length > 0 && (
                  <div className="suggested-products-grid">
                    {msg.suggestedProducts.map(renderProductCard)}
                  </div>
                )}
                {msg.quickReplies.length > 0 && (
                  <div className="quick-replies-wrap">
                    {msg.quickReplies.map((qr) => (
                      <button
                        key={qr}
                        type="button"
                        className="quick-reply-chip"
                        disabled={isSending || conversation?.state === 'CLOSED'}
                        onClick={() => {
                          void handleSendMessage(qr);
                        }}
                      >
                        {qr}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            </div>
          ))
        )}
        <div ref={messagesEndRef} />
      </div>

      <div className="idempotency-bar">
        <span className="idem-label">
          Kiểm thử Idempotency (<code>clientMessageId</code>):
        </span>
        <button
          type="button"
          className="btn-secondary-xs"
          disabled={!lastAttempt || isSending}
          onClick={() => {
            if (lastAttempt) {
              void handleSendMessage(lastAttempt.content, lastAttempt.clientMessageId);
            }
          }}
        >
          <Copy size={12} /> Gửi lại cùng Key (Test 200 Replay)
        </button>
        <button
          type="button"
          className="btn-secondary-xs"
          disabled={!lastAttempt || isSending}
          onClick={() => {
            if (lastAttempt) {
              const altered = `${lastAttempt.content} [nội dung khác]`;
              void handleSendMessage(altered, lastAttempt.clientMessageId);
            }
          }}
        >
          <AlertTriangle size={12} /> Đổi text cùng Key (Test 409 Conflict)
        </button>
      </div>

      <form className="chat-composer" onSubmit={handleFormSubmit}>
        <input
          type="text"
          className="chat-input"
          placeholder={
            conversation?.state === 'CLOSED'
              ? 'Hội thoại đã CLOSED (bấm Gửi để kiểm chứng lỗi 409 hoặc tạo Hội thoại mới)'
              : 'Nhập câu hỏi (ví dụ: Tìm áo thun đen size L dưới 300k, hoặc #DH889)...'
          }
          value={draftText}
          onChange={(e) => setDraftText(e.target.value)}
          disabled={isLoadingSession || isSending}
        />
        <button
          type="submit"
          className="btn-primary"
          disabled={isLoadingSession || isSending}
        >
          <Send size={15} /> Gửi
        </button>
        <button
          type="button"
          className="btn-handoff"
          disabled={
            isLoadingSession ||
            !conversation ||
            conversation.state === 'CLOSED' ||
            conversation.state === 'WAITING_AGENT' ||
            conversation.state === 'AGENT_ACTIVE'
          }
          onClick={() => {
            void handleRequestHandoff();
          }}
        >
          <Headset size={15} /> Gặp nhân viên
        </button>
      </form>
    </section>
  );
};
