/**
 * Cấu hình ứng dụng — tập trung các hằng số để dễ thay đổi.
 */

/** Base URL cho API calls. Để trống nếu dùng proxy Vite. */
export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? '';

/** WebSocket endpoint */
export const WS_URL = import.meta.env.VITE_WS_URL ?? 'ws://localhost:8080/ws/chat';

/** Bật mock mode (MSW) */
export const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true';

/** Giới hạn độ dài tin nhắn (ký tự) — chưa chốt, dễ đổi sau */
export const MAX_MESSAGE_LENGTH = 2000;

/** STOMP topic pattern cho conversation */
export const STOMP_CONVERSATION_TOPIC = '/topic/conversation.';

/** Thời gian chờ ban đầu khi reconnect WebSocket (ms) */
export const WS_RECONNECT_BASE_DELAY = 1000;

/** Thời gian chờ tối đa khi reconnect WebSocket (ms) */
export const WS_RECONNECT_MAX_DELAY = 30000;

/** Số tin nhắn tải mỗi lần (pagination) */
export const MESSAGES_PAGE_SIZE = 50;
