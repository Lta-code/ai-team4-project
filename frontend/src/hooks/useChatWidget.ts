/**
 * useChatWidget.ts
 * ----------------
 * Hook tổng hợp cho chat widget:
 *   - Khởi tạo / phục hồi phiên guest
 *   - Quản lý danh sách tin nhắn (dedup + sắp xếp theo sequenceNo)
 *   - Gửi tin qua REST
 *   - Nhận tin qua WebSocket
 *   - Backfill khi reconnect
 *   - Trạng thái kết nối
 */

import { useState, useCallback, useRef, useEffect } from 'react';
import { guestApi } from '../api/guest.api';
import { deduplicateMessages } from '../utils/dedup';
import { useChatConnection } from './useChatConnection';
import { ApiRequestError } from '../api/client';
import type {
  ClientMessage,
  ConversationStatus,
  Message,
  StompEvent,
} from '../api/types';
import type { WsStatus } from '../lib/chatConnection';
import { v4 as uuidv4 } from 'uuid';

export interface ChatWidgetState {
  messages: ClientMessage[];
  wsStatus: WsStatus;
  conversationStatus: ConversationStatus;
  isLoading: boolean;
  isSending: boolean;
  error: string | null;
  conversationId: string | null;
  sendMessage: (content: string) => Promise<void>;
  requestHandoff: () => Promise<void>;
  clearError: () => void;
}

/** Chuyển Message → ClientMessage (đã SENT) */
function toClientMessage(msg: Message): ClientMessage {
  return { ...msg, clientMessageId: msg.messageId, status: 'SENT' };
}

/** Chuyển StompMessageEvent → ClientMessage */
function stompEventToClientMessage(event: Extract<StompEvent, { type: 'MESSAGE_CREATED' }>): ClientMessage {
  return {
    messageId: event.messageId,
    conversationId: event.conversationId,
    sequenceNo: event.sequenceNo,
    senderType: event.senderType,
    content: event.content,
    createdAt: new Date().toISOString(),
    clientMessageId: event.messageId,
    status: 'SENT',
  };
}

export function useChatWidget(): ChatWidgetState {
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [messages, setMessages] = useState<ClientMessage[]>([]);
  const [wsStatus, setWsStatus] = useState<WsStatus>('disconnected');
  const [conversationStatus, setConversationStatus] = useState<ConversationStatus>('BOT_ACTIVE');
  const [isLoading, setIsLoading] = useState(true);
  const [isSending, setIsSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // lastSeenSeq — số sequenceNo cao nhất đã thấy
  const lastSeenSeqRef = useRef(0);

  /**
   * Merge tin mới vào danh sách hiện tại:
   * dedup theo messageId, sắp xếp theo sequenceNo.
   * Cập nhật lastSeenSeq.
   */
  const mergeMessages = useCallback((incoming: ClientMessage[]) => {
    setMessages((prev) => {
      const merged = deduplicateMessages([...prev, ...incoming]) as ClientMessage[];
      // Update lastSeenSeq
      const maxSeq = merged.reduce((acc, m) => Math.max(acc, m.sequenceNo), 0);
      if (maxSeq > lastSeenSeqRef.current) {
        lastSeenSeqRef.current = maxSeq;
      }
      return merged;
    });
  }, []);

  /**
   * Backfill: lấy tất cả tin sau lastSeenSeq (xử lý phân trang).
   */
  const backfill = useCallback(async (convId: string) => {
    let afterSeq = lastSeenSeqRef.current;
    let hasMore = true;
    const collected: ClientMessage[] = [];

    while (hasMore) {
      try {
        const res = await guestApi.getMessages(convId, afterSeq);
        const batch = res.messages.map(toClientMessage);
        collected.push(...batch);
        hasMore = res.hasMore;
        afterSeq = res.nextSeq;
      } catch (err) {
        if (err instanceof ApiRequestError && err.status === 401) {
          // Session expired — xin phiên mới (không giữ lịch sử)
          await renewSession();
          return;
        }
        break;
      }
    }

    if (collected.length > 0) {
      mergeMessages(collected);
    }
  }, [mergeMessages]); // eslint-disable-line react-hooks/exhaustive-deps

  /**
   * Xử lý STOMP event.
   */
  const handleStompEvent = useCallback((event: StompEvent) => {
    if (event.type === 'MESSAGE_CREATED') {
      const msg = stompEventToClientMessage(event);
      mergeMessages([msg]);
    } else if (event.type === 'CONVERSATION_STATUS_CHANGED') {
      // ASSUMPTION: Backend gửi event với shape StompStatusEvent
      setConversationStatus(event.status);
    }
  }, [mergeMessages]);

  /**
   * Khi reconnect: trigger backfill.
   */
  const handleReconnect = useCallback(() => {
    if (conversationId) {
      backfill(conversationId);
    }
  }, [conversationId, backfill]);

  useChatConnection({
    conversationId,
    onEvent: handleStompEvent,
    onStatusChange: setWsStatus,
    onReconnect: handleReconnect,
  });

  /**
   * Khởi tạo phiên.
   */
  const initSession = useCallback(async () => {
    setIsLoading(true);
    try {
      // Thử phục hồi phiên từ sessionStorage
      const savedToken = sessionStorage.getItem('guestSessionToken');
      const savedConvId = sessionStorage.getItem('guestConversationId');
      const savedLastSeq = sessionStorage.getItem('guestLastSeenSeq');

      if (savedToken && savedConvId) {
        // Phục hồi phiên — backfill tin thiếu
        setConversationId(savedConvId);
        if (savedLastSeq) {
          lastSeenSeqRef.current = parseInt(savedLastSeq, 10);
        }
        await backfill(savedConvId);
      } else {
        // Tạo phiên mới
        const res = await guestApi.createSession();
        sessionStorage.setItem('guestSessionToken', res.sessionToken);
        sessionStorage.setItem('guestConversationId', res.conversationId);
        setConversationId(res.conversationId);
      }
    } catch (err) {
      if (err instanceof ApiRequestError) {
        if (err.status === 401) {
          await renewSession();
          return;
        }
        setError(err.message);
      } else {
        setError('Không thể kết nối đến server');
      }
    } finally {
      setIsLoading(false);
    }
  }, [backfill]);

  /**
   * Xin phiên mới khi 401 — KHÔNG giữ lịch sử cũ.
   */
  async function renewSession() {
    sessionStorage.removeItem('guestSessionToken');
    sessionStorage.removeItem('guestConversationId');
    sessionStorage.removeItem('guestLastSeenSeq');
    setMessages([]);
    lastSeenSeqRef.current = 0;
    try {
      const res = await guestApi.createSession();
      sessionStorage.setItem('guestSessionToken', res.sessionToken);
      sessionStorage.setItem('guestConversationId', res.conversationId);
      setConversationId(res.conversationId);
    } catch {
      setError('Phiên hết hạn. Vui lòng tải lại trang.');
    }
  }

  // Lưu lastSeenSeq vào sessionStorage mỗi khi thay đổi
  useEffect(() => {
    if (conversationId && lastSeenSeqRef.current > 0) {
      sessionStorage.setItem('guestLastSeenSeq', String(lastSeenSeqRef.current));
    }
  }, [conversationId, messages]); // messages dependency to trigger on message updates

  useEffect(() => {
    initSession();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  /**
   * Gửi tin nhắn qua REST (vẫn hoạt động khi mất WS).
   * ACK từ REST được merge vào danh sách — không hiện hai lần với WS event.
   */
  const sendMessage = useCallback(async (content: string) => {
    if (!conversationId || !content.trim()) return;

    const clientMessageId = uuidv4();
    const tempMsg: ClientMessage = {
      messageId: clientMessageId, // Tạm dùng clientMessageId làm messageId
      conversationId,
      sequenceNo: lastSeenSeqRef.current + 0.5, // placeholder để hiện ngay
      senderType: 'GUEST',
      content,
      createdAt: new Date().toISOString(),
      clientMessageId,
      status: 'SENDING',
    };

    // Thêm tin tạm vào danh sách
    setMessages((prev) => [...prev, tempMsg]);
    setIsSending(true);

    try {
      const res = await guestApi.sendMessage(conversationId, { clientMessageId, content });

      // Xây dựng ClientMessage từ ACK — đây là "bản chính" với messageId và sequenceNo thực
      const confirmedMsg: ClientMessage = {
        messageId: res.messageId,
        conversationId: res.conversationId,
        sequenceNo: res.sequenceNo,
        senderType: res.senderType,
        createdAt: res.createdAt,
        clientMessageId,
        status: 'SENT',
      };

      // Thay thế tin tạm bằng tin đã xác nhận.
      // Nếu WS event cùng messageId đến sau, dedup sẽ chặn trùng.
      setMessages((prev) => {
        const withoutTemp = prev.filter((m) => m.clientMessageId !== clientMessageId);
        return deduplicateMessages([...withoutTemp, confirmedMsg]) as ClientMessage[];
      });

      // Update lastSeenSeq
      if (res.sequenceNo > lastSeenSeqRef.current) {
        lastSeenSeqRef.current = res.sequenceNo;
      }
    } catch (err) {
      // Đánh dấu tin lỗi
      setMessages((prev) =>
        prev.map((m) =>
          m.clientMessageId === clientMessageId ? { ...m, status: 'FAILED' } : m,
        ),
      );
      if (err instanceof ApiRequestError) {
        if (err.status === 401) {
          await renewSession();
        } else {
          setError(err.message);
        }
      } else {
        setError('Không thể gửi tin. Vui lòng thử lại.');
      }
    } finally {
      setIsSending(false);
    }
  }, [conversationId]);

  /**
   * Yêu cầu handoff sang nhân viên.
   */
  const requestHandoff = useCallback(async () => {
    if (!conversationId) return;
    try {
      await guestApi.requestHandoff(conversationId);
      setConversationStatus('WAITING_AGENT');
    } catch (err) {
      if (err instanceof ApiRequestError) {
        setError(err.message);
      }
    }
  }, [conversationId]);

  const clearError = useCallback(() => setError(null), []);

  return {
    messages,
    wsStatus,
    conversationStatus,
    isLoading,
    isSending,
    error,
    conversationId,
    sendMessage,
    requestHandoff,
    clearError,
  };
}
