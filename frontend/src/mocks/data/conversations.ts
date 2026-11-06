import type { Message, QueueConversation } from '../../api/types';

/** Hội thoại mẫu trong hàng đợi nhân viên */
export const mockQueueConversations: QueueConversation[] = [
  {
    conversationId: 'conv-queue-1',
    status: 'WAITING_AGENT',
    createdAt: '2024-06-15T10:30:00Z',
    lastMessageAt: '2024-06-15T10:32:00Z',
    messageCount: 5,
  },
  {
    conversationId: 'conv-queue-2',
    status: 'WAITING_AGENT',
    createdAt: '2024-06-15T10:25:00Z',
    lastMessageAt: '2024-06-15T10:28:00Z',
    messageCount: 3,
  },
];

/** Tin nhắn mẫu cho demo */
export const mockConversationMessages: Message[] = [
  {
    messageId: 'msg-1',
    conversationId: 'conv-queue-1',
    sequenceNo: 1,
    senderType: 'GUEST',
    content: 'Xin chào, tôi muốn hỏi về iPhone 15 Pro Max',
    createdAt: '2024-06-15T10:30:00Z',
  },
  {
    messageId: 'msg-2',
    conversationId: 'conv-queue-1',
    sequenceNo: 2,
    senderType: 'BOT',
    content: 'Chào bạn! iPhone 15 Pro Max hiện có giá 29.990.000đ, chip A17 Pro, camera 48MP. Bạn muốn biết thêm thông tin gì ạ?',
    createdAt: '2024-06-15T10:30:05Z',
  },
  {
    messageId: 'msg-3',
    conversationId: 'conv-queue-1',
    sequenceNo: 3,
    senderType: 'GUEST',
    content: 'Tôi muốn biết về chính sách trả góp',
    createdAt: '2024-06-15T10:31:00Z',
  },
  {
    messageId: 'msg-4',
    conversationId: 'conv-queue-1',
    sequenceNo: 4,
    senderType: 'BOT',
    content: 'Chúng tôi hỗ trợ trả góp 0% qua thẻ tín dụng. Bạn có muốn nói chuyện với nhân viên để được tư vấn chi tiết hơn không?',
    createdAt: '2024-06-15T10:31:05Z',
  },
  {
    messageId: 'msg-5',
    conversationId: 'conv-queue-1',
    sequenceNo: 5,
    senderType: 'SYSTEM',
    content: 'Khách hàng yêu cầu hỗ trợ từ nhân viên.',
    createdAt: '2024-06-15T10:32:00Z',
  },
];
