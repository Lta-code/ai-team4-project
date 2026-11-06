import { http, HttpResponse, delay } from 'msw';
import { v4 as uuidv4 } from 'uuid';
import type {
  CreateGuestSessionResponse,
  GetMessagesResponse,
  SendMessageRequest,
  SendMessageResponse,
  Message,
  HandoffResponse,
} from '../../api/types';

// In-memory state cho mock
const sessions = new Map<string, { conversationId: string; status: string }>();
const conversations = new Map<string, { messages: Message[]; status: string }>();
const sentClientIds = new Map<string, SendMessageResponse>();

/** Trích session token từ header */
function getGuestToken(request: Request): string | null {
  const auth = request.headers.get('Authorization');
  if (auth?.startsWith('Guest ')) {
    return auth.slice(6);
  }
  return null;
}

/** Tạo phản hồi bot giả lập */
function createBotReply(conversationId: string, seqNo: number): Message {
  const replies = [
    'Cảm ơn bạn đã liên hệ! Tôi có thể giúp gì cho bạn?',
    'Để tôi kiểm tra thông tin cho bạn nhé.',
    'Sản phẩm này hiện đang có sẵn tại cửa hàng.',
    'Bạn có cần thêm thông tin gì khác không?',
    'Tôi sẽ chuyển bạn đến nhân viên hỗ trợ nếu cần thiết.',
  ];
  return {
    messageId: uuidv4(),
    conversationId,
    sequenceNo: seqNo,
    senderType: 'BOT',
    content: replies[Math.floor(Math.random() * replies.length)],
    createdAt: new Date().toISOString(),
  };
}

export const guestHandlers = [
  // POST /api/v1/guest-sessions
  http.post('/api/v1/guest-sessions', async () => {
    await delay(300);

    const sessionToken = uuidv4();
    const conversationId = uuidv4();

    sessions.set(sessionToken, { conversationId, status: 'BOT_ACTIVE' });
    conversations.set(conversationId, { messages: [], status: 'BOT_ACTIVE' });

    const body: CreateGuestSessionResponse = { sessionToken, conversationId };
    return HttpResponse.json(body, { status: 201 });
  }),

  // GET /api/v1/conversations/:id/messages
  http.get('/api/v1/conversations/:id/messages', async ({ request, params }) => {
    await delay(200);

    const token = getGuestToken(request);
    if (!token || !sessions.has(token)) {
      return HttpResponse.json(
        { code: 'SESSION_EXPIRED', message: 'Phiên đã hết hạn', requestId: uuidv4() },
        { status: 401 },
      );
    }

    const conversationId = params['id'] as string;
    const conv = conversations.get(conversationId);
    if (!conv) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Không tìm thấy hội thoại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    const url = new URL(request.url);
    const afterSeq = parseInt(url.searchParams.get('afterSeq') ?? '0', 10);

    const filtered = conv.messages.filter((m) => m.sequenceNo > afterSeq);
    const body: GetMessagesResponse = {
      messages: filtered,
      nextSeq: filtered.length > 0 ? filtered[filtered.length - 1].sequenceNo : afterSeq,
      hasMore: false,
    };
    return HttpResponse.json(body);
  }),

  // POST /api/v1/conversations/:id/messages
  http.post('/api/v1/conversations/:id/messages', async ({ request, params }) => {
    await delay(400);

    const token = getGuestToken(request);
    if (!token || !sessions.has(token)) {
      return HttpResponse.json(
        { code: 'SESSION_EXPIRED', message: 'Phiên đã hết hạn', requestId: uuidv4() },
        { status: 401 },
      );
    }

    const conversationId = params['id'] as string;
    const conv = conversations.get(conversationId);
    if (!conv) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Không tìm thấy hội thoại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    const reqBody = (await request.json()) as SendMessageRequest;

    // Idempotency check: nếu clientMessageId đã gửi, trả lại response cũ (200)
    const existing = sentClientIds.get(reqBody.clientMessageId);
    if (existing) {
      return HttpResponse.json(existing, { status: 200 });
    }

    const seqNo = conv.messages.length + 1;
    const guestMsg: Message = {
      messageId: uuidv4(),
      conversationId,
      sequenceNo: seqNo,
      senderType: 'GUEST',
      content: reqBody.content,
      createdAt: new Date().toISOString(),
    };
    conv.messages.push(guestMsg);

    const response: SendMessageResponse = {
      messageId: guestMsg.messageId,
      conversationId,
      sequenceNo: guestMsg.sequenceNo,
      senderType: guestMsg.senderType,
      createdAt: guestMsg.createdAt,
    };
    sentClientIds.set(reqBody.clientMessageId, response);

    // Bot tự trả lời sau khi nhận tin (chỉ khi BOT_ACTIVE)
    if (conv.status === 'BOT_ACTIVE') {
      const botReply = createBotReply(conversationId, seqNo + 1);
      conv.messages.push(botReply);
    }

    return HttpResponse.json(response, { status: 201 });
  }),

  // POST /api/v1/conversations/:id/handoff
  http.post('/api/v1/conversations/:id/handoff', async ({ request, params }) => {
    await delay(300);

    const token = getGuestToken(request);
    if (!token || !sessions.has(token)) {
      return HttpResponse.json(
        { code: 'SESSION_EXPIRED', message: 'Phiên đã hết hạn', requestId: uuidv4() },
        { status: 401 },
      );
    }

    const conversationId = params['id'] as string;
    const conv = conversations.get(conversationId);
    if (!conv) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Không tìm thấy hội thoại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    conv.status = 'WAITING_AGENT';
    const session = sessions.get(token);
    if (session) session.status = 'WAITING_AGENT';

    // Thêm tin nhắn hệ thống
    const systemMsg: Message = {
      messageId: uuidv4(),
      conversationId,
      sequenceNo: conv.messages.length + 1,
      senderType: 'SYSTEM',
      content: 'Khách hàng yêu cầu hỗ trợ từ nhân viên. Vui lòng chờ trong giây lát.',
      createdAt: new Date().toISOString(),
    };
    conv.messages.push(systemMsg);

    const body: HandoffResponse = { status: 'WAITING_AGENT' };
    return HttpResponse.json(body, { status: 202 });
  }),
];

// Export để staff handlers có thể truy cập state
export { sessions, conversations, sentClientIds };
