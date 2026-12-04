import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowUp,
  CheckCircle2,
  ChevronDown,
  Clock,
  Headset,
  HelpCircle,
  LayoutGrid,
  Maximize2,
  MessageSquare,
  Minimize2,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Send,
  ShoppingBag,
  Sparkles,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  MockNetworkFaultConfig,
  RestMessageDto,
  SuggestedProductDto,
  WidgetMessageItem,
  WsConnectionState
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import { normalizeMessageMetadata } from '../services/structuredMessage';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MAX_BACKFILL_PAGES = 20;

type FloatingChatStage = 'collapsed' | 'suggestions' | 'expanded';

const BASE_TYPEWRITER_PROMPTS = [
  'Hỏi bất cứ điều gì về sản phẩm...',
  'Tìm áo thun đen dưới 300k...',
  'Hỏi chất liệu, màu sắc và tồn kho...'
];

const FLOATING_SUGGESTION_PILLS = [
  'Tìm áo thun',
  'Shop giao hàng trong mấy ngày?',
  'Tìm áo khoác dưới 500k'
];

export interface PendingChatPrompt {
  id: number;
  text: string;
}

export interface QaWidgetAction {
  id: number;
  type: 'REPLAY' | 'CONFLICT';
}

export interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
  apiClient?: ChatApiClient;
  pendingPrompt?: PendingChatPrompt | null;
  onPendingPromptConsumed?: (promptId: number) => void;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  qaAction?: QaWidgetAction | null;
  onQaActionConsumed?: (actionId: number) => void;
  onLastAttemptChange?: (hasAttempt: boolean) => void;
  variant?: 'inline' | 'floating';
  defaultCollapsed?: boolean;
  openTrigger?: number;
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
  msg = normalizeMessageMetadata(msg, true);
  return {
    metadataVersion: msg.metadataVersion,
    quickReplyActions: msg.quickReplyActions,
    resultInfo: msg.resultInfo,
    messageId: msg.messageId,
    conversationId: msg.conversationId,
    sequenceNo: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || defaultSenderName(msg.senderType),
    content: typeof msg.content === 'string' ? msg.content : '',
    createdAt: msg.createdAt,
    suggestedProducts: Array.isArray(msg.suggestedProducts) ? msg.suggestedProducts : [],
    quickReplies: Array.isArray(msg.quickReplies) ? msg.quickReplies : [],
    replyKind: msg.replyKind,
    faqTitle: msg.faqTitle,
    decision: msg.decision,
    deliveryStatus: 'acked'
  };
}

function parseFaqContent(
  msg: WidgetMessageItem
): { title: string; body: string } | null {
  if (msg.senderType !== 'BOT') {
    return null;
  }
  const content = (msg.content || '').trim();
  const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
  if (msg.faqTitle && msg.faqTitle.trim().length > 0) {
    const cleanTitle = msg.faqTitle.trim();
    const prefix = `[${cleanTitle}]`;
    const body = content.startsWith(prefix)
      ? content.slice(prefix.length).trim()
      : content;
    return {
      title: cleanTitle,
      body: body || content
    };
  }
  if (!hasProducts) {
    const match = content.match(/^\[([^\]]+)\]\s+([\s\S]+)$/);
    if (match) {
      return {
        title: match[1].trim(),
        body: match[2].trim()
      };
    }
  }
  return null;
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
  apiClient = chatApiClient,
  pendingPrompt = null,
  onPendingPromptConsumed,
  stompConnect = connectChatStomp,
  qaAction = null,
  onQaActionConsumed,
  onLastAttemptChange,
  variant = 'inline',
  defaultCollapsed = false,
  openTrigger = 0
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversationId, setConversationId] = useState<string>('');
  const [conversationStatus, setConversationStatus] =
    useState<ConversationState>('BOT_ACTIVE');
  const [messages, setMessages] = useState<WidgetMessageItem[]>([]);
  const [richActionPending, setRichActionPending] = useState(false);
  const richActionLock = useRef(false);
  const [draftText, setDraftText] = useState<string>('');
  const [inputError, setInputError] = useState<string | null>(null);
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [sessionExpired, setSessionExpired] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(defaultCollapsed);
  const [chatStage, setChatStage] = useState<FloatingChatStage>(() =>
    defaultCollapsed ? 'collapsed' : 'expanded'
  );
  const [isSessionMenuOpen, setIsSessionMenuOpen] = useState<boolean>(false);
  const [typewriterText, setTypewriterText] = useState<string>('');
  const [wsState, setWsState] = useState<WsConnectionState>(() =>
    faultConfig.simulateWsDisconnected ? 'DISCONNECTED' : 'CONNECTING'
  );

  const conversationIdRef = useRef<string>('');
  const sessionTokenRef = useRef<string>('');
  const draftTextRef = useRef<string>(draftText);
  const hasCustomerMessage = messages.some((m) => m.senderType === 'CUSTOMER');
  const hasCustomerMessageRef = useRef<boolean>(hasCustomerMessage);
  const lastSeenSeqRef = useRef<number>(0);
  const lastConsumedPromptIdRef = useRef<number | null>(null);
  const lastConsumedQaActionIdRef = useRef<number | null>(null);
  const lastHandledOpenTriggerRef = useRef<number>(openTrigger);
  const stompHandleRef = useRef<StompConnectionHandle | null>(null);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const collapseBtnRef = useRef<HTMLButtonElement | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const dockRef = useRef<HTMLElement | null>(null);

  draftTextRef.current = draftText;
  hasCustomerMessageRef.current = hasCustomerMessage;

  useEffect(() => {
    conversationIdRef.current = conversationId;
  }, [conversationId]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (onLastAttemptChange) {
      onLastAttemptChange(Boolean(lastAttempt));
    }
  }, [lastAttempt, onLastAttemptChange]);

  useEffect(() => {
    const isExpandedView = variant === 'floating' ? chatStage === 'expanded' : !isCollapsed;
    if (isExpandedView && messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [chatStage, isCollapsed, messages, variant]);

  useEffect(() => {
    if (openTrigger > lastHandledOpenTriggerRef.current) {
      lastHandledOpenTriggerRef.current = openTrigger;
      setIsCollapsed(false);
      if (variant === 'floating') {
        const nextStage: FloatingChatStage = hasCustomerMessageRef.current
          ? 'expanded'
          : 'suggestions';
        setChatStage(nextStage);
        setTimeout(() => {
          inputRef.current?.focus();
        }, 0);
      } else {
        setTimeout(() => {
          inputRef.current?.focus();
        }, 0);
      }
    }
  }, [openTrigger, variant]);

  useEffect(() => {
    if (variant !== 'floating' || chatStage !== 'suggestions') {
      return;
    }
    const handleClickOutside = (event: MouseEvent): void => {
      const target = event.target as Element | null;
      if (dockRef.current && target && dockRef.current.contains(target)) {
        return;
      }
      if (target && target.closest('[data-chat-trigger="true"]')) {
        return;
      }
      setChatStage('collapsed');
      setIsCollapsed(true);
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [chatStage, variant]);

  useEffect(() => {
    if (
      variant !== 'floating' ||
      chatStage !== 'collapsed' ||
      draftText.length > 0
    ) {
      return;
    }

    const phrases = hasCustomerMessage
      ? [...BASE_TYPEWRITER_PROMPTS, 'Tiếp tục cuộc trò chuyện...']
      : BASE_TYPEWRITER_PROMPTS;

    let phraseIdx = 0;
    let charIdx = 0;
    let deleting = false;
    let timerId: number | undefined;

    const tick = (): void => {
      const current = phrases[phraseIdx];
      if (!deleting) {
        charIdx += 1;
        setTypewriterText(current.slice(0, charIdx));
        if (charIdx >= current.length) {
          deleting = true;
          timerId = window.setTimeout(tick, 1400);
          return;
        }
        timerId = window.setTimeout(tick, 45);
      } else {
        charIdx -= 1;
        setTypewriterText(current.slice(0, Math.max(0, charIdx)));
        if (charIdx <= 0) {
          deleting = false;
          phraseIdx = (phraseIdx + 1) % phrases.length;
          timerId = window.setTimeout(tick, 320);
          return;
        }
        timerId = window.setTimeout(tick, 24);
      }
    };

    timerId = window.setTimeout(tick, 240);
    return () => {
      if (timerId !== undefined) {
        window.clearTimeout(timerId);
      }
    };
  }, [chatStage, draftText.length, hasCustomerMessage, variant]);

  const notifyError = useCallback(
    (payload: ApiErrorResponse): void => {
      const safe = sanitizeSafeErrorForDisplay(payload);
      setBannerError(safe);
      if (onErrorNotice) {
        onErrorNotice(safe);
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

  const isConversationClosed = conversationStatus === 'CLOSED';

  useEffect(() => {
    if (apiClient.mode !== 'real' || !conversationId || !sessionToken || sessionExpired || isLoadingSession
      || isConversationClosed) return;
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const poll = async () => {
      try {
        const page = await backfillAllPages(apiClient, conversationId, sessionToken, 0);
        if (stopped || conversationIdRef.current !== conversationId || sessionTokenRef.current !== sessionToken) return;
        setMessages((previous) => {
          const acknowledged = new Set(previous.filter((message) => message.deliveryStatus === 'acked').map((message) => message.messageId));
          return page.messages.every((message) => acknowledged.has(message.messageId))
            ? previous : mergeWidgetMessages(previous, page.messages.map(toAckedWidgetItem));
        });
        lastSeenSeqRef.current = Math.max(lastSeenSeqRef.current, page.latestSeq);
        if (page.status) {
          setConversationStatus(page.status);
          writeStoredGuestSession({ sessionToken, conversationId, status: page.status });
        }
      } catch (err) {
        if (!stopped && err instanceof ApiException) {
          if (err.payload.code === 'SESSION_EXPIRED') handleSessionExpired(err.payload);
          else notifyError(err.payload);
        }
      } finally {
        if (!stopped) timer = setTimeout(() => { void poll(); }, 3000);
      }
    };
    timer = setTimeout(() => { void poll(); }, 3000);
    return () => { stopped = true; clearTimeout(timer); };
  }, [apiClient, conversationId, sessionToken, sessionExpired, isLoadingSession,
    isConversationClosed, handleSessionExpired, notifyError]);

  useEffect(() => {
    if (!conversationId || !sessionToken || sessionExpired) {
      setWsState('DISCONNECTED');
      return;
    }

    const handle = stompConnect({
      mode: apiClient.mode,
      role: 'GUEST',
      token: sessionToken,
      conversationId,
      isMockDisconnected: () => faultRef.current.simulateWsDisconnected,
      onEvent: (event) => {
        if (event.type === 'STORE_RESET') {
          void bootstrapSession();
          return;
        }
        if (
          event.conversationId &&
          conversationIdRef.current &&
          event.conversationId !== conversationIdRef.current
        ) {
          return;
        }
        if (
          event.message &&
          event.message.conversationId &&
          conversationIdRef.current &&
          event.message.conversationId !== conversationIdRef.current
        ) {
          return;
        }
        if (event.status) {
          setConversationStatus(event.status);
          if (sessionTokenRef.current && conversationIdRef.current) {
            writeStoredGuestSession({
              sessionToken: sessionTokenRef.current,
              conversationId: conversationIdRef.current,
              status: event.status
            });
          }
        }
        if (event.message) {
          const acked = toAckedWidgetItem(event.message);
          setMessages((prev) => mergeWidgetMessages(prev, [acked]));
          if (acked.sequenceNo > lastSeenSeqRef.current) {
            lastSeenSeqRef.current = acked.sequenceNo;
          }
        }
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void syncIncrementalBackfill('WS tự động kết nối lại');
      }
    });

    stompHandleRef.current = handle;
    return () => {
      handle.disconnect();
      stompHandleRef.current = null;
    };
  }, [
    apiClient.mode,
    bootstrapSession,
    conversationId,
    sessionExpired,
    sessionToken,
    stompConnect,
    syncIncrementalBackfill
  ]);

  useEffect(() => {
    if (stompHandleRef.current?.setSimulatedDisconnected) {
      stompHandleRef.current.setSimulatedDisconnected(
        faultConfig.simulateWsDisconnected
      );
    }
  }, [faultConfig.simulateWsDisconnected]);

  const dispatchSend = useCallback(
    async (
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
        if (!isRetry && rawText === draftTextRef.current) {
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
          replyKind: res.replyKind,
          faqTitle: res.faqTitle,
          decision: res.decision,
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

        const safePayload = sanitizeSafeErrorForDisplay(err.payload);
        const code = safePayload.code;

        if (code === 'VALIDATION_ERROR') {
          setInputError(safePayload.message);
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          return;
        }

        if (code === 'FORBIDDEN') {
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          notifyError(safePayload);
          return;
        }

        if (!isIdempotencyProbe) {
          setMessages((prev) =>
            prev.map((m) =>
              m.messageId === tempMessageId
                ? Object.assign({}, m, {
                    deliveryStatus: 'failed' as const,
                    errorCode: code,
                    errorMessage: safePayload.message
                  })
                : m
            )
          );
        }

        if (code === 'SESSION_EXPIRED') {
          handleSessionExpired(safePayload);
          return;
        }

        notifyError(safePayload);

        if (code === 'CONFLICT') {
          void syncIncrementalBackfill('Đồng bộ lại sau 409 CONFLICT');
        }
      }
    },
    [
      apiClient,
      conversationId,
      handleSessionExpired,
      notifyError,
      sessionExpired,
      sessionToken,
      syncIncrementalBackfill
    ]
  );

  useEffect(() => {
    if (
      !pendingPrompt ||
      pendingPrompt.id === lastConsumedPromptIdRef.current ||
      isLoadingSession ||
      !conversationId ||
      !sessionToken ||
      sessionExpired
    ) {
      return;
    }
    lastConsumedPromptIdRef.current = pendingPrompt.id;
    setIsCollapsed(false);
    if (variant === 'floating') {
      setChatStage('expanded');
    }
    void dispatchSend(pendingPrompt.text);
    if (onPendingPromptConsumed) {
      onPendingPromptConsumed(pendingPrompt.id);
    }
  }, [
    conversationId,
    dispatchSend,
    isLoadingSession,
    onPendingPromptConsumed,
    pendingPrompt,
    sessionExpired,
    sessionToken,
    variant
  ]);

  useEffect(() => {
    if (
      !qaAction ||
      qaAction.id === lastConsumedQaActionIdRef.current ||
      !lastAttempt ||
      sessionExpired
    ) {
      return;
    }
    lastConsumedQaActionIdRef.current = qaAction.id;
    const textToSend =
      qaAction.type === 'CONFLICT'
        ? `${lastAttempt.content} [nội dung khác]`
        : lastAttempt.content;
    void dispatchSend(textToSend, lastAttempt.clientMessageId, false, true);
    if (onQaActionConsumed) {
      onQaActionConsumed(qaAction.id);
    }
  }, [dispatchSend, lastAttempt, onQaActionConsumed, qaAction, sessionExpired]);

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
      setSyncNotice('Đã chuyển cuộc hội thoại sang hàng đợi nhân viên tư vấn.');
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
    setIsSessionMenuOpen(false);
    clearStoredGuestSession();
    await startFreshSession();
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (lịch sử phiên cũ đã được tách sạch).');
    if (variant === 'floating') {
      setChatStage('suggestions');
      setTimeout(() => {
        inputRef.current?.focus();
      }, 0);
    }
  };

  const handleToggleCollapse = (): void => {
    setIsCollapsed((prev) => {
      const next = !prev;
      if (!next) {
        setTimeout(() => {
          inputRef.current?.focus();
        }, 0);
      }
      return next;
    });
  };

  const handleCollapseFloating = (): void => {
    setIsSessionMenuOpen(false);
    setChatStage('collapsed');
    setIsCollapsed(true);
    setInputError(null);
  };

  const handleActivatePill = (): void => {
    setIsCollapsed(false);
    setChatStage(hasCustomerMessageRef.current ? 'expanded' : 'suggestions');
    setTimeout(() => {
      inputRef.current?.focus();
    }, 0);
  };

  const handleSectionKeyDown = (e: React.KeyboardEvent<HTMLElement>): void => {
    if (e.key !== 'Escape') {
      return;
    }
    if (variant === 'floating') {
      if (isSessionMenuOpen) {
        e.stopPropagation();
        setIsSessionMenuOpen(false);
        return;
      }
      if (chatStage !== 'collapsed') {
        e.stopPropagation();
        handleCollapseFloating();
      }
      return;
    }
    if (!isCollapsed) {
      e.stopPropagation();
      setIsCollapsed(true);
      collapseBtnRef.current?.focus();
    }
  };

  const handleFloatingPillSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    if (chatStage === 'expanded') {
      void dispatchSend(draftText);
      return;
    }
    const text = draftText.trim();
    if (text.length === 0) {
      handleActivatePill();
      return;
    }
    setIsCollapsed(false);
    setChatStage('expanded');
    void dispatchSend(draftText);
  };

  const handleFloatingChipClick = (prompt: string): void => {
    setIsCollapsed(false);
    setChatStage('expanded');
    void dispatchSend(prompt);
  };

  const richActionsDisabled = sessionExpired || conversationStatus !== 'BOT_ACTIVE' || richActionPending
    || messages.some(message => message.deliveryStatus === 'pending');
  const latestBotId = messages.filter(message => message.senderType === 'BOT').slice(-1)[0]?.messageId;
  const sendRichAction = async (text: string): Promise<void> => {
    if (richActionLock.current || richActionsDisabled) return;
    richActionLock.current = true;
    setRichActionPending(true);
    try { await dispatchSend(text); }
    finally { richActionLock.current = false; setRichActionPending(false); }
  };

  const renderSuggestedProductCard = (
    product: SuggestedProductDto,
    index: number
  ): React.ReactElement => {
    const rawSku = (product.sku || product.code || '').trim();
    const displaySku = rawSku || 'Chưa rõ mã';
    const displayName = (product.name || '').trim() || 'Sản phẩm chưa cập nhật tên';
    const rawPrice = product.price ?? product.priceVnd;
    const hasValidPrice =
      typeof rawPrice === 'number' && Number.isFinite(rawPrice) && rawPrice >= 0;
    const hasValidStock =
      typeof product.stockQty === 'number' &&
      Number.isFinite(product.stockQty) &&
      product.stockQty >= 0;
    const sizes = product.attributes?.sizes ?? product.sizes ?? [];
    const colors = product.attributes?.colors ?? product.colors ?? [];
    const cardKey = product.id || rawSku || `suggested_${index}`;

    return (
      <div
        key={cardKey}
        className="product-card"
        data-testid={`suggested-product-${rawSku || index}`}
      >
        <div className="product-card-header">
          <span className="product-code">
            <ShoppingBag size={13} aria-hidden="true" /> {displaySku}
          </span>
          <span className="product-price">
            {hasValidPrice
              ? `${(rawPrice as number).toLocaleString('vi-VN')}đ`
              : 'Chưa có dữ liệu giá'}
          </span>
        </div>
        <div className="product-name">
          {displayName}{' '}
          {product.isActive === false && (
            <span className="pill pill-inactive">Ngừng bán</span>
          )}
        </div>
        <div className="product-meta">
          {product.category && <span>Danh mục: {product.category}</span>}
          <span>Size: {sizes.length > 0 ? sizes.join(', ') : 'Đang cập nhật'}</span>
          <span>Màu: {colors.length > 0 ? colors.join(', ') : 'Đang cập nhật'}</span>
          <span>
            Tổng tồn kho:{' '}
            {hasValidStock
              ? product.stockQty === 0
                ? 'Hết hàng (0)'
                : `Còn ${product.stockQty}`
              : 'Chưa có dữ liệu tồn kho'}
          </span>
          {product.matchedVariant && <span>
            {product.matchedVariant.color} – {product.matchedVariant.size}: {product.matchedVariant.stockQty === 0
              ? 'Hết hàng (0)' : `Còn ${product.matchedVariant.stockQty} sản phẩm`}
          </span>}
        </div>
        {rawSku.length > 0 && product.isActive !== false && (
          <button
            type="button"
            className="btn-link-xs"
            disabled={richActionsDisabled || (apiClient.mode === 'real' && !/^FP-\d{3}$/.test(rawSku))}
            onClick={() => {
              void sendRichAction(`Xem chi tiết ${rawSku}`);
            }}
          >
            Hỏi chi tiết {rawSku}
          </button>
        )}
      </div>
    );
  };

  const renderMessageBody = (msg: WidgetMessageItem): React.ReactElement => {
    const trimmed = (msg.content || '').trim();
    const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
    const hasQuickReplies = Boolean(msg.quickReplies && msg.quickReplies.length > 0);

    if (
      msg.senderType === 'BOT' &&
      trimmed.length === 0 &&
      !hasProducts &&
      !hasQuickReplies
    ) {
      return (
        <div className="bot-safe-fallback" data-testid="bot-safe-fallback">
          Hiện chưa đủ dữ liệu xác thực để trả lời câu hỏi này. Bạn có thể bấm
          &quot;Gặp nhân viên&quot; để được hỗ trợ trực tiếp.
        </div>
      );
    }

    const faqInfo = parseFaqContent(msg);
    if (faqInfo) {
      return (
        <div className="bot-faq-card" data-testid="bot-faq-answer">
          <div className="bot-faq-badge">
            <HelpCircle size={13} aria-hidden="true" /> Chính sách / FAQ: {faqInfo.title}
          </div>
          <div className="msg-content">{faqInfo.body}</div>
        </div>
      );
    }

    return <div className="msg-content">{msg.content}</div>;
  };

  const isOverLimit = draftText.length > MAX_MESSAGE_LENGTH;
  const currentSeqDisplay = lastSeenSeqRef.current;
  const isWsDisconnected =
    wsState === 'DISCONNECTED' ||
    wsState === 'RECONNECTING' ||
    faultConfig.simulateWsDisconnected;

  const firstCustomerMsg = messages.find((m) => m.senderType === 'CUSTOMER')?.content;
  const sessionHeading = firstCustomerMsg
    ? firstCustomerMsg.slice(0, 26) + (firstCustomerMsg.length > 26 ? '…' : '')
    : 'Trợ lý AI';

  const renderStatusBanners = (): React.ReactElement => (
    <>
      {isWsDisconnected && (
        <div
          className="alert-banner alert-warning"
          role="status"
          aria-live="polite"
          data-testid="ws-disconnected-banner"
        >
          <WifiOff size={15} aria-hidden="true" />
          <span>
            <strong>[WS_DISCONNECTED]</strong> Mất kết nối STOMP (
            <code>/ws/chat</code>). Hệ thống đang tự kết nối lại theo backoff; tin
            nhắn vẫn gửi qua REST và sẽ tự bù bằng <code>afterSeq</code> khi nối lại.
          </span>
        </div>
      )}

      {syncNotice && (
        <div
          className="alert-banner alert-success"
          role="status"
          aria-live="polite"
        >
          <CheckCircle2 size={15} aria-hidden="true" />
          <span>{syncNotice}</span>
        </div>
      )}

      {bannerError && (
        <div
          className="alert-banner alert-error"
          role="alert"
          aria-live="polite"
        >
          <AlertTriangle size={15} aria-hidden="true" />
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
                <PlusCircle size={13} aria-hidden="true" /> Bắt đầu phiên mới
              </button>
            )}
            {bannerError.code === 'ML_UNAVAILABLE' && (
              <div
                className="ml-fallback-actions"
                data-testid="ml-unavailable-fallback"
              >
                <span>Tin nhắn của bạn vẫn được giữ an toàn, không bị mất.</span>
                {conversationStatus === 'BOT_ACTIVE' && !sessionExpired ? (
                  <button
                    type="button"
                    className="btn-handoff"
                    data-testid="btn-fallback-handoff"
                    onClick={() => {
                      void handleRequestHandoff();
                    }}
                  >
                    <Headset size={13} aria-hidden="true" /> Chuyển nhân viên hỗ trợ
                  </button>
                ) : conversationStatus === 'WAITING_AGENT' ? (
                  <span className="ml-fallback-waiting">
                    Hội thoại đã được đưa vào hàng đợi nhân viên tư vấn.
                  </span>
                ) : null}
              </div>
            )}
          </div>
        </div>
      )}
    </>
  );

  const renderMessagesContainer = (): React.ReactElement => (
    <div
      className="messages-container"
      role="log"
      aria-live="polite"
      aria-relevant="additions text"
      aria-label="Danh sách tin nhắn hội thoại"
      data-testid="chat-messages-log"
    >
      {isLoadingSession ? (
        <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
      ) : messages.length === 0 ? (
        <div className="empty-state">
          Chưa có tin nhắn nào. Hãy nhập câu hỏi hoặc bấm hỏi từ Danh mục sản phẩm.
        </div>
      ) : (
        <>
          {variant === 'floating' && messages.length > 1 && (
            <div className="fin-new-divider">Mới</div>
          )}
          {messages.map((msg) => {
            const isRetryable =
              msg.deliveryStatus === 'failed' &&
              !sessionExpired &&
              conversationStatus !== 'CLOSED' &&
              msg.errorCode !== 'SESSION_EXPIRED' &&
              msg.errorCode !== 'NOT_FOUND' &&
              Boolean(msg.clientMessageId);

            const isClarify =
              msg.decision === 'CLARIFY' || msg.replyKind === 'CLARIFY';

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
                      {msg.senderType === 'BOT' && (
                        <span className="msg-ai-chip">AI</span>
                      )}
                      {msg.senderType === 'STAFF' && (
                        <span className="msg-staff-chip">Nhân viên hỗ trợ</span>
                      )}
                    </span>
                    <span className="msg-seq">
                      {msg.deliveryStatus === 'acked'
                        ? `seq #${msg.sequenceNo}`
                        : 'chờ cấp seq'}{' '}
                      • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                    </span>
                  </div>

                  {renderMessageBody(msg)}

                  {msg.senderType === 'CUSTOMER' && (
                    <div className="delivery-status-row">
                      {msg.deliveryStatus === 'pending' && (
                        <span className="delivery-pill delivery-pending">
                          <Clock size={11} aria-hidden="true" /> Đang gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'acked' && (
                        <span className="delivery-pill delivery-acked">
                          <CheckCircle2 size={11} aria-hidden="true" /> Đã gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'failed' && (
                        <span className="delivery-pill delivery-failed">
                          <AlertTriangle size={11} aria-hidden="true" /> Gửi thất bại
                        </span>
                      )}
                      {isRetryable && (
                        <button
                          type="button"
                          className="btn-retry-xs"
                          onClick={() => handleRetryMessage(msg)}
                        >
                          <RotateCcw size={11} aria-hidden="true" /> Thử lại
                        </button>
                      )}
                    </div>
                  )}

                  {msg.suggestedProducts && msg.suggestedProducts.length > 0 && (
                    <div
                      className="suggested-products-grid"
                      data-testid="bot-suggested-products"
                    >
                      {msg.suggestedProducts.map(renderSuggestedProductCard)}
                      {msg.resultInfo?.hasMore && <p role="note">
                        Đang hiển thị {msg.resultInfo.displayedCount}{msg.resultInfo.matchedCount != null
                          ? ` trong ${msg.resultInfo.matchedCount}` : ''} sản phẩm; đây là một phần kết quả phù hợp.
                      </p>}
                    </div>
                  )}

                  {(msg.quickReplyActions?.length || msg.quickReplies?.length || 0) > 0 && (
                    <div
                      className="quick-replies-section"
                      data-testid="bot-quick-replies"
                    >
                      {isClarify && (
                        <div className="clarify-hint" data-testid="bot-clarify-hint">
                          Cần làm rõ thêm — chọn nhanh gợi ý bên dưới:
                        </div>
                      )}
                      <div className="quick-replies-wrap">
                        {(msg.quickReplyActions ?? (msg.quickReplies ?? []).map(message => ({ label: message, message }))).map((qr, index) => (
                          <button
                            key={`${qr.message}-${index}`}
                            type="button"
                            data-testid="quick-reply-btn"
                            className="quick-reply-chip"
                            disabled={
                              richActionsDisabled || msg.messageId !== latestBotId
                            }
                            onClick={() => {
                              void sendRichAction(qr.message);
                            }}
                          >
                            {qr.label}
                          </button>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              </div>
            );
          })}
        </>
      )}
      <div ref={messagesEndRef} />
    </div>
  );

  if (variant === 'floating') {
    const isSuggestionsOpen = chatStage === 'suggestions';
    const isPanelOpen = chatStage === 'expanded';
    const isWidePill = chatStage !== 'collapsed';

    return (
      <section
        ref={dockRef}
        aria-label="Hộp thoại Chat Khách hàng"
        className="fin-chat-dock"
        data-stage={chatStage}
        onKeyDown={handleSectionKeyDown}
      >
        {/* 1. Dark Frosted Glass Conversation Panel (lockstep width inside .fin-chat-dock) */}
        <div
          className="fin-chat-panel"
          aria-hidden={!isPanelOpen}
          data-testid="fin-glass-panel"
        >
          <header className="fin-glass-header">
            <div className="fin-session-dropdown">
              <button
                type="button"
                className="fin-session-trigger"
                data-testid="session-dropdown-trigger"
                tabIndex={isPanelOpen ? 0 : -1}
                aria-expanded={isPanelOpen && isSessionMenuOpen}
                aria-label="Mở menu phiên hội thoại"
                onClick={() => setIsSessionMenuOpen((prev) => !prev)}
              >
                <LayoutGrid size={15} aria-hidden="true" />
                <span className="fin-session-title">{sessionHeading}</span>
                <ChevronDown size={13} aria-hidden="true" />
              </button>

              {isPanelOpen && isSessionMenuOpen && (
                <div
                  className="fin-session-popover"
                  role="dialog"
                  aria-label="Quản lý phiên hội thoại"
                  data-testid="session-dropdown-popover"
                >
                  <div className="fin-session-meta">
                    <div>
                      Mode: <code>{apiClient.mode.toUpperCase()}</code> | seq:{' '}
                      <code>#{currentSeqDisplay}</code>
                    </div>
                    <div>
                      Phiên: <code>{conversationId || 'chưa có'}</code>
                    </div>
                  </div>
                  <button
                    type="button"
                    className="fin-popover-btn"
                    aria-label="Đồng bộ bổ sung tin nhắn bằng afterSeq"
                    disabled={!conversationId || sessionExpired}
                    onClick={() => {
                      setIsSessionMenuOpen(false);
                      void syncIncrementalBackfill('Đồng bộ thủ công');
                    }}
                  >
                    <RefreshCw size={12} aria-hidden="true" /> Đồng bộ afterSeq
                  </button>
                  <button
                    type="button"
                    className="fin-popover-btn"
                    data-testid="new-session-menu-btn"
                    aria-label="Khởi tạo cuộc hội thoại mới"
                    onClick={() => {
                      void handleStartNewSessionClick();
                    }}
                  >
                    <PlusCircle size={12} aria-hidden="true" /> + Hội thoại mới
                  </button>
                </div>
              )}
            </div>

            <div className="fin-glass-actions">
              <span className={`state-badge state-${conversationStatus.toLowerCase()}`}>
                {formatStateLabel(conversationStatus)}
              </span>
              <span
                data-testid="ws-status-badge"
                title={isWsDisconnected ? 'WebSocket mất kết nối' : 'WebSocket đang kết nối'}
                className={`ws-badge ${
                  wsState === 'RECONNECTING'
                    ? 'ws-reconnecting'
                    : isWsDisconnected
                      ? 'ws-offline'
                      : 'ws-online'
                }`}
              >
                {isWsDisconnected ? (
                  <WifiOff size={12} aria-hidden="true" />
                ) : (
                  <Wifi size={12} aria-hidden="true" />
                )}
              </span>
              {conversationStatus === 'BOT_ACTIVE' && !sessionExpired && (
                <button
                  type="button"
                  className="fin-glass-btn-xs"
                  tabIndex={isPanelOpen ? 0 : -1}
                  aria-label="Yêu cầu gặp nhân viên tư vấn"
                  disabled={!isPanelOpen || isLoadingSession || !conversationId}
                  onClick={() => {
                    void handleRequestHandoff();
                  }}
                >
                  <Headset size={12} aria-hidden="true" /> Gặp nhân viên
                </button>
              )}
              <button
                ref={collapseBtnRef}
                type="button"
                className="fin-glass-btn-xs"
                data-testid="widget-collapse-btn"
                tabIndex={isPanelOpen ? 0 : -1}
                aria-expanded={isPanelOpen}
                aria-label="Thu gọn khung chat"
                onClick={handleCollapseFloating}
              >
                <ChevronDown size={14} aria-hidden="true" />
              </button>
            </div>
          </header>

          {renderStatusBanners()}
          {renderMessagesContainer()}
        </div>

        {/* 2. Staggered 3 Suggestion Chips (visible ONLY when stage === 'suggestions') */}
        <div
          className="fin-chat-suggestions"
          aria-hidden={!isSuggestionsOpen}
          data-testid="floating-suggestion-pills"
        >
          {FLOATING_SUGGESTION_PILLS.map((chip, idx) => (
            <button
              key={chip}
              type="button"
              className="fin-suggestion-chip"
              style={
                {
                  '--chip-order': FLOATING_SUGGESTION_PILLS.length - 1 - idx
                } as React.CSSProperties
              }
              tabIndex={isSuggestionsOpen ? 0 : -1}
              disabled={!isSuggestionsOpen || isLoadingSession || sessionExpired}
              onClick={() => handleFloatingChipClick(chip)}
            >
              <Sparkles size={13} aria-hidden="true" /> {chip}
            </button>
          ))}
        </div>

        {isPanelOpen && inputError && (
          <div
            className="fin-detached-error"
            role="alert"
            aria-live="polite"
            data-testid="input-validation-error"
          >
            <AlertTriangle size={13} aria-hidden="true" /> {inputError}
          </div>
        )}

        {/* 3. Unified Warm Cream Floating Pill (340px -> 520px inside .fin-chat-dock) */}
        <div
          className="fin-chat-pill"
          data-testid={`floating-pill-${chatStage}`}
        >
          {isPanelOpen && sessionExpired ? (
            <div className="fin-closed-pill">
              <span>Phiên đã hết hạn.</span>
              <button
                type="button"
                className="btn-primary"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={13} aria-hidden="true" /> Bắt đầu phiên mới
              </button>
            </div>
          ) : isPanelOpen && conversationStatus === 'CLOSED' ? (
            <div className="fin-closed-pill">
              <span>Phiên đã kết thúc (CLOSED).</span>
              <button
                type="button"
                className="btn-primary"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={13} aria-hidden="true" /> Bắt đầu hội thoại mới
              </button>
            </div>
          ) : (
            <form className="fin-pill-form" onSubmit={handleFloatingPillSubmit}>
              <Sparkles
                size={16}
                aria-hidden="true"
                style={{ color: 'var(--chat-send-bg)', flexShrink: 0 }}
              />
              <div className="fin-input-wrap">
                <input
                  ref={inputRef}
                  type="text"
                  className="fin-chat-input"
                  aria-label="Nội dung tin nhắn"
                  placeholder={
                    isWidePill
                      ? 'Hỏi AI về sản phẩm, giá, tồn kho, giao hàng...'
                      : ''
                  }
                  value={draftText}
                  onFocus={() => {
                    if (chatStage === 'collapsed') {
                      handleActivatePill();
                    }
                  }}
                  onChange={(e) => {
                    setDraftText(e.target.value);
                    if (inputError) {
                      setInputError(null);
                    }
                    if (chatStage === 'collapsed') {
                      setChatStage('suggestions');
                    }
                  }}
                  disabled={isPanelOpen && isLoadingSession}
                />
                {chatStage === 'collapsed' && draftText.length === 0 && (
                  <span className="fin-typewriter-overlay" aria-hidden="true">
                    {typewriterText}
                    <span className="fin-typewriter-cursor" />
                  </span>
                )}
              </div>

              {isPanelOpen && (
                <span
                  data-testid="char-counter"
                  className={`char-counter ${isOverLimit ? 'char-counter-over' : ''}`}
                >
                  {draftText.length}/{MAX_MESSAGE_LENGTH}
                </span>
              )}

              {isSuggestionsOpen && (
                <button
                  type="button"
                  className="fin-pill-icon-btn"
                  aria-label="Thu gọn gợi ý"
                  onClick={handleCollapseFloating}
                >
                  <ChevronDown size={15} aria-hidden="true" />
                </button>
              )}

              <button
                type="submit"
                className="fin-chat-send"
                aria-label={chatStage === 'collapsed' ? 'Mở khung chat AI' : 'Gửi tin nhắn'}
                disabled={isPanelOpen && isLoadingSession}
              >
                <ArrowUp size={16} aria-hidden="true" />
              </button>
            </form>
          )}
        </div>
      </section>
    );
  }

  return (
    <section
      aria-label="Hộp thoại Chat Khách hàng"
      className={`panel widget-panel ${isCollapsed ? 'widget-collapsed' : ''}`}
      onKeyDown={handleSectionKeyDown}
    >
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} aria-hidden="true" />
            <div>
              <h2>Trợ lý AI Shop (widget-web)</h2>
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
              data-testid="ws-status-badge"
              className={`ws-badge ${
                wsState === 'RECONNECTING'
                  ? 'ws-reconnecting'
                  : isWsDisconnected
                    ? 'ws-offline'
                    : 'ws-online'
              }`}
            >
              {wsState === 'RECONNECTING' ? (
                <>
                  <WifiOff size={13} aria-hidden="true" /> WS RECONNECTING
                </>
              ) : isWsDisconnected ? (
                <>
                  <WifiOff size={13} aria-hidden="true" /> WS DISCONNECTED
                </>
              ) : (
                <>
                  <Wifi size={13} aria-hidden="true" /> WS CONNECTED
                </>
              )}
            </span>
            <button
              ref={collapseBtnRef}
              type="button"
              className="btn-secondary-xs"
              data-testid="widget-collapse-btn"
              aria-expanded={!isCollapsed}
              aria-label={isCollapsed ? 'Mở rộng khung chat' : 'Thu gọn khung chat'}
              onClick={handleToggleCollapse}
            >
              {isCollapsed ? (
                <Maximize2 size={12} aria-hidden="true" />
              ) : (
                <Minimize2 size={12} aria-hidden="true" />
              )}
            </button>
          </div>
        </div>
        {!isCollapsed && (
          <div className="header-actions-row">
            <span className="token-note">
              Auth: <code>Authorization: Guest &lt;token&gt;</code> (lưu{' '}
              <code>sessionStorage</code>)
            </span>
            <div className="btn-group">
              <button
                type="button"
                className="btn-secondary-xs"
                aria-label="Đồng bộ bổ sung tin nhắn bằng afterSeq"
                onClick={() => {
                  void syncIncrementalBackfill('Đồng bộ thủ công');
                }}
                disabled={!conversationId || sessionExpired}
              >
                <RefreshCw size={12} aria-hidden="true" /> Đồng bộ afterSeq
              </button>
              <button
                type="button"
                className="btn-secondary-xs"
                aria-label="Khởi tạo cuộc hội thoại mới"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={12} aria-hidden="true" /> Hội thoại mới
              </button>
            </div>
          </div>
        )}
      </header>

      {isCollapsed ? (
        <div className="widget-collapsed-notice">
          Khung chat đang thu gọn. Bấm nút mở rộng ở góc trên phải để tiếp tục trò chuyện.
        </div>
      ) : (
        <>
          {renderStatusBanners()}
          {renderMessagesContainer()}

          <div className="composer-wrapper">
            {conversationStatus === 'CLOSED' && !sessionExpired && (
              <div className="alert-banner alert-warning" role="status">
                <span>Phiên hội thoại đã kết thúc (CLOSED).</span>
                <button
                  type="button"
                  className="btn-primary"
                  style={{ marginLeft: 'auto', padding: '4px 10px', fontSize: '12px' }}
                  onClick={() => {
                    void handleStartNewSessionClick();
                  }}
                >
                  <PlusCircle size={12} aria-hidden="true" /> Bắt đầu hội thoại mới
                </button>
              </div>
            )}
            {inputError && (
              <div
                className="input-inline-error"
                role="alert"
                aria-live="polite"
                data-testid="input-validation-error"
              >
                <AlertTriangle size={13} aria-hidden="true" /> {inputError}
              </div>
            )}
            <form className="chat-composer" onSubmit={handleFormSubmit}>
              <input
                ref={inputRef}
                type="text"
                aria-label="Nội dung tin nhắn"
                className={`chat-input ${
                  inputError || isOverLimit ? 'chat-input-invalid' : ''
                }`}
                placeholder={
                  sessionExpired
                    ? 'Phiên đã hết hạn — bấm "Bắt đầu phiên mới" để tiếp tục'
                    : conversationStatus === 'CLOSED'
                      ? 'Phiên đã kết thúc — bấm "Bắt đầu hội thoại mới"'
                      : 'Nhập câu hỏi rồi nhấn Enter (VD: Tìm áo thun đen size L dưới 300k)...'
                }
                value={draftText}
                onChange={(e) => {
                  setDraftText(e.target.value);
                  if (inputError) {
                    setInputError(null);
                  }
                }}
                disabled={isLoadingSession || sessionExpired || conversationStatus === 'CLOSED'}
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
                aria-label="Gửi tin nhắn"
                disabled={isLoadingSession || sessionExpired || conversationStatus === 'CLOSED'}
              >
                <Send size={15} aria-hidden="true" /> Gửi
              </button>
              <button
                type="button"
                className="btn-handoff"
                aria-label="Yêu cầu gặp nhân viên tư vấn"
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
                <Headset size={15} aria-hidden="true" /> Gặp nhân viên
              </button>
            </form>
          </div>
        </>
      )}
    </section>
  );
};
