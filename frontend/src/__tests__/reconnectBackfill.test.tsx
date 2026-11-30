import { describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import {
  computeReconnectBackoffMs,
  parseStompPayload,
  resolveStompDestination,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import type { ChatApiClient } from '../services/chatApiClient';
import type { MockNetworkFaultConfig } from '../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function createFakeChatClient(
  overrides: Partial<ChatApiClient> = {}
): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_ws_1',
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'm_1',
          conversationId: 'conv_ws_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content: 'Xin chào từ Bot',
          createdAt: '2026-11-14T10:00:00.000Z'
        }
      ],
      nextSeq: 1,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'm_2',
      conversationId: 'conv_ws_1',
      sequenceNo: 2,
      senderType: 'CUSTOMER',
      content: 'Tin gửi qua REST lúc mất WS',
      createdAt: '2026-11-14T10:00:05.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('STOMP Client & Reconnect Backfill afterSeq — TC-RT-02, TC-RT-03, TC-RT-05', () => {
  it('computeReconnectBackoffMs tăng theo cấp số nhân và chặn trần maxMs', () => {
    expect(computeReconnectBackoffMs(0, 1000, 15000)).toBe(1000);
    expect(computeReconnectBackoffMs(1, 1000, 15000)).toBe(2000);
    expect(computeReconnectBackoffMs(2, 1000, 15000)).toBe(4000);
    expect(computeReconnectBackoffMs(3, 1000, 15000)).toBe(8000);
    expect(computeReconnectBackoffMs(4, 1000, 15000)).toBe(15000);
    expect(computeReconnectBackoffMs(10, 1000, 15000)).toBe(15000);
  });

  it('resolveStompDestination thay {conversationId} và parseStompPayload chịu lỗi JSON an toàn', () => {
    expect(
      resolveStompDestination(
        'GUEST',
        'conv-99',
        '/user/queue/conversations/{conversationId}'
      )
    ).toBe('/user/queue/conversations/conv-99');

    const parsed = parseStompPayload(
      JSON.stringify({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv-99',
        messageId: 'msg-16',
        sequenceNo: 16,
        senderType: 'BOT',
        content: 'Phản hồi realtime'
      })
    );
    expect(parsed).not.toBeNull();
    expect(parsed?.type).toBe('MESSAGE_CREATED');
    expect(parsed?.message?.messageId).toBe('msg-16');
    expect(parsed?.message?.sequenceNo).toBe(16);

    expect(parseStompPayload('{not-json')).toBeNull();
    expect(parseStompPayload('')).toBeNull();
  });

  it('TC-RT-02 & TC-RT-05: mất WS -> nối lại tự gọi GET /messages?afterSeq=lastSeenSeq (hết hasMore), khử trùng messageId và sort tăng dần', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'CONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Tin khởi tạo #1',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin bị lỡ #2',
            createdAt: '2026-11-14T10:00:10.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: true
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'AGENT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_4',
            conversationId: 'conv_ws_1',
            sequenceNo: 4,
            senderType: 'STAFF',
            content: 'Nhân viên trả lời #4',
            createdAt: '2026-11-14T10:00:30.000Z'
          }
        ],
        nextSeq: 4,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    expect(await screen.findByText('Tin khởi tạo #1')).toBeInTheDocument();
    await waitFor(() => {
      expect(capturedOpts).not.toBeNull();
    });

    act(() => {
      capturedOpts?.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
    });

    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();
    expect(screen.getByTestId('ws-status-badge')).toHaveTextContent('WS DISCONNECTED');

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    await waitFor(() => {
      expect(screen.getAllByTestId('chat-message')).toHaveLength(4);
    });

    expect(getMessages).toHaveBeenNthCalledWith(2, 'conv_ws_1', 'tok_ws_1', 1);
    expect(getMessages).toHaveBeenNthCalledWith(3, 'conv_ws_1', 'tok_ws_1', 3);

    const seqs = screen
      .getAllByTestId('chat-message')
      .map((el) => el.getAttribute('data-seq'));
    expect(seqs).toEqual(['1', '2', '3', '4']);
    expect(screen.queryByTestId('ws-disconnected-banner')).not.toBeInTheDocument();
  });

  it('gửi tin qua REST trong lúc WS_DISCONNECTED vẫn thành công và không bị nhân đôi khi reconnect backfill', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'DISCONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Chào bạn',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin gửi qua REST lúc mất WS',
            createdAt: '2026-11-14T10:00:05.000Z'
          },
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Bot đã phản hồi trong lúc mất socket',
            createdAt: '2026-11-14T10:00:08.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });
    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();

    fireEvent.change(input, { target: { value: 'Tin gửi qua REST lúc mất WS' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    expect(
      await screen.findByText('Bot đã phản hồi trong lúc mất socket')
    ).toBeInTheDocument();
    expect(screen.getAllByTestId('chat-message')).toHaveLength(3);
  });

  it('TC-RT-03: STOMP push phản hồi Bot vào đúng hội thoại và bỏ qua tin nhắn của hội thoại khác', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'CONNECTED'
      };
    };

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeChatClient()}
        stompConnect={mockStompConnect}
      />
    );

    expect(await screen.findByText('Xin chào từ Bot')).toBeInTheDocument();
    await waitFor(() => {
      expect(capturedOpts).not.toBeNull();
    });

    act(() => {
      // Foreign conversation event -> MUST be ignored
      capturedOpts?.onEvent({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv_other_guest',
        message: {
          messageId: 'm_foreign',
          conversationId: 'conv_other_guest',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Tin rò rỉ từ hội thoại khác tuyệt đối không được hiện',
          createdAt: '2026-11-14T10:01:00.000Z'
        }
      });

      // Matching conversation event -> MUST render
      capturedOpts?.onEvent({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv_ws_1',
        message: {
          messageId: 'm_bot_push_2',
          conversationId: 'conv_ws_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Phản hồi Bot đúng hội thoại conv_ws_1',
          createdAt: '2026-11-14T10:01:05.000Z'
        }
      });
    });

    expect(
      screen.getByText('Phản hồi Bot đúng hội thoại conv_ws_1')
    ).toBeInTheDocument();
    expect(
      screen.queryByText('Tin rò rỉ từ hội thoại khác tuyệt đối không được hiện')
    ).not.toBeInTheDocument();
  });
});
