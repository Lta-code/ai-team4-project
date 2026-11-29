import type {
  ConversationState,
  MessageDto,
  RestGuestSessionResponse,
  RestHandoffResponse,
  RestMessageDto,
  RestMessagesPageResponse,
  RestSendMessageRequest,
  RestSendMessageResponse
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { apiFetch } from './httpClient';
import {
  createNewGuestSession,
  getMessagesAfterSeq,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from './mockBackendService';

export type ApiMode = 'mock' | 'real';

export interface ChatRealtimeUpdate {
  message?: RestMessageDto;
  status?: ConversationState;
  reset?: boolean;
}

export interface ChatApiClient {
  readonly mode: ApiMode;
  createGuestSession(): Promise<RestGuestSessionResponse>;
  getMessages(
    conversationId: string,
    token: string,
    afterSeq: number,
    limit?: number
  ): Promise<RestMessagesPageResponse>;
  sendMessage(
    conversationId: string,
    token: string,
    payload: RestSendMessageRequest
  ): Promise<RestSendMessageResponse>;
  requestHandoff(
    conversationId: string,
    token: string,
    reason: string
  ): Promise<RestHandoffResponse>;
  subscribeEvents?(
    conversationId: string,
    onUpdate: (update: ChatRealtimeUpdate) => void
  ): () => void;
}

export function getApiMode(): ApiMode {
  const raw = (import.meta.env.VITE_API_MODE || 'mock').trim().toLowerCase();
  return raw === 'real' ? 'real' : 'mock';
}

export function toRestMessage(msg: MessageDto): RestMessageDto {
  return {
    messageId: msg.id,
    conversationId: msg.conversationId,
    sequenceNo: msg.seq,
    clientMessageId: msg.clientMessageId,
    senderType: msg.senderType,
    senderName: msg.senderName,
    content: msg.content,
    createdAt: msg.createdAt,
    suggestedProducts: msg.suggestedProducts,
    quickReplies: msg.quickReplies
  };
}

function createMockChatApiClient(): ChatApiClient {
  return {
    mode: 'mock',

    async createGuestSession(): Promise<RestGuestSessionResponse> {
      const res = await createNewGuestSession();
      return {
        sessionId: res.session.sessionId,
        sessionToken: res.session.sessionToken,
        conversationId: res.conversation.id,
        status: res.conversation.state
      };
    },

    async getMessages(
      conversationId: string,
      token: string,
      afterSeq: number,
      limit = 20
    ): Promise<RestMessagesPageResponse> {
      const res = await getMessagesAfterSeq(conversationId, token, afterSeq, limit);
      const messages = res.missedMessages.map(toRestMessage);
      return {
        conversationId: res.conversation.id,
        status: res.conversation.state,
        messages,
        nextSeq: res.nextSeq,
        hasMore: res.hasMore
      };
    },

    async sendMessage(
      conversationId: string,
      token: string,
      payload: RestSendMessageRequest
    ): Promise<RestSendMessageResponse> {
      const res = await sendCustomerMessage(conversationId, {
        sessionToken: token,
        clientMessageId: payload.clientMessageId,
        content: payload.content
      });
      const base = toRestMessage(res.customerMessage);
      return Object.assign({}, base, {
        isReplay: res.isDuplicateReplay,
        conversationStatus: res.conversation.state,
        immediateReply: res.immediateReplyMessage
          ? toRestMessage(res.immediateReplyMessage)
          : null,
        mlFallbackError: res.mlFallbackError
      });
    },

    async requestHandoff(
      conversationId: string,
      token: string,
      reason: string
    ): Promise<RestHandoffResponse> {
      const updated = await requestHumanHandoff(conversationId, {
        sessionToken: token,
        reason
      });
      return {
        conversationId: updated.id,
        status: updated.state
      };
    },

    subscribeEvents(
      conversationId: string,
      onUpdate: (update: ChatRealtimeUpdate) => void
    ): () => void {
      return subscribeRealtime((event) => {
        if (event.type === 'STORE_RESET') {
          onUpdate({ reset: true });
          return;
        }
        if (event.conversationId !== conversationId) {
          return;
        }
        const update: ChatRealtimeUpdate = {};
        if (event.conversation) {
          update.status = event.conversation.state;
        }
        if (event.message) {
          update.message = toRestMessage(event.message);
        }
        if (update.status !== undefined || update.message !== undefined) {
          onUpdate(update);
        }
      });
    }
  };
}

function createRealChatApiClient(): ChatApiClient {
  return {
    mode: 'real',

    async createGuestSession(): Promise<RestGuestSessionResponse> {
      const raw = await apiFetch<Partial<RestGuestSessionResponse>>(
        '/api/v1/guest-sessions',
        { method: 'POST' }
      );
      if (
        !raw ||
        typeof raw.sessionToken !== 'string' ||
        typeof raw.conversationId !== 'string'
      ) {
        throw new ApiException(503, {
          code: 'ML_UNAVAILABLE',
          message: 'Phản hồi khởi tạo phiên từ máy chủ không đúng định dạng.',
          requestId: `req_fe_${Date.now()}`
        });
      }
      return {
        sessionId: raw.sessionId,
        sessionToken: raw.sessionToken,
        conversationId: raw.conversationId,
        status: raw.status || 'BOT_ACTIVE',
        expiresAt: raw.expiresAt
      };
    },

    async getMessages(
      conversationId: string,
      token: string,
      afterSeq: number,
      limit = 50
    ): Promise<RestMessagesPageResponse> {
      const encodedId = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestMessagesPageResponse>>(
        `/api/v1/conversations/${encodedId}/messages?afterSeq=${afterSeq}&limit=${limit}`,
        {
          method: 'GET',
          guestToken: token
        }
      );
      const messages = Array.isArray(raw?.messages) ? raw.messages : [];
      const maxSeq = messages.reduce(
        (acc, item) => (item.sequenceNo > acc ? item.sequenceNo : acc),
        afterSeq
      );
      return {
        conversationId: raw?.conversationId || conversationId,
        status: raw?.status,
        messages,
        nextSeq: typeof raw?.nextSeq === 'number' ? raw.nextSeq : maxSeq,
        hasMore: Boolean(raw?.hasMore)
      };
    },

    async sendMessage(
      conversationId: string,
      token: string,
      payload: RestSendMessageRequest
    ): Promise<RestSendMessageResponse> {
      const encodedId = encodeURIComponent(conversationId);
      return apiFetch<RestSendMessageResponse>(
        `/api/v1/conversations/${encodedId}/messages`,
        {
          method: 'POST',
          guestToken: token,
          body: payload
        }
      );
    },

    async requestHandoff(
      conversationId: string,
      token: string,
      reason: string
    ): Promise<RestHandoffResponse> {
      const encodedId = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestHandoffResponse>>(
        `/api/v1/conversations/${encodedId}/handoff`,
        {
          method: 'POST',
          guestToken: token,
          body: { reason }
        }
      );
      return {
        conversationId: raw?.conversationId || conversationId,
        status: raw?.status || 'WAITING_AGENT'
      };
    }
  };
}

export function createChatApiClient(modeOverride?: ApiMode): ChatApiClient {
  const mode = modeOverride || getApiMode();
  return mode === 'real' ? createRealChatApiClient() : createMockChatApiClient();
}

export const chatApiClient: ChatApiClient = createChatApiClient();
