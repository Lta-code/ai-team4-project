/**
 * Định nghĩa TypeScript cho toàn bộ API contract.
 * Khi hợp đồng API thay đổi, chỉ cần sửa file này và các file .api.ts tương ứng.
 */

// ─── Chung ──────────────────────────────────────────────

/** Định dạng lỗi chuẩn từ server */
export interface ApiError {
  code: string;
  message: string;
  requestId: string;
  details?: Record<string, string>;
}

/** Mã lỗi đã biết */
export type ApiErrorCode =
  | 'VALIDATION_ERROR'
  | 'SESSION_EXPIRED'
  | 'FORBIDDEN'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'RATE_LIMITED'
  | 'ML_UNAVAILABLE';

// ─── Guest Session ──────────────────────────────────────

export interface CreateGuestSessionResponse {
  sessionToken: string;
  conversationId: string;
}

// ─── Messages ───────────────────────────────────────────

export type SenderType = 'GUEST' | 'BOT' | 'AGENT' | 'SYSTEM';

export type ConversationStatus = 'BOT_ACTIVE' | 'WAITING_AGENT' | 'AGENT_ACTIVE' | 'CLOSED';

export interface Message {
  messageId: string;
  conversationId: string;
  sequenceNo: number;
  senderType: SenderType;
  content: string;
  createdAt: string;
}

/** Trạng thái tin nhắn phía client (chưa gửi / đã gửi / lỗi) */
export type ClientMessageStatus = 'SENDING' | 'SENT' | 'FAILED';

/** Tin nhắn phía client, mở rộng thêm trạng thái gửi */
export interface ClientMessage extends Message {
  clientMessageId: string;
  status: ClientMessageStatus;
}

export interface SendMessageRequest {
  clientMessageId: string;
  content: string;
}

export interface SendMessageResponse {
  messageId: string;
  conversationId: string;
  sequenceNo: number;
  senderType: SenderType;
  createdAt: string;
}

export interface GetMessagesResponse {
  messages: Message[];
  nextSeq: number;
  hasMore: boolean;
}

// ─── Handoff ────────────────────────────────────────────

export interface HandoffResponse {
  status: 'WAITING_AGENT';
}

// ─── Staff ──────────────────────────────────────────────

export interface QueueConversation {
  conversationId: string;
  status: ConversationStatus;
  createdAt: string;
  lastMessageAt?: string;
  messageCount?: number;
}

export interface StaffQueueResponse {
  conversations: QueueConversation[];
}

// ─── Auth ───────────────────────────────────────────────

export type UserRole = 'STAFF' | 'ADMIN';

export interface LoginRequest {
  email: string;
  password: string;
}

export interface LoginResponse {
  token: string;
  role: UserRole;
  name: string;
}

// ─── Products ───────────────────────────────────────────

export interface Product {
  id: string;
  name: string;
  description: string;
  price: number;
  imageUrl: string;
  category: string;
  inStock: boolean;
}

export interface CreateProductRequest {
  name: string;
  description: string;
  price: number;
  imageUrl: string;
  category: string;
  inStock: boolean;
}

export interface UpdateProductRequest {
  name?: string;
  description?: string;
  price?: number;
  imageUrl?: string;
  category?: string;
  inStock?: boolean;
}

// ─── FAQ ────────────────────────────────────────────────

export interface Faq {
  id: string;
  question: string;
  answer: string;
  category?: string;
  createdAt: string;
  updatedAt: string;
}

export interface CreateFaqRequest {
  question: string;
  answer: string;
  category?: string;
}

export interface UpdateFaqRequest {
  question?: string;
  answer?: string;
  category?: string;
}

// ─── WebSocket / STOMP ──────────────────────────────────

export interface StompMessageEvent {
  type: 'MESSAGE_CREATED';
  conversationId: string;
  messageId: string;
  sequenceNo: number;
  senderType: SenderType;
  content: string;
}

// ─── WebSocket status event (giả định — chưa chốt với backend) ──────────────
// ASSUMPTION: Backend gửi event này khi conversation status thay đổi.
// Shape và type string chưa được xác nhận; đặt ở đây để dễ đổi khi có hợp đồng thực.
export interface StompStatusEvent {
  type: 'CONVERSATION_STATUS_CHANGED';
  conversationId: string;
  status: ConversationStatus;
}

export type StompEvent = StompMessageEvent | StompStatusEvent;
