import type {
  ApiErrorCode,
  ApiErrorResponse,
  BackfillMessagesResponse,
  ClaimConversationRequest,
  CloseConversationRequest,
  ConversationState,
  ConversationSummaryDto,
  CreateOrderRequest,
  CustomerSessionDto,
  ExtractedSlotsDto,
  FaqDto,
  FaqSubtopic,
  FaqUpsertRequest,
  GuestSessionInitResponse,
  HandoffEventDto,
  HandoffRequestPayload,
  IntentLabel,
  IntentPredictionDto,
  MessageDto,
  MockNetworkFaultConfig,
  OrderDto,
  OrderItemDto,
  OrderStatus,
  PredictionDecision,
  ProductCategory,
  ProductDto,
  ProductUpsertRequest,
  RealtimeEventEnvelope,
  ReturnToBotRequest,
  SendMessageRequest,
  SendMessageResponse,
  StaffReplyRequest,
  StaffUserDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  INITIAL_FAQS,
  INITIAL_PRODUCTS,
  INITIAL_STAFF_USERS,
  createInitialConversations,
  createInitialHandoffEvents,
  createInitialMessages,
  createInitialOrders
} from '../mocks/seedData';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MOCK_DB_STORAGE_KEY = 'ai_team4_mock_db_v2';
const QA_TELEMETRY_STORAGE_KEY = 'ai_team4_qa_telemetry_v1';
const QA_ACTION_STORAGE_KEY = 'ai_team4_qa_action_v1';
const SYNC_CHANNEL_NAME = 'ai_team4_mock_sync_v1';
const TAB_ID = `tab_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;

export interface WidgetQaTelemetry {
  hasLastAttempt: boolean;
  lastWidgetError: ApiErrorResponse | null;
}

export interface CrossTabQaAction {
  id: number;
  type: 'REPLAY' | 'CONFLICT';
}

interface MockDbSnapshot {
  sequenceCounter: number;
  productsStore: ProductDto[];
  faqsStore: FaqDto[];
  staffUsersStore: StaffUserDto[];
  conversationsStore: Record<string, ConversationSummaryDto>;
  messagesStore: Record<string, MessageDto[]>;
  handoffEventsStore: Record<string, HandoffEventDto[]>;
  sessionsStore: Record<string, CustomerSessionDto>;
  idempotencyStore: Record<string, IdempotencyRecord>;
  ordersStore: OrderDto[];
  faultConfig: MockNetworkFaultConfig;
}

type SyncPacket =
  | { kind: 'REALTIME'; senderTabId: string; envelope: RealtimeEventEnvelope }
  | { kind: 'STATE_SYNC'; senderTabId: string }
  | { kind: 'QA_ACTION'; senderTabId: string; action: CrossTabQaAction }
  | { kind: 'QA_TELEMETRY'; senderTabId: string; telemetry: WidgetQaTelemetry };

interface IdempotencyRecord {
  normalizedContent: string;
  sendResponse?: SendMessageResponse;
  staffMessage?: MessageDto;
}

let sequenceCounter = 100;
let productsStore: ProductDto[] = INITIAL_PRODUCTS.map((item) =>
  Object.assign({}, item, {
    sizes: item.sizes.slice(),
    colors: item.colors.slice()
  })
);
let faqsStore: FaqDto[] = INITIAL_FAQS.map((item) =>
  Object.assign({}, item, {
    keywords: item.keywords.slice()
  })
);
let staffUsersStore: StaffUserDto[] = INITIAL_STAFF_USERS.map((item) =>
  Object.assign({}, item)
);
let conversationsStore: Record<string, ConversationSummaryDto> = {};
let messagesStore: Record<string, MessageDto[]> = {};
let handoffEventsStore: Record<string, HandoffEventDto[]> = {};
let sessionsStore: Record<string, CustomerSessionDto> = {};
let idempotencyStore: Record<string, IdempotencyRecord> = {};
let ordersStore: OrderDto[] = [];
const pendingBotTimers: Record<string, ReturnType<typeof setTimeout>> = {};
const realtimeListeners = new Set<(event: RealtimeEventEnvelope) => void>();
const qaActionListeners = new Set<(action: CrossTabQaAction) => void>();
const qaTelemetryListeners = new Set<(telemetry: WidgetQaTelemetry) => void>();
const stateSyncListeners = new Set<() => void>();

const syncChannel: BroadcastChannel | null =
  typeof BroadcastChannel !== 'undefined'
    ? new BroadcastChannel(SYNC_CHANNEL_NAME)
    : null;

let faultConfig: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 250
};

function nextId(prefix: string): string {
  sequenceCounter += 1;
  return `${prefix}_${Date.now()}_${sequenceCounter}`;
}

function nowIso(): string {
  return new Date().toISOString();
}

export function generateClientMessageId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  const rand = Math.floor(Math.random() * 1000000).toString(36);
  return `cli_${Date.now()}_${rand}`;
}

function cloneProduct(p: ProductDto): ProductDto {
  return Object.assign({}, p, {
    sizes: p.sizes.slice(),
    colors: p.colors.slice(),
    variants: p.variants ? p.variants.map((v) => Object.assign({}, v)) : undefined,
    aliases: p.aliases ? p.aliases.slice() : undefined,
    specifications: p.specifications ? Object.assign({}, p.specifications) : undefined
  });
}

function cloneOrder(o: OrderDto): OrderDto {
  return Object.assign({}, o, {
    items: o.items.map((item) => Object.assign({}, item))
  });
}

function cloneFaq(f: FaqDto): FaqDto {
  return Object.assign({}, f, {
    keywords: f.keywords.slice()
  });
}

function cloneConversation(c: ConversationSummaryDto): ConversationSummaryDto {
  return Object.assign({}, c);
}

function cloneMessage(m: MessageDto): MessageDto {
  return Object.assign({}, m, {
    prediction: m.prediction
      ? Object.assign({}, m.prediction, {
          extractedSlots: Object.assign({}, m.prediction.extractedSlots)
        })
      : null,
    suggestedProducts: m.suggestedProducts.map(cloneProduct),
    quickReplies: m.quickReplies.slice()
  });
}

function cloneHandoffEvent(e: HandoffEventDto): HandoffEventDto {
  return Object.assign({}, e);
}

function initializeSeedDataIntoMemory(): void {
  productsStore = INITIAL_PRODUCTS.map(cloneProduct);
  faqsStore = INITIAL_FAQS.map(cloneFaq);
  staffUsersStore = INITIAL_STAFF_USERS.map((item) => Object.assign({}, item));
  conversationsStore = {};
  const seededConversations = createInitialConversations();
  for (const conv of seededConversations) {
    conversationsStore[conv.id] = cloneConversation(conv);
  }
  const seededMessages = createInitialMessages();
  messagesStore = {};
  for (const convId of Object.keys(seededMessages)) {
    messagesStore[convId] = seededMessages[convId].map(cloneMessage);
  }
  const seededEvents = createInitialHandoffEvents();
  handoffEventsStore = {};
  for (const convId of Object.keys(seededEvents)) {
    handoffEventsStore[convId] = seededEvents[convId].map(cloneHandoffEvent);
  }
  sessionsStore = {};
  idempotencyStore = {};
  ordersStore = createInitialOrders().map(cloneOrder);
}

function persistMockState(): void {
  if (typeof window === 'undefined' || !window.localStorage) {
    return;
  }
  try {
    const snapshot: MockDbSnapshot = {
      sequenceCounter,
      productsStore,
      faqsStore,
      staffUsersStore,
      conversationsStore,
      messagesStore,
      handoffEventsStore,
      sessionsStore,
      idempotencyStore,
      ordersStore,
      faultConfig
    };
    window.localStorage.setItem(MOCK_DB_STORAGE_KEY, JSON.stringify(snapshot));
  } catch (_err) {
    // shortcut: ignore quota/private-mode storage errors, cross-tab sync degrades to single-tab memory
  }
}

export function hydrateMockStateFromStorage(): boolean {
  if (typeof window === 'undefined' || !window.localStorage) {
    return false;
  }
  try {
    const raw = window.localStorage.getItem(MOCK_DB_STORAGE_KEY);
    if (!raw) {
      return false;
    }
    const parsed = JSON.parse(raw) as Partial<MockDbSnapshot>;
    if (typeof parsed.sequenceCounter === 'number') {
      sequenceCounter = parsed.sequenceCounter;
    }
    if (Array.isArray(parsed.productsStore)) {
      productsStore = parsed.productsStore;
    }
    if (Array.isArray(parsed.faqsStore)) {
      faqsStore = parsed.faqsStore;
    }
    if (Array.isArray(parsed.staffUsersStore)) {
      staffUsersStore = parsed.staffUsersStore;
    }
    if (parsed.conversationsStore && typeof parsed.conversationsStore === 'object') {
      conversationsStore = parsed.conversationsStore;
    }
    if (parsed.messagesStore && typeof parsed.messagesStore === 'object') {
      messagesStore = parsed.messagesStore;
    }
    if (parsed.handoffEventsStore && typeof parsed.handoffEventsStore === 'object') {
      handoffEventsStore = parsed.handoffEventsStore;
    }
    if (parsed.sessionsStore && typeof parsed.sessionsStore === 'object') {
      sessionsStore = parsed.sessionsStore;
    }
    if (parsed.idempotencyStore && typeof parsed.idempotencyStore === 'object') {
      idempotencyStore = parsed.idempotencyStore;
    }
    if (Array.isArray(parsed.ordersStore)) {
      ordersStore = parsed.ordersStore;
    }
    if (parsed.faultConfig && typeof parsed.faultConfig === 'object') {
      faultConfig = Object.assign({}, faultConfig, parsed.faultConfig);
    }
    return true;
  } catch (_err) {
    return false;
  }
}

function postSyncPacket(packet: SyncPacket): void {
  if (syncChannel) {
    try {
      syncChannel.postMessage(packet);
    } catch (_err) {
      // Ignore closed channel
    }
  }
}

function handleIncomingSyncPacket(packet: SyncPacket): void {
  if (!packet || packet.senderTabId === TAB_ID) {
    return;
  }
  if (packet.kind === 'REALTIME') {
    hydrateMockStateFromStorage();
    realtimeListeners.forEach((listener) => listener(packet.envelope));
    stateSyncListeners.forEach((listener) => listener());
  } else if (packet.kind === 'STATE_SYNC') {
    hydrateMockStateFromStorage();
    stateSyncListeners.forEach((listener) => listener());
  } else if (packet.kind === 'QA_ACTION') {
    qaActionListeners.forEach((listener) => listener(packet.action));
  } else if (packet.kind === 'QA_TELEMETRY') {
    qaTelemetryListeners.forEach((listener) => listener(packet.telemetry));
  }
}

if (syncChannel) {
  syncChannel.onmessage = (event: MessageEvent<SyncPacket>) => {
    handleIncomingSyncPacket(event.data);
  };
}

if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event: StorageEvent) => {
    if (event.key === MOCK_DB_STORAGE_KEY && event.newValue) {
      hydrateMockStateFromStorage();
      stateSyncListeners.forEach((listener) => listener());
    } else if (event.key === QA_TELEMETRY_STORAGE_KEY && event.newValue) {
      try {
        const telemetry = JSON.parse(event.newValue) as WidgetQaTelemetry;
        qaTelemetryListeners.forEach((listener) => listener(telemetry));
      } catch (_err) {
        // ignore malformed telemetry
      }
    } else if (event.key === QA_ACTION_STORAGE_KEY && event.newValue) {
      try {
        const action = JSON.parse(event.newValue) as CrossTabQaAction;
        qaActionListeners.forEach((listener) => listener(action));
      } catch (_err) {
        // ignore malformed action
      }
    }
  });
}

initializeSeedDataIntoMemory();
hydrateMockStateFromStorage();

function buildError(
  httpStatus: number,
  code: ApiErrorCode,
  message: string,
  details?: Record<string, string | number | boolean>
): MockApiException {
  const payload: ApiErrorResponse = {
    code,
    message,
    requestId: nextId('req'),
    details
  };
  return new MockApiException(httpStatus, payload);
}

function emitRealtime(
  type: RealtimeEventEnvelope['type'],
  conversationId: string,
  conversation: ConversationSummaryDto | null,
  message: MessageDto | null
): void {
  persistMockState();
  const envelope: RealtimeEventEnvelope = {
    type,
    conversationId,
    conversation: conversation ? cloneConversation(conversation) : null,
    message: message ? cloneMessage(message) : null,
    timestamp: nowIso()
  };
  realtimeListeners.forEach((listener) => {
    listener(envelope);
  });
  postSyncPacket({ kind: 'REALTIME', senderTabId: TAB_ID, envelope });
}

async function delayWithLatency(): Promise<void> {
  const ms = Math.max(0, faultConfig.artificialLatencyMs);
  if (ms === 0) {
    return;
  }
  await new Promise<void>((resolve) => {
    setTimeout(resolve, ms);
  });
}

function cancelPendingBotTimer(conversationId: string): void {
  const existingTimer = pendingBotTimers[conversationId];
  if (existingTimer !== undefined) {
    clearTimeout(existingTimer);
    delete pendingBotTimers[conversationId];
  }
}

function readGuestStorage(): CustomerSessionDto | null {
  try {
    const raw = window.sessionStorage.getItem(GUEST_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as CustomerSessionDto;
    if (
      parsed &&
      typeof parsed.sessionId === 'string' &&
      typeof parsed.sessionToken === 'string' &&
      typeof parsed.conversationId === 'string'
    ) {
      return parsed;
    }
    return null;
  } catch (_err) {
    return null;
  }
}

function writeGuestStorage(session: CustomerSessionDto): void {
  try {
    window.sessionStorage.setItem(GUEST_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

function clearGuestStorage(): void {
  try {
    window.sessionStorage.removeItem(GUEST_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

export function subscribeRealtime(
  listener: (event: RealtimeEventEnvelope) => void
): () => void {
  realtimeListeners.add(listener);
  return () => {
    realtimeListeners.delete(listener);
  };
}

export function subscribeCrossTabStateSync(listener: () => void): () => void {
  stateSyncListeners.add(listener);
  return () => {
    stateSyncListeners.delete(listener);
  };
}

export function broadcastQaAction(type: 'REPLAY' | 'CONFLICT'): void {
  const action: CrossTabQaAction = { id: Date.now() + Math.floor(Math.random() * 1000), type };
  try {
    window.localStorage?.setItem(QA_ACTION_STORAGE_KEY, JSON.stringify(action));
  } catch (_err) {
    // ignore storage errors
  }
  postSyncPacket({ kind: 'QA_ACTION', senderTabId: TAB_ID, action });
}

export function subscribeQaActions(
  listener: (action: CrossTabQaAction) => void
): () => void {
  qaActionListeners.add(listener);
  return () => {
    qaActionListeners.delete(listener);
  };
}

export function readWidgetQaTelemetry(): WidgetQaTelemetry {
  try {
    const raw = window.localStorage?.getItem(QA_TELEMETRY_STORAGE_KEY);
    if (!raw) {
      return { hasLastAttempt: false, lastWidgetError: null };
    }
    const parsed = JSON.parse(raw) as Partial<WidgetQaTelemetry>;
    return {
      hasLastAttempt: Boolean(parsed.hasLastAttempt),
      lastWidgetError: parsed.lastWidgetError ?? null
    };
  } catch (_err) {
    return { hasLastAttempt: false, lastWidgetError: null };
  }
}

export function publishWidgetQaTelemetry(telemetry: WidgetQaTelemetry): void {
  try {
    window.localStorage?.setItem(QA_TELEMETRY_STORAGE_KEY, JSON.stringify(telemetry));
  } catch (_err) {
    // ignore storage errors
  }
  postSyncPacket({ kind: 'QA_TELEMETRY', senderTabId: TAB_ID, telemetry });
}

export function subscribeWidgetQaTelemetry(
  listener: (telemetry: WidgetQaTelemetry) => void
): () => void {
  qaTelemetryListeners.add(listener);
  return () => {
    qaTelemetryListeners.delete(listener);
  };
}

export function getFaultConfig(): MockNetworkFaultConfig {
  return Object.assign({}, faultConfig);
}

export function updateFaultConfig(
  patch: Partial<MockNetworkFaultConfig>
): MockNetworkFaultConfig {
  faultConfig = Object.assign({}, faultConfig, patch);
  emitRealtime('FAULT_CONFIG_UPDATED', 'system', null, null);
  return Object.assign({}, faultConfig);
}

export function resetAllMockData(): void {
  for (const convId of Object.keys(pendingBotTimers)) {
    cancelPendingBotTimer(convId);
  }
  initializeSeedDataIntoMemory();
  faultConfig = {
    simulateWsDisconnected: false,
    simulateMlOutage: false,
    simulateSessionExpired: false,
    simulateRateLimited: false,
    artificialLatencyMs: 250
  };
  clearGuestStorage();
  publishWidgetQaTelemetry({ hasLastAttempt: false, lastWidgetError: null });
  emitRealtime('STORE_RESET', 'system', null, null);
  emitRealtime('FAULT_CONFIG_UPDATED', 'system', null, null);
}

export async function createNewGuestSession(): Promise<GuestSessionInitResponse> {
  await delayWithLatency();
  const sessionNum = sequenceCounter + 1;
  const sessionId = nextId('sess');
  const conversationId = nextId('conv');
  const token = `tok_${Date.now()}_${Math.floor(Math.random() * 1000000).toString(36)}`;
  const guestDisplayName = `Khách hàng #${sessionNum}`;
  const createdAt = nowIso();

  const session: CustomerSessionDto = {
    sessionId,
    sessionToken: token,
    conversationId,
    guestDisplayName,
    createdAt
  };
  sessionsStore[sessionId] = session;

  const welcomeMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: 1,
    clientMessageId: null,
    senderType: 'BOT',
    senderName: 'Trợ lý AI Team 4',
    content:
      'Xin chào! Mình là Trợ lý AI của Shop. Bạn muốn tìm sản phẩm theo giá/màu/size hay hỏi chính sách giao hàng, đổi trả?',
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: [
      'Tìm áo thun đen size L dưới 300k',
      'Chính sách giao hàng bên shop thế nào?',
      'Điều kiện đổi trả hàng',
      'Gặp nhân viên tư vấn'
    ]
  };

  const conversation: ConversationSummaryDto = {
    id: conversationId,
    customerSessionId: sessionId,
    guestDisplayName,
    state: 'BOT_ACTIVE',
    assignedStaffId: null,
    assignedStaffName: null,
    lastSeq: 1,
    lastMessagePreview: welcomeMsg.content,
    lastIntent: null,
    lastDecision: null,
    unreadForStaff: 0,
    updatedAt: createdAt
  };

  conversationsStore[conversationId] = conversation;
  messagesStore[conversationId] = [welcomeMsg];
  handoffEventsStore[conversationId] = [];
  writeGuestStorage(session);

  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return {
    session: Object.assign({}, session),
    conversation: cloneConversation(conversation),
    messages: [cloneMessage(welcomeMsg)]
  };
}

export async function initOrRestoreGuestSession(): Promise<GuestSessionInitResponse> {
  const saved = readGuestStorage();
  if (saved) {
    const conv = conversationsStore[saved.conversationId];
    const sess = sessionsStore[saved.sessionId];
    if (conv && sess && sess.sessionToken === saved.sessionToken) {
      await delayWithLatency();
      const sortedMsgs = (messagesStore[conv.id] || [])
        .slice()
        .sort((a, b) => a.seq - b.seq)
        .map(cloneMessage);
      return {
        session: Object.assign({}, sess),
        conversation: cloneConversation(conv),
        messages: sortedMsgs
      };
    }
  }
  return createNewGuestSession();
}

function verifyCustomerConversationAccess(
  conversationId: string,
  sessionToken: string
): ConversationSummaryDto {
  if (faultConfig.simulateSessionExpired) {
    throw buildError(
      401,
      'SESSION_EXPIRED',
      'Phiên làm việc của khách hàng đã hết hạn (401 SESSION_EXPIRED).'
    );
  }
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(
      404,
      'NOT_FOUND',
      `Không tìm thấy cuộc hội thoại ${conversationId}.`
    );
  }
  const ownerSession = sessionsStore[conversation.customerSessionId];
  if (!ownerSession || ownerSession.sessionToken !== sessionToken) {
    throw buildError(
      403,
      'FORBIDDEN',
      'Token phiên khách hàng không hợp lệ cho cuộc hội thoại này.'
    );
  }
  return conversation;
}

export async function getMessagesAfterSeq(
  conversationId: string,
  sessionToken: string,
  afterSeq: number,
  limit?: number
): Promise<BackfillMessagesResponse> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(conversationId, sessionToken);
  const allMsgs = messagesStore[conversationId] || [];
  const allMissed = allMsgs
    .filter((m) => m.seq > afterSeq)
    .sort((a, b) => a.seq - b.seq);

  const hasLimit = typeof limit === 'number' && limit > 0;
  const pageRaw = hasLimit ? allMissed.slice(0, limit) : allMissed;
  const missed = pageRaw.map(cloneMessage);
  const nextSeq = missed.length > 0 ? missed[missed.length - 1].seq : afterSeq;
  const hasMore = hasLimit && allMissed.length > limit;

  return {
    conversation: cloneConversation(conversation),
    missedMessages: missed,
    latestSeq: conversation.lastSeq,
    nextSeq,
    hasMore
  };
}

function parseVietnamesePriceVnd(lowerText: string): number | null {
  const trMatch = lowerText.match(/(\d+(?:[.,]\d+)?)\s*(tr|trieu|triệu)/i);
  if (trMatch) {
    const num = Number(trMatch[1].replace(',', '.'));
    if (Number.isFinite(num) && num > 0) {
      return Math.round(num * 1000000);
    }
  }
  const kMatch = lowerText.match(/(\d+(?:[.,]\d+)?)\s*(k|nghin|ngan|ngàn|nghìn)/i);
  if (kMatch) {
    const num = Number(kMatch[1].replace(',', '.'));
    if (Number.isFinite(num) && num > 0) {
      return Math.round(num * 1000);
    }
  }
  const fullMatch = lowerText.match(/(\d{1,3}(?:[.,]\d{3})+|\d{5,8})\s*(đ|d|vnd|vnđ)?/i);
  if (fullMatch) {
    const digitsOnly = fullMatch[1].replace(/[.,]/g, '');
    const num = Number(digitsOnly);
    if (Number.isFinite(num) && num >= 10000) {
      return num;
    }
  }
  return null;
}

export function extractSlotsFromText(text: string): ExtractedSlotsDto {
  const lower = text.toLowerCase();
  const tokens = lower.split(/[\s,.;!?/()]+/).filter((t) => t.length > 0);

  let productCode: string | null = null;
  const codeMatch = text.match(/\b(p\d{3}|sp\d{3})\b/i);
  if (codeMatch) {
    productCode = codeMatch[1].toUpperCase();
  }
  if (!productCode) {
    const matchedByAlias = productsStore.find(
      (p) =>
        p.isActive &&
        (lower.includes(p.name.toLowerCase()) ||
          (p.aliases ?? []).some((alias) => lower.includes(alias.toLowerCase())))
    );
    if (matchedByAlias) {
      productCode = matchedByAlias.code.toUpperCase();
    }
  }

  let category: ProductCategory | null = null;
  if (lower.includes('áo polo') || lower.includes('polo')) {
    category = 'ao_polo';
  } else if (lower.includes('hoodie') || lower.includes('áo nỉ')) {
    category = 'hoodie';
  } else if (lower.includes('áo thun') || lower.includes('áo phông') || lower.includes('thun')) {
    category = 'ao_thun';
  } else if (lower.includes('sơ mi') || lower.includes('so mi')) {
    category = 'so_mi';
  } else if (lower.includes('jeans') || lower.includes('jean')) {
    category = 'quan_jeans';
  } else if (lower.includes('kaki')) {
    category = 'quan_kaki';
  } else if (lower.includes('short') || lower.includes('quần đùi')) {
    category = 'quan_short';
  } else if (lower.includes('váy') || lower.includes('chân váy')) {
    category = 'vay';
  } else if (lower.includes('thể thao') || lower.includes('tập gym') || lower.includes('chạy bộ')) {
    category = 'do_the_thao';
  } else if (lower.includes('áo khoác') || lower.includes('khoác')) {
    category = 'ao_khoac';
  } else if (
    lower.includes('nón') ||
    lower.includes('mũ') ||
    lower.includes('túi') ||
    lower.includes('phụ kiện')
  ) {
    category = 'phu_kien';
  }

  const maxPriceVnd = parseVietnamesePriceVnd(lower);

  const validSizes = ['xs', 's', 'm', 'l', 'xl', 'xxl', '28', '29', '30', '31', '32', '34', 'freesize'];
  let size: string | null = null;
  for (const tok of tokens) {
    if (validSizes.includes(tok)) {
      size = tok.toUpperCase();
      break;
    }
  }

  let color: string | null = null;
  const multiWordColors = ['xanh navy', 'xanh dương', 'xanh da trời', 'xanh rêu', 'hồng nhạt', 'be kẻ nâu', 'kẻ tím', 'đỏ đô'];
  for (const mColor of multiWordColors) {
    if (lower.includes(mColor)) {
      color = mColor;
      break;
    }
  }
  if (!color) {
    const singleWordColors = ['đen', 'trắng', 'xám', 'be', 'nâu', 'xanh', 'vàng', 'đỏ', 'hồng', 'tím'];
    for (const tok of tokens) {
      if (singleWordColors.includes(tok)) {
        color = tok;
        break;
      }
    }
  }

  return {
    category,
    maxPriceVnd,
    size,
    color,
    productCode
  };
}

export function classifyIntentMock(text: string): IntentPredictionDto {
  const lower = text.toLowerCase();
  const slots = extractSlotsFromText(text);
  const createdAt = nowIso();
  const baseId = nextId('pred');

  const buildPrediction = (
    intent: IntentLabel,
    subtopic: FaqSubtopic | null,
    confidence: number,
    decision: PredictionDecision,
    safetyOverrideApplied: boolean,
    safetyReason: string | null
  ): IntentPredictionDto => ({
    id: baseId,
    messageId: '',
    intent,
    subtopic,
    confidence,
    decision,
    safetyOverrideApplied,
    safetyReason,
    extractedSlots: slots,
    latencyMs: 18 + (text.length % 25),
    modelVersion: 'fasttext-mock-v1',
    createdAt
  });

  const complaintKeywords = ['lừa đảo', 'hàng rách', 'giao sai', 'bức xúc', 'khiếu nại', 'tệ quá', 'hủy đơn', 'huỷ đơn', 'đổi địa chỉ'];
  if (complaintKeywords.some((kw) => lower.includes(kw))) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.98,
      'HANDOFF',
      true,
      'HARD_RULE_COMPLAINT'
    );
  }

  const humanKeywords = ['gặp nhân viên', 'tư vấn viên', 'người thật', 'nhân viên', 'chuyển người'];
  if (humanKeywords.some((kw) => lower.includes(kw))) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.97,
      'HANDOFF',
      true,
      'HARD_RULE_USER_REQUEST_HUMAN'
    );
  }

  if (/#?dh\d+/i.test(text)) {
    return buildPrediction('ORDER_STATUS', null, 0.95, 'AUTO_REPLY', false, null);
  }

  if (lower.includes('đơn hàng #') || lower.includes('mã đơn')) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.99,
      'HANDOFF',
      true,
      'HARD_RULE_PERSONAL_ORDER'
    );
  }

  if (
    slots.productCode !== null ||
    lower.includes('chất liệu') ||
    lower.includes('còn hàng') ||
    lower.includes('chi tiết') ||
    lower.includes('bảng size')
  ) {
    return buildPrediction('PRODUCT_INFO', null, 0.91, 'AUTO_REPLY', false, null);
  }

  if (
    lower.includes('ship') ||
    lower.includes('giao hàng') ||
    lower.includes('vận chuyển') ||
    lower.includes('cod')
  ) {
    if (lower.includes('phí') || lower.includes('bao nhiêu') || lower.includes('freeship') || lower.includes('miễn phí')) {
      return buildPrediction('SHIPPING_POLICY', 'SHIPPING_FEE', 0.9, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('bao lâu') || lower.includes('mấy ngày') || lower.includes('thời gian') || lower.includes('khi nào')) {
      return buildPrediction('SHIPPING_POLICY', 'DELIVERY_TIME', 0.89, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('cod') || lower.includes('thu hộ') || lower.includes('kiểm hàng') || lower.includes('thanh toán')) {
      return buildPrediction('SHIPPING_POLICY', 'COD_POLICY', 0.88, 'AUTO_REPLY', false, null);
    }
    return buildPrediction('SHIPPING_POLICY', 'GENERAL', 0.72, 'CLARIFY', false, null);
  }

  if (
    lower.includes('đổi trả') ||
    lower.includes('đổi hàng') ||
    lower.includes('trả hàng') ||
    lower.includes('đổi size') ||
    lower.includes('hoàn tiền')
  ) {
    if (lower.includes('mấy ngày') || lower.includes('bao nhiêu ngày') || lower.includes('thời hạn') || lower.includes('bao lâu')) {
      return buildPrediction('RETURN_POLICY', 'RETURN_TIMEFRAME', 0.9, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('điều kiện') || lower.includes('còn tem') || lower.includes('mác') || lower.includes('chưa giặt')) {
      return buildPrediction('RETURN_POLICY', 'RETURN_CONDITION', 0.89, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('hoàn tiền') || lower.includes('chuyển khoản') || lower.includes('tiền về')) {
      return buildPrediction('RETURN_POLICY', 'REFUND_METHOD', 0.88, 'AUTO_REPLY', false, null);
    }
    return buildPrediction('RETURN_POLICY', 'GENERAL', 0.71, 'CLARIFY', false, null);
  }

  if (
    slots.category !== null ||
    slots.maxPriceVnd !== null ||
    slots.color !== null ||
    slots.size !== null ||
    lower.includes('tìm') ||
    lower.includes('mua') ||
    lower.includes('gợi ý') ||
    lower.includes('sản phẩm') ||
    lower.includes('có áo') ||
    lower.includes('có quần')
  ) {
    return buildPrediction('PRODUCT_SEARCH', null, 0.88, 'AUTO_REPLY', false, null);
  }

  return buildPrediction('OTHER', null, 0.42, 'CLARIFY', false, null);
}

function formatOrderStatusLabel(status: OrderStatus): string {
  const map: Record<OrderStatus, string> = {
    PENDING: 'Chờ xác nhận',
    PREPARING: 'Đang chuẩn bị đơn',
    SHIPPING: 'Đang vận chuyển',
    DELIVERING: 'Đang giao hàng',
    DELIVERED: 'Đã giao'
  };
  return map[status];
}

function buildBotReplyFromPrediction(
  conversationId: string,
  prediction: IntentPredictionDto,
  nextSeq: number
): MessageDto {
  const activeProducts = productsStore.filter((p) => p.isActive);
  const activeFaqs = faqsStore.filter((f) => f.isActive);
  const createdAt = nowIso();

  let content = '';
  let suggestedProducts: ProductDto[] = [];
  let quickReplies: string[] = [];

  if (prediction.intent === 'ORDER_STATUS') {
    const convMessages = messagesStore[conversationId] ?? [];
    const lastCustomerMsg = [...convMessages]
      .reverse()
      .find((m) => m.senderType === 'CUSTOMER');
    const codeMatch = lastCustomerMsg?.content.match(/#?(dh\d+)/i);
    const targetCode = codeMatch ? codeMatch[1].toUpperCase() : null;
    const foundOrder = targetCode
      ? ordersStore.find((o) => o.orderCode.toUpperCase() === targetCode)
      : undefined;

    if (foundOrder) {
      const paymentText =
        foundOrder.paymentStatus === 'PAID'
          ? 'Đã thanh toán'
          : 'Chưa thanh toán (COD khi nhận hàng)';
      const itemsText = foundOrder.items
        .map((it) => `${it.productName} (${it.color} / ${it.size} x${it.quantity})`)
        .join(', ');
      content = `Đơn hàng #${foundOrder.orderCode} hiện đang ở trạng thái: ${formatOrderStatusLabel(foundOrder.status)}. Thanh toán: ${paymentText}. Tổng tiền: ${foundOrder.totalVnd.toLocaleString('vi-VN')}đ (${itemsText}).`;
      quickReplies = ['Gặp nhân viên tư vấn'];
    } else {
      content = `Mình chưa tìm thấy thông tin đơn hàng ${targetCode ? `#${targetCode}` : ''} trong hệ thống. Bạn vui lòng kiểm tra lại mã đơn hoặc bấm gặp nhân viên để được hỗ trợ kiểm tra trực tiếp nhé.`;
      quickReplies = ['Gặp nhân viên tư vấn'];
    }
  } else if (prediction.intent === 'PRODUCT_INFO') {
    if (prediction.extractedSlots.productCode) {
      const targetCode = prediction.extractedSlots.productCode;
      const found = activeProducts.find((p) => p.code.toUpperCase() === targetCode);
      if (found) {
        suggestedProducts = [cloneProduct(found)];
        const inStockVariants = (found.variants ?? []).filter((v) => v.stockQty !== null && v.stockQty > 0);
        const variantSummary =
          inStockVariants.length > 0
            ? inStockVariants
                .map((v) => `${v.color} - Size ${v.size} (còn ${v.stockQty})`)
                .join('; ')
            : 'Hiện đang hết hàng tất cả phân loại';
        content = `[${found.code}] ${found.name} (${found.priceVnd.toLocaleString('vi-VN')}đ): Size: ${found.sizes.join(', ')} | Màu: ${found.colors.join(', ')} | Tình trạng: ${found.stockQty === null ? 'Chưa xác định tồn kho' : found.stockQty > 0 ? `Còn hàng (${found.stockQty} sp)` : 'Hết hàng'}. Chi tiết phân loại còn hàng: ${variantSummary}.`;
      } else {
        content = `Hiện tại mã sản phẩm ${targetCode} đã ngừng kinh doanh hoặc không tồn tại trong danh mục đang bán.`;
        quickReplies = ['Tìm áo thun đen dưới 300k', 'Gặp nhân viên tư vấn'];
      }
    } else {
      content =
        'Bạn vui lòng nhập kèm mã hoặc tên sản phẩm (ví dụ P001, P004) để mình tra cứu chính xác size, màu và tình trạng còn hàng nhé!';
      quickReplies = ['Xem chi tiết P001', 'Xem chi tiết P004'];
    }
  } else if (prediction.intent === 'PRODUCT_SEARCH') {
    const s = prediction.extractedSlots;
    const filtered = activeProducts.filter((p) => {
      if (s.category && p.category !== s.category) {
        return false;
      }
      if (s.maxPriceVnd !== null && p.priceVnd > s.maxPriceVnd) {
        return false;
      }
      if (s.size && !p.sizes.some((sz) => sz.toUpperCase() === s.size)) {
        return false;
      }
      if (s.color) {
        const wantedColor = s.color.toLowerCase();
        const hasColor = p.colors.some((cl) => cl.toLowerCase().includes(wantedColor));
        if (!hasColor) {
          return false;
        }
      }
      return true;
    });

    if (filtered.length > 0) {
      suggestedProducts = filtered.slice(0, 3).map(cloneProduct);
      content = `Mình tìm thấy ${filtered.length} sản phẩm phù hợp (hiển thị tối đa 3 mẫu nổi bật bên dưới):`;
    } else {
      suggestedProducts = activeProducts.slice(0, 2).map(cloneProduct);
      content =
        'Chưa có sản phẩm khớp đồng thời toàn bộ bộ lọc của bạn. Mình gợi ý 2 mẫu đang bán chạy hoặc bạn thử nới mức giá/size nhé!';
      quickReplies = ['Tìm áo thun dưới 400k', 'Gặp nhân viên tư vấn'];
    }
  } else if (
    prediction.intent === 'SHIPPING_POLICY' ||
    prediction.intent === 'RETURN_POLICY'
  ) {
    if (prediction.decision === 'CLARIFY' || prediction.subtopic === 'GENERAL') {
      if (prediction.intent === 'SHIPPING_POLICY') {
        content =
          'Bạn muốn hỏi cụ thể mục nào trong chính sách giao hàng? Chọn nhanh một chủ đề bên dưới nhé:';
        quickReplies = [
          'Phí giao hàng bao nhiêu?',
          'Giao hàng mất bao lâu?',
          'Shop có hỗ trợ ship COD không?'
        ];
      } else {
        content =
          'Bạn muốn xem thông tin nào về chính sách đổi trả? Chọn nhanh bên dưới để mình trả lời chính xác:';
        quickReplies = [
          'Đổi trả trong bao nhiêu ngày?',
          'Điều kiện đổi trả sản phẩm là gì?',
          'Hoàn tiền bằng cách nào?'
        ];
      }
    } else {
      const faq = activeFaqs.find(
        (f) => f.intent === prediction.intent && f.subtopic === prediction.subtopic
      );
      if (faq) {
        content = `[${faq.title}] ${faq.answerTemplate}`;
      } else {
        content =
          'Mục FAQ này hiện đang được quản trị viên cập nhật lại. Bạn có thể bấm gặp nhân viên để được hỗ trợ ngay.';
        quickReplies = ['Gặp nhân viên tư vấn'];
      }
    }
  } else {
    content =
      'Mình chưa hiểu rõ nhu cầu cụ thể của bạn. Bạn có thể chọn nhanh chủ đề dưới đây hoặc kết nối với nhân viên tư vấn nhé!';
    quickReplies = [
      'Tìm áo thun đen size L dưới 300k',
      'Phí giao hàng bao nhiêu?',
      'Điều kiện đổi trả là gì?',
      'Gặp nhân viên tư vấn'
    ];
  }

  return {
    id: nextId('msg'),
    conversationId,
    seq: nextSeq,
    clientMessageId: null,
    senderType: 'BOT',
    senderName: 'Trợ lý AI Team 4',
    content,
    createdAt,
    prediction: null,
    suggestedProducts,
    quickReplies
  };
}

export async function sendCustomerMessage(
  conversationId: string,
  payload: SendMessageRequest
): Promise<SendMessageResponse> {
  await delayWithLatency();

  if (faultConfig.simulateRateLimited) {
    throw buildError(
      429,
      'RATE_LIMITED',
      'Bạn gửi tin nhắn quá nhanh (429 RATE_LIMITED). Vui lòng thử lại sau ít giây.'
    );
  }

  const trimmed = payload.content.trim();
  if (trimmed.length === 0 || trimmed.length > 1000) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Nội dung tin nhắn phải từ 1 đến 1000 ký tự.',
      { minLength: 1, maxLength: 1000, actualLength: trimmed.length }
    );
  }

  const clientMsgId = payload.clientMessageId.trim();
  if (clientMsgId.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Thiếu clientMessageId để chống gửi trùng.'
    );
  }

  const conversation = verifyCustomerConversationAccess(
    conversationId,
    payload.sessionToken
  );

  const idemKey = `${conversationId}::${clientMsgId}`;
  const existingRecord = idempotencyStore[idemKey];
  if (existingRecord && existingRecord.sendResponse) {
    if (existingRecord.normalizedContent === trimmed) {
      return Object.assign({}, existingRecord.sendResponse, {
        isDuplicateReplay: true,
        scheduledBotReplyPending: false
      });
    }
    throw buildError(
      409,
      'CONFLICT',
      `clientMessageId "${clientMsgId}" đã được sử dụng cho nội dung khác (409 CONFLICT).`
    );
  }

  if (conversation.state === 'CLOSED') {
    throw buildError(
      409,
      'CONFLICT',
      'Cuộc hội thoại đã đóng và không tự động mở lại. Vui lòng bấm "Bắt đầu hội thoại mới".'
    );
  }

  const createdAt = nowIso();
  conversation.lastSeq += 1;
  const customerMessage: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: clientMsgId,
    senderType: 'CUSTOMER',
    senderName: conversation.guestDisplayName,
    content: trimmed,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };

  if (!messagesStore[conversationId]) {
    messagesStore[conversationId] = [];
  }
  messagesStore[conversationId].push(customerMessage);
  conversation.lastMessagePreview = trimmed;
  conversation.updatedAt = createdAt;
  if (conversation.state === 'WAITING_AGENT' || conversation.state === 'AGENT_ACTIVE') {
    conversation.unreadForStaff += 1;
  }

  emitRealtime('MESSAGE_CREATED', conversationId, conversation, customerMessage);
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  if (conversation.state !== 'BOT_ACTIVE') {
    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: null,
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: null
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  if (faultConfig.simulateMlOutage) {
    const fallbackErrorPayload: ApiErrorResponse = {
      code: 'ML_UNAVAILABLE',
      message:
        'Dịch vụ AI tạm thời không phản hồi (503 ML_UNAVAILABLE). Tin nhắn đã được lưu an toàn và chuyển cho nhân viên.',
      requestId: nextId('req')
    };
    conversation.state = 'WAITING_AGENT';
    conversation.lastDecision = 'HANDOFF';
    conversation.unreadForStaff += 1;
    conversation.lastSeq += 1;
    const sysMsg: MessageDto = {
      id: nextId('msg'),
      conversationId,
      seq: conversation.lastSeq,
      clientMessageId: null,
      senderType: 'SYSTEM',
      senderName: 'Hệ thống',
      content: fallbackErrorPayload.message,
      createdAt: nowIso(),
      prediction: null,
      suggestedProducts: [],
      quickReplies: []
    };
    messagesStore[conversationId].push(sysMsg);
    conversation.lastMessagePreview = sysMsg.content;
    conversation.updatedAt = sysMsg.createdAt;
    if (!handoffEventsStore[conversationId]) {
      handoffEventsStore[conversationId] = [];
    }
    handoffEventsStore[conversationId].push({
      id: nextId('ho'),
      conversationId,
      eventType: 'REQUESTED',
      actorType: 'SYSTEM',
      actorId: null,
      actorName: 'Hệ thống Fail-safe',
      reason: 'ML Service timeout / 503 ML_UNAVAILABLE',
      createdAt: sysMsg.createdAt
    });

    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
    emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: cloneMessage(sysMsg),
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: fallbackErrorPayload
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  const prediction = classifyIntentMock(trimmed);
  prediction.messageId = customerMessage.id;
  customerMessage.prediction = prediction;
  conversation.lastIntent = prediction.intent;
  conversation.lastDecision = prediction.decision;

  if (prediction.decision === 'HANDOFF') {
    cancelPendingBotTimer(conversationId);
    conversation.state = 'WAITING_AGENT';
    conversation.unreadForStaff += 1;
    conversation.lastSeq += 1;
    const handoffMsg: MessageDto = {
      id: nextId('msg'),
      conversationId,
      seq: conversation.lastSeq,
      clientMessageId: null,
      senderType: 'SYSTEM',
      senderName: 'Hệ thống',
      content: `Đã kích hoạt chuyển nhân viên tư vấn (${prediction.safetyReason || 'HUMAN_SUPPORT'}). Hội thoại đang ở hàng đợi chờ tiếp nhận.`,
      createdAt: nowIso(),
      prediction: null,
      suggestedProducts: [],
      quickReplies: []
    };
    messagesStore[conversationId].push(handoffMsg);
    conversation.lastMessagePreview = handoffMsg.content;
    conversation.updatedAt = handoffMsg.createdAt;
    if (!handoffEventsStore[conversationId]) {
      handoffEventsStore[conversationId] = [];
    }
    handoffEventsStore[conversationId].push({
      id: nextId('ho'),
      conversationId,
      eventType: 'REQUESTED',
      actorType: 'SYSTEM',
      actorId: null,
      actorName: 'Safety Rule Engine',
      reason: prediction.safetyReason || 'Khách hàng yêu cầu nhân viên',
      createdAt: handoffMsg.createdAt
    });

    emitRealtime('MESSAGE_CREATED', conversationId, conversation, handoffMsg);
    emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: cloneMessage(handoffMsg),
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: null
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  cancelPendingBotTimer(conversationId);
  pendingBotTimers[conversationId] = setTimeout(() => {
    delete pendingBotTimers[conversationId];
    const currentConv = conversationsStore[conversationId];
    if (!currentConv || currentConv.state !== 'BOT_ACTIVE') {
      return;
    }
    currentConv.lastSeq += 1;
    const botReply = buildBotReplyFromPrediction(
      conversationId,
      prediction,
      currentConv.lastSeq
    );
    messagesStore[conversationId].push(botReply);
    currentConv.lastMessagePreview = botReply.content;
    currentConv.updatedAt = botReply.createdAt;
    if (!faultConfig.simulateWsDisconnected) {
      emitRealtime('MESSAGE_CREATED', conversationId, currentConv, botReply);
    }
    emitRealtime('CONVERSATION_UPDATED', conversationId, currentConv, null);
  }, 600);

  const response: SendMessageResponse = {
    conversation: cloneConversation(conversation),
    customerMessage: cloneMessage(customerMessage),
    immediateReplyMessage: null,
    isDuplicateReplay: false,
    scheduledBotReplyPending: true,
    mlFallbackError: null
  };
  idempotencyStore[idemKey] = {
    normalizedContent: trimmed,
    sendResponse: response
  };
  return response;
}

export async function requestHumanHandoff(
  conversationId: string,
  payload: HandoffRequestPayload
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(
    conversationId,
    payload.sessionToken
  );

  if (conversation.state === 'CLOSED') {
    throw buildError(
      409,
      'CONFLICT',
      'Không thể chuyển nhân viên cho hội thoại đã đóng.'
    );
  }
  if (conversation.state === 'WAITING_AGENT' || conversation.state === 'AGENT_ACTIVE') {
    return cloneConversation(conversation);
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'WAITING_AGENT';
  conversation.unreadForStaff += 1;
  conversation.lastSeq += 1;
  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content:
      'Khách hàng đã bấm nút gặp nhân viên tư vấn. Cuộc hội thoại đã được đưa vào hàng đợi.',
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'REQUESTED',
    actorType: 'CUSTOMER',
    actorId: conversation.customerSessionId,
    actorName: conversation.guestDisplayName,
    reason: payload.reason.trim() || 'Khách bấm nút chuyển nhân viên',
    createdAt
  });

  emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

function findStaffOrThrow(staffUserId: string): StaffUserDto {
  const staff = staffUsersStore.find((u) => u.id === staffUserId);
  if (!staff) {
    throw buildError(401, 'SESSION_EXPIRED', 'Tài khoản nhân viên không hợp lệ.');
  }
  return staff;
}

export function getStaffUsers(): StaffUserDto[] {
  return staffUsersStore.map((u) => Object.assign({}, u));
}

export async function getStaffConversations(
  staffUserId: string,
  stateFilter: ConversationState | 'ALL' = 'ALL'
): Promise<ConversationSummaryDto[]> {
  await delayWithLatency();
  findStaffOrThrow(staffUserId);

  const list = Object.values(conversationsStore)
    .filter((c) => (stateFilter === 'ALL' ? true : c.state === stateFilter))
    .map(cloneConversation);

  const priorityRank: Record<ConversationState, number> = {
    WAITING_AGENT: 0,
    AGENT_ACTIVE: 1,
    BOT_ACTIVE: 2,
    CLOSED: 3
  };

  list.sort((a, b) => {
    const rankDiff = priorityRank[a.state] - priorityRank[b.state];
    if (rankDiff !== 0) {
      return rankDiff;
    }
    return b.updatedAt.localeCompare(a.updatedAt);
  });

  return list;
}

export async function getConversationMessagesForStaff(
  conversationId: string,
  staffUserId: string
): Promise<{
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
  handoffEvents: HandoffEventDto[];
}> {
  await delayWithLatency();
  findStaffOrThrow(staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  const messages = (messagesStore[conversationId] || [])
    .slice()
    .sort((a, b) => a.seq - b.seq)
    .map(cloneMessage);
  const events = (handoffEventsStore[conversationId] || []).map(cloneHandoffEvent);

  return {
    conversation: cloneConversation(conversation),
    messages,
    handoffEvents: events
  };
}

export async function claimConversation(
  conversationId: string,
  payload: ClaimConversationRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại đã đóng, không thể nhận xử lý.');
  }
  if (
    conversation.state === 'AGENT_ACTIVE' &&
    conversation.assignedStaffId !== staff.id
  ) {
    throw buildError(
      409,
      'CONFLICT',
      `Hội thoại đang được ${conversation.assignedStaffName} xử lý (409 CONFLICT).`
    );
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'AGENT_ACTIVE';
  conversation.assignedStaffId = staff.id;
  conversation.assignedStaffName = staff.fullName;
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} (${staff.role}) đã tiếp nhận cuộc hội thoại.`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  if (!messagesStore[conversationId]) {
    messagesStore[conversationId] = [];
  }
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'CLAIMED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: 'Nhận xử lý từ hàng đợi',
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function sendStaffMessage(
  conversationId: string,
  payload: StaffReplyRequest
): Promise<MessageDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const trimmed = payload.content.trim();
  if (trimmed.length === 0 || trimmed.length > 1000) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Nội dung phản hồi của nhân viên phải từ 1 đến 1000 ký tự.'
    );
  }

  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state !== 'AGENT_ACTIVE') {
    throw buildError(
      409,
      'CONFLICT',
      'Bạn cần bấm "Nhận xử lý (Claim)" trước khi gửi tin nhắn cho khách.'
    );
  }
  if (conversation.assignedStaffId !== staff.id) {
    throw buildError(
      403,
      'FORBIDDEN',
      `Hội thoại đang thuộc quyền phụ trách của ${conversation.assignedStaffName}.`
    );
  }

  const idemKey = `staff::${conversationId}::${payload.clientMessageId}`;
  const existing = idempotencyStore[idemKey];
  if (existing && existing.staffMessage) {
    if (existing.normalizedContent === trimmed) {
      return cloneMessage(existing.staffMessage);
    }
    throw buildError(409, 'CONFLICT', 'Trùng clientMessageId nhưng khác nội dung.');
  }

  const createdAt = nowIso();
  conversation.lastSeq += 1;
  const staffMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: payload.clientMessageId,
    senderType: 'STAFF',
    senderName: `${staff.fullName} (${staff.role})`,
    content: trimmed,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(staffMsg);
  conversation.unreadForStaff = 0;
  conversation.lastMessagePreview = trimmed;
  conversation.updatedAt = createdAt;

  idempotencyStore[idemKey] = {
    normalizedContent: trimmed,
    staffMessage: cloneMessage(staffMsg)
  };

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, staffMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneMessage(staffMsg);
}

export async function returnConversationToBot(
  conversationId: string,
  payload: ReturnToBotRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại đã đóng, không thể trả về Bot.');
  }

  const createdAt = nowIso();
  conversation.state = 'BOT_ACTIVE';
  conversation.assignedStaffId = null;
  conversation.assignedStaffName = null;
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} đã chuyển hội thoại về Trợ lý AI hỗ trợ tiếp.`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'RETURNED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: payload.reason.trim() || 'Hoàn tất hỗ trợ, trả về Bot',
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function closeConversation(
  conversationId: string,
  payload: CloseConversationRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại này đã ở trạng thái CLOSED.');
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'CLOSED';
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const reasonText = payload.reason.trim() || 'Đã hoàn tất tư vấn';
  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} đã đóng hội thoại (${reasonText}).`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'CLOSED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: reasonText,
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function listProducts(activeOnly = false): Promise<ProductDto[]> {
  await delayWithLatency();
  return productsStore
    .filter((p) => (activeOnly ? p.isActive : true))
    .map(cloneProduct);
}

export async function upsertProduct(
  staffUserId: string,
  payload: ProductUpsertRequest
): Promise<ProductDto> {
  await delayWithLatency();
  const actor = findStaffOrThrow(staffUserId);
  if (actor.role !== 'ADMIN') {
    throw buildError(
      403,
      'FORBIDDEN',
      `Tài khoản ${actor.fullName} (vai trò ${actor.role}) không có quyền quản trị Sản phẩm (403 FORBIDDEN). Hãy chuyển sang ADMIN_01.`
    );
  }

  const trimmedCode = payload.code.trim().toUpperCase();
  const trimmedName = payload.name.trim();
  if (trimmedCode.length === 0 || trimmedName.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Mã sản phẩm và Tên sản phẩm không được để trống.'
    );
  }
  if (!Number.isFinite(payload.priceVnd) || payload.priceVnd <= 0) {
    throw buildError(400, 'VALIDATION_ERROR', 'Giá sản phẩm phải lớn hơn 0.');
  }
  if (payload.stockQty === null || !Number.isFinite(payload.stockQty) || payload.stockQty < 0) {
    throw buildError(400, 'VALIDATION_ERROR', 'Số lượng tồn kho không được âm.');
  }

  const duplicateCode = productsStore.find(
    (p) => p.code.toUpperCase() === trimmedCode && p.id !== payload.id
  );
  if (duplicateCode) {
    throw buildError(
      409,
      'CONFLICT',
      `Mã sản phẩm ${trimmedCode} đã tồn tại trong hệ thống.`
    );
  }

  const saved: ProductDto = {
    id: payload.id || nextId('prod'),
    code: trimmedCode,
    name: trimmedName,
    category: payload.category,
    priceVnd: Math.round(payload.priceVnd),
    sizes: payload.sizes.map((s) => s.trim()).filter((s) => s.length > 0),
    colors: payload.colors.map((c) => c.trim().toLowerCase()).filter((c) => c.length > 0),
    material: payload.material.trim(),
    stockQty: Math.round(payload.stockQty),
    isActive: payload.isActive,
    description: payload.description.trim()
  };

  const idx = productsStore.findIndex((p) => p.id === saved.id);
  if (idx >= 0) {
    productsStore[idx] = saved;
  } else {
    productsStore.unshift(saved);
  }
  persistMockState();
  postSyncPacket({ kind: 'STATE_SYNC', senderTabId: TAB_ID });

  return cloneProduct(saved);
}

export async function listFaqs(activeOnly = false): Promise<FaqDto[]> {
  await delayWithLatency();
  return faqsStore.filter((f) => (activeOnly ? f.isActive : true)).map(cloneFaq);
}

export async function upsertFaq(
  staffUserId: string,
  payload: FaqUpsertRequest
): Promise<FaqDto> {
  await delayWithLatency();
  const actor = findStaffOrThrow(staffUserId);
  if (actor.role !== 'ADMIN') {
    throw buildError(
      403,
      'FORBIDDEN',
      `Tài khoản ${actor.fullName} (vai trò ${actor.role}) không có quyền quản trị FAQ (403 FORBIDDEN). Hãy chuyển sang ADMIN_01.`
    );
  }

  const trimmedTitle = payload.title.trim();
  const trimmedAnswer = payload.answerTemplate.trim();
  if (trimmedTitle.length === 0 || trimmedAnswer.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Tiêu đề FAQ và Nội dung trả lời không được để trống.'
    );
  }

  const saved: FaqDto = {
    id: payload.id || nextId('faq'),
    intent: payload.intent,
    subtopic: payload.subtopic,
    title: trimmedTitle,
    answerTemplate: trimmedAnswer,
    keywords: payload.keywords.map((k) => k.trim().toLowerCase()).filter((k) => k.length > 0),
    isActive: payload.isActive,
    updatedAt: nowIso()
  };

  const idx = faqsStore.findIndex((f) => f.id === saved.id);
  if (idx >= 0) {
    faqsStore[idx] = saved;
  } else {
    faqsStore.unshift(saved);
  }
  persistMockState();
  postSyncPacket({ kind: 'STATE_SYNC', senderTabId: TAB_ID });

  return cloneFaq(saved);
}

export async function listOrders(): Promise<OrderDto[]> {
  await delayWithLatency();
  return ordersStore.map(cloneOrder);
}

export async function getOrderByCode(orderCode: string): Promise<OrderDto | null> {
  await delayWithLatency();
  const normalized = orderCode.trim().replace(/^#/, '').toUpperCase();
  const found = ordersStore.find((o) => o.orderCode.toUpperCase() === normalized);
  return found ? cloneOrder(found) : null;
}

export async function createOrder(payload: CreateOrderRequest, demoCatalog?: ProductDto[]): Promise<OrderDto> {
  await delayWithLatency();

  const customerName = payload.customerName.trim();
  const customerPhone = payload.customerPhone.trim();
  const shippingAddress = payload.shippingAddress.trim();

  if (!customerName || !customerPhone || !shippingAddress) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Vui lòng nhập đầy đủ Họ tên, Số điện thoại và Địa chỉ giao hàng.'
    );
  }
  if (!payload.items || payload.items.length === 0) {
    throw buildError(400, 'VALIDATION_ERROR', 'Giỏ hàng đang trống.');
  }

  const orderItems: OrderItemDto[] = [];
  for (const reqItem of payload.items) {
    if (!Number.isFinite(reqItem.quantity) || reqItem.quantity <= 0) {
      throw buildError(400, 'VALIDATION_ERROR', 'Số lượng đặt phải lớn hơn 0.');
    }
    const product = (demoCatalog ?? productsStore).find((p) => p.id === reqItem.productId);
    if (!product || !product.isActive) {
      throw buildError(404, 'NOT_FOUND', 'Sản phẩm không tồn tại hoặc đã ngừng bán.');
    }

    if (product.variants && product.variants.length > 0) {
      const variant = product.variants.find((v) => v.sku === reqItem.variantSku);
      if (!variant) {
        throw buildError(404, 'NOT_FOUND', `Không tìm thấy phân loại ${reqItem.variantSku}.`);
      }
      if (variant.stockQty === null) throw buildError(409, 'CONFLICT', 'Chưa xác định tồn kho phân loại.');
      if (variant.stockQty < reqItem.quantity) {
        throw buildError(
          409,
          'CONFLICT',
          `${product.name} (${variant.color} - ${variant.size}) chỉ còn ${variant.stockQty} sản phẩm.`
        );
      }
      variant.stockQty -= reqItem.quantity;
      product.stockQty = product.variants.reduce<number | null>((sum, v) => sum === null || v.stockQty === null ? null : sum + v.stockQty, 0);
      orderItems.push({
        productId: product.id,
        productCode: product.code,
        productName: product.name,
        variantSku: variant.sku,
        color: variant.color,
        size: variant.size,
        unitPriceVnd: variant.priceVnd,
        quantity: reqItem.quantity,
        imageUrl: variant.imageUrl || product.imageUrl
      });
    } else {
      if (product.stockQty === null) throw buildError(409, 'CONFLICT', 'Chưa xác định tồn kho sản phẩm.');
      if (product.stockQty < reqItem.quantity) {
        throw buildError(
          409,
          'CONFLICT',
          `${product.name} chỉ còn ${product.stockQty} sản phẩm.`
        );
      }
      product.stockQty -= reqItem.quantity;
      orderItems.push({
        productId: product.id,
        productCode: product.code,
        productName: product.name,
        variantSku: product.code,
        color: product.colors[0] ?? 'Mặc định',
        size: product.sizes[0] ?? 'FREESIZE',
        unitPriceVnd: product.priceVnd,
        quantity: reqItem.quantity,
        imageUrl: product.imageUrl
      });
    }
  }

  const subtotalVnd = orderItems.reduce(
    (sum, item) => sum + item.unitPriceVnd * item.quantity,
    0
  );
  const shippingFeeVnd = subtotalVnd >= 499000 ? 0 : 25000;
  const totalVnd = subtotalVnd + shippingFeeVnd;
  const createdAt = nowIso();
  sequenceCounter += 1;
  const orderCode = `DH${sequenceCounter}`;

  const created: OrderDto = {
    id: nextId('ord'),
    orderCode,
    customerName,
    customerPhone,
    shippingAddress,
    items: orderItems,
    subtotalVnd,
    shippingFeeVnd,
    totalVnd,
    paymentMethod: payload.paymentMethod,
    paymentStatus: payload.paymentMethod === 'BANK_QR' ? 'PAID' : 'UNPAID',
    status: 'PENDING',
    createdAt,
    updatedAt: createdAt
  };

  ordersStore.unshift(created);
  persistMockState();
  postSyncPacket({ kind: 'STATE_SYNC', senderTabId: TAB_ID });

  return cloneOrder(created);
}

export async function updateOrderStatus(
  staffUserId: string,
  orderCode: string,
  nextStatus: OrderStatus
): Promise<OrderDto> {
  await delayWithLatency();
  findStaffOrThrow(staffUserId);

  const normalized = orderCode.trim().replace(/^#/, '').toUpperCase();
  const order = ordersStore.find((o) => o.orderCode.toUpperCase() === normalized);
  if (!order) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy đơn hàng #${normalized}.`);
  }

  order.status = nextStatus;
  order.updatedAt = nowIso();
  if (nextStatus === 'DELIVERED') {
    order.paymentStatus = 'PAID';
  }

  persistMockState();
  postSyncPacket({ kind: 'STATE_SYNC', senderTabId: TAB_ID });

  return cloneOrder(order);
}
