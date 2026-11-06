import { http, HttpResponse, delay } from 'msw';
import { v4 as uuidv4 } from 'uuid';
import { conversations } from './guest.handlers';
import { mockQueueConversations, mockConversationMessages } from '../data/conversations';
import type {
  StaffQueueResponse,
  SendMessageRequest,
  SendMessageResponse,
  Message,
} from '../../api/types';

// Thêm conversation mẫu vào state
for (const qc of mockQueueConversations) {
  if (!conversations.has(qc.conversationId)) {
    const msgs = mockConversationMessages.filter(
      (m) => m.conversationId === qc.conversationId,
    );
    conversations.set(qc.conversationId, {
      messages: msgs,
      status: qc.status,
    });
  }
}

const claimedConversations = new Set<string>();

export const staffHandlers = [
  // GET /api/v1/staff/queue
  http.get('/api/v1/staff/queue', async () => {
    await delay(300);

    // Tập hợp tất cả conversation WAITING_AGENT chưa bị claim
    const waiting = [];
    for (const [convId, conv] of conversations.entries()) {
      if (conv.status === 'WAITING_AGENT' && !claimedConversations.has(convId)) {
        waiting.push({
          conversationId: convId,
          status: conv.status as 'WAITING_AGENT',
          createdAt: conv.messages[0]?.createdAt ?? new Date().toISOString(),
          lastMessageAt: conv.messages[conv.messages.length - 1]?.createdAt,
          messageCount: conv.messages.length,
        });
      }
    }

    // Thêm cả mock queue nếu chưa có trong conversations
    for (const qc of mockQueueConversations) {
      if (!claimedConversations.has(qc.conversationId) && !waiting.find(w => w.conversationId === qc.conversationId)) {
        waiting.push(qc);
      }
    }

    const body: StaffQueueResponse = { conversations: waiting };
    return HttpResponse.json(body);
  }),

  // POST /api/v1/staff/conversations/:id/claim
  http.post('/api/v1/staff/conversations/:id/claim', async ({ params }) => {
    await delay(300);

    const conversationId = params['id'] as string;
    const conv = conversations.get(conversationId);

    if (!conv) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Không tìm thấy hội thoại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    if (claimedConversations.has(conversationId)) {
      return HttpResponse.json(
        { code: 'CONFLICT', message: 'Hội thoại đã được nhân viên khác tiếp nhận', requestId: uuidv4() },
        { status: 409 },
      );
    }

    claimedConversations.add(conversationId);
    conv.status = 'AGENT_ACTIVE';

    // Thêm tin nhắn hệ thống
    const systemMsg: Message = {
      messageId: uuidv4(),
      conversationId,
      sequenceNo: conv.messages.length + 1,
      senderType: 'SYSTEM',
      content: 'Nhân viên đã tham gia hội thoại.',
      createdAt: new Date().toISOString(),
    };
    conv.messages.push(systemMsg);

    return new HttpResponse(null, { status: 200 });
  }),

  // POST /api/v1/staff/conversations/:id/messages
  http.post('/api/v1/staff/conversations/:id/messages', async ({ request, params }) => {
    await delay(300);

    const conversationId = params['id'] as string;
    const conv = conversations.get(conversationId);

    if (!conv) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Không tìm thấy hội thoại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    const reqBody = (await request.json()) as SendMessageRequest;

    const seqNo = conv.messages.length + 1;
    const agentMsg: Message = {
      messageId: uuidv4(),
      conversationId,
      sequenceNo: seqNo,
      senderType: 'AGENT',
      content: reqBody.content,
      createdAt: new Date().toISOString(),
    };
    conv.messages.push(agentMsg);

    const response: SendMessageResponse = {
      messageId: agentMsg.messageId,
      conversationId,
      sequenceNo: agentMsg.sequenceNo,
      senderType: agentMsg.senderType,
      createdAt: agentMsg.createdAt,
    };

    return HttpResponse.json(response, { status: 201 });
  }),
];
