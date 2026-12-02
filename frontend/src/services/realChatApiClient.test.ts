import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRealChatApiClient } from './realChatApiClient';

const fetchMock = vi.fn();

describe('INT-FE-P0.1 Guest History REST contract', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function respond(body: unknown, status = 200): void {
    fetchMock.mockResolvedValueOnce({
      ok: status >= 200 && status < 300,
      status,
      text: async () => JSON.stringify(body)
    });
  }

  it.each([undefined, 1, 100])('sends pageSize=%s with Guest auth and preserves the exclusive cursor', async (size) => {
    respond({ messages: [], nextSeq: 17, hasMore: false });
    const result = await createRealChatApiClient().getMessages('conversation/id', 'guest-token', 17, size);

    const [url, options] = fetchMock.mock.calls[0];
    const parsedUrl = new URL(url, 'http://localhost');
    expect(parsedUrl.pathname).toBe('/api/v1/conversations/conversation%2Fid/messages');
    expect(Object.fromEntries(parsedUrl.searchParams)).toEqual({
      afterSeq: '17', pageSize: String(size ?? 50)
    });
    expect(options.method).toBe('GET');
    expect(options.headers.Authorization).toBe('Guest guest-token');
    expect(result).toMatchObject({ messages: [], nextSeq: 17, hasMore: false });
  });

  it('preserves nextSeq and hasMore across successive history pages', async () => {
    const message = {
      messageId: 'message-18', sequenceNo: 18, senderType: 'CUSTOMER',
      content: 'History pagination', createdAt: '2026-12-02T00:00:00Z'
    };
    respond({ messages: [message], nextSeq: 18, hasMore: true });
    respond({ messages: [], nextSeq: 18, hasMore: false });
    const client = createRealChatApiClient();
    const first = await client.getMessages('conversation', 'guest-token', 17, 1);
    const second = await client.getMessages('conversation', 'guest-token', first.nextSeq, 1);

    expect(first).toMatchObject({ messages: [message], nextSeq: 18, hasMore: true });
    expect(second).toMatchObject({ messages: [], nextSeq: 18, hasMore: false });
    expect(new URL(fetchMock.mock.calls[1][0], 'http://localhost').searchParams.get('afterSeq')).toBe('18');
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('propagates a backend validation error without retrying', async () => {
    respond({ code: 'VALIDATION_ERROR', message: 'Tham số phân trang không hợp lệ', requestId: 'history-invalid' }, 400);

    await expect(createRealChatApiClient().getMessages('conversation', 'guest-token', 0))
      .rejects.toMatchObject({ payload: { code: 'VALIDATION_ERROR', requestId: 'history-invalid' } });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('maps backend string sequence numbers and current conversation status', async () => {
    respond({ messages: [{ messageId: 'staff-2', sequenceNo: '2', senderType: 'STAFF' }], nextSeq: '2', hasMore: false, status: 'AGENT_ACTIVE' });
    await expect(createRealChatApiClient().getMessages('conversation', 'token', 0))
      .resolves.toMatchObject({ messages: [{ sequenceNo: 2 }], nextSeq: 2, status: 'AGENT_ACTIVE' });
  });
});
