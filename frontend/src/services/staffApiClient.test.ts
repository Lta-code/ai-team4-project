import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createStaffApiClient } from './staffApiClient';
import type { ConversationState, ConversationSummaryDto, StaffAuthSession } from '../types/contracts';

const fetchMock = vi.fn();
const id = '00000001-1111-4111-8111-000000000001';
const staffId = '00000002-1111-4111-8111-000000000002';
const createdAt = '2026-12-02T10:00:00Z';
const session: StaffAuthSession = {
  token: 'synthetic-staff-token',
  user: { id: staffId, fullName: 'Demo Staff', email: 'staff@example.test', role: 'STAFF' }
};
const claim = {
  conversationId: id, status: 'AGENT_ACTIVE', lastMessageSeq: '7', assignedToMe: true,
  createdAt, updatedAt: createdAt, assignedStaffId: staffId
};

function respond(body: unknown, status = 200) {
  fetchMock.mockResolvedValueOnce({ ok: status >= 200 && status < 300, status, text: async () => JSON.stringify(body) });
}

describe('INT-FE-P0.3B real Staff Queue / Claim / Reply contracts', () => {
  beforeEach(() => { fetchMock.mockReset(); vi.stubGlobal('fetch', fetchMock); });
  afterEach(() => vi.unstubAllGlobals());

  it.each(['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const)(
    'uses queue pagination without a status query even for legacy filter %s', async (filter) => {
      respond({ conversations: [{ conversationId: id, status: 'WAITING_AGENT', createdAt }], page: 0, pageSize: 50, hasMore: false });
      const rows = await createStaffApiClient('real').getQueue(session, filter as ConversationState | 'ALL');
      const [url, options] = fetchMock.mock.calls[0];
      expect(new URL(url, 'http://localhost').search).toBe('?page=0&pageSize=50');
      expect(options.headers.Authorization).toBe(`Bearer ${session.token}`);
      expect(rows).toHaveLength(1);
      expect(rows[0]).toMatchObject({ id, state: 'WAITING_AGENT', assignedStaffId: null, updatedAt: createdAt });
    }
  );

  it('rejects a malformed queue instead of displaying a successful empty queue', async () => {
    respond({});
    await expect(createStaffApiClient('real').getQueue(session)).rejects.toMatchObject({ httpStatus: 502 });
  });

  it('loads every FIFO page so search includes a new customer beyond the first 50, without duplicates', async () => {
    const first = Array.from({ length: 50 }, (_, n) => ({ conversationId: `queue-${n}`, status: 'WAITING_AGENT', createdAt }));
    const last = { conversationId: 'new-customer', status: 'WAITING_AGENT', createdAt,
      customer: { id, fullName: 'Khách mới', username: 'qa.new.customer' } };
    respond({ conversations: first, page: 0, pageSize: 50, hasMore: true });
    respond({ conversations: [first[49], last], page: 1, pageSize: 50, hasMore: false });
    const rows = await createStaffApiClient('real').getQueue(session);
    expect(rows).toHaveLength(51);
    expect(rows.slice(0, 50).map(row => row.id)).toEqual(first.map(row => row.conversationId));
    expect(rows[50].customer?.username).toBe('qa.new.customer');
    expect(fetchMock.mock.calls[1][0]).toContain('page=1&pageSize=50');
  });

  it('rejects non-progressing pagination rather than hiding an incomplete queue', async () => {
    respond({ conversations: [], page: 0, pageSize: 50, hasMore: true });
    await expect(createStaffApiClient('real').getQueue(session)).rejects.toMatchObject({ httpStatus: 502 });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('keeps distinct customer IDs/usernames for equal full names in the real queue', async () => {
    const customer = { id: staffId, fullName: 'Nguyễn Văn An', username: 'an.one' };
    respond({ conversations: [
      { conversationId: id, status: 'WAITING_AGENT', createdAt, customer },
      { conversationId: staffId, status: 'WAITING_AGENT', createdAt, customer: { ...customer, id, username: 'an.two' } },
      { conversationId: 'guest-demo-id', status: 'WAITING_AGENT', createdAt, customer: null }
    ], page: 0, pageSize: 50, hasMore: false });
    const rows = await createStaffApiClient('real').getQueue(session);
    expect(rows[0].guestDisplayName).toBe(rows[1].guestDisplayName);
    expect(rows.map(row => row.customer?.username)).toEqual(['an.one', 'an.two', undefined]);
    expect(rows[0].customer?.id).not.toBe(rows[1].customer?.id);
    expect(rows[2].guestDisplayName).toBe('Khách vãng lai #guest-de');
  });

  it('refreshes active identity and customer sender from authorized Staff History after Guest login', async () => {
    const summary: ConversationSummaryDto = {
      id, state: 'AGENT_ACTIVE', assignedStaffId: staffId, assignedStaffName: 'Demo Staff',
      customerSessionId: '', guestDisplayName: 'Khách vãng lai', lastSeq: 0, lastMessagePreview: '',
      lastIntent: null, lastDecision: null, unreadForStaff: 0, updatedAt: createdAt
    };
    const customer = { id: staffId, fullName: 'Nguyễn Văn An', username: 'an.one' };
    respond({ messages: [{ messageId: 'm1', conversationId: id, sequenceNo: '1', content: 'Xin chào', senderType: 'CUSTOMER', createdAt }],
      nextSeq: '1', hasMore: false, status: 'AGENT_ACTIVE', customer });
    const detail = await createStaffApiClient('real').getConversationDetail(session, id, summary);
    expect(detail.conversation).toMatchObject({ customer, guestDisplayName: customer.fullName, assignedStaffId: staffId });
    expect(detail.messages[0].senderName).toBe('Nguyễn Văn An (@an.one)');
  });

  it('maps the committed claim snapshot without inventing assignment or sequence', async () => {
    respond(claim);
    const result = await createStaffApiClient('real').claimConversation(session, id);
    expect(result).toMatchObject({ id, state: 'AGENT_ACTIVE', assignedStaffId: staffId, assignedStaffName: 'Demo Staff', lastSeq: 7 });
    const [url, options] = fetchMock.mock.calls[0];
    expect(url).toContain(`/staff/conversations/${id}/claim`);
    expect(options.method).toBe('POST');
    expect(options.body).toBeUndefined();
  });

  it.each([{}, { ...claim, status: 'WAITING_AGENT' }, { ...claim, conversationId: 'different' }, { ...claim, assignedToMe: false }])(
    'rejects an invalid claim ACK: %j', async (body) => {
      respond(body);
      await expect(createStaffApiClient('real').claimConversation(session, id)).rejects.toMatchObject({ httpStatus: 502 });
    }
  );

  it('preserves claim conflicts and never retries the claim automatically', async () => {
    respond({ code: 'CLAIM_CONFLICT', message: 'Không thể nhận hội thoại', requestId: 'claim-conflict' }, 409);
    await expect(createStaffApiClient('real').claimConversation(session, id)).rejects.toMatchObject({
      httpStatus: 409, payload: { code: 'CONFLICT' }
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('loads Staff History with Bearer auth and maps string sequences across pages', async () => {
    const summary: ConversationSummaryDto = {
      id, state: 'AGENT_ACTIVE', assignedStaffId: staffId, assignedStaffName: 'Demo Staff',
      customerSessionId: '', guestDisplayName: 'Guest', lastSeq: 0, lastMessagePreview: '',
      lastIntent: null, lastDecision: null, unreadForStaff: 0, updatedAt: createdAt
    };
    const message = { messageId: 'customer-1', conversationId: id, sequenceNo: '1', content: 'Customer', senderType: 'CUSTOMER', createdAt };
    respond({ messages: [message], nextSeq: '1', hasMore: true, status: 'AGENT_ACTIVE' });
    respond({ messages: [message], nextSeq: '1', hasMore: false, status: 'AGENT_ACTIVE' });
    const detail = await createStaffApiClient('real').getConversationDetail(session, id, summary);
    expect(detail.messages).toHaveLength(1);
    expect(detail.messages[0]).toMatchObject({ seq: 1, content: 'Customer' });
    expect(fetchMock.mock.calls[0][0]).toContain(`/staff/conversations/${id}/messages?afterSeq=0&pageSize=100`);
    expect(fetchMock.mock.calls[1][0]).toContain('afterSeq=1');
    expect(fetchMock.mock.calls[0][1].headers.Authorization).toBe(`Bearer ${session.token}`);
  });

  it('maps the real Reply ACK string sequence and retains committed content', async () => {
    const payload = { clientMessageId: '00000003-1111-4111-8111-000000000003', content: 'Tôi đang hỗ trợ bạn.' };
    respond({ ...payload, conversationId: id, messageId: 'reply-id', sequenceNo: '8', senderType: 'STAFF', createdAt }, 201);
    await expect(createStaffApiClient('real').sendStaffMessage(session, id, payload)).resolves.toMatchObject({
      id: 'reply-id', conversationId: id, seq: 8, content: payload.content
    });
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual(payload);
  });

  it('rejects a malformed reply ACK instead of reporting a successful send', async () => {
    respond({}, 201);
    await expect(createStaffApiClient('real').sendStaffMessage(session, id, { clientMessageId: 'key', content: 'Hello' }))
      .rejects.toMatchObject({ httpStatus: 502 });
  });

  it('maps staffId from the actual login response for assignment checks', async () => {
    respond({ staffId, email: session.user.email, role: 'STAFF', token: session.token, expiresAt: createdAt });
    await expect(createStaffApiClient('real').login({ email: session.user.email, password: 'synthetic-password' }))
      .resolves.toMatchObject({ user: { id: staffId } });
  });
});
