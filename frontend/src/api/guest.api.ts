import { apiClient } from './client';
import type {
  CreateGuestSessionResponse,
  GetMessagesResponse,
  HandoffResponse,
  SendMessageRequest,
  SendMessageResponse,
} from './types';

/**
 * API cho khách (guest session).
 * Tất cả guest endpoint được cô lập ở đây.
 */
export const guestApi = {
  /** Tạo phiên mới cho khách */
  createSession(): Promise<CreateGuestSessionResponse> {
    return apiClient<CreateGuestSessionResponse>('/api/v1/guest-sessions', {
      method: 'POST',
    });
  },

  /** Lấy tin nhắn của hội thoại (phân trang theo sequenceNo) */
  getMessages(
    conversationId: string,
    afterSeq = 0,
  ): Promise<GetMessagesResponse> {
    return apiClient<GetMessagesResponse>(
      `/api/v1/conversations/${conversationId}/messages?afterSeq=${afterSeq}`,
    );
  },

  /** Gửi tin nhắn (idempotent — retry an toàn với cùng clientMessageId) */
  sendMessage(
    conversationId: string,
    body: SendMessageRequest,
  ): Promise<SendMessageResponse> {
    return apiClient<SendMessageResponse>(
      `/api/v1/conversations/${conversationId}/messages`,
      { method: 'POST', body },
    );
  },

  /** Yêu cầu chuyển sang nhân viên hỗ trợ */
  requestHandoff(conversationId: string): Promise<HandoffResponse> {
    return apiClient<HandoffResponse>(
      `/api/v1/conversations/${conversationId}/handoff`,
      { method: 'POST' },
    );
  },
};
