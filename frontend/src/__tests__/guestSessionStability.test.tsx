import { beforeEach, describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { StorefrontApp } from '../apps/StorefrontApp';
import { ApiException } from '../types/contracts';
import type { StompSubscribeOptions } from '../services/stompClient';

const mocks = vi.hoisted(() => ({
  client: {
    mode: 'real' as const,
    createGuestSession: vi.fn(),
    getMessages: vi.fn(),
    sendMessage: vi.fn(),
    requestHandoff: vi.fn(),
    getProducts: vi.fn()
  },
  connect: vi.fn(),
  disconnect: vi.fn()
}));

vi.mock('../services/chatApiClient', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../services/chatApiClient')>()),
  chatApiClient: mocks.client
}));

vi.mock('../services/stompClient', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../services/stompClient')>()),
  connectChatStomp: mocks.connect
}));

const storedSession = {
  sessionToken: 'guest-stability-token',
  conversationId: 'guest-stability-conversation',
  status: 'BOT_ACTIVE'
};

function saveSession(): void {
  window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify(storedSession));
}

describe('INT-FE-P0.1 Guest bootstrap stability in StorefrontApp', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    mocks.client.createGuestSession.mockResolvedValue(storedSession);
    mocks.client.getProducts.mockResolvedValue([]);
    mocks.client.getMessages.mockResolvedValue({ messages: [], nextSeq: 0, hasMore: false });
    mocks.connect.mockImplementation((options: StompSubscribeOptions) => {
      options.onStateChange('CONNECTED');
      return { disconnect: mocks.disconnect, getState: () => 'CONNECTED' };
    });
  });

  it.each(['saved', 'new'] as const)(
    'a 400 history response does not restart bootstrap or create extra sessions (%s session)',
    async (sessionKind) => {
      if (sessionKind === 'saved') {
        saveSession();
      }
      mocks.client.getMessages
        .mockRejectedValueOnce(new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Tham số phân trang không hợp lệ',
          requestId: 'guest-history-400'
        }))
        // Hold unexpected retries so the unfixed feedback loop fails deterministically
        // without flooding the test runner with an unbounded chain of promises.
        .mockImplementation(() => new Promise(() => {}));

      await act(async () => {
        render(<StorefrontApp />);
      });

      expect(mocks.client.getMessages).toHaveBeenCalledTimes(1);
      expect(mocks.client.createGuestSession).toHaveBeenCalledTimes(sessionKind === 'new' ? 1 : 0);
      expect(JSON.parse(window.sessionStorage.getItem('ai_chat_guest_session_v1')!))
        .toMatchObject(storedSession);
    }
  );

  it('restores a valid session without bootstrap or socket churn on parent re-renders', async () => {
    saveSession();
    let view!: ReturnType<typeof render>;
    await act(async () => {
      view = render(<StorefrontApp />);
    });
    expect(mocks.client.getMessages).toHaveBeenCalledWith(
      storedSession.conversationId, storedSession.sessionToken, 0
    );
    expect(mocks.connect).toHaveBeenCalledTimes(1);

    for (let index = 0; index < 3; index += 1) {
      await act(async () => {
        view.rerender(<StorefrontApp />);
      });
    }
    await act(async () => {
      fireEvent.click(screen.getByTestId('cart-toggle-btn'));
    });

    expect(mocks.client.createGuestSession).not.toHaveBeenCalled();
    expect(mocks.client.getMessages).toHaveBeenCalledTimes(1);
    expect(mocks.connect).toHaveBeenCalledTimes(1);
    expect(mocks.disconnect).not.toHaveBeenCalled();
    view.unmount();
    expect(mocks.disconnect).toHaveBeenCalledTimes(1);
  });
});
