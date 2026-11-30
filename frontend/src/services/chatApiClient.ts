import type {
  BotReplyKind,
  CatalogProductDto,
  ConversationState,
  MessageDto,
  PredictionDecision,
  ProductListQuery,
  RestGuestSessionResponse,
  RestHandoffResponse,
  RestMessageDto,
  RestMessagesPageResponse,
  RestSendMessageRequest,
  RestSendMessageResponse
} from '../types/contracts';
import {
  createNewGuestSession,
  getMessagesAfterSeq,
  listProducts,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from './mockBackendService';
import {
  createRealChatApiClient,
  normalizeCatalogProduct
} from './realChatApiClient';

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
  getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]>;
  subscribeEvents?(
    conversationId: string,
    onUpdate: (update: ChatRealtimeUpdate) => void
  ): () => void;
}

export function getApiMode(): ApiMode {
  const raw = (import.meta.env.VITE_API_MODE || 'mock').trim().toLowerCase();
  return raw === 'real' ? 'real' : 'mock';
}

function inferBotReplyMeta(msg: MessageDto): {
  replyKind?: BotReplyKind;
  faqTitle?: string | null;
  decision?: PredictionDecision | null;
} {
  if (msg.senderType !== 'BOT') {
    return {};
  }
  const hasProducts = msg.suggestedProducts.length > 0;
  const hasQuickReplies = msg.quickReplies.length > 0;
  const faqMatch = msg.content.match(/^\[([^\]]+)\]\s+([\s\S]+)$/);

  if (faqMatch && !hasProducts) {
    return {
      replyKind: 'FAQ',
      faqTitle: faqMatch[1].trim(),
      decision: 'AUTO_REPLY'
    };
  }
  if (hasProducts) {
    return {
      replyKind: 'PRODUCT',
      faqTitle: null,
      decision: 'AUTO_REPLY'
    };
  }
  if (hasQuickReplies) {
    return {
      replyKind: 'CLARIFY',
      faqTitle: null,
      decision: 'CLARIFY'
    };
  }
  return {
    replyKind: 'GENERAL',
    faqTitle: null,
    decision: null
  };
}

export function toRestMessage(msg: MessageDto): RestMessageDto {
  const botMeta = inferBotReplyMeta(msg);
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
    quickReplies: msg.quickReplies,
    replyKind: botMeta.replyKind,
    faqTitle: botMeta.faqTitle,
    decision: botMeta.decision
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

    async getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]> {
      const rawProducts = await listProducts(Boolean(query?.activeOnly));
      const normalized: CatalogProductDto[] = [];
      for (let i = 0; i < rawProducts.length; i += 1) {
        const item = normalizeCatalogProduct(rawProducts[i], i);
        if (item) {
          normalized.push(item);
        }
      }

      const categoryFilter = query?.category;
      const keyword = (query?.search || '').trim().toLowerCase();

      return normalized.filter((item) => {
        if (categoryFilter && categoryFilter !== 'ALL' && item.category !== categoryFilter) {
          return false;
        }
        if (keyword.length > 0) {
          const text = `${item.sku} ${item.name} ${item.material} ${item.description}`.toLowerCase();
          if (!text.includes(keyword)) {
            return false;
          }
        }
        return true;
      });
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

export function createChatApiClient(modeOverride?: ApiMode): ChatApiClient {
  const mode = modeOverride || getApiMode();
  return mode === 'real' ? createRealChatApiClient() : createMockChatApiClient();
}

export const chatApiClient: ChatApiClient = createChatApiClient();
