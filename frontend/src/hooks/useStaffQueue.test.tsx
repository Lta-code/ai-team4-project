import { act, fireEvent, render, renderHook, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useStaffQueue } from './useStaffQueue';
import { AdminDashboard } from '../components/admin/AdminDashboard';
import { createStaffApiClient, type StaffApiClient } from '../services/staffApiClient';
import type { StompSubscribeOptions } from '../services/stompClient';
import { ApiException, type ConversationSummaryDto, type StaffAuthSession } from '../types/contracts';

const session: StaffAuthSession = {
  token: 'staff-demo-token', user: { id: 'staff-id', fullName: 'Demo Staff', email: 'staff@example.test', role: 'STAFF' }
};
const waiting: ConversationSummaryDto = {
  id: 'waiting-id', customerSessionId: '', guestDisplayName: 'Khách demo', state: 'WAITING_AGENT',
  assignedStaffId: null, assignedStaffName: null, lastSeq: 0, lastMessagePreview: '',
  lastIntent: null, lastDecision: null, unreadForStaff: 0, updatedAt: '2026-12-02T10:00:00Z'
};
const claimed = { ...waiting, state: 'AGENT_ACTIVE' as const, assignedStaffId: 'staff-id', assignedStaffName: 'Demo Staff' };

describe('INT-FE-P0.3B waiting queue and claimed conversation lifecycle', () => {
  let client: StaffApiClient;
  const disconnect = vi.fn();
  const connect = vi.fn((options: StompSubscribeOptions) => {
    options.onStateChange('CONNECTED');
    return { disconnect, getState: () => 'CONNECTED' as const };
  });

  beforeEach(() => {
    vi.clearAllMocks();
    client = {
      ...createStaffApiClient('mock'), mode: 'real',
      getQueue: vi.fn().mockResolvedValue([waiting]),
      getConversationDetail: vi.fn().mockRejectedValue(new ApiException(501, {
        code: 'VALIDATION_ERROR', message: 'Staff History chưa khả dụng.', requestId: 'history-unavailable'
      })),
      claimConversation: vi.fn().mockImplementation(async () => {
        vi.mocked(client.getQueue).mockResolvedValue([]);
        return claimed;
      }),
      sendStaffMessage: vi.fn().mockResolvedValue({
        id: 'reply-id', conversationId: waiting.id, seq: 1, clientMessageId: 'reply-key', senderType: 'STAFF',
        senderName: 'Demo Staff', content: 'Xin chào bạn', createdAt: waiting.updatedAt,
        prediction: null, suggestedProducts: [], quickReplies: []
      })
    };
  });

  function useQueue() {
    return useStaffQueue({ session, staffClient: client, stompConnect: connect });
  }

  afterEach(() => vi.useRealTimers());

  it('polls the queue without refresh while disconnected and stops its timer on unmount', async () => {
    vi.useFakeTimers();
    const offlineConnect = vi.fn((options: StompSubscribeOptions) => {
      options.onStateChange('DISCONNECTED');
      return { disconnect, getState: () => 'DISCONNECTED' as const };
    });
    const { result, unmount } = renderHook(() =>
      useStaffQueue({ session, staffClient: client, stompConnect: offlineConnect }));
    await act(async () => {});
    const newCustomer = { ...waiting, id: 'customer-beyond-first-page' };
    vi.mocked(client.getQueue).mockResolvedValue([waiting, newCustomer]);
    await act(async () => { await vi.advanceTimersByTimeAsync(5000); });
    expect(result.current.conversations.map(row => row.id)).toContain(newCustomer.id);
    expect(client.getQueue).toHaveBeenCalledTimes(2);
    expect(result.current.wsState).toBe('DISCONNECTED');
    expect(offlineConnect).toHaveBeenCalledTimes(1);
    unmount();
    await act(async () => { await vi.advanceTimersByTimeAsync(15000); });
    expect(client.getQueue).toHaveBeenCalledTimes(2);
  });

  it('coalesces a burst of queue events into one pending refresh without overlapping HTTP or losing selection', async () => {
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    let finish!: (rows: ConversationSummaryDto[]) => void;
    vi.mocked(client.getQueue).mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }));
    const listener = connect.mock.calls[0][0];
    let pending!: Promise<void>;
    await act(async () => { pending = result.current.reloadQueue(); });
    act(() => { for (let i = 0; i < 20; i++) listener.onEvent({ type: 'CONVERSATION_UPDATED', conversationId: 'new-customer' }); });
    expect(client.getQueue).toHaveBeenCalledTimes(2);
    vi.mocked(client.getQueue).mockResolvedValue([waiting, { ...waiting, id: 'new-customer' }]);
    await act(async () => { finish([waiting]); await pending; });
    expect(client.getQueue).toHaveBeenCalledTimes(3);
    expect(result.current.conversations).toHaveLength(2);
    expect(result.current.selectedConvId).toBe(waiting.id);
    expect(connect).toHaveBeenCalledTimes(1);
  });

  it('keeps queue metadata selectable when history fails', async () => {
    const second = { ...waiting, id: 'second-id' };
    vi.mocked(client.getQueue).mockResolvedValue([waiting, second]);
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.selectConversation(second.id); });
    expect(result.current.selectedConvId).toBe(second.id);
    expect(result.current.convDetail?.id).toBe(second.id);
    expect(result.current.convMessages).toEqual([]);
  });

  it('retains a confirmed claimed conversation after it disappears from the waiting queue and can send', async () => {
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    expect(result.current.conversations).toEqual([]);
    expect(result.current.convDetail).toMatchObject(claimed);
    expect(result.current.selectedConvId).toBe(waiting.id);
    let sent = false;
    await act(async () => { sent = await result.current.sendReply('Xin chào bạn'); });
    expect(sent).toBe(true);
    expect(client.sendStaffMessage).toHaveBeenCalledWith(session, waiting.id, expect.objectContaining({ content: 'Xin chào bạn' }));
    expect(result.current.convMessages).toHaveLength(1);
    expect(result.current.convMessages[0]).toMatchObject({ id: 'reply-id', content: 'Xin chào bạn' });
    expect(result.current.convDetail?.state).toBe('AGENT_ACTIVE');
  });

  it('refreshing a new waiting item does not replace the active selection or reconnect STOMP', async () => {
    const { result, rerender } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    vi.mocked(client.getQueue).mockResolvedValue([{ ...waiting, id: 'new-waiting-id' }]);
    await act(async () => { await result.current.reloadQueue(); });
    expect(result.current.convDetail?.id).toBe(waiting.id);
    expect(result.current.conversations.map((row) => row.id)).toEqual(['new-waiting-id']);
    const requestCount = vi.mocked(client.getQueue).mock.calls.length;
    rerender();
    expect(client.getQueue).toHaveBeenCalledTimes(requestCount);
    expect(connect).toHaveBeenCalledTimes(1);
    expect(disconnect).not.toHaveBeenCalled();
  });

  it('does not claim success on conflict and refreshes the waiting queue', async () => {
    vi.mocked(client.claimConversation).mockRejectedValue(new ApiException(409, {
      code: 'CONFLICT', message: 'Đã được nhận bởi người khác', requestId: 'claim-conflict'
    }));
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    expect(result.current.notice).toBeNull();
    expect(result.current.convDetail?.state).toBe('WAITING_AGENT');
    expect(client.getQueue).toHaveBeenCalledTimes(2);
  });

  it('blocks overlapping claim clicks while the first claim is pending', async () => {
    let finish!: (value: ConversationSummaryDto) => void;
    vi.mocked(client.claimConversation).mockImplementation(() => new Promise((resolve) => { finish = resolve; }));
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => {
      const first = result.current.claimSelected();
      const second = result.current.claimSelected();
      finish(claimed);
      await Promise.all([first, second]);
    });
    expect(client.claimConversation).toHaveBeenCalledTimes(1);
  });

  it('does not wait for pending history before accepting a claim', async () => {
    vi.mocked(client.getConversationDetail).mockImplementation(() => new Promise(() => {}));
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    expect(client.claimConversation).toHaveBeenCalledTimes(1);
    expect(result.current.convDetail?.state).toBe('AGENT_ACTIVE');
    expect(result.current.isClaiming).toBe(false);
  });

  it('retains only real reply ACKs when switching away from and back to the active conversation', async () => {
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    await act(async () => { await result.current.sendReply('Xin chào bạn'); });
    vi.mocked(client.getQueue).mockResolvedValue([{ ...waiting, id: 'second-id' }]);
    await act(async () => { await result.current.reloadQueue(); });
    await act(async () => { await result.current.selectConversation('second-id'); });
    expect(result.current.convMessages).toEqual([]);
    await act(async () => { await result.current.selectConversation(waiting.id); });
    expect(result.current.convMessages.map((message) => message.id)).toEqual(['reply-id']);
  });

  it('ignores a queue response started before a successful claim', async () => {
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    let finish!: (value: ConversationSummaryDto[]) => void;
    vi.mocked(client.getQueue).mockImplementationOnce(() => new Promise((resolve) => { finish = resolve; }));
    let oldRequest!: Promise<void>;
    await act(async () => { oldRequest = result.current.reloadQueue(); });
    await act(async () => { await result.current.claimSelected(); });
    await act(async () => { finish([waiting]); await oldRequest; });
    expect(result.current.conversations).toEqual([]);
    expect(result.current.convDetail?.state).toBe('AGENT_ACTIVE');
  });

  it('clears active conversation and ACKs when the staff session ends', async () => {
    const { result, rerender } = renderHook(({ current }: { current: StaffAuthSession | null }) =>
      useStaffQueue({ session: current, staffClient: client, stompConnect: connect }),
    { initialProps: { current: session as StaffAuthSession | null } });
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    rerender({ current: null });
    expect(result.current.activeConversation).toBeNull();
    expect(result.current.convDetail).toBeNull();
    expect(result.current.convMessages).toEqual([]);
    expect(result.current.conversations).toEqual([]);
  });

  it('updates active customer identity and existing sender labels after Guest login without duplicate messages or reconnect', async () => {
    const message = { id: 'customer-m1', conversationId: waiting.id, seq: 1, clientMessageId: 'customer-key', senderType: 'CUSTOMER' as const,
      senderName: 'Khách vãng lai', content: 'Xin chào', createdAt: waiting.updatedAt, prediction: null, suggestedProducts: [], quickReplies: [] };
    vi.mocked(client.getConversationDetail).mockResolvedValue({ conversation: claimed, messages: [message], handoffEvents: [] });
    const { result } = renderHook(useQueue);
    await waitFor(() => expect(result.current.convDetail?.id).toBe(waiting.id));
    await act(async () => { await result.current.claimSelected(); });
    await waitFor(() => expect(result.current.convMessages[0]?.senderName).toBe('Khách vãng lai'));
    const customer = { id: 'customer-a', fullName: 'Nguyễn Văn An', username: 'an.one' };
    vi.mocked(client.getConversationDetail).mockResolvedValue({
      conversation: { ...claimed, customer, guestDisplayName: customer.fullName },
      messages: [{ ...message, senderName: 'Nguyễn Văn An (@an.one)' }], handoffEvents: []
    });
    await act(async () => { await result.current.selectConversation(waiting.id); });
    expect(result.current.activeConversation).toMatchObject({ customer, assignedStaffId: 'staff-id', state: 'AGENT_ACTIVE' });
    expect(result.current.convDetail?.customer).toEqual(customer);
    expect(result.current.convMessages).toHaveLength(1);
    expect(result.current.convMessages[0].senderName).toBe('Nguyễn Văn An (@an.one)');
    expect(connect).toHaveBeenCalledTimes(1);
  });

  it('shows only the waiting filter in real mode and exposes the claimed session outside the queue', async () => {
    render(<AdminDashboard syncRevision={0} staffClient={client} stompConnect={connect} initialSession={session} />);
    expect(screen.queryByRole('button', { name: /^BOT_ACTIVE$/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^CLOSED$/ })).not.toBeInTheDocument();
    const claimButton = await screen.findByTestId('btn-claim-conversation');
    fireEvent.click(claimButton);
    expect(await screen.findByTestId(`active-conversation-${waiting.id}`)).toBeInTheDocument();
    expect(screen.queryByTestId(`queue-item-${waiting.id}`)).not.toBeInTheDocument();
    expect(screen.getByTestId('staff-reply-input')).toBeEnabled();
    expect(screen.getByTestId('btn-claim-conversation')).toBeDisabled();
  });
});
