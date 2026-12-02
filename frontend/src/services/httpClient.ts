import type { ApiErrorCode, ApiErrorResponse } from '../types/contracts';
import { ApiException } from '../types/contracts';

export interface ApiFetchOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  guestToken?: string;
  staffToken?: string;
  body?: unknown;
  timeoutMs?: number;
}

const VALID_ERROR_CODES: readonly ApiErrorCode[] = [
  'VALIDATION_ERROR',
  'SESSION_EXPIRED',
  'FORBIDDEN',
  'NOT_FOUND',
  'CONFLICT',
  'RATE_LIMITED',
  'ML_UNAVAILABLE',
  'WS_DISCONNECTED'
];

const SENSITIVE_KEY_PATTERN = /stack|trace|token|secret|password|authorization/i;
const SAFE_NOT_FOUND_MESSAGE =
  'Không tìm thấy cuộc hội thoại hoặc bạn không có quyền truy cập.';

function isValidErrorCode(value: unknown): value is ApiErrorCode {
  return (
    typeof value === 'string' &&
    VALID_ERROR_CODES.includes(value as ApiErrorCode)
  );
}

function createClientRequestId(): string {
  const rand = Math.floor(Math.random() * 1000000).toString(36);
  return `req_fe_${Date.now()}_${rand}`;
}

function sanitizeDetails(
  raw: unknown
): Record<string, string | number | boolean> | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return undefined;
  }
  const source = raw as Record<string, unknown>;
  const safe: Record<string, string | number | boolean> = {};
  let hasEntries = false;

  for (const key of Object.keys(source)) {
    if (SENSITIVE_KEY_PATTERN.test(key)) {
      continue;
    }
    const val = source[key];
    if (
      typeof val === 'string' ||
      typeof val === 'number' ||
      typeof val === 'boolean'
    ) {
      safe[key] = val;
      hasEntries = true;
    }
  }

  return hasEntries ? safe : undefined;
}

export function sanitizeSafeErrorForDisplay(
  payload: ApiErrorResponse
): ApiErrorResponse {
  if (payload.code === 'NOT_FOUND') {
    return {
      code: 'NOT_FOUND',
      message: SAFE_NOT_FOUND_MESSAGE,
      requestId: payload.requestId
    };
  }
  return {
    code: payload.code,
    message: payload.message,
    requestId: payload.requestId,
    details: sanitizeDetails(payload.details)
  };
}

function defaultErrorByHttpStatus(httpStatus: number): {
  code: ApiErrorCode;
  message: string;
} {
  switch (httpStatus) {
    case 400:
      return {
        code: 'VALIDATION_ERROR',
        message: 'Dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra lại nội dung.'
      };
    case 401:
      return {
        code: 'SESSION_EXPIRED',
        message: 'Phiên làm việc đã hết hạn. Vui lòng đăng nhập hoặc bắt đầu phiên mới.'
      };
    case 403:
      return {
        code: 'FORBIDDEN',
        message: 'Bạn không có quyền thực hiện thao tác này.'
      };
    case 404:
      return {
        code: 'NOT_FOUND',
        message: SAFE_NOT_FOUND_MESSAGE
      };
    case 409:
      return {
        code: 'CONFLICT',
        message: 'Trạng thái hội thoại đã thay đổi hoặc yêu cầu bị xung đột.'
      };
    case 429:
      return {
        code: 'RATE_LIMITED',
        message: 'Bạn gửi yêu cầu quá nhanh. Vui lòng chờ giây lát trước khi thử lại.'
      };
    case 503:
    case 504:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Dịch vụ tạm thời gián đoạn (503). Vui lòng thử lại sau ít giây.'
      };
    default:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Hệ thống tạm thời gặp sự cố kết nối. Vui lòng thử lại.'
      };
  }
}

export function normalizeHttpError(
  httpStatus: number,
  rawBody: unknown
): ApiException {
  if (rawBody && typeof rawBody === 'object' && !Array.isArray(rawBody)) {
    const obj = rawBody as Record<string, unknown>;
    if (
      isValidErrorCode(obj.code) &&
      typeof obj.message === 'string' &&
      obj.message.trim().length > 0
    ) {
      const payload = sanitizeSafeErrorForDisplay({
        code: obj.code,
        message: obj.message.trim(),
        requestId:
          typeof obj.requestId === 'string' && obj.requestId.trim().length > 0
            ? obj.requestId.trim()
            : createClientRequestId(),
        details: sanitizeDetails(obj.details)
      });
      return new ApiException(httpStatus, payload);
    }
  }

  const fallback = defaultErrorByHttpStatus(httpStatus);
  return new ApiException(httpStatus, {
    code: fallback.code,
    message: fallback.message,
    requestId: createClientRequestId()
  });
}

export async function apiFetch<T>(
  path: string,
  options: ApiFetchOptions = {}
): Promise<T> {
  const baseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '');
  const url = `${baseUrl}${path}`;
  const timeoutMs = options.timeoutMs ?? 10000;
  const controller = new AbortController();
  const timer = setTimeout(() => {
    controller.abort();
  }, timeoutMs);

  const headers: Record<string, string> = {
    Accept: 'application/json'
  };
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (options.guestToken && options.guestToken.trim().length > 0) {
    headers.Authorization = `Guest ${options.guestToken.trim()}`;
  } else if (options.staffToken && options.staffToken.trim().length > 0) {
    headers.Authorization = `Bearer ${options.staffToken.trim()}`;
  }

  try {
    const response = await fetch(url, {
      credentials: 'include',
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal
    });

    const rawText = await response.text();
    let parsedBody: unknown = null;
    if (rawText.trim().length > 0) {
      try {
        parsedBody = JSON.parse(rawText) as unknown;
      } catch (_parseErr) {
        parsedBody = null;
      }
    }

    if (!response.ok) {
      throw normalizeHttpError(response.status, parsedBody);
    }

    return parsedBody as T;
  } catch (err) {
    if (err instanceof ApiException) {
      throw err;
    }
    throw new ApiException(503, {
      code: 'ML_UNAVAILABLE',
      message:
        'Không thể kết nối tới máy chủ hoặc quá thời gian chờ. Vui lòng thử lại.',
      requestId: createClientRequestId()
    });
  } finally {
    clearTimeout(timer);
  }
}
