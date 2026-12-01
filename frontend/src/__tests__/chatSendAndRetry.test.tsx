import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import {
  ChatWidget,
  type PendingChatPrompt,
  type QaWidgetAction
} from '../components/ChatWidget';
import { ProductCatalog } from '../components/storefront/ProductCatalog';
import type { ChatApiClient } from '../services/chatApiClient';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  ApiException,
  MAX_MESSAGE_LENGTH,
  type CatalogProductDto,
  type MockNetworkFaultConfig
} from '../types/contracts';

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

const SAMPLE_PRODUCT: CatalogProductDto = {
  id: 'prod_01',
  sku: 'SP001',
  code: 'SP001',
  name: 'Áo Thun Cotton Basic Cổ Tròn',
  category: 'ao_thun',
  price: 199000,
  priceVnd: 199000,
  stockQty: 24,
  attributes: {
    sizes: ['S', 'M', 'L'],
    colors: ['đen'],
    material: 'Cotton',
    description: 'Áo thun basic.'
  },
  sizes: ['S', 'M', 'L'],
  colors: ['đen'],
  material: 'Cotton',
  isActive: true,
  description: 'Áo thun basic.'
};

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_sr_1',
      conversationId: 'conv_sr_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_sr_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'srv_default',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      createdAt: '2026-11-20T10:00:00.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_sr_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([SAMPLE_PRODUCT])
  };
  return Object.assign({}, base, overrides);
}

describe('chatSendAndRetry — TC-VAL-01, TC-RT-01, TC-IDEM-01..02, TC-RT-04 & A11y', () => {
  it('TC-VAL-01 (BVA): chặn độ dài 0 và max+1 (1001); chấp nhận độ dài 1 và max (1000)', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'm_len_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'A',
        createdAt: '2026-11-20T10:00:01.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'm_len_1000',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'x'.repeat(MAX_MESSAGE_LENGTH),
        createdAt: '2026-11-20T10:00:02.000Z'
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
    await waitFor(() => expect(input).not.toBeDisabled());
    const sendBtn = screen.getByRole('button', { name: /Gửi/i });

    // length = 0 -> blocked
    fireEvent.change(input, { target: { value: '' } });
    fireEvent.click(sendBtn);
    expect(screen.getByTestId('input-validation-error')).toBeInTheDocument();
    expect(sendMessage).not.toHaveBeenCalled();

    // length = max + 1 (1001) -> blocked
    fireEvent.change(input, { target: { value: 'x'.repeat(MAX_MESSAGE_LENGTH + 1) } });
    fireEvent.click(sendBtn);
    expect(screen.getByTestId('input-validation-error')).toHaveTextContent('1000');
    expect(sendMessage).not.toHaveBeenCalled();

    // length = 1 -> accepted
    fireEvent.change(input, { target: { value: 'A' } });
    fireEvent.click(sendBtn);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    // length = max (1000) -> accepted
    fireEvent.change(input, { target: { value: 'x'.repeat(MAX_MESSAGE_LENGTH) } });
    fireEvent.click(sendBtn);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));
  });

  it('TC-RT-01: gửi 2 tin nhắn liên tiếp nhận sequenceNo tăng dần, không mất hoặc trùng', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_seq_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Tin thứ nhất',
        createdAt: '2026-11-20T10:01:00.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'srv_seq_2',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'Tin thứ hai',
        createdAt: '2026-11-20T10:01:05.000Z'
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
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Tin thứ nhất' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.change(input, { target: { value: 'Tin thứ hai' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));

    const items = screen.getAllByTestId('chat-message');
    expect(items).toHaveLength(2);
    expect(items.map((el) => el.getAttribute('data-seq'))).toEqual(['1', '2']);
  });

  it('TC-IDEM-01 & TC-RT-04: retry và replay cùng clientMessageId giữ nguyên ID/seq, không tạo tin trùng', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_idem_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Giá áo SP001 bao nhiêu?',
        createdAt: '2026-11-20T10:02:00.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'srv_idem_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Giá áo SP001 bao nhiêu?',
        createdAt: '2026-11-20T10:02:00.000Z',
        isReplay: true
      });

    const client = createFakeClient({ sendMessage });

    function ReplayHarness() {
      const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
      return (
        <div>
          <button
            type="button"
            data-testid="trigger-replay"
            onClick={() => setQaAction({ id: 1, type: 'REPLAY' })}
          >
            Trigger Replay
          </button>
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            qaAction={qaAction}
            onQaActionConsumed={() => setQaAction(null)}
          />
        </div>
      );
    }

    render(<ReplayHarness />);

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Giá áo SP001 bao nhiêu?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.click(screen.getByTestId('trigger-replay'));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));

    const firstKey = (sendMessage.mock.calls[0][2] as { clientMessageId: string })
      .clientMessageId;
    const secondKey = (sendMessage.mock.calls[1][2] as { clientMessageId: string })
      .clientMessageId;
    expect(secondKey).toBe(firstKey);
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
    expect(await screen.findByText(/Idempotency Replay/i)).toBeInTheDocument();
  });

  it('TC-IDEM-02: gửi lại cùng clientMessageId nhưng khác nội dung nhận 409 CONFLICT và giữ bản gốc', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_idem_orig',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Nội dung gốc ban đầu',
        createdAt: '2026-11-20T10:03:00.000Z'
      })
      .mockRejectedValueOnce(
        new ApiException(409, {
          code: 'CONFLICT',
          message: 'Cùng clientMessageId nhưng khác nội dung (409 CONFLICT).',
          requestId: 'req_idem_409'
        })
      );

    const client = createFakeClient({ sendMessage });

    function ConflictHarness() {
      const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
      return (
        <div>
          <button
            type="button"
            data-testid="trigger-conflict"
            onClick={() => setQaAction({ id: 2, type: 'CONFLICT' })}
          >
            Trigger Conflict
          </button>
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            qaAction={qaAction}
            onQaActionConsumed={() => setQaAction(null)}
          />
        </div>
      );
    }

    render(<ConflictHarness />);

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Nội dung gốc ban đầu' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.click(screen.getByTestId('trigger-conflict'));
    expect(await screen.findByRole('alert')).toHaveTextContent('[CONFLICT]');
    expect(screen.getByText('Nội dung gốc ban đầu')).toBeInTheDocument();
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
  });

  it('Storefront bấm "Hỏi Bot về sản phẩm này" tự động gửi SKU vào ChatWidget và hiện thẻ sản phẩm', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'm_store_1',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Hỏi thông tin chi tiết sản phẩm SP001 (Áo Thun Cotton Basic Cổ Tròn)',
      createdAt: '2026-11-20T10:04:00.000Z',
      immediateReply: {
        messageId: 'm_store_bot_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'BOT',
        content: 'Thông tin chi tiết [SP001] Áo Thun Cotton Basic Cổ Tròn',
        createdAt: '2026-11-20T10:04:01.000Z',
        suggestedProducts: [SAMPLE_PRODUCT],
        quickReplies: []
      }
    });
    const client = createFakeClient({ sendMessage });

    function Harness() {
      const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
      return (
        <div>
          <ProductCatalog
            apiClient={client}
            onAskProduct={(p) =>
              setPendingPrompt({ id: 1, text: `Hỏi thông tin chi tiết sản phẩm ${p.sku}` })
            }
          />
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            pendingPrompt={pendingPrompt}
            onPendingPromptConsumed={() => setPendingPrompt(null)}
          />
        </div>
      );
    }

    render(<Harness />);
    const askBtn = await screen.findByTestId('ask-bot-SP001');
    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.click(askBtn);
    expect(await screen.findByTestId('suggested-product-SP001')).toBeInTheDocument();
  });

  it('Accessibility: vùng tin nhắn có role="log" và aria-live="polite", nhấn Enter gửi tin hợp lệ', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'm_a11y_1',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Gửi bằng Enter',
      createdAt: '2026-11-20T10:05:00.000Z'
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

    const logRegion = screen.getByTestId('chat-messages-log');
    expect(logRegion).toHaveAttribute('role', 'log');
    expect(logRegion).toHaveAttribute('aria-live', 'polite');

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Gửi bằng Enter' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);

    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));
  });
});
