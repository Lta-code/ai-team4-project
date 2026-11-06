import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { apiClient, ApiRequestError, NetworkError } from './client';

describe('apiClient', () => {
  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('gửi Authorization: Guest <token> cho guest endpoint khi có sessionToken trong sessionStorage', async () => {
    sessionStorage.setItem('guestSessionToken', 'my-guest-token-123');

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ messages: [], nextSeq: 0, hasMore: false }),
    });
    vi.stubGlobal('fetch', fetchMock);

    await apiClient('/api/v1/conversations/conv-1/messages');

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [, options] = fetchMock.mock.calls[0];
    expect(options.headers['Authorization']).toBe('Guest my-guest-token-123');
  });

  it('gửi Authorization: Bearer <token> cho staff/admin endpoint khi có authToken trong localStorage', async () => {
    localStorage.setItem('authToken', 'my-jwt-token-456');

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ conversations: [] }),
    });
    vi.stubGlobal('fetch', fetchMock);

    await apiClient('/api/v1/staff/queue');

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [, options] = fetchMock.mock.calls[0];
    expect(options.headers['Authorization']).toBe('Bearer my-jwt-token-456');
  });

  it('ném ra ApiRequestError với đầy đủ status, code, message, requestId khi server trả về lỗi', async () => {
    const errorBody = {
      code: 'SESSION_EXPIRED',
      message: 'Phiên đã hết hạn',
      requestId: 'req-abc-999',
    };

    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 401,
      json: async () => errorBody,
    });
    vi.stubGlobal('fetch', fetchMock);

    await expect(apiClient('/api/v1/conversations/conv-1/messages')).rejects.toThrow(ApiRequestError);

    try {
      await apiClient('/api/v1/conversations/conv-1/messages');
    } catch (err) {
      const apiErr = err as ApiRequestError;
      expect(apiErr.status).toBe(401);
      expect(apiErr.code).toBe('SESSION_EXPIRED');
      expect(apiErr.message).toBe('Phiên đã hết hạn');
      expect(apiErr.requestId).toBe('req-abc-999');
    }
  });

  it('ném ra NetworkError khi fetch thất bại do mất mạng', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await expect(apiClient('/api/v1/products')).rejects.toThrow(NetworkError);
  });
});
