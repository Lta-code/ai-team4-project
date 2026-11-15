/**
 * useChatConnection.ts
 * --------------------
 * React hook quản lý vòng đời kết nối WebSocket/STOMP.
 *
 * - Tự chọn MockChatConnection hoặc ChatConnection tùy VITE_USE_MOCK.
 * - Theo dõi lastSeenSeq và tự gọi backfill khi kết nối lại.
 * - Lọc event sai conversationId ngay tại đây (defense-in-depth).
 */

import { useEffect, useRef, useCallback } from 'react';
import { USE_MOCK } from '../config/constants';
import { ChatConnection } from '../lib/chatConnection';
import { MockChatConnection } from '../lib/mockChatConnection';
import type { StompEvent } from '../api/types';
import type { WsStatus } from '../lib/chatConnection';

interface UseChatConnectionOptions {
  conversationId: string | null;
  onEvent: (event: StompEvent) => void;
  onStatusChange: (status: WsStatus) => void;
  onReconnect: () => void; // gọi khi reconnect để trigger backfill
}

export function useChatConnection({
  conversationId,
  onEvent,
  onStatusChange,
  onReconnect,
}: UseChatConnectionOptions) {
  const connectionRef = useRef<ChatConnection | MockChatConnection | null>(null);
  const prevStatusRef = useRef<WsStatus>('disconnected');

  // Stable callback refs
  const onEventRef = useRef(onEvent);
  const onStatusChangeRef = useRef(onStatusChange);
  const onReconnectRef = useRef(onReconnect);
  onEventRef.current = onEvent;
  onStatusChangeRef.current = onStatusChange;
  onReconnectRef.current = onReconnect;

  const handleEvent = useCallback((event: StompEvent) => {
    // Lọc sai conversationId — defense-in-depth
    if (event.conversationId !== conversationId) return;
    onEventRef.current(event);
  }, [conversationId]);

  const handleStatusChange = useCallback((status: WsStatus) => {
    const wasDisconnected = prevStatusRef.current === 'disconnected';
    const nowConnected = status === 'connected';
    prevStatusRef.current = status;
    onStatusChangeRef.current(status);

    // Trigger backfill khi vừa reconnect (disconnected → connected)
    if (wasDisconnected && nowConnected) {
      onReconnectRef.current();
    }
  }, []);

  useEffect(() => {
    if (!conversationId) return;

    const conn = USE_MOCK
      ? new MockChatConnection({ onEvent: handleEvent, onStatusChange: handleStatusChange })
      : new ChatConnection({ onEvent: handleEvent, onStatusChange: handleStatusChange });

    connectionRef.current = conn;
    conn.connect(conversationId);

    return () => {
      conn.disconnect();
      connectionRef.current = null;
    };
  }, [conversationId, handleEvent, handleStatusChange]);
}
