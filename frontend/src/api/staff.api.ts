import { apiClient } from './client';
import type {
  SendMessageRequest,
  SendMessageResponse,
  StaffQueueResponse,
  GetMessagesResponse,
} from './types';

/**
 * API cho nhân viên hỗ trợ.
 */
export const staffApi = {
  /** Lấy hàng đợi hội thoại cần hỗ trợ */
  getQueue(): Promise<StaffQueueResponse> {
    return apiClient<StaffQueueResponse>('/api/v1/staff/queue');
  },

  /** Nhận (claim) một hội thoại. Trả về 409 nếu đã bị claim. */
  claimConversation(conversationId: string): Promise<void> {
    return apiClient<void>(
      `/api/v1/staff/conversations/${conversationId}/claim`,
      { method: 'POST', noContent: true },
    );
  },

  /** Gửi tin nhắn trong hội thoại đã claim */
  sendMessage(
    conversationId: string,
    body: SendMessageRequest,
  ): Promise<SendMessageResponse> {
    return apiClient<SendMessageResponse>(
      `/api/v1/staff/conversations/${conversationId}/messages`,
      { method: 'POST', body },
    );
  },

  /** Lấy tin nhắn của hội thoại (dùng chung endpoint khách) */
  getMessages(
    conversationId: string,
    afterSeq = 0,
  ): Promise<GetMessagesResponse> {
    return apiClient<GetMessagesResponse>(
      `/api/v1/conversations/${conversationId}/messages?afterSeq=${afterSeq}`,
    );
  },
};
