import { useRef, useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import { QaSimulatorDrawer } from '../components/qa/QaSimulatorDrawer';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import type { ChatApiClient } from '../services/chatApiClient';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  ApiException,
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

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_err_1',
      conversationId: 'conv_err_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn(),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('errorHandling — Đủ 8 mã lỗi Mục 8.4, TC-ACL-01..02, TC-ML-ERR-01, QA Drawer & A11y', () => {
  it('TC-ACL-01 & TC-ACL-02 (404 NOT_FOUND / 403 FORBIDDEN): không lộ ID hội thoại và không hiển thị dữ liệu trái quyền', async () => {
    const sanitized = sanitizeSafeErrorForDisplay({
      code: 'NOT_FOUND',
      message: 'Không tìm thấy cuộc hội thoại conv_secret_999.',
      requestId: 'req_404_secret'
    });
    expect(sanitized.message).not.toContain('conv_secret_999');

    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_guest_A',
        conversationId: 'conv_guest_B_secret',
        status: 'BOT_ACTIVE'
      })
    );

    const getMessages = vi.fn().mockRejectedValueOnce(
      new ApiException(404, {
        code: 'NOT_FOUND',
        message: 'Không tìm thấy cuộc hội thoại conv_guest_B_secret.',
        requestId: 'req_idor_404'
      })
    );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ getMessages })}
        stompConnect={noopStompConnect}
      />
    );

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('[NOT_FOUND]');
    expect(alert).not.toHaveTextContent('conv_guest_B_secret');
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);
    expect(
      screen.getByRole('button', { name: /Bắt đầu phiên mới/i })
    ).toBeInTheDocument();
  });

  it('xử lý 400 VALIDATION_ERROR từ server và 403 FORBIDDEN: xóa bubble tạm và thông báo an toàn', async () => {
    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Nội dung chứa ký tự không hợp lệ.',
          requestId: 'req_400'
        })
      )
      .mockRejectedValueOnce(
        new ApiException(403, {
          code: 'FORBIDDEN',
          message: 'Bạn không thuộc cuộc hội thoại này.',
          requestId: 'req_403'
        })
      );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ sendMessage })}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Test 400 server' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByTestId('input-validation-error')).toHaveTextContent(
      'Nội dung chứa ký tự không hợp lệ.'
    );
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);

    fireEvent.change(input, { target: { value: 'Test 403 server' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent('[FORBIDDEN]');
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);
  });

  it('TC-ML-ERR-01 (503 ML_UNAVAILABLE): không mất tin khách, không treo chat, cho phép chuyển nhân viên', async () => {
    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(503, {
        code: 'ML_UNAVAILABLE',
        message: 'FastAPI ML không phản hồi (503).',
        requestId: 'req_ml_503'
      })
    );
    const requestHandoff = vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'WAITING_AGENT'
    });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ sendMessage, requestHandoff })}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Shop còn quần jeans size 30 không?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByTestId('ml-unavailable-fallback')).toBeInTheDocument();
    expect(
      screen.getByText('Shop còn quần jeans size 30 không?')
    ).toBeInTheDocument();
    expect(input).not.toBeDisabled();

    fireEvent.click(screen.getByTestId('btn-fallback-handoff'));
    await waitFor(() => expect(requestHandoff).toHaveBeenCalledTimes(1));
  });

  it('xử lý 429 RATE_LIMITED, 409 CONFLICT (tự đồng bộ lại) và WS_DISCONNECTED', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const stompConnect = (opts: StompSubscribeOptions): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return createNoopStompHandle('CONNECTED');
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_err_1',
        status: 'BOT_ACTIVE',
        messages: [],
        nextSeq: 0,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_err_1',
        status: 'CLOSED',
        messages: [],
        nextSeq: 0,
        hasMore: false
      });

    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(429, {
          code: 'RATE_LIMITED',
          message: 'Gửi quá nhanh.',
          requestId: 'req_429'
        })
      )
      .mockRejectedValueOnce(
        new ApiException(409, {
          code: 'CONFLICT',
          message: 'Hội thoại đã đóng.',
          requestId: 'req_409'
        })
      );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ getMessages, sendMessage })}
        stompConnect={stompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Spam nhanh' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent('[RATE_LIMITED]');

    fireEvent.change(input, { target: { value: 'Tin sau khi đóng' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => {
      expect(getMessages).toHaveBeenCalledTimes(2);
    });
    expect(screen.getByText('ĐÃ ĐÓNG (CLOSED)')).toBeInTheDocument();

    act(() => {
      capturedOpts?.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
    });
    expect(screen.getByTestId('ws-disconnected-banner')).toHaveTextContent(
      '[WS_DISCONNECTED]'
    );
  });

  it('QaSimulatorDrawer mặc định ẩn, bấm mở tự focus nút Đóng, nhấn Escape đóng drawer và trả focus về nút mở', () => {
    function DrawerHarness() {
      const [open, setOpen] = useState(false);
      const toggleRef = useRef<HTMLButtonElement | null>(null);
      return (
        <div>
          <button
            ref={toggleRef}
            type="button"
            data-testid="qa-drawer-toggle"
            onClick={() => setOpen((prev) => !prev)}
          >
            Mở QA
          </button>
          <QaSimulatorDrawer
            isOpen={open}
            onClose={() => {
              setOpen(false);
              toggleRef.current?.focus();
            }}
            apiMode="mock"
            faultConfig={DEFAULT_FAULT_CONFIG}
            onToggleFault={vi.fn()}
            onLatencyChange={vi.fn()}
            onResetMockData={vi.fn()}
            hasLastAttempt={false}
            onTriggerIdempotencyReplay={vi.fn()}
            onTriggerIdempotencyConflict={vi.fn()}
            lastWidgetError={null}
          />
        </div>
      );
    }

    render(<DrawerHarness />);
    expect(screen.queryByTestId('qa-simulator-drawer')).not.toBeInTheDocument();

    const toggleBtn = screen.getByTestId('qa-drawer-toggle');
    fireEvent.click(toggleBtn);
    expect(screen.getByTestId('qa-simulator-drawer')).toBeInTheDocument();
    expect(document.activeElement).toBe(screen.getByTestId('qa-drawer-close'));

    fireEvent.keyDown(window, { key: 'Escape' });
    expect(screen.queryByTestId('qa-simulator-drawer')).not.toBeInTheDocument();
    expect(document.activeElement).toBe(toggleBtn);
  });

  it('ChatWidget hỗ trợ phím Escape thu gọn widget và trả focus sạch về nút thu gọn/mở rộng', async () => {
    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient()}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.keyDown(input, { key: 'Escape' });
    const collapseBtn = screen.getByTestId('widget-collapse-btn');
    expect(collapseBtn).toHaveAttribute('aria-expanded', 'false');
    expect(document.activeElement).toBe(collapseBtn);

    fireEvent.click(collapseBtn);
    expect(collapseBtn).toHaveAttribute('aria-expanded', 'true');
  });
});
