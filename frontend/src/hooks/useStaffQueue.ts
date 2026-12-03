import { useCallback, useEffect, useRef, useState } from 'react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  HandoffEventDto,
  MessageDto,
  StaffAuthSession,
  WsConnectionState
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';
import { generateClientMessageId } from '../services/mockBackendService';

export interface UseStaffQueueOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  syncRevision?: number;
  onSessionExpired?: (err: ApiErrorResponse) => void;
}

export interface UseStaffQueueResult {
  stateFilter: ConversationState | 'ALL';
  setStateFilter: (filter: ConversationState | 'ALL') => void;
  conversations: ConversationSummaryDto[];
  selectedConvId: string;
  convDetail: ConversationSummaryDto | null;
  activeConversation: ConversationSummaryDto | null;
  convMessages: MessageDto[];
  handoffEvents: HandoffEventDto[];
  wsState: WsConnectionState;
  isLoading: boolean;
  isLoadingHistory: boolean;
  isClaiming: boolean;
  error: ApiErrorResponse | null;
  queueError: ApiErrorResponse | null;
  historyError: ApiErrorResponse | null;
  replyValidationError: string | null;
  notice: string | null;
  clearFeedback: () => void;
  clearReplyValidationError: () => void;
  reloadQueue: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  selectConversation: (convId: string) => Promise<void>;
  claimSelected: () => Promise<void>;
  sendReply: (content: string) => Promise<boolean>;
  returnToBot: (reason?: string) => Promise<void>;
  closeSelected: (reason?: string) => Promise<void>;
}

export function useStaffQueue(
  options: UseStaffQueueOptions
): UseStaffQueueResult {
  const {
    session,
    staffClient = staffApiClient,
    stompConnect = connectChatStomp,
    syncRevision = 0,
    onSessionExpired
  } = options;

  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>(
    staffClient.mode === 'real' ? 'WAITING_AGENT' : 'ALL'
  );
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [activeConversation, setActiveConversation] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [wsState, setWsState] = useState<WsConnectionState>('DISCONNECTED');
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [isLoadingHistory, setIsLoadingHistory] = useState(false);
  const [isClaiming, setIsClaiming] = useState(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [queueError, setQueueError] = useState<ApiErrorResponse | null>(null);
  const [historyError, setHistoryError] = useState<ApiErrorResponse | null>(null);
  const [replyValidationError, setReplyValidationError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const selectedConvIdRef = useRef<string>('');
  selectedConvIdRef.current = selectedConvId;
  const activeConversationRef = useRef<ConversationSummaryDto | null>(null);
  const activeMessagesRef = useRef<MessageDto[]>([]);
  const queueRequestRef = useRef(0);
  const queueReloadRef = useRef<{
    request: number; session: StaffAuthSession | null; filter: ConversationState | 'ALL';
    pending: boolean; promise: Promise<void>;
  } | null>(null);
  const detailRequestRef = useRef(0);
  const claimInFlightRef = useRef(false);
  const sessionRef = useRef(session);
  sessionRef.current = session;

  useEffect(() => {
    queueRequestRef.current += 1;
    detailRequestRef.current += 1;
    activeConversationRef.current = null;
    activeMessagesRef.current = [];
    claimInFlightRef.current = false;
    setActiveConversation(null);
    setIsClaiming(false);
    selectedConvIdRef.current = '';
    setSelectedConvId('');
    setConversations([]);
    setConvDetail(null);
    setConvMessages([]);
    setHandoffEvents([]);
    setHistoryError(null);
    setIsLoadingHistory(false);
    setQueueError(null);
    setError(null);
    setNotice(null);
    setReplyValidationError(null);
    return () => {
      queueRequestRef.current += 1;
      detailRequestRef.current += 1;
    };
  }, [session]);

  const handleApiError = useCallback(
    (err: unknown): ApiErrorResponse | null => {
      if (!(err instanceof ApiException)) {
        return null;
      }
      const safe = sanitizeSafeErrorForDisplay(err.payload);
      if (safe.code === 'SESSION_EXPIRED' && onSessionExpired) {
        onSessionExpired(safe);
        return safe;
      }
      setError(safe);
      return safe;
    },
    [onSessionExpired]
  );

  const clearFeedback = useCallback((): void => {
    setError(null);
    setReplyValidationError(null);
    setNotice(null);
  }, []);

  const clearReplyValidationError = useCallback((): void => {
    setReplyValidationError(null);
  }, []);

  const loadSelectedSummary = useCallback(async (summary: ConversationSummaryDto, background = false): Promise<void> => {
    if (!session) return;
    const request = ++detailRequestRef.current;
    if (selectedConvIdRef.current !== summary.id) {
      setConvMessages(activeConversationRef.current?.id === summary.id ? activeMessagesRef.current : []);
      setHandoffEvents([]);
    }
    selectedConvIdRef.current = summary.id;
    setSelectedConvId(summary.id);
    setConvDetail(summary);
    if (!background) setHistoryError(null);
    if (staffClient.mode === 'real' && summary.state !== 'AGENT_ACTIVE') {
      setIsLoadingHistory(false);
      return;
    }
    if (!background) setIsLoadingHistory(true);
    try {
      const detail = await staffClient.getConversationDetail(session, summary.id, summary);
      if (request !== detailRequestRef.current || sessionRef.current !== session) return;
      setHistoryError(null);
      if (activeConversationRef.current?.id === summary.id && staffClient.mode === 'real') {
        activeConversationRef.current = { ...activeConversationRef.current,
          customer: detail.conversation.customer, guestDisplayName: detail.conversation.guestDisplayName };
        setActiveConversation(activeConversationRef.current);
      }
      setConvDetail(activeConversationRef.current?.id === summary.id
        ? activeConversationRef.current : staffClient.mode === 'real'
          ? { ...summary, customer: detail.conversation.customer, guestDisplayName: detail.conversation.guestDisplayName }
          : detail.conversation);
      if (activeConversationRef.current?.id === summary.id) {
        const merged = new Map([...activeMessagesRef.current, ...detail.messages].map((message) => [message.id, message]));
        activeMessagesRef.current = [...merged.values()].sort((a, b) => a.seq - b.seq);
        setConvMessages(activeMessagesRef.current);
      } else {
        setConvMessages(detail.messages);
      }
      setHandoffEvents(detail.handoffEvents);
    } catch (err) {
      if (request !== detailRequestRef.current || sessionRef.current !== session) return;
      if (err instanceof ApiException && err.payload.code === 'SESSION_EXPIRED') {
        handleApiError(err);
      } else {
        setHistoryError(err instanceof ApiException ? sanitizeSafeErrorForDisplay(err.payload) : {
          code: 'VALIDATION_ERROR', message: 'Không thể tải lịch sử hội thoại.', requestId: `req_history_${Date.now()}`
        });
      }
    } finally {
      if (request === detailRequestRef.current && sessionRef.current === session) setIsLoadingHistory(false);
    }
  }, [handleApiError, session, staffClient]);

  const activeConversationId = activeConversation?.id;
  useEffect(() => {
    if (staffClient.mode !== 'real' || !session || !activeConversationId
      || selectedConvId !== activeConversationId) return;
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const poll = async () => {
      const active = activeConversationRef.current;
      if (stopped || !active) return;
      await loadSelectedSummary(active, true);
      if (!stopped) timer = setTimeout(() => { void poll(); }, 3000);
    };
    timer = setTimeout(() => { void poll(); }, 3000);
    return () => { stopped = true; clearTimeout(timer); };
  }, [activeConversationId, selectedConvId, session, staffClient.mode, loadSelectedSummary]);

  const fetchQueue = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session) {
        setConversations([]);
        setSelectedConvId('');
        setConvDetail(null);
        setConvMessages([]);
        setHandoffEvents([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      const request = ++queueRequestRef.current;
      setIsLoading(true);
      try {
        const list = await staffClient.getQueue(session, stateFilter);
        if (request !== queueRequestRef.current || sessionRef.current !== session) return;
        setQueueError(null);
        const active = activeConversationRef.current;
        setConversations(active ? list.filter((item) => item.id !== active.id) : list);
        const currentId = selectedConvIdRef.current;
        const matched = (active?.id === currentId ? active : list.find((item) => item.id === currentId))
          || list[0] || active;
        if (!matched) {
          detailRequestRef.current += 1;
          selectedConvIdRef.current = '';
          setSelectedConvId('');
          setConvDetail(null);
          setConvMessages([]);
          setHandoffEvents([]);
          setHistoryError(null);
          setIsLoadingHistory(false);
          return;
        }
        void loadSelectedSummary(matched);
      } catch (err) {
        if (request === queueRequestRef.current && sessionRef.current === session) {
          const safe = handleApiError(err);
          setQueueError(safe ?? { code: 'VALIDATION_ERROR', message: 'Không thể tải hàng đợi.', requestId: `req_queue_${Date.now()}` });
        }
      } finally {
        if (request === queueRequestRef.current && sessionRef.current === session) setIsLoading(false);
      }
    },
    [handleApiError, loadSelectedSummary, session, staffClient, stateFilter]
  );

  const reloadQueue = useCallback((opts?: { preserveFeedback?: boolean }): Promise<void> => {
    const current = queueReloadRef.current;
    if (current && current.session === session && current.filter === stateFilter
      && current.request === queueRequestRef.current) {
      current.pending = true;
      return current.promise;
    }
    const job = { request: queueRequestRef.current, session, filter: stateFilter,
      pending: false, promise: Promise.resolve() };
    queueReloadRef.current = job;
    job.promise = (async () => {
      do {
        job.pending = false;
        job.request = queueRequestRef.current + 1;
        await fetchQueue(opts);
        if (job.request !== queueRequestRef.current || queueReloadRef.current !== job) return;
      } while (job.pending);
    })().finally(() => {
      if (queueReloadRef.current === job) queueReloadRef.current = null;
    });
    return job.promise;
  }, [fetchQueue, session, stateFilter]);

  useEffect(() => {
    void reloadQueue();
    if (staffClient.mode !== 'real' || !session) return;
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const poll = async () => {
      await reloadQueue({ preserveFeedback: true });
      if (!stopped) timer = setTimeout(() => { void poll(); }, 5000);
    };
    timer = setTimeout(() => { void poll(); }, 5000);
    return () => { stopped = true; clearTimeout(timer); };
  }, [reloadQueue, syncRevision, session, staffClient.mode]);

  useEffect(() => {
    if (!session) {
      setWsState('DISCONNECTED');
      return;
    }
    const handle = stompConnect({
      mode: staffClient.mode,
      role: 'STAFF',
      token: session.token,
      onEvent: () => {
        void reloadQueue({ preserveFeedback: true });
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void reloadQueue({ preserveFeedback: true });
      }
    });
    return () => {
      handle.disconnect();
    };
  }, [reloadQueue, session, staffClient.mode, stompConnect]);

  const selectConversation = useCallback(
    async (convId: string): Promise<void> => {
      if (!session) {
        return;
      }
      setError(null);
      setReplyValidationError(null);
      setNotice(null);
      const summary = conversations.find((c) => c.id === convId)
        || (activeConversationRef.current?.id === convId ? activeConversationRef.current : null);
      if (summary) await loadSelectedSummary(summary);
    },
    [conversations, loadSelectedSummary, session]
  );

  const claimSelected = useCallback(async (): Promise<void> => {
    if (!session || !convDetail || claimInFlightRef.current) {
      return;
    }
    if (staffClient.mode === 'real' && (session.user.role !== 'STAFF' || convDetail.state !== 'WAITING_AGENT')) return;
    claimInFlightRef.current = true;
    setIsClaiming(true);
    setError(null);
    setNotice(null);
    try {
      const claimed = await staffClient.claimConversation(session, convDetail.id);
      if (sessionRef.current !== session) return;
      if (staffClient.mode === 'real') {
        const active = { ...convDetail, ...claimed,
          guestDisplayName: convDetail.guestDisplayName, lastMessagePreview: convDetail.lastMessagePreview };
        if (activeConversationRef.current?.id !== active.id) activeMessagesRef.current = [];
        activeConversationRef.current = active;
        setActiveConversation(active);
        detailRequestRef.current += 1;
        queueRequestRef.current += 1;
        selectedConvIdRef.current = active.id;
        setSelectedConvId(active.id);
        setConvDetail(active);
      }
      setNotice(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${session.user.fullName}.`
      );
      await reloadQueue({ preserveFeedback: true });
    } catch (err) {
      if (sessionRef.current !== session) return;
      const safe = handleApiError(err);
      if (safe && (safe.code === 'CONFLICT' || safe.code === 'NOT_FOUND')) {
        await reloadQueue({ preserveFeedback: true });
      }
    } finally {
      if (sessionRef.current === session) {
        claimInFlightRef.current = false;
        setIsClaiming(false);
      }
    }
  }, [convDetail, handleApiError, reloadQueue, session, staffClient]);

  const sendReply = useCallback(
    async (content: string): Promise<boolean> => {
      if (!session || !convDetail) {
        return false;
      }
      if (staffClient.mode === 'real' && (session.user.role !== 'STAFF'
        || convDetail.state !== 'AGENT_ACTIVE' || activeConversationRef.current?.id !== convDetail.id)) {
        setError({ code: 'FORBIDDEN', message: 'Cần tiếp nhận hội thoại trước khi gửi phản hồi.', requestId: `req_reply_${Date.now()}` });
        return false;
      }
      const trimmed = content.trim();
      if (trimmed.length === 0) {
        setReplyValidationError('Vui lòng nhập nội dung phản hồi (1–1000 ký tự).');
        return false;
      }
      if (trimmed.length > MAX_MESSAGE_LENGTH) {
        setReplyValidationError(
          `Nội dung phản hồi vượt quá ${MAX_MESSAGE_LENGTH} ký tự (${trimmed.length}/${MAX_MESSAGE_LENGTH}).`
        );
        return false;
      }

      setReplyValidationError(null);
      setError(null);
      setNotice(null);
      try {
        const sent = await staffClient.sendStaffMessage(session, convDetail.id, {
          clientMessageId: generateClientMessageId(),
          content: trimmed
        });
        if (sessionRef.current !== session) return false;
        if (staffClient.mode === 'real' && activeConversationRef.current?.id === convDetail.id) {
          activeMessagesRef.current = [...activeMessagesRef.current.filter((item) => item.id !== sent.id), sent]
            .sort((a, b) => a.seq - b.seq);
          if (selectedConvIdRef.current === convDetail.id) setConvMessages(activeMessagesRef.current);
        }
        await reloadQueue({ preserveFeedback: true });
        return true;
      } catch (err) {
        if (err instanceof ApiException && err.payload.code === 'VALIDATION_ERROR') {
          setReplyValidationError(err.payload.message);
          return false;
        }
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
        return false;
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  const returnToBot = useCallback(
    async (reason = 'Nhân viên trả phiên về Bot hỗ trợ tiếp'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.returnToBot(session, convDetail.id, reason);
        setNotice(`Đã chuyển ${convDetail.id} về trạng thái BOT_ACTIVE.`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  const closeSelected = useCallback(
    async (reason = 'Nhân viên xác nhận đã giải quyết xong'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.closeConversation(session, convDetail.id, reason);
        setNotice(`Đã đóng hội thoại ${convDetail.id} (CLOSED).`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  return {
    stateFilter,
    setStateFilter,
    conversations,
    selectedConvId,
    convDetail,
    activeConversation,
    convMessages,
    handoffEvents,
    wsState,
    isLoading,
    isLoadingHistory,
    isClaiming,
    error,
    queueError,
    historyError,
    replyValidationError,
    notice,
    clearFeedback,
    clearReplyValidationError,
    reloadQueue,
    selectConversation,
    claimSelected,
    sendReply,
    returnToBot,
    closeSelected
  };
}
