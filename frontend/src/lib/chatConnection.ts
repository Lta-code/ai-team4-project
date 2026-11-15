/**
 * chatConnection.ts
 * -----------------
 * Quản lý kết nối STOMP/WebSocket cho chat widget khách.
 *
 * Thiết kế:
 * - Xác thực bằng token guest trong connect headers (KHÔNG đưa vào URL).
 * - WebSocket chỉ dùng để NHẬN tin; gửi tin qua REST.
 * - Không đảm bảo exactly-once: client tự chống trùng và tự bù tin thiếu.
 * - Reconnect với exponential backoff có giới hạn tối đa.
 * - Dọn subscription khi disconnect.
 */

import { Client } from '@stomp/stompjs';
import {
  WS_URL,
  WS_RECONNECT_BASE_DELAY,
  WS_RECONNECT_MAX_DELAY,
  STOMP_CONVERSATION_TOPIC,
} from '../config/constants';
import type { StompEvent } from '../api/types';

export type WsStatus = 'connecting' | 'connected' | 'disconnected';

export interface ChatConnectionCallbacks {
  onEvent: (event: StompEvent) => void;
  onStatusChange: (status: WsStatus) => void;
}

/**
 * Lấy token xác thực cho STOMP headers.
 * Cơ chế cụ thể chưa chốt với backend — đặt tách riêng để dễ đổi.
 *
 * ASSUMPTION: Backend nhận token guest trong STOMP connect header 'Authorization'.
 * Nếu backend đổi sang header khác (ví dụ 'X-Guest-Token'), chỉ cần sửa hàm này.
 */
function buildStompAuthHeaders(): Record<string, string> {
  try {
    const token = sessionStorage.getItem('guestSessionToken');
    if (token) {
      return { Authorization: `Guest ${token}` };
    }
  } catch {
    // sessionStorage không khả dụng
  }
  return {};
}

export class ChatConnection {
  private client: Client | null = null;
  private currentConversationId: string | null = null;
  private callbacks: ChatConnectionCallbacks;
  private reconnectDelay: number = WS_RECONNECT_BASE_DELAY;
  private destroyed = false;

  constructor(callbacks: ChatConnectionCallbacks) {
    this.callbacks = callbacks;
  }

  connect(conversationId: string): void {
    if (this.destroyed) return;
    this.currentConversationId = conversationId;
    this.reconnectDelay = WS_RECONNECT_BASE_DELAY;
    this._createClient(conversationId);
  }

  disconnect(): void {
    this.destroyed = true;
    this._cleanup();
  }

  private _createClient(conversationId: string): void {
    this._cleanup();
    this.callbacks.onStatusChange('connecting');

    const client = new Client({
      brokerURL: WS_URL,
      connectHeaders: buildStompAuthHeaders(),
      reconnectDelay: 0, // Ta tự quản lý reconnect
      onConnect: () => {
        this.reconnectDelay = WS_RECONNECT_BASE_DELAY;
        this.callbacks.onStatusChange('connected');

        client.subscribe(
          `${STOMP_CONVERSATION_TOPIC}${conversationId}`,
          (stompMsg) => {
            try {
              const event = JSON.parse(stompMsg.body) as StompEvent;
              // Chỉ nhận event đúng conversationId
              if (event.conversationId === conversationId) {
                this.callbacks.onEvent(event);
              }
            } catch {
              console.warn('[ChatConnection] Không thể parse STOMP message:', stompMsg.body);
            }
          },
        );
      },
      onDisconnect: () => {
        if (!this.destroyed) {
          this.callbacks.onStatusChange('disconnected');
          this._scheduleReconnect(conversationId);
        }
      },
      onStompError: (frame) => {
        console.error('[ChatConnection] STOMP error:', frame);
        if (!this.destroyed) {
          this.callbacks.onStatusChange('disconnected');
          this._scheduleReconnect(conversationId);
        }
      },
      onWebSocketError: () => {
        if (!this.destroyed) {
          this.callbacks.onStatusChange('disconnected');
          this._scheduleReconnect(conversationId);
        }
      },
      // 401 / session expired: báo lên để UI xử lý
      onWebSocketClose: (evt) => {
        if (!this.destroyed) {
          this.callbacks.onStatusChange('disconnected');
          if (evt && (evt as CloseEvent).code === 1008) {
            // 1008 = Policy Violation — thường do 401
            console.warn('[ChatConnection] WS closed with 1008 — có thể do session hết hạn');
          } else {
            this._scheduleReconnect(conversationId);
          }
        }
      },
    });

    this.client = client;
    client.activate();
  }

  private _scheduleReconnect(conversationId: string): void {
    if (this.destroyed) return;
    const delay = this.reconnectDelay;
    this.reconnectDelay = Math.min(delay * 2, WS_RECONNECT_MAX_DELAY);
    setTimeout(() => {
      if (!this.destroyed && this.currentConversationId === conversationId) {
        this._createClient(conversationId);
      }
    }, delay);
  }

  private _cleanup(): void {
    if (this.client) {
      try {
        this.client.deactivate();
      } catch {
        // Ignore errors during cleanup
      }
      this.client = null;
    }
  }
}
