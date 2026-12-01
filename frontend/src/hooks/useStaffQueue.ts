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
  convMessages: MessageDto[];
  handoffEvents: HandoffEventDto[];
  wsState: WsConnectionState;
  isLoading: boolean;
  error: ApiErrorResponse | null;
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

  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>('ALL');
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [wsState, setWsState] = useState<WsConnectionState>('DISCONNECTED');
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [replyValidationError, setReplyValidationError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const selectedConvIdRef = useRef<string>('');
  selectedConvIdRef.current = selectedConvId;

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

  const reloadQueue = useCallback(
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
      setIsLoading(true);
      try {
        const list = await staffClient.getQueue(session, stateFilter);
        setConversations(list);

        if (list.length === 0) {
          setSelectedConvId('');
          setConvDetail(null);
          setConvMessages([]);
          setHandoffEvents([]);
          return;
        }

        const currentId = selectedConvIdRef.current;
        const matched = list.find((c) => c.id === currentId) || list[0];
        setSelectedConvId(matched.id);

        const detail = await staffClient.getConversationDetail(
          session,
          matched.id,
          matched
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        handleApiError(err);
      } finally {
        setIsLoading(false);
      }
    },
    [handleApiError, session, staffClient, stateFilter]
  );

  useEffect(() => {
    void reloadQueue();
  }, [reloadQueue, syncRevision]);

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
      setSelectedConvId(convId);
      setError(null);
      setReplyValidationError(null);
      setNotice(null);
      try {
        const summary = conversations.find((c) => c.id === convId);
        const detail = await staffClient.getConversationDetail(
          session,
          convId,
          summary
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        handleApiError(err);
      }
    },
    [conversations, handleApiError, session, staffClient]
  );

  const claimSelected = useCallback(async (): Promise<void> => {
    if (!session || !convDetail) {
      return;
    }
    setError(null);
    setNotice(null);
    try {
      await staffClient.claimConversation(session, convDetail.id);
      setNotice(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${session.user.fullName}.`
      );
      await reloadQueue({ preserveFeedback: true });
    } catch (err) {
      const safe = handleApiError(err);
      if (safe && (safe.code === 'CONFLICT' || safe.code === 'NOT_FOUND')) {
        await reloadQueue({ preserveFeedback: true });
      }
    }
  }, [convDetail, handleApiError, reloadQueue, session, staffClient]);

  const sendReply = useCallback(
    async (content: string): Promise<boolean> => {
      if (!session || !convDetail) {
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
        await staffClient.sendStaffMessage(session, convDetail.id, {
          clientMessageId: generateClientMessageId(),
          content: trimmed
        });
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
    convMessages,
    handoffEvents,
    wsState,
    isLoading,
    error,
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
