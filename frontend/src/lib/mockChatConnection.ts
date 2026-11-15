/**
 * mockChatConnection.ts
 * ----------------------
 * Giả lập WebSocket/STOMP trong chế độ VITE_USE_MOCK=true.
 *
 * Các kịch bản có thể bật:
 *   - 'bot-reply'       : Bot trả lời tự động sau khi nhận tin GUEST
 *   - 'agent-join'      : Nhân viên "nhận" hội thoại và nhắn tin
 *   - 'disconnect-miss' : Mất kết nối rồi có tin mới trong lúc mất (thử backfill)
 *   - 'duplicate-event' : Gửi event trùng messageId (thử chống trùng)
 *
 * Cách bật kịch bản:
 *   Trong DevTools Console:
 *     window.__mockChat.scenario('bot-reply')
 *     window.__mockChat.scenario('agent-join')
 *     window.__mockChat.scenario('disconnect-miss')
 *     window.__mockChat.scenario('duplicate-event')
 *     window.__mockChat.disconnectNow()   // Giả lập mất kết nối ngay lập tức
 *     window.__mockChat.reconnectNow()    // Giả lập kết nối lại
 */

import { v4 as uuidv4 } from 'uuid';
import type { StompEvent } from '../api/types';
import type { WsStatus, ChatConnectionCallbacks } from './chatConnection';
import { conversations } from '../mocks/handlers/guest.handlers';

type Scenario = 'bot-reply' | 'agent-join' | 'disconnect-miss' | 'duplicate-event';

export class MockChatConnection {
  private callbacks: ChatConnectionCallbacks;
  private conversationId: string | null = null;
  private destroyed = false;
  private connected = false;
  private seqCounter = 0;
  private pendingEventsWhileDisconnected: StompEvent[] = [];

  constructor(callbacks: ChatConnectionCallbacks) {
    this.callbacks = callbacks;
    this._exposeGlobal();
  }

  connect(conversationId: string): void {
    if (this.destroyed) return;
    this.conversationId = conversationId;

    // Lấy seqCounter từ mock data hiện tại
    const conv = conversations.get(conversationId);
    this.seqCounter = conv ? conv.messages.length : 0;

    // Giả lập connect delay
    setTimeout(() => {
      if (!this.destroyed) {
        this.connected = true;
        this.callbacks.onStatusChange('connected');
      }
    }, 500);

    this.callbacks.onStatusChange('connecting');
  }

  disconnect(): void {
    this.destroyed = true;
    this.connected = false;
  }

  /** Chạy kịch bản giả lập */
  runScenario(scenario: Scenario): void {
    if (!this.conversationId) {
      console.warn('[MockChat] Chưa có conversationId');
      return;
    }

    switch (scenario) {
      case 'bot-reply':
        this._pushEvent(this._makeBotMessage());
        break;
      case 'agent-join':
        this._runAgentJoin();
        break;
      case 'disconnect-miss':
        this._runDisconnectMiss();
        break;
      case 'duplicate-event':
        this._runDuplicateEvent();
        break;
    }
  }

  simulateDisconnect(): void {
    if (!this.conversationId) return;
    this.connected = false;
    this.callbacks.onStatusChange('disconnected');
    console.info('[MockChat] Giả lập mất kết nối');
  }

  simulateReconnect(): void {
    if (!this.conversationId || this.destroyed) return;
    this.connected = true;
    this.callbacks.onStatusChange('connected');
    // Đẩy các tin bị miss trong lúc mất kết nối
    this.pendingEventsWhileDisconnected.forEach((e) => this.callbacks.onEvent(e));
    this.pendingEventsWhileDisconnected = [];
    console.info('[MockChat] Giả lập kết nối lại');
  }

  private _pushEvent(event: StompEvent): void {
    if (this.connected) {
      this.callbacks.onEvent(event);
    } else {
      this.pendingEventsWhileDisconnected.push(event);
    }

    // Đồng bộ vào mock REST data để backfill hoạt động
    if (event.type === 'MESSAGE_CREATED') {
      const conv = conversations.get(event.conversationId);
      if (conv) {
        const alreadyExists = conv.messages.some((m) => m.messageId === event.messageId);
        if (!alreadyExists) {
          conv.messages.push({
            messageId: event.messageId,
            conversationId: event.conversationId,
            sequenceNo: event.sequenceNo,
            senderType: event.senderType,
            content: event.content,
            createdAt: new Date().toISOString(),
          });
        }
      }
    }
  }

  private _makeBotMessage(): StompEvent {
    this.seqCounter++;
    const msgId = uuidv4();
    return {
      type: 'MESSAGE_CREATED',
      conversationId: this.conversationId!,
      messageId: msgId,
      sequenceNo: this.seqCounter,
      senderType: 'BOT',
      content: `[Mock Bot] Phản hồi tự động lúc ${new Date().toLocaleTimeString()}`,
    };
  }

  private _runAgentJoin(): void {
    const convId = this.conversationId!;

    // Đổi status
    const statusEvent: StompEvent = {
      type: 'CONVERSATION_STATUS_CHANGED',
      conversationId: convId,
      status: 'AGENT_ACTIVE',
    };
    setTimeout(() => {
      if (!this.destroyed) this.callbacks.onEvent(statusEvent);
    }, 500);

    // Nhân viên nhắn tin
    setTimeout(() => {
      if (!this.destroyed) {
        this.seqCounter++;
        const agentEvent: StompEvent = {
          type: 'MESSAGE_CREATED',
          conversationId: convId,
          messageId: uuidv4(),
          sequenceNo: this.seqCounter,
          senderType: 'AGENT',
          content: '[Mock Agent] Xin chào! Tôi là nhân viên hỗ trợ. Tôi có thể giúp gì cho bạn?',
        };
        this._pushEvent(agentEvent);
      }
    }, 1200);
  }

  private _runDisconnectMiss(): void {
    const convId = this.conversationId!;

    // Mất kết nối
    setTimeout(() => {
      this.simulateDisconnect();

      // Có tin mới trong lúc mất kết nối (sẽ vào REST data, không push qua WS)
      this.seqCounter++;
      const missedEvent: StompEvent = {
        type: 'MESSAGE_CREATED',
        conversationId: convId,
        messageId: uuidv4(),
        sequenceNo: this.seqCounter,
        senderType: 'BOT',
        content: '[Mock] Tin nhắn bị miss trong lúc mất kết nối — backfill sẽ bù tin này',
      };
      // Chỉ lưu vào REST data, không push qua WS
      const conv = conversations.get(convId);
      if (conv) {
        conv.messages.push({
          messageId: missedEvent.messageId,
          conversationId: convId,
          sequenceNo: missedEvent.sequenceNo,
          senderType: missedEvent.senderType,
          content: missedEvent.content,
          createdAt: new Date().toISOString(),
        });
      }
    }, 500);

    // Reconnect sau 3 giây — trigger backfill
    setTimeout(() => {
      this.simulateReconnect();
    }, 3500);
  }

  private _runDuplicateEvent(): void {
    const msgId = uuidv4();
    this.seqCounter++;
    const event: StompEvent = {
      type: 'MESSAGE_CREATED',
      conversationId: this.conversationId!,
      messageId: msgId,
      sequenceNo: this.seqCounter,
      senderType: 'BOT',
      content: '[Mock] Tin này sẽ được gửi 3 lần — chống trùng phải chặn',
    };

    // Đẩy 3 lần cùng messageId
    this.callbacks.onEvent(event);
    setTimeout(() => { if (!this.destroyed) this.callbacks.onEvent(event); }, 200);
    setTimeout(() => { if (!this.destroyed) this.callbacks.onEvent(event); }, 400);
  }

  private _exposeGlobal(): void {
    // Expose ra window để dễ test trong DevTools
    (window as unknown as Record<string, unknown>)['__mockChat'] = {
      scenario: (s: Scenario) => this.runScenario(s),
      disconnectNow: () => this.simulateDisconnect(),
      reconnectNow: () => this.simulateReconnect(),
    };
  }
}
