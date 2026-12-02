import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import { createRealChatApiClient } from '../services/realChatApiClient';
import { createNoopStompHandle, type StompSubscribeOptions } from '../services/stompClient';
import type { MockNetworkFaultConfig } from '../types/contracts';

const fetchMock = vi.fn();
const conversationId = '00000001-1111-4111-8111-000000000001';
const token = 'synthetic-guest-token';
const faultConfig: MockNetworkFaultConfig = {
  simulateWsDisconnected: false, simulateMlOutage: false,
  simulateSessionExpired: false, simulateRateLimited: false, artificialLatencyMs: 0
};

function respond(body: unknown, status = 202): void {
  fetchMock.mockResolvedValueOnce({
    ok: status >= 200 && status < 300, status,
    text: async () => JSON.stringify(body)
  });
}

function noopStomp(options: StompSubscribeOptions) {
  options.onStateChange('CONNECTED');
  return createNoopStompHandle();
}

function renderSavedSession(onErrorNotice = vi.fn()) {
  window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({
    sessionToken: token, conversationId, status: 'BOT_ACTIVE'
  }));
  respond({ messages: [], nextSeq: 0, hasMore: false }, 200);
  render(<ChatWidget faultConfig={faultConfig} syncRevision={0}
    apiClient={createRealChatApiClient()} stompConnect={noopStomp} onErrorNotice={onErrorNotice} />);
  return screen.getByRole('button', { name: 'Yêu cầu gặp nhân viên tư vấn' });
}

describe('INT-FE-P0.3A Guest Handoff REST contract', () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('sends an empty JSON object with Guest auth and excludes the reason', async () => {
    respond({ status: 'WAITING_AGENT' });
    await createRealChatApiClient().requestHandoff('conversation/id', token, 'private reason');

    const [url, options] = fetchMock.mock.calls[0];
    const parsedUrl = new URL(url, 'http://localhost');
    expect(parsedUrl.pathname).toBe('/api/v1/conversations/conversation%2Fid/handoff');
    expect(parsedUrl.search).toBe('');
    expect(options.method).toBe('POST');
    expect(options.headers.Authorization).toBe(`Guest ${token}`);
    expect(options.headers['Content-Type']).toBe('application/json');
    expect(JSON.parse(options.body)).toEqual({});
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('accepts HTTP 202 with status WAITING_AGENT and retains the requested conversation ID', async () => {
    respond({ status: 'WAITING_AGENT' }, 202);
    await expect(createRealChatApiClient().requestHandoff(conversationId, token, 'reason'))
      .resolves.toEqual({ conversationId, status: 'WAITING_AGENT' });
  });

  it.each([null, {}, { status: 'BOT_ACTIVE' }, { status: 'AGENT_ACTIVE' }, { status: 'CLOSED' }, { status: 42 }])(
    'rejects an invalid success body instead of fabricating a successful handoff: %j', async (body) => {
      respond(body);
      await expect(createRealChatApiClient().requestHandoff(conversationId, token, 'reason'))
        .rejects.toMatchObject({ httpStatus: 502, payload: { code: 'VALIDATION_ERROR' } });
      expect(fetchMock).toHaveBeenCalledTimes(1);
    }
  );

  it('preserves a backend validation error and does not retry automatically', async () => {
    respond({ code: 'VALIDATION_ERROR', message: 'Yêu cầu hỗ trợ không hợp lệ', requestId: 'handoff-invalid' }, 400);
    await expect(createRealChatApiClient().requestHandoff(conversationId, token, 'reason'))
      .rejects.toMatchObject({ httpStatus: 400, payload: { requestId: 'handoff-invalid' } });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('accepts the same 202 response on explicit replay and sends no additional payload', async () => {
    respond({ status: 'WAITING_AGENT' });
    respond({ status: 'WAITING_AGENT' });
    const client = createRealChatApiClient();
    const first = await client.requestHandoff(conversationId, token, 'first reason');
    const replay = await client.requestHandoff(conversationId, token, 'replay reason');
    expect(replay).toEqual(first);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls.map(([, options]) => JSON.parse(options.body))).toEqual([{}, {}]);
  });

  it('updates the widget and stored session after a valid 202 and disables repeated handoff', async () => {
    const button = renderSavedSession();
    await waitFor(() => expect(button).toBeEnabled());
    respond({ status: 'WAITING_AGENT' });
    fireEvent.click(button);

    expect(await screen.findByText('CHỜ NHÂN VIÊN')).toBeInTheDocument();
    expect(button).toBeDisabled();
    fireEvent.click(button);
    expect(fetchMock.mock.calls.filter(([url]) => url.endsWith('/handoff'))).toHaveLength(1);
    expect(JSON.parse(window.sessionStorage.getItem('ai_chat_guest_session_v1')!))
      .toMatchObject({ conversationId, status: 'WAITING_AGENT' });
  });

  it('keeps BOT_ACTIVE and reports an invalid 202 response without claiming success', async () => {
    const onErrorNotice = vi.fn();
    const button = renderSavedSession(onErrorNotice);
    await waitFor(() => expect(button).toBeEnabled());
    respond({});
    fireEvent.click(button);

    await waitFor(() => expect(onErrorNotice).toHaveBeenCalledWith(
      expect.objectContaining({ code: 'VALIDATION_ERROR' })
    ));
    expect(screen.getByText('BOT ĐANG HỖ TRỢ')).toBeInTheDocument();
    expect(screen.queryByText('CHỜ NHÂN VIÊN')).not.toBeInTheDocument();
    expect(screen.queryByText('Đã chuyển cuộc hội thoại sang hàng đợi nhân viên tư vấn.')).not.toBeInTheDocument();
    expect(JSON.parse(window.sessionStorage.getItem('ai_chat_guest_session_v1')!))
      .toMatchObject({ conversationId, status: 'BOT_ACTIVE' });
  });
});
