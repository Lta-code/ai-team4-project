import { act, render, renderHook, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatWidget } from '../components/ChatWidget';
import { useStaffQueue } from '../hooks/useStaffQueue';
import { createRealChatApiClient } from '../services/realChatApiClient';
import { createStaffApiClient } from '../services/staffApiClient';
import { createNoopStompHandle, type StompSubscribeOptions } from '../services/stompClient';
import type { MockNetworkFaultConfig, StaffAuthSession } from '../types/contracts';

const id = '00000001-1111-4111-8111-000000000001';
const staffId = '00000002-1111-4111-8111-000000000002';
const timestamp = '2026-12-02T00:00:00Z';
const faultConfig: MockNetworkFaultConfig = {
  simulateWsDisconnected: false, simulateMlOutage: false, simulateSessionExpired: false,
  simulateRateLimited: false, artificialLatencyMs: 0
};
const session: StaffAuthSession = { token: 'staff-token', user: { id: staffId, email: 'staff@example.test', fullName: 'Staff', role: 'STAFF' } };
const stomp = (options: StompSubscribeOptions) => { options.onStateChange('CONNECTED'); return createNoopStompHandle(); };
const response = (body: unknown, status = 200) => ({ ok: status < 400, status, text: async () => JSON.stringify(body) });
const message = (seq: number, senderType: string, content: string) => ({
  messageId: `message-${seq}`, conversationId: id, sequenceNo: String(seq), senderType, content, createdAt: timestamp
});

describe('Live Chat REST polling every 3 seconds', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it('Guest receives Staff messages and claim status without reload, deduplicates and stops on unmount', async () => {
    let status = 'WAITING_AGENT';
    const messages = [message(1, 'CUSTOMER', 'Cần tư vấn')];
    const fetchMock = vi.fn(async () => response({ messages, nextSeq: String(messages.length), hasMore: false, status }));
    vi.stubGlobal('fetch', fetchMock);
    window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({ sessionToken: 'guest-token', conversationId: id, status }));
    let view!: ReturnType<typeof render>;
    await act(async () => { view = render(<ChatWidget faultConfig={faultConfig} syncRevision={0} apiClient={createRealChatApiClient()} stompConnect={stomp} />); });
    expect(screen.getByText('CHỜ NHÂN VIÊN')).toBeInTheDocument();
    status = 'AGENT_ACTIVE';
    messages.push(message(2, 'STAFF', 'Tôi đang hỗ trợ bạn'));
    await act(async () => { await vi.advanceTimersByTimeAsync(2999); });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    await act(async () => { await vi.advanceTimersByTimeAsync(1); });
    expect(screen.getByText('NHÂN VIÊN ĐANG CHAT')).toBeInTheDocument();
    expect(screen.getByText('Tôi đang hỗ trợ bạn')).toBeInTheDocument();
    await act(async () => { await vi.advanceTimersByTimeAsync(6000); });
    expect(screen.getAllByTestId('chat-message')).toHaveLength(2);
    expect(fetchMock).toHaveBeenCalledTimes(4);
    view.unmount();
    await act(async () => { await vi.advanceTimersByTimeAsync(6000); });
    expect(fetchMock).toHaveBeenCalledTimes(4);
  });

  it('Guest polling never overlaps a pending history request', async () => {
    const page = { messages: [], nextSeq: '0', hasMore: false, status: 'WAITING_AGENT' };
    let finish!: (value: ReturnType<typeof response>) => void;
    const fetchMock = vi.fn().mockResolvedValueOnce(response(page))
      .mockImplementation(() => new Promise((resolve) => { finish = resolve; }));
    vi.stubGlobal('fetch', fetchMock);
    window.sessionStorage.setItem('ai_chat_guest_session_v1', JSON.stringify({ sessionToken: 'token', conversationId: id, status: 'WAITING_AGENT' }));
    let view!: ReturnType<typeof render>;
    await act(async () => { view = render(<ChatWidget faultConfig={faultConfig} syncRevision={0} apiClient={createRealChatApiClient()} stompConnect={stomp} />); });
    await act(async () => { await vi.advanceTimersByTimeAsync(9000); });
    expect(fetchMock).toHaveBeenCalledTimes(2);
    view.unmount();
    await act(async () => { finish(response(page)); await vi.advanceTimersByTimeAsync(6000); });
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('Staff reads Customer history after claim and receives new messages alongside real Reply ACKs', async () => {
    let claimed = false;
    const messages = [message(1, 'CUSTOMER', 'Customer cần hỗ trợ')];
    const fetchMock = vi.fn(async (url: string, options: RequestInit) => {
      if (url.includes('/queue?')) return response({ conversations: claimed ? [] : [{ conversationId: id, status: 'WAITING_AGENT', createdAt: timestamp }], page: 0, pageSize: 50, hasMore: false });
      if (url.endsWith('/claim')) {
        claimed = true;
        return response({ conversationId: id, status: 'AGENT_ACTIVE', assignedToMe: true, assignedStaffId: staffId,
          lastMessageSeq: '1', createdAt: timestamp, updatedAt: timestamp });
      }
      if (options.method === 'POST') {
        const payload = JSON.parse(String(options.body));
        const ack = { ...message(2, 'STAFF', payload.content), clientMessageId: payload.clientMessageId };
        messages.push(ack);
        return response(ack, 201);
      }
      return response({ messages, nextSeq: String(messages.length), hasMore: false, status: 'AGENT_ACTIVE' });
    });
    vi.stubGlobal('fetch', fetchMock);
    const client = createStaffApiClient('real');
    const { result, unmount } = renderHook(() => useStaffQueue({ session, staffClient: client, stompConnect: stomp }));
    await act(async () => {});
    await act(async () => { await result.current.claimSelected(); });
    expect(result.current.historyError).toBeNull();
    expect(result.current.convMessages[0].content).toBe('Customer cần hỗ trợ');
    await act(async () => { await result.current.sendReply('Staff trả lời'); });
    messages.push(message(3, 'CUSTOMER', 'Cảm ơn Staff'));
    await act(async () => { await vi.advanceTimersByTimeAsync(3000); });
    expect(result.current.convMessages.map((item) => item.content)).toEqual(['Customer cần hỗ trợ', 'Staff trả lời', 'Cảm ơn Staff']);
    await act(async () => { await vi.advanceTimersByTimeAsync(3000); });
    expect(result.current.convMessages).toHaveLength(3);
    const count = fetchMock.mock.calls.length;
    unmount();
    await act(async () => { await vi.advanceTimersByTimeAsync(6000); });
    expect(fetchMock).toHaveBeenCalledTimes(count);
  });
});
