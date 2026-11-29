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

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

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
    })
  };
  return Object.assign({}, base, overrides);
}

describe('ChatWidget W2 (REST Mục 8, Optimistic UI, Retry, Backfill, 401)', () => {
  it('hiển thị trạng thái pending khi đang gửi và chuyển sang acked sau khi server xác nhận', async () => {
    const deferred = createDeferred<RestSendMessageResponse>();
    const sendMessage = vi.fn().mockReturnValue(deferred.promise);
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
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
});
