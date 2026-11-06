import type { ApiError } from './types';
import { API_BASE_URL } from '../config/constants';

/**
 * Lỗi API tùy chỉnh — giữ thông tin lỗi từ server.
 */
export class ApiRequestError extends Error {
  public readonly status: number;
  public readonly code: string;
  public readonly requestId: string;
  public readonly details?: Record<string, string>;

  constructor(status: number, apiError: ApiError) {
    super(apiError.message);
    this.name = 'ApiRequestError';
    this.status = status;
    this.code = apiError.code;
    this.requestId = apiError.requestId;
    this.details = apiError.details;
  }
}

/**
 * Lỗi mạng — không nhận được response từ server.
 */
export class NetworkError extends Error {
  constructor(message = 'Không thể kết nối đến server') {
    super(message);
    this.name = 'NetworkError';
  }
}

type HttpMethod = 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';

interface RequestOptions {
  method?: HttpMethod;
  body?: unknown;
  headers?: Record<string, string>;
  /** Bỏ qua parse JSON response (cho 204 No Content) */
  noContent?: boolean;
}

/** Lấy guest token từ sessionStorage */
function getGuestToken(): string | null {
  try {
    return sessionStorage.getItem('guestSessionToken');
  } catch {
    return null;
  }
}

/** Lấy staff/admin token từ localStorage */
function getAuthToken(): string | null {
  try {
    return localStorage.getItem('authToken');
  } catch {
    return null;
  }
}

/**
 * Base HTTP client — điểm duy nhất gọi API.
 * Tự động gắn Authorization header phù hợp.
 */
export async function apiClient<T>(
  endpoint: string,
  options: RequestOptions = {},
): Promise<T> {
  const { method = 'GET', body, headers = {}, noContent = false } = options;

  // Tự động chọn Authorization header
  const isGuestEndpoint =
    endpoint.startsWith('/api/v1/guest-sessions') ||
    (endpoint.startsWith('/api/v1/conversations/') &&
      !endpoint.includes('/staff/'));
  const isPublicEndpoint = endpoint === '/api/v1/products';

  if (!headers['Authorization']) {
    if (isGuestEndpoint) {
      const guestToken = getGuestToken();
      if (guestToken) {
        headers['Authorization'] = `Guest ${guestToken}`;
      }
    } else if (!isPublicEndpoint) {
      const authToken = getAuthToken();
      if (authToken) {
        headers['Authorization'] = `Bearer ${authToken}`;
      }
    }
  }

  if (body) {
    headers['Content-Type'] = 'application/json';
  }

  const url = `${API_BASE_URL}${endpoint}`;

  let response: Response;
  try {
    response = await fetch(url, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch (_error) {
    throw new NetworkError();
  }

  if (noContent && response.ok) {
    return undefined as T;
  }

  if (!response.ok) {
    let apiError: ApiError;
    try {
      apiError = await response.json() as ApiError;
    } catch {
      apiError = {
        code: 'UNKNOWN',
        message: `Lỗi HTTP ${response.status}`,
        requestId: '',
      };
    }
    throw new ApiRequestError(response.status, apiError);
  }

  return response.json() as Promise<T>;
}
