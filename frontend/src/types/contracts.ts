export type IntentLabel =
  | 'PRODUCT_SEARCH'
  | 'PRODUCT_INFO'
  | 'SHIPPING_POLICY'
  | 'RETURN_POLICY'
  | 'ORDER_STATUS'
  | 'HUMAN_SUPPORT'
  | 'OTHER';

export type FaqSubtopic =
  | 'SHIPPING_FEE'
  | 'DELIVERY_TIME'
  | 'COD_POLICY'
  | 'RETURN_TIMEFRAME'
  | 'RETURN_CONDITION'
  | 'REFUND_METHOD'
  | 'GENERAL';

export type ConversationState =
  | 'BOT_ACTIVE'
  | 'WAITING_AGENT'
  | 'AGENT_ACTIVE'
  | 'CLOSED';

export type SenderType = 'CUSTOMER' | 'BOT' | 'STAFF' | 'SYSTEM';

export type PredictionDecision = 'AUTO_REPLY' | 'HANDOFF' | 'CLARIFY';

export type HandoffEventType = 'REQUESTED' | 'CLAIMED' | 'RETURNED' | 'CLOSED';

export type StaffRole = 'STAFF' | 'ADMIN';

export type ProductCategory =
  | 'ao_thun'
  | 'so_mi'
  | 'ao_polo'
  | 'ao_khoac'
  | 'quan_jeans'
  | 'quan_kaki'
  | 'quan_short'
  | 'vay'
  | 'do_the_thao'
  | 'hoodie'
  | 'phu_kien';

export type ApiErrorCode =
  | 'VALIDATION_ERROR'
  | 'SESSION_EXPIRED'
  | 'FORBIDDEN'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'RATE_LIMITED'
  | 'ML_UNAVAILABLE'
  | 'WS_DISCONNECTED';

export type WsConnectionState =
  | 'CONNECTING'
  | 'CONNECTED'
  | 'RECONNECTING'
  | 'DISCONNECTED';

export interface ApiErrorResponse {
  code: ApiErrorCode;
  message: string;
  requestId: string;
  details?: Record<string, string | number | boolean>;
}

export class MockApiException extends Error {
  public readonly httpStatus: number;
  public readonly payload: ApiErrorResponse;

  constructor(httpStatus: number, payload: ApiErrorResponse) {
    super(payload.message);
    this.name = 'MockApiException';
    this.httpStatus = httpStatus;
    this.payload = payload;
  }
}

export interface ExtractedSlotsDto {
  category: ProductCategory | null;
  maxPriceVnd: number | null;
  size: string | null;
  color: string | null;
  productCode: string | null;
}

export interface ProductAttributesDto {
  sizes?: string[];
  colors?: string[];
  material?: string;
  description?: string;
  [key: string]: unknown;
}

export interface ProductSpecificationsDto {
  fit?: string;
  design_detail?: string;
  care?: string;
}

export interface ProductVariantDto {
  sku: string;
  color: string;
  size: string;
  priceVnd: number;
  stockQty: number | null;
  imageUrl: string;
}

export interface ProductDto {
  id: string;
  code: string;
  sku?: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  price?: number;
  sizes: string[];
  colors: string[];
  material: string;
  attributes?: ProductAttributesDto;
  stockQty: number | null;
  isActive: boolean;
  description: string;
  imageUrl?: string;
  variants?: ProductVariantDto[];
  aliases?: string[];
  style?: string;
  genderTarget?: string;
  season?: string;
  specifications?: ProductSpecificationsDto;
}

export interface CatalogProductDto {
  id: string;
  sku: string;
  code: string;
  name: string;
  category: ProductCategory | string;
  price: number | null;
  priceVnd: number | null;
  stockQty: number | null;
  attributes: ProductAttributesDto;
  sizes: string[];
  colors: string[];
  material: string;
  isActive: boolean;
  description: string;
  imageUrl?: string;
  variants?: ProductVariantDto[];
  aliases?: string[];
  style?: string;
  genderTarget?: string;
  season?: string;
  specifications?: ProductSpecificationsDto;
}

export interface SuggestedProductDto {
  matchedVariant?: { color: string; size: string; stockQty: number } | null;
  id?: string;
  sku?: string;
  code?: string;
  name?: string;
  category?: ProductCategory | string;
  price?: number | null;
  priceVnd?: number | null;
  stockQty?: number | null;
  attributes?: ProductAttributesDto | null;
  sizes?: string[];
  colors?: string[];
  material?: string;
  isActive?: boolean;
  description?: string;
}

export interface ProductListQuery {
  category?: ProductCategory | 'ALL';
  search?: string;
  activeOnly?: boolean;
}

export type OrderStatus = 'PENDING' | 'PREPARING' | 'SHIPPING' | 'DELIVERING' | 'DELIVERED';
export type PaymentMethod = 'COD' | 'BANK_QR';
export type PaymentStatus = 'UNPAID' | 'PAID';

export interface OrderItemDto {
  productId: string;
  productCode: string;
  productName: string;
  variantSku: string;
  color: string;
  size: string;
  unitPriceVnd: number;
  quantity: number;
  imageUrl?: string;
}

export interface OrderDto {
  id: string;
  orderCode: string;
  customerName: string;
  customerPhone: string;
  shippingAddress: string;
  items: OrderItemDto[];
  subtotalVnd: number;
  shippingFeeVnd: number;
  totalVnd: number;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  status: OrderStatus;
  createdAt: string;
  updatedAt: string;
}

export interface CreateOrderRequest {
  customerName: string;
  customerPhone: string;
  shippingAddress: string;
  paymentMethod: PaymentMethod;
  items: {
    productId: string;
    variantSku: string;
    quantity: number;
  }[];
}

export interface CartItem {
  productId: string;
  productCode: string;
  productName: string;
  variantSku: string;
  color: string;
  size: string;
  unitPriceVnd: number;
  maxStockQty: number;
  quantity: number;
  imageUrl?: string;
}

export interface FaqDto {
  id: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
  updatedAt: string;
}

export interface StaffUserDto {
  id: string;
  fullName: string;
  email: string;
  role: StaffRole;
}

export interface StaffLoginRequest {
  email: string;
  password: string;
}

export interface StaffAuthSession {
  token: string;
  user: StaffUserDto;
  expiresAt?: string;
}

export interface CustomerSessionDto {
  sessionId: string;
  sessionToken: string;
  conversationId: string;
  guestDisplayName: string;
  createdAt: string;
}

export interface IntentPredictionDto {
  id: string;
  messageId: string;
  intent: IntentLabel;
  subtopic: FaqSubtopic | null;
  confidence: number;
  decision: PredictionDecision;
  safetyOverrideApplied: boolean;
  safetyReason: string | null;
  extractedSlots: ExtractedSlotsDto;
  latencyMs: number;
  modelVersion: string;
  createdAt: string;
}

export interface HandoffEventDto {
  id: string;
  conversationId: string;
  eventType: HandoffEventType;
  actorType: SenderType;
  actorId: string | null;
  actorName: string;
  reason: string;
  createdAt: string;
}

export interface MessageDto {
  id: string;
  conversationId: string;
  seq: number;
  clientMessageId: string | null;
  senderType: SenderType;
  senderName: string;
  content: string;
  createdAt: string;
  prediction: IntentPredictionDto | null;
  suggestedProducts: SuggestedProductDto[];
  quickReplies: string[];
  quickReplyActions?: QuickReplyActionDto[];
  replyKind?: BotReplyKind;
  metadataVersion?: number;
  resultInfo?: ReplyResultInfo;
}

export interface ConversationSummaryDto {
  customer?: { id: string; fullName: string; username: string } | null;
  id: string;
  customerSessionId: string;
  guestDisplayName: string;
  state: ConversationState;
  assignedStaffId: string | null;
  assignedStaffName: string | null;
  lastSeq: number;
  lastMessagePreview: string;
  lastIntent: IntentLabel | null;
  lastDecision: PredictionDecision | null;
  unreadForStaff: number;
  updatedAt: string;
}

export interface GuestSessionInitResponse {
  session: CustomerSessionDto;
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
}

export interface SendMessageRequest {
  sessionToken: string;
  clientMessageId: string;
  content: string;
}

export interface SendMessageResponse {
  conversation: ConversationSummaryDto;
  customerMessage: MessageDto;
  immediateReplyMessage: MessageDto | null;
  isDuplicateReplay: boolean;
  scheduledBotReplyPending: boolean;
  mlFallbackError: ApiErrorResponse | null;
}

export interface BackfillMessagesResponse {
  conversation: ConversationSummaryDto;
  missedMessages: MessageDto[];
  latestSeq: number;
  nextSeq: number;
  hasMore: boolean;
}

export interface HandoffRequestPayload {
  sessionToken: string;
  reason: string;
}

export interface ClaimConversationRequest {
  staffUserId: string;
}

export interface StaffReplyRequest {
  staffUserId: string;
  clientMessageId: string;
  content: string;
}

export interface ReturnToBotRequest {
  staffUserId: string;
  reason: string;
}

export interface CloseConversationRequest {
  staffUserId: string;
  reason: string;
}

export interface ProductUpsertRequest {
  id?: string;
  code: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  sizes: string[];
  colors: string[];
  material: string;
  stockQty: number | null;
  isActive: boolean;
  description: string;
}

export interface FaqUpsertRequest {
  id?: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
}

export interface MockNetworkFaultConfig {
  simulateWsDisconnected: boolean;
  simulateMlOutage: boolean;
  simulateSessionExpired: boolean;
  simulateRateLimited: boolean;
  artificialLatencyMs: number;
}

export interface RealtimeEventEnvelope {
  type:
    | 'MESSAGE_CREATED'
    | 'CONVERSATION_UPDATED'
    | 'FAULT_CONFIG_UPDATED'
    | 'STORE_RESET';
  conversationId: string;
  conversation: ConversationSummaryDto | null;
  message: MessageDto | null;
  timestamp: string;
}

export const MAX_MESSAGE_LENGTH = 1000;

export { MockApiException as ApiException };

export type ChatDeliveryStatus = 'pending' | 'acked' | 'failed';

export type BotReplyKind = 'PRODUCT' | 'FAQ' | 'CLARIFY' | 'FALLBACK' | 'GENERAL';

export interface QuickReplyActionDto { label: string; message: string }
export interface ReplyResultInfo { displayedCount: number; matchedCount: number | null; hasMore: boolean }

export interface RestGuestSessionResponse {
  sessionId?: string;
  sessionToken: string;
  conversationId: string;
  status: ConversationState;
  expiresAt?: string;
}

export interface RestMessageDto {
  metadataVersion?: number;
  quickReplyActions?: QuickReplyActionDto[];
  resultInfo?: ReplyResultInfo;
  messageId: string;
  conversationId: string;
  sequenceNo: number;
  clientMessageId?: string | null;
  senderType: SenderType;
  senderName?: string;
  content: string;
  createdAt: string;
  suggestedProducts?: SuggestedProductDto[];
  quickReplies?: string[];
  replyKind?: BotReplyKind;
  faqTitle?: string | null;
  decision?: PredictionDecision | null;
}

export interface RestMessagesPageResponse {
  conversationId: string;
  status?: ConversationState;
  messages: RestMessageDto[];
  nextSeq: number;
  hasMore: boolean;
}

export interface RestSendMessageRequest {
  clientMessageId: string;
  content: string;
}

export interface RestSendMessageResponse extends RestMessageDto {
  isReplay?: boolean;
  conversationStatus?: ConversationState;
  immediateReply?: RestMessageDto | null;
  mlFallbackError?: ApiErrorResponse | null;
}

export interface RestHandoffResponse {
  conversationId: string;
  status: ConversationState;
}

export interface WidgetMessageItem extends RestMessageDto {
  deliveryStatus: ChatDeliveryStatus;
  errorCode?: ApiErrorCode;
  errorMessage?: string;
}
