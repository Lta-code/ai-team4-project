import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget, mergeWidgetMessages } from './ChatWidget';
import {
  ApiException,
  MAX_MESSAGE_LENGTH,
  type MockNetworkFaultConfig,
  type RestSendMessageResponse,
  type WidgetMessageItem
} from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function noopStompConnect(opts: StompSubscribeOptions): StompConnectionHandle {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

function createDeferred<T>() {
  let resolveFn!: (value: T) => void;
  let rejectFn!: (reason?: unknown) => void;
  const promise = new Promise<T>((resolve, reject) => {
    resolveFn = resolve;
    rejectFn = reject;
  });
  return { promise, resolve: resolveFn, reject: rejectFn };
}

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_test_1',
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'msg_srv_default',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      createdAt: '2026-11-01T10:00:00.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('ChatWidget W2 + W3 (REST Mục 8, Optimistic UI, Bot Replies, Fallback 503)', () => {
  it('hiển thị trạng thái pending khi đang gửi và chuyển sang acked sau khi server xác nhận', async () => {
    const deferred = createDeferred<RestSendMessageResponse>();
    const sendMessage = vi.fn().mockReturnValue(deferred.promise);
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Xin chào shop' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByText('Đang gửi')).toBeInTheDocument();
    expect(screen.getByText('Xin chào shop')).toBeInTheDocument();

    deferred.resolve({
      messageId: 'srv_msg_1',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Xin chào shop',
      createdAt: '2026-11-01T10:00:05.000Z'
    });

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });
    expect(screen.queryByText('Đang gửi')).not.toBeInTheDocument();
    expect(screen.getByText('Xin chào shop')).toBeInTheDocument();
    const items = screen.getAllByTestId('chat-message');
    expect(items).toHaveLength(1);
    expect(items[0]).toHaveAttribute('data-seq', '1');
    expect(items[0]).toHaveAttribute('data-status', 'acked');
  });

  it('chuyển trạng thái failed khi lỗi 429 và bấm Thử lại giữ nguyên clientMessageId', async () => {
    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(429, {
          code: 'RATE_LIMITED',
          message: 'Gửi quá nhanh, chờ giây lát.',
          requestId: 'req_429'
        })
      )
      .mockResolvedValueOnce({
        messageId: 'srv_msg_retry_1',
        conversationId: 'conv_test_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'Phí giao hàng bao nhiêu?',
        createdAt: '2026-11-01T10:01:00.000Z'
      });
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Phí giao hàng bao nhiêu?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByText('Gửi thất bại')).toBeInTheDocument();
    const retryBtn = screen.getByRole('button', { name: /Thử lại/i });
    expect(retryBtn).toBeInTheDocument();

    const firstPayload = sendMessage.mock.calls[0][2] as {
      clientMessageId: string;
      content: string;
    };

    fireEvent.click(retryBtn);

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });
    expect(sendMessage).toHaveBeenCalledTimes(2);
    const secondPayload = sendMessage.mock.calls[1][2] as {
      clientMessageId: string;
      content: string;
    };
    expect(secondPayload.clientMessageId).toBe(firstPayload.clientMessageId);
    expect(secondPayload.content).toBe('Phí giao hàng bao nhiêu?');
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
  });

  it('F5 backfill qua GET /messages?afterSeq=0 theo vòng lặp hasMore, loại trùng messageId và sắp xếp tăng dần sequenceNo', async () => {
    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_saved',
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE'
      })
    );

    const createGuestSession = vi.fn();
    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_saved',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin số 2',
            createdAt: '2026-11-01T10:00:02.000Z'
          },
          {
            messageId: 'm_1',
            conversationId: 'conv_saved',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Tin số 1',
            createdAt: '2026-11-01T10:00:01.000Z'
          }
        ],
        nextSeq: 2,
        hasMore: true
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_saved',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin số 2',
            createdAt: '2026-11-01T10:00:02.000Z'
          },
          {
            messageId: 'm_3',
            conversationId: 'conv_saved',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin số 3',
            createdAt: '2026-11-01T10:00:03.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: false
      });

    const client = createFakeClient({ createGuestSession, getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    await waitFor(() => {
      expect(screen.getAllByTestId('chat-message')).toHaveLength(3);
    });

    expect(createGuestSession).not.toHaveBeenCalled();
    expect(getMessages).toHaveBeenCalledTimes(2);
    expect(getMessages).toHaveBeenNthCalledWith(1, 'conv_saved', 'tok_saved', 0);
    expect(getMessages).toHaveBeenNthCalledWith(2, 'conv_saved', 'tok_saved', 2);

    const seqs = screen
      .getAllByTestId('chat-message')
      .map((el) => el.getAttribute('data-seq'));
    expect(seqs).toEqual(['1', '2', '3']);
  });

  it('validate inline 400 cho nội dung rỗng và vượt 1000 ký tự kèm bộ đếm ký tự', async () => {
    const sendMessage = vi.fn();
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: '   ' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(screen.getByTestId('input-validation-error')).toBeInTheDocument();
    expect(sendMessage).not.toHaveBeenCalled();

    const tooLong = 'a'.repeat(MAX_MESSAGE_LENGTH + 1);
    fireEvent.change(input, { target: { value: tooLong } });
    expect(screen.getByTestId('char-counter')).toHaveTextContent(
      `${MAX_MESSAGE_LENGTH + 1}/${MAX_MESSAGE_LENGTH}`
    );

    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(screen.getByTestId('input-validation-error')).toHaveTextContent('1000');
    expect(sendMessage).not.toHaveBeenCalled();
  });

  it('xử lý 401 SESSION_EXPIRED: xóa sessionStorage, khóa gửi và không tự chuyển lịch sử cũ sang phiên mới', async () => {
    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_old',
        conversationId: 'conv_old',
        status: 'BOT_ACTIVE'
      })
    );

    const createGuestSession = vi.fn().mockResolvedValue({
      sessionToken: 'tok_fresh',
      conversationId: 'conv_fresh',
      status: 'BOT_ACTIVE'
    });

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_old',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'old_m_1',
            conversationId: 'conv_old',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới',
            createdAt: '2026-11-01T09:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_fresh',
        status: 'BOT_ACTIVE',
        messages: [],
        nextSeq: 0,
        hasMore: false
      });

    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(401, {
        code: 'SESSION_EXPIRED',
        message: 'Phiên guest đã hết hạn.',
        requestId: 'req_401'
      })
    );

    const client = createFakeClient({
      createGuestSession,
      getMessages,
      sendMessage
    });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    expect(
      await screen.findByText('Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới')
    ).toBeInTheDocument();

    const input = screen.getByLabelText('Nội dung tin nhắn');
    fireEvent.change(input, { target: { value: 'Thử gửi khi token hết hạn' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    const newSessionBtn = await screen.findByRole('button', {
      name: /Bắt đầu phiên mới/i
    });
    expect(newSessionBtn).toBeInTheDocument();
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    expect(createGuestSession).not.toHaveBeenCalled();
    expect(input).toBeDisabled();

    fireEvent.click(newSessionBtn);

    await waitFor(() => {
      expect(createGuestSession).toHaveBeenCalledTimes(1);
    });
    await waitFor(() => {
      expect(
        screen.queryByText('Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới')
      ).not.toBeInTheDocument();
    });
    const storedRaw = window.sessionStorage.getItem('ai_chat_guest_session_v1');
    expect(storedRaw).toContain('conv_fresh');
  });

  it('mergeWidgetMessages thay thế bubble temp lạc quan khi bản acked khớp clientMessageId', () => {
    const tempItem: WidgetMessageItem = {
      messageId: 'temp:key_1',
      conversationId: 'conv_1',
      sequenceNo: Number.MAX_SAFE_INTEGER,
      clientMessageId: 'key_1',
      senderType: 'CUSTOMER',
      senderName: 'Bạn',
      content: 'Hello',
      createdAt: '2026-11-01T10:00:00.000Z',
      deliveryStatus: 'pending'
    };
    const ackedItem: WidgetMessageItem = {
      messageId: 'srv_1',
      conversationId: 'conv_1',
      sequenceNo: 5,
      clientMessageId: 'key_1',
      senderType: 'CUSTOMER',
      senderName: 'Bạn',
      content: 'Hello',
      createdAt: '2026-11-01T10:00:01.000Z',
      deliveryStatus: 'acked'
    };

    const merged = mergeWidgetMessages([tempItem], [ackedItem]);
    expect(merged).toHaveLength(1);
    expect(merged[0].messageId).toBe('srv_1');
    expect(merged[0].deliveryStatus).toBe('acked');
    expect(merged[0].sequenceNo).toBe(5);
  });

  it('hiển thị thẻ sản phẩm gợi ý và hiển thị an toàn khi thiếu dữ liệu giá/tồn kho', async () => {
    const getMessages = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'bot_prod_1',
          conversationId: 'conv_test_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content: 'Mình tìm thấy 2 mẫu phù hợp:',
          createdAt: '2026-11-08T09:00:00.000Z',
          suggestedProducts: [
            {
              id: 'prod_01',
              sku: 'SP001',
              name: 'Áo Thun Cotton Basic',
              price: 199000,
              stockQty: 24,
              sizes: ['M', 'L'],
              colors: ['đen']
            },
            {
              id: 'prod_missing',
              sku: 'SP999',
              name: 'Mẫu chưa cập nhật giá tồn',
              price: null,
              stockQty: null
            }
          ],
          quickReplies: []
        },
        {
          messageId: 'bot_empty_1',
          conversationId: 'conv_test_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: '   ',
          createdAt: '2026-11-08T09:00:05.000Z',
          suggestedProducts: [],
          quickReplies: []
        }
      ],
      nextSeq: 2,
      hasMore: false
    });
    const client = createFakeClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const cardFull = await screen.findByTestId('suggested-product-SP001');
    expect(cardFull).toHaveTextContent(/199[.,]000đ/);
    expect(cardFull).toHaveTextContent('Còn 24');

    const cardMissing = screen.getByTestId('suggested-product-SP999');
    expect(cardMissing).toHaveTextContent('Chưa có dữ liệu giá');
    expect(cardMissing).toHaveTextContent('Chưa có dữ liệu tồn kho');

    expect(screen.getByTestId('bot-safe-fallback')).toBeInTheDocument();
  });

  it('hiển thị thẻ FAQ chuẩn và nút quick-reply CLARIFY bấm để gửi tiếp', async () => {
    const getMessages = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'bot_faq_1',
          conversationId: 'conv_test_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content:
            '[Phí giao hàng tiêu chuẩn] Phí giao hàng đồng giá 25.000đ nội thành.',
          createdAt: '2026-11-08T09:05:00.000Z',
          replyKind: 'FAQ',
          faqTitle: 'Phí giao hàng tiêu chuẩn',
          suggestedProducts: [],
          quickReplies: []
        },
        {
          messageId: 'bot_clarify_1',
          conversationId: 'conv_test_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Bạn muốn hỏi cụ thể mục nào về giao hàng?',
          createdAt: '2026-11-08T09:05:02.000Z',
          replyKind: 'CLARIFY',
          decision: 'CLARIFY',
          suggestedProducts: [],
          quickReplies: ['Phí giao hàng bao nhiêu?', 'Giao hàng mất bao lâu?']
        }
      ],
      nextSeq: 2,
      hasMore: false
    });
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'cust_qr_1',
      conversationId: 'conv_test_1',
      sequenceNo: 3,
      senderType: 'CUSTOMER',
      content: 'Phí giao hàng bao nhiêu?',
      createdAt: '2026-11-08T09:05:10.000Z'
    });
    const client = createFakeClient({ getMessages, sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const faqBlock = await screen.findByTestId('bot-faq-answer');
    expect(faqBlock).toHaveTextContent('Phí giao hàng tiêu chuẩn');
    expect(faqBlock).toHaveTextContent('25.000đ nội thành');

    expect(screen.getByTestId('bot-clarify-hint')).toBeInTheDocument();
    const qrButtons = screen.getAllByTestId('quick-reply-btn');
    expect(qrButtons).toHaveLength(2);

    fireEvent.click(qrButtons[0]);

    await waitFor(() => {
      expect(sendMessage).toHaveBeenCalledTimes(1);
    });
    const payload = sendMessage.mock.calls[0][2] as { content: string };
    expect(payload.content).toBe('Phí giao hàng bao nhiêu?');
  });

  it('hiển thị an toàn khi 503 ML_UNAVAILABLE: không mất tin khách và cho phép chuyển nhân viên', async () => {
    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(503, {
        code: 'ML_UNAVAILABLE',
        message: 'Dịch vụ AI tạm thời không phản hồi (503).',
        requestId: 'req_503'
      })
    );
    const requestHandoff = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'WAITING_AGENT'
    });
    const client = createFakeClient({ sendMessage, requestHandoff });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Tư vấn áo khoác chống nước' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByTestId('ml-unavailable-fallback')).toBeInTheDocument();
    expect(screen.getByText('Tư vấn áo khoác chống nước')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Thử lại/i })).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('btn-fallback-handoff'));

    await waitFor(() => {
      expect(requestHandoff).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByText('CHỜ NHÂN VIÊN')).toBeInTheDocument();
  });

  it('tự động gửi câu hỏi kèm SKU đúng 1 lần khi nhận pendingPrompt từ Storefront', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'msg_from_store_1',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Hỏi thông tin chi tiết sản phẩm SP004 (Áo Sơ Mi Oxford Tay Dài)',
      createdAt: '2026-11-08T10:15:00.000Z'
    });
    const onConsumed = vi.fn();
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
        pendingPrompt={{
          id: 42,
          text: 'Hỏi thông tin chi tiết sản phẩm SP004 (Áo Sơ Mi Oxford Tay Dài)'
        }}
        onPendingPromptConsumed={onConsumed}
      />
    );

    await waitFor(() => {
      expect(sendMessage).toHaveBeenCalledTimes(1);
    });
    const sent = sendMessage.mock.calls[0][2] as { content: string };
    expect(sent.content).toContain('SP004');
    expect(onConsumed).toHaveBeenCalledWith(42);
  });
});
