import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { StaffWorkspace } from './StaffWorkspace';
import { createStaffApiClient } from '../services/staffApiClient';
import type { StompSubscribeOptions } from '../services/stompClient';
import { ApiException, type ConversationSummaryDto, type MessageDto, type StaffAuthSession, type WsConnectionState } from '../types/contracts';

const session: StaffAuthSession = { token: 'synthetic', user: { id: 'staff-uuid', email: 'staff@example.test', fullName: 'Nhân viên QA', role: 'STAFF' } };
const waiting: ConversationSummaryDto = { id: 'abcd1234-1', customerSessionId: 'qa', customer: { id: 'customer-qa', fullName: 'Đặng Thị Thảo', username: 'thao.qa' },
  guestDisplayName: 'Đặng Thị Thảo', state: 'WAITING_AGENT', assignedStaffId: null, assignedStaffName: null, lastSeq: 0,
  lastMessagePreview: '', lastIntent: null, lastDecision: null, unreadForStaff: 0, updatedAt: '2026-12-03T02:00:00Z' };
const guest = { ...waiting, id: 'efgh5678-2', customer: null, guestDisplayName: 'Khách vãng lai' };
const active: ConversationSummaryDto = { ...waiting, state: 'AGENT_ACTIVE', assignedStaffId: session.user.id, assignedStaffName: session.user.fullName };
const messages: MessageDto[] = (['CUSTOMER', 'BOT', 'SYSTEM', 'STAFF'] as const).map((senderType, i) => ({
  id: `m${i}`, conversationId: waiting.id, seq: i + 1, clientMessageId: null, senderType, senderName: senderType === 'CUSTOMER' ? 'Đặng Thị Thảo (@thao.qa)' : '',
  content: ['Xin chào <b>ATELIER</b>\nCho tôi hỏi size áo.', 'Bot: Bạn cần size nào?', 'Khách yêu cầu gặp nhân viên.', 'Staff: Tôi sẽ hỗ trợ.'][i],
  prediction: null, suggestedProducts: [], quickReplies: [], createdAt: waiting.updatedAt
}));

function mount(state: WsConnectionState = 'CONNECTED') {
  const client = { ...createStaffApiClient('real'),
    getQueue: vi.fn().mockResolvedValue([waiting, guest]),
    claimConversation: vi.fn().mockResolvedValue(active),
    getConversationDetail: vi.fn().mockResolvedValue({ conversation: active, messages, handoffEvents: [] }),
    sendStaffMessage: vi.fn().mockResolvedValue({ ...messages[3], id: 'ack-5', seq: 5, content: 'Đã gửi' })
  };
  const logout = vi.fn();
  const expire = vi.fn();
  const connect = vi.fn((options: StompSubscribeOptions) => {
    options.onStateChange(state);
    return { disconnect: vi.fn(), getState: () => state };
  });
  return { client, logout, expire, connect, show: () => render(<StaffWorkspace session={session} staffClient={client}
    onLogout={logout} onSessionExpired={expire} stompConnect={connect} />) };
}

describe('Staff Workspace inbox', () => {
  it('shows honest loading, a failed queue with retry, and an independent empty state', async () => {
    const env = mount('DISCONNECTED');
    let finish!: (rows: ConversationSummaryDto[]) => void;
    env.client.getQueue.mockRejectedValueOnce(new Error('transport')).mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }));
    env.show();
    expect(await screen.findByText('Không thể tải hàng đợi.')).toBeVisible();
    expect(screen.queryByText('Chưa có khách hàng đang chờ hỗ trợ')).not.toBeInTheDocument();
    expect(screen.getByText('Mất kết nối trực tiếp')).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
    expect(screen.getByText('Đang tải hàng đợi…')).toBeVisible();
    await act(async () => finish([]));
    expect(await screen.findByText('Chưa có khách hàng đang chờ hỗ trợ')).toBeVisible();
    expect(screen.getByText('Chọn một hội thoại để bắt đầu hỗ trợ')).toBeVisible();
  });

  it('searches loaded customer identity and Guest code without fetching or reading unauthorized history', async () => {
    const env = mount();
    env.show();
    const search = screen.getByRole('searchbox', { name: 'Tìm hội thoại' });
    await screen.findByRole('button', { name: /Đặng Thị Thảo/ });
    fireEvent.change(search, { target: { value: 'dang thi thao' } });
    expect(screen.getByRole('button', { name: /@thao.qa/ })).toBeVisible();
    expect(screen.queryByRole('button', { name: /efgh5678/ })).not.toBeInTheDocument();
    fireEvent.change(search, { target: { value: '#efgh5678' } });
    fireEvent.click(screen.getByRole('button', { name: /efgh5678/ }));
    expect(screen.getByRole('button', { name: /efgh5678/ })).toHaveAttribute('aria-current', 'true');
    expect(screen.getByRole('textbox', { name: 'Tin nhắn tư vấn' })).toBeDisabled();
    expect(screen.getByText('Tiếp nhận hội thoại để xem lịch sử và hỗ trợ khách hàng.')).toBeVisible();
    expect(env.client.getQueue).toHaveBeenCalledTimes(1);
    expect(env.client.getConversationDetail).not.toHaveBeenCalled();
    expect(env.client.sendStaffMessage).not.toHaveBeenCalled();
  });

  it('disables duplicate Claim, presents genuine message content, and shows unavailable metadata', async () => {
    const env = mount();
    let claim!: (row: ConversationSummaryDto) => void;
    env.client.claimConversation.mockImplementation(() => new Promise(resolve => { claim = resolve; }));
    env.show();
    const button = await screen.findByRole('button', { name: 'Nhận xử lý' });
    fireEvent.click(button);
    expect(screen.getByRole('button', { name: 'Đang tiếp nhận…' })).toBeDisabled();
    fireEvent.click(button);
    expect(env.client.claimConversation).toHaveBeenCalledTimes(1);
    await act(async () => claim(active));
    const log = await screen.findByRole('log');
    expect(log).toHaveTextContent('Xin chào <b>ATELIER</b>');
    expect(log.querySelector('b')).toBeNull();
    expect(within(log).getByText('ATELIER AI')).toBeVisible();
    expect(within(log).getByText('Nhân viên', { exact: true })).toBeVisible();
    expect(within(log).getByText(messages[2].content)).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Mở ngữ cảnh' }));
    expect(screen.getByText('Thông tin phân tích AI chưa được cung cấp trong phiên bản hiện tại.')).toBeInTheDocument();
    expect(screen.getByText('Lịch sử chuyển tiếp sẽ được bổ sung.')).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText('Thao tác hội thoại'));
    expect(screen.getByRole('button', { name: 'Trả về AI' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Kết thúc hội thoại' })).toBeDisabled();
  });

  it('shows Claim conflict without granting an active session', async () => {
    const env = mount();
    env.client.claimConversation.mockRejectedValueOnce(new ApiException(409, { code: 'CONFLICT', message: 'Hội thoại đã được nhân viên khác tiếp nhận.', requestId: 'qa' }));
    env.show();
    fireEvent.click(await screen.findByRole('button', { name: 'Nhận xử lý' }));
    expect(await screen.findByText('Hội thoại đã được nhân viên khác tiếp nhận.')).toBeVisible();
    expect(screen.getByRole('textbox', { name: 'Tin nhắn tư vấn' })).toBeDisabled();
    expect(env.client.getConversationDetail).not.toHaveBeenCalled();
  });

  it('keeps a failed draft, respects IME and Shift+Enter, and clears it only after a confirmed send', async () => {
    const env = mount();
    env.client.sendStaffMessage.mockRejectedValueOnce(new ApiException(503, { code: 'ML_UNAVAILABLE', message: 'Chưa thể gửi tin.', requestId: 'qa' }));
    let sent!: (message: MessageDto) => void;
    env.client.sendStaffMessage.mockImplementationOnce(() => new Promise(resolve => { sent = resolve; }));
    env.show();
    fireEvent.click(await screen.findByRole('button', { name: 'Nhận xử lý' }));
    await screen.findByRole('log');
    const input = screen.getByRole('textbox', { name: 'Tin nhắn tư vấn' });
    fireEvent.change(input, { target: { value: '   ' } });
    expect(screen.getByRole('button', { name: 'Gửi' })).toBeDisabled();
    fireEvent.change(input, { target: { value: 'x'.repeat(1001) } });
    expect(screen.getByText('Tin nhắn tối đa 1000 ký tự.')).toBeVisible();
    const draft = 'Dạ, ATELIER 4 xin chào!';
    fireEvent.change(input, { target: { value: draft } });
    fireEvent.compositionStart(input);
    fireEvent.keyDown(input, { key: 'Enter' });
    fireEvent.compositionEnd(input);
    fireEvent.keyDown(input, { key: 'Enter', shiftKey: true });
    expect(env.client.sendStaffMessage).not.toHaveBeenCalled();
    fireEvent.keyDown(input, { key: 'Enter' });
    expect(await screen.findByText('Chưa thể gửi tin.')).toBeVisible();
    expect(input).toHaveValue(draft);
    fireEvent.keyDown(input, { key: 'Enter' });
    expect(screen.getByRole('button', { name: 'Đang gửi…' })).toBeDisabled();
    fireEvent.submit(screen.getByRole('form', { name: 'Soạn tin tư vấn' }));
    expect(env.client.sendStaffMessage).toHaveBeenCalledTimes(2);
    await act(async () => sent({ ...messages[3], id: 'ack', seq: 5, content: draft }));
    await waitFor(() => expect(input).toHaveValue(''));
    expect(within(screen.getByRole('log')).getAllByText(draft)).toHaveLength(1);
  });

  it('navigates without remounting live chat and delegates logout to the session guard', async () => {
    const env = mount('RECONNECTING');
    env.show();
    expect(screen.getByText('Đang kết nối lại')).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Đơn hàng' }));
    expect(screen.getByRole('button', { name: 'Đơn hàng' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByText('Dữ liệu đơn hàng mô phỏng')).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Hộp thư tư vấn' }));
    expect(await screen.findByRole('button', { name: 'Nhận xử lý' })).toBeVisible();
    expect(env.connect).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByRole('button', { name: 'Đăng xuất khỏi Staff Workspace' }));
    expect(env.logout).toHaveBeenCalledTimes(1);
  });

  it('opens the QA drawer outside the rail and returns focus on both Escape and Close', async () => {
    const env = mount();
    env.show();
    await screen.findByRole('button', { name: 'Nhận xử lý' });
    const trigger = screen.getByRole('button', { name: 'Công cụ QA' });
    fireEvent.click(trigger);
    const drawer = screen.getByRole('dialog', { name: 'Bảng công cụ giả lập kiểm thử QA' });
    expect(drawer.parentElement).toHaveClass('staff-workspace');
    expect(drawer.closest('.sw-rail')).toBeNull();
    const close = within(drawer).getByRole('button', { name: 'Đóng bảng công cụ QA' });
    expect(close).toHaveFocus();
    expect(within(drawer).getByTestId('qa-reset-mock')).toBeDisabled();
    fireEvent.keyDown(close, { key: 'Escape' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
    fireEvent.click(trigger);
    fireEvent.click(screen.getByRole('button', { name: 'Đóng bảng công cụ QA' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
    expect(env.connect).toHaveBeenCalledTimes(1);
  });
});
