import { normalizeMessageMetadata } from './structuredMessage';
import type {
  ConversationState,
  ConversationSummaryDto,
  FaqDto,
  FaqSubtopic,
  FaqUpsertRequest,
  HandoffEventDto,
  MessageDto,
  ProductCategory,
  ProductDto,
  ProductUpsertRequest,
  RestMessageDto,
  StaffAuthSession,
  StaffLoginRequest,
  StaffUserDto
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { type ApiMode, getApiMode } from './chatApiClient';
import { apiFetch } from './httpClient';
import { normalizeCatalogProduct } from './realChatApiClient';
import {
  claimConversation,
  closeConversation,
  getConversationMessagesForStaff,
  getStaffConversations,
  getStaffUsers,
  listFaqs,
  listProducts,
  returnConversationToBot,
  sendStaffMessage,
  upsertFaq,
  upsertProduct
} from './mockBackendService';

export const STAFF_SESSION_STORAGE_KEY = 'ai_chat_staff_session_v1';

export interface StaffConversationDetailResponse {
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
  handoffEvents: HandoffEventDto[];
}

export interface StaffApiClient {
  readonly mode: ApiMode;
  login(payload: StaffLoginRequest): Promise<StaffAuthSession>;
  getQueue(
    session: StaffAuthSession,
    stateFilter?: ConversationState | 'ALL'
  ): Promise<ConversationSummaryDto[]>;
  getConversationDetail(
    session: StaffAuthSession,
    conversationId: string,
    fallbackSummary?: ConversationSummaryDto
  ): Promise<StaffConversationDetailResponse>;
  claimConversation(
    session: StaffAuthSession,
    conversationId: string
  ): Promise<ConversationSummaryDto>;
  sendStaffMessage(
    session: StaffAuthSession,
    conversationId: string,
    payload: { clientMessageId: string; content: string }
  ): Promise<MessageDto>;
  returnToBot(
    session: StaffAuthSession,
    conversationId: string,
    reason: string
  ): Promise<ConversationSummaryDto>;
  closeConversation(
    session: StaffAuthSession,
    conversationId: string,
    reason: string
  ): Promise<ConversationSummaryDto>;
  listProducts(session: StaffAuthSession): Promise<ProductDto[]>;
  saveProduct(
    session: StaffAuthSession,
    payload: ProductUpsertRequest
  ): Promise<ProductDto>;
  listFaqs(session: StaffAuthSession): Promise<FaqDto[]>;
  saveFaq(
    session: StaffAuthSession,
    payload: FaqUpsertRequest
  ): Promise<FaqDto>;
}

export function getStaffLoginPath(): string {
  const raw = (import.meta.env.VITE_STAFF_LOGIN_PATH || '/api/v1/auth/login').trim();
  return raw.startsWith('/') ? raw : `/${raw}`;
}

export function getDemoStaffAccounts(): StaffUserDto[] {
  return getStaffUsers();
}

export function readStoredStaffSession(): StaffAuthSession | null {
  try {
    const raw = window.sessionStorage.getItem(STAFF_SESSION_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StaffAuthSession>;
    if (
      parsed &&
      typeof parsed.token === 'string' &&
      parsed.token.length > 0 &&
      parsed.user &&
      typeof parsed.user.id === 'string' &&
      typeof parsed.user.email === 'string' &&
      (parsed.user.role === 'STAFF' || parsed.user.role === 'ADMIN')
    ) {
      return {
        token: parsed.token,
        user: parsed.user,
        expiresAt: parsed.expiresAt
      };
    }
    return null;
  } catch (_err) {
    return null;
  }
}

export function writeStoredStaffSession(session: StaffAuthSession): void {
  try {
    window.sessionStorage.setItem(STAFF_SESSION_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

export function clearStoredStaffSession(): void {
  try {
    window.sessionStorage.removeItem(STAFF_SESSION_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

export const staffSessionApi = {
  async verify(session: StaffAuthSession): Promise<StaffAuthSession> {
    const principal = await apiFetch<{ staffId: string; email: string; role: string }>('/api/v1/auth/me', { staffToken: session.token });
    if (!principal || typeof principal.staffId !== 'string' || !principal.staffId
      || typeof principal.email !== 'string' || !principal.email
      || (principal.role !== 'STAFF' && principal.role !== 'ADMIN')) throw invalidStaffResponse('phiên đăng nhập');
    return { ...session, user: { id: principal.staffId, email: principal.email, role: principal.role,
      fullName: session.user.id === principal.staffId ? session.user.fullName || principal.email : principal.email } };
  },
  async logout(session: StaffAuthSession): Promise<void> {
    const result = await apiFetch<{ loggedOut: boolean }>('/api/v1/auth/logout', { method: 'POST', staffToken: session.token, body: {} });
    if (result?.loggedOut !== true) throw invalidStaffResponse('đăng xuất');
  }
};

function unwrapArray(raw: unknown): unknown[] {
  if (Array.isArray(raw)) {
    return raw;
  }
  if (raw && typeof raw === 'object') {
    const obj = raw as Record<string, unknown>;
    const candidates = [
      obj.conversations,
      obj.items,
      obj.content,
      obj.products,
      obj.faqs,
      obj.data
    ];
    for (const c of candidates) {
      if (Array.isArray(c)) {
        return c;
      }
    }
  }
  return [];
}

function normalizeConversationSummary(raw: unknown): ConversationSummaryDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const id =
    typeof obj.id === 'string'
      ? obj.id
      : typeof obj.conversationId === 'string'
        ? obj.conversationId
        : '';
  if (id.length === 0) {
    return null;
  }
  const rawState = (obj.state ?? obj.status ?? 'BOT_ACTIVE') as ConversationState;
  const customer = obj.customer && typeof obj.customer === 'object' ? obj.customer as ConversationSummaryDto['customer'] : null;
  return {
    id,
    customer,
    customerSessionId:
      typeof obj.customerSessionId === 'string' ? obj.customerSessionId : '',
    guestDisplayName:
      customer?.fullName ? customer.fullName : typeof obj.guestDisplayName === 'string'
        ? obj.guestDisplayName
        : `Khách vãng lai #${id.slice(0, 8)}`,
    state: rawState,
    assignedStaffId:
      typeof obj.assignedStaffId === 'string' ? obj.assignedStaffId : null,
    assignedStaffName:
      typeof obj.assignedStaffName === 'string' ? obj.assignedStaffName : null,
    lastSeq:
      typeof obj.lastSeq === 'number'
        ? obj.lastSeq
        : typeof obj.lastMessageSeq === 'number'
          ? obj.lastMessageSeq
          : typeof obj.lastMessageSeq === 'string' && Number.isSafeInteger(Number(obj.lastMessageSeq))
            ? Number(obj.lastMessageSeq)
            : 0,
    lastMessagePreview:
      typeof obj.lastMessagePreview === 'string' ? obj.lastMessagePreview : '',
    lastIntent: (obj.lastIntent as ConversationSummaryDto['lastIntent']) ?? null,
    lastDecision: (obj.lastDecision as ConversationSummaryDto['lastDecision']) ?? null,
    unreadForStaff: typeof obj.unreadForStaff === 'number' ? obj.unreadForStaff : 0,
    updatedAt:
      typeof obj.updatedAt === 'string' ? obj.updatedAt
        : typeof obj.createdAt === 'string' ? obj.createdAt : new Date().toISOString()
  };
}

function invalidStaffResponse(resource: string): ApiException {
  return new ApiException(502, {
    code: 'VALIDATION_ERROR',
    message: `Phản hồi ${resource} từ máy chủ không đúng định dạng.`,
    requestId: `req_staff_${Date.now()}`
  });
}

function staffSequence(value: unknown): number {
  if (typeof value !== 'string' || !/^(0|[1-9][0-9]*)$/.test(value)) {
    return NaN;
  }
  const sequence = Number(value);
  return Number.isSafeInteger(sequence) ? sequence : NaN;
}

function restMessageToStaffMessage(msg: RestMessageDto): MessageDto {
  msg = normalizeMessageMetadata(msg);
  return {
    id: msg.messageId,
    conversationId: msg.conversationId,
    seq: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || msg.senderType,
    content: msg.content,
    createdAt: msg.createdAt,
    prediction: null,
    suggestedProducts: msg.suggestedProducts ?? [],
    quickReplies: msg.quickReplies ?? [],
    quickReplyActions: msg.quickReplyActions,
    replyKind: msg.replyKind, metadataVersion: msg.metadataVersion, resultInfo: msg.resultInfo
  };
}

function normalizeAdminProduct(raw: unknown): ProductDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const catalog = normalizeCatalogProduct(raw);
  if (catalog?.sku.startsWith('FP-')) return { ...catalog, category: catalog.category as ProductDto['category'],
    price: catalog.price ?? undefined, priceVnd: catalog.priceVnd ?? 0, stockQty: catalog.stockQty };
  const sku =
    typeof obj.sku === 'string'
      ? obj.sku
      : typeof obj.code === 'string'
        ? obj.code
        : '';
  const name = typeof obj.name === 'string' ? obj.name : '';
  if (sku.length === 0 && name.length === 0) {
    return null;
  }
  const attrs =
    obj.attributes && typeof obj.attributes === 'object' && !Array.isArray(obj.attributes)
      ? (obj.attributes as Record<string, unknown>)
      : {};
  const sizes = Array.isArray(attrs.sizes)
    ? attrs.sizes.map(String)
    : Array.isArray(obj.sizes)
      ? obj.sizes.map(String)
      : [];
  const colors = Array.isArray(attrs.colors)
    ? attrs.colors.map(String)
    : Array.isArray(obj.colors)
      ? obj.colors.map(String)
      : [];
  const priceNum = Number(obj.price ?? obj.priceVnd ?? 0);
  const stockNum = Number(obj.stockQty ?? obj.stock_qty ?? 0);
  const validCategories: readonly ProductCategory[] = [
    'ao_thun',
    'so_mi',
    'quan_jeans',
    'ao_khoac',
    'phu_kien'
  ];
  const category = validCategories.includes(obj.category as ProductCategory)
    ? (obj.category as ProductCategory)
    : 'ao_thun';

  return {
    id: typeof obj.id === 'string' ? obj.id : `prod_${sku}`,
    code: sku,
    sku,
    name,
    category,
    priceVnd: Number.isFinite(priceNum) ? priceNum : 0,
    price: Number.isFinite(priceNum) ? priceNum : 0,
    sizes,
    colors,
    material:
      typeof attrs.material === 'string'
        ? attrs.material
        : typeof obj.material === 'string'
          ? obj.material
          : '',
    attributes: {
      sizes,
      colors,
      material:
        typeof attrs.material === 'string'
          ? attrs.material
          : typeof obj.material === 'string'
            ? obj.material
            : '',
      description:
        typeof attrs.description === 'string'
          ? attrs.description
          : typeof obj.description === 'string'
            ? obj.description
            : ''
    },
    stockQty: Number.isFinite(stockNum) ? Math.floor(stockNum) : 0,
    isActive:
      typeof obj.isActive === 'boolean'
        ? obj.isActive
        : typeof obj.is_active === 'boolean'
          ? obj.is_active
          : true,
    description:
      typeof attrs.description === 'string'
        ? attrs.description
        : typeof obj.description === 'string'
          ? obj.description
          : ''
  };
}

function normalizeAdminFaq(raw: unknown): FaqDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const id = typeof obj.id === 'string' ? obj.id : '';
  const title =
    typeof obj.title === 'string'
      ? obj.title
      : typeof obj.question === 'string'
        ? obj.question
        : '';
  const answerTemplate =
    typeof obj.answerTemplate === 'string'
      ? obj.answerTemplate
      : typeof obj.answer_template === 'string'
        ? obj.answer_template
        : '';
  if (id.length === 0 && title.length === 0) {
    return null;
  }
  const rawIntent = obj.intent ?? obj.intentCode ?? obj.intent_code;
  const intent: FaqDto['intent'] =
    rawIntent === 'RETURN_POLICY' ? 'RETURN_POLICY' : 'SHIPPING_POLICY';
  const subtopic = (obj.subtopic as FaqSubtopic) || 'GENERAL';
  return {
    id: id || `faq_${Date.now()}`,
    intent,
    subtopic,
    title,
    answerTemplate,
    keywords: Array.isArray(obj.keywords) ? obj.keywords.map(String) : [],
    isActive:
      typeof obj.isActive === 'boolean'
        ? obj.isActive
        : typeof obj.is_active === 'boolean'
          ? obj.is_active
          : true,
    updatedAt:
      typeof obj.updatedAt === 'string'
        ? obj.updatedAt
        : typeof obj.updated_at === 'string'
          ? obj.updated_at
          : new Date().toISOString()
  };
}

function assertAdminRole(session: StaffAuthSession, resourceName: string): void {
  if (session.user.role !== 'ADMIN') {
    throw new ApiException(403, {
      code: 'FORBIDDEN',
      message: `Tài khoản ${session.user.fullName} (vai trò ${session.user.role}) không có quyền quản trị ${resourceName} (403 FORBIDDEN).`,
      requestId: `req_rbac_${Date.now()}`
    });
  }
}

function createMockStaffApiClient(): StaffApiClient {
  return {
    mode: 'mock',

    async login(payload: StaffLoginRequest): Promise<StaffAuthSession> {
      const email = payload.email.trim().toLowerCase();
      const password = payload.password.trim();
      if (email.length === 0 || password.length === 0) {
        throw new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Vui lòng nhập đầy đủ Email và Mật khẩu đăng nhập.',
          requestId: `req_login_${Date.now()}`
        });
      }
      const matched = getStaffUsers().find(
        (u) => u.email.toLowerCase() === email || u.id.toLowerCase() === email
      );
      if (!matched) {
        throw new ApiException(401, {
          code: 'SESSION_EXPIRED',
          message:
            'Sai thông tin đăng nhập. Tài khoản demo: khoa.staff@team4shop.vn (STAFF) hoặc trianh.admin@team4shop.vn (ADMIN).',
          requestId: `req_login_${Date.now()}`
        });
      }
      return {
        token: `mock_staff_tok_${matched.id}`,
        user: matched
      };
    },

    async getQueue(
      session: StaffAuthSession,
      stateFilter: ConversationState | 'ALL' = 'ALL'
    ): Promise<ConversationSummaryDto[]> {
      return getStaffConversations(session.user.id, stateFilter);
    },

    async getConversationDetail(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<StaffConversationDetailResponse> {
      return getConversationMessagesForStaff(conversationId, session.user.id);
    },

    async claimConversation(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<ConversationSummaryDto> {
      return claimConversation(conversationId, { staffUserId: session.user.id });
    },

    async sendStaffMessage(
      session: StaffAuthSession,
      conversationId: string,
      payload: { clientMessageId: string; content: string }
    ): Promise<MessageDto> {
      return sendStaffMessage(conversationId, {
        staffUserId: session.user.id,
        clientMessageId: payload.clientMessageId,
        content: payload.content
      });
    },

    async returnToBot(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      return returnConversationToBot(conversationId, {
        staffUserId: session.user.id,
        reason
      });
    },

    async closeConversation(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      return closeConversation(conversationId, {
        staffUserId: session.user.id,
        reason
      });
    },

    async listProducts(session: StaffAuthSession): Promise<ProductDto[]> {
      assertAdminRole(session, 'Sản phẩm');
      return listProducts(false);
    },

    async saveProduct(
      session: StaffAuthSession,
      payload: ProductUpsertRequest
    ): Promise<ProductDto> {
      assertAdminRole(session, 'Sản phẩm');
      return upsertProduct(session.user.id, payload);
    },

    async listFaqs(session: StaffAuthSession): Promise<FaqDto[]> {
      assertAdminRole(session, 'FAQ');
      return listFaqs(false);
    },

    async saveFaq(
      session: StaffAuthSession,
      payload: FaqUpsertRequest
    ): Promise<FaqDto> {
      assertAdminRole(session, 'FAQ');
      return upsertFaq(session.user.id, payload);
    }
  };
}

function createRealStaffApiClient(): StaffApiClient {
  return {
    mode: 'real',

    async login(payload: StaffLoginRequest): Promise<StaffAuthSession> {
      const email = payload.email.trim();
      const password = payload.password;
      if (email.length === 0 || password.trim().length === 0) {
        throw new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Vui lòng nhập đầy đủ Email và Mật khẩu.',
          requestId: `req_login_${Date.now()}`
        });
      }
      const raw = await apiFetch<Record<string, unknown>>(getStaffLoginPath(), {
        method: 'POST',
        body: { email, password }
      });
      const token =
        typeof raw?.token === 'string'
          ? raw.token
          : typeof raw?.accessToken === 'string'
            ? raw.accessToken
            : '';
      const rawUser =
        raw?.user && typeof raw.user === 'object'
          ? (raw.user as Record<string, unknown>)
          : raw;
      const role = rawUser?.role === 'ADMIN' ? 'ADMIN' : 'STAFF';
      if (token.length === 0) {
        throw new ApiException(401, {
          code: 'SESSION_EXPIRED',
          message: 'Phản hồi đăng nhập từ máy chủ không chứa token hợp lệ.',
          requestId: `req_login_${Date.now()}`
        });
      }
      return {
        token,
        expiresAt: typeof raw?.expiresAt === 'string' ? raw.expiresAt : undefined,
        user: {
          id:
            typeof rawUser?.id === 'string'
              ? rawUser.id
              : typeof rawUser?.staffUserId === 'string'
                ? rawUser.staffUserId
                : typeof rawUser?.staffId === 'string' ? rawUser.staffId : email,
          fullName:
            typeof rawUser?.fullName === 'string'
              ? rawUser.fullName
              : typeof rawUser?.name === 'string'
                ? rawUser.name
                : email,
          email: typeof rawUser?.email === 'string' ? rawUser.email : email,
          role
        }
      };
    },

    async getQueue(
      session: StaffAuthSession,
      _stateFilter: ConversationState | 'ALL' = 'ALL'
    ): Promise<ConversationSummaryDto[]> {
      const list = new Map<string, ConversationSummaryDto>();
      // Backend bounds page to 0..999. Preserve its FIFO order and deduplicate page shifts.
      for (let page = 0; page <= 999; page += 1) {
        const raw = await apiFetch<{ conversations?: unknown[]; page: number; pageSize: number; hasMore: boolean } | null>(
          `/api/v1/staff/queue?page=${page}&pageSize=50`, { method: 'GET', staffToken: session.token }
        );
        if (!Array.isArray(raw?.conversations) || raw.page !== page || raw.pageSize !== 50
          || typeof raw.hasMore !== 'boolean' || raw.conversations.length > 50) {
          throw invalidStaffResponse('hàng chờ');
        }
        const previousSize = list.size;
        for (const item of raw.conversations) {
          const normalized = normalizeConversationSummary(item);
          if (!normalized || !item || typeof item !== 'object'
            || !('status' in item) || item.status !== 'WAITING_AGENT'
            || !('createdAt' in item) || typeof item.createdAt !== 'string') {
            throw invalidStaffResponse('hàng chờ');
          }
          list.set(normalized.id, normalized);
        }
        if (!raw.hasMore) return [...list.values()];
        if (list.size === previousSize) throw invalidStaffResponse('phân trang hàng chờ');
      }
      throw invalidStaffResponse('phân trang hàng chờ');
    },

    async getConversationDetail(
      session: StaffAuthSession,
      conversationId: string,
      fallbackSummary?: ConversationSummaryDto
    ): Promise<StaffConversationDetailResponse> {
      if (!fallbackSummary || fallbackSummary.id !== conversationId) throw invalidStaffResponse('hội thoại');
      const messages = new Map<string, MessageDto>();
      let afterSeq = 0;
      for (let page = 0; page < 20; page += 1) {
        const raw = await apiFetch<{ messages: RestMessageDto[]; nextSeq: string; hasMore: boolean; status: string; customer?: ConversationSummaryDto['customer'] }>(
          `/api/v1/staff/conversations/${encodeURIComponent(conversationId)}/messages?afterSeq=${afterSeq}&pageSize=100`,
          { method: 'GET', staffToken: session.token }
        );
        if (!Array.isArray(raw?.messages) || raw.status !== 'AGENT_ACTIVE'
          || !Number.isFinite(staffSequence(raw.nextSeq)) || typeof raw.hasMore !== 'boolean') {
          throw invalidStaffResponse('lịch sử');
        }
        for (const message of raw.messages) {
          const sequenceNo = staffSequence(message.sequenceNo);
          if (message.conversationId !== conversationId || typeof message.messageId !== 'string'
            || typeof message.content !== 'string' || !Number.isFinite(sequenceNo) || sequenceNo < 1) {
            throw invalidStaffResponse('lịch sử');
          }
          const name = raw.customer ? `${raw.customer.fullName} (@${raw.customer.username})` : `Khách vãng lai #${conversationId.slice(0, 8)}`;
          messages.set(message.messageId, restMessageToStaffMessage({ ...message, sequenceNo,
            senderName: message.senderType === 'CUSTOMER' ? name : message.senderName }));
        }
        const next = staffSequence(raw.nextSeq);
        if (!raw.hasMore) return {
          conversation: { ...fallbackSummary, state: 'AGENT_ACTIVE', lastSeq: Math.max(fallbackSummary.lastSeq, next),
            customer: raw.customer ?? null,
            guestDisplayName: raw.customer?.fullName ?? `Khách vãng lai #${conversationId.slice(0, 8)}` },
          messages: [...messages.values()].sort((a, b) => a.seq - b.seq), handoffEvents: []
        };
        if (next <= afterSeq) throw invalidStaffResponse('phân trang lịch sử');
        afterSeq = next;
      }
      throw invalidStaffResponse('phân trang lịch sử');
    },

    async claimConversation(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<Record<string, unknown> | null>(
        `/api/v1/staff/conversations/${encoded}/claim`,
        {
          method: 'POST',
          staffToken: session.token
        }
      );
      if (!raw || raw.conversationId !== conversationId || raw.status !== 'AGENT_ACTIVE'
        || raw.assignedToMe !== true || typeof raw.assignedStaffId !== 'string' || !raw.assignedStaffId
        || !Number.isFinite(staffSequence(raw.lastMessageSeq))
        || typeof raw.createdAt !== 'string' || typeof raw.updatedAt !== 'string') {
        throw invalidStaffResponse('tiếp nhận hội thoại');
      }
      return { ...normalizeConversationSummary(raw)!, assignedStaffName: session.user.fullName };
    },

    async sendStaffMessage(
      session: StaffAuthSession,
      conversationId: string,
      payload: { clientMessageId: string; content: string }
    ): Promise<MessageDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<RestMessageDto>(
        `/api/v1/staff/conversations/${encoded}/messages`,
        {
          method: 'POST',
          staffToken: session.token,
          body: payload
        }
      );
      const sequenceNo = staffSequence(raw?.sequenceNo);
      if (!raw || typeof raw.messageId !== 'string' || !raw.messageId
        || raw.conversationId !== conversationId || raw.clientMessageId !== payload.clientMessageId
        || raw.senderType !== 'STAFF' || raw.content !== payload.content
        || typeof raw.createdAt !== 'string' || !Number.isFinite(sequenceNo) || sequenceNo < 1) {
        throw invalidStaffResponse('gửi phản hồi');
      }
      return restMessageToStaffMessage({ ...raw, sequenceNo, senderName: session.user.fullName });
    },

    async returnToBot(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<unknown>(
        `/api/v1/staff/conversations/${encoded}/return-to-bot`,
        {
          method: 'POST',
          staffToken: session.token,
          body: { reason }
        }
      );
      return (
        normalizeConversationSummary(raw) || {
          id: conversationId,
          customerSessionId: '',
          guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
          state: 'BOT_ACTIVE',
          assignedStaffId: null,
          assignedStaffName: null,
          lastSeq: 0,
          lastMessagePreview: '',
          lastIntent: null,
          lastDecision: null,
          unreadForStaff: 0,
          updatedAt: new Date().toISOString()
        }
      );
    },

    async closeConversation(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<unknown>(
        `/api/v1/staff/conversations/${encoded}/close`,
        {
          method: 'POST',
          staffToken: session.token,
          body: { reason }
        }
      );
      return (
        normalizeConversationSummary(raw) || {
          id: conversationId,
          customerSessionId: '',
          guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
          state: 'CLOSED',
          assignedStaffId: session.user.id,
          assignedStaffName: session.user.fullName,
          lastSeq: 0,
          lastMessagePreview: '',
          lastIntent: null,
          lastDecision: null,
          unreadForStaff: 0,
          updatedAt: new Date().toISOString()
        }
      );
    },

    async listProducts(session: StaffAuthSession): Promise<ProductDto[]> {
      const raw = await apiFetch<unknown>('/api/v1/products', {
        method: 'GET',
        staffToken: session.token
      });
      const result: ProductDto[] = [];
      for (const item of unwrapArray(raw)) {
        const normalized = normalizeAdminProduct(item);
        if (normalized) {
          result.push(normalized);
        }
      }
      return result;
    },

    async saveProduct(
      session: StaffAuthSession,
      payload: ProductUpsertRequest
    ): Promise<ProductDto> {
      const isEdit = Boolean(payload.id && payload.id.trim().length > 0);
      const path = isEdit
        ? `/api/v1/admin/products/${encodeURIComponent(payload.id as string)}`
        : '/api/v1/admin/products';
      const body = {
        ...(isEdit ? {} : { sku: payload.code.trim().toUpperCase().replace(/^P(\d{3})$/, 'FP-$1') }),
        name: payload.name.trim(),
        category: payload.category === 'so_mi' ? 'ao_so_mi' : payload.category,
        price: payload.priceVnd.toFixed(2),
        stockQty: payload.stockQty,
        isActive: payload.isActive,
        attributes: {
          sizes: payload.sizes,
          colors: payload.colors,
          material: payload.material,
          description: payload.description
        }
      };
      const raw = await apiFetch<unknown>(path, {
        method: isEdit ? 'PATCH' : 'POST',
        staffToken: session.token,
        body
      });
      return (
        normalizeAdminProduct(raw) || {
          id: payload.id || `prod_${payload.code}`,
          code: payload.code,
          sku: payload.code,
          name: payload.name,
          category: payload.category,
          priceVnd: payload.priceVnd,
          price: payload.priceVnd,
          sizes: payload.sizes,
          colors: payload.colors,
          material: payload.material,
          stockQty: payload.stockQty,
          isActive: payload.isActive,
          description: payload.description
        }
      );
    },

    async listFaqs(session: StaffAuthSession): Promise<FaqDto[]> {
      const raw = await apiFetch<unknown>('/api/v1/admin/faqs', {
        method: 'GET',
        staffToken: session.token
      });
      const result: FaqDto[] = [];
      for (const item of unwrapArray(raw)) {
        const normalized = normalizeAdminFaq(item);
        if (normalized) {
          result.push(normalized);
        }
      }
      return result;
    },

    async saveFaq(
      session: StaffAuthSession,
      payload: FaqUpsertRequest
    ): Promise<FaqDto> {
      const isEdit = Boolean(payload.id && payload.id.trim().length > 0);
      const path = isEdit
        ? `/api/v1/admin/faqs/${encodeURIComponent(payload.id as string)}`
        : '/api/v1/admin/faqs';
      const body = {
        intentCode: payload.intent,
        subtopic: payload.subtopic,
        question: payload.title.trim(),
        answerTemplate: payload.answerTemplate.trim(),
        isActive: payload.isActive
      };
      const raw = await apiFetch<unknown>(path, {
        method: isEdit ? 'PATCH' : 'POST',
        staffToken: session.token,
        body
      });
      return (
        normalizeAdminFaq(raw) || {
          id: payload.id || `faq_${Date.now()}`,
          intent: payload.intent,
          subtopic: payload.subtopic,
          title: payload.title,
          answerTemplate: payload.answerTemplate,
          keywords: payload.keywords,
          isActive: payload.isActive,
          updatedAt: new Date().toISOString()
        }
      );
    }
  };
}

export function createStaffApiClient(modeOverride?: ApiMode): StaffApiClient {
  const mode = modeOverride || getApiMode();
  return mode === 'real' ? createRealStaffApiClient() : createMockStaffApiClient();
}

export const staffApiClient: StaffApiClient = createStaffApiClient();
