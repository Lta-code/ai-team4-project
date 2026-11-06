import { v4 as uuidv4 } from 'uuid';

/**
 * Sinh clientMessageId (UUID v4).
 * Mỗi tin nhắn mới sinh đúng MỘT lần — retry dùng lại key cũ.
 */
export function generateClientMessageId(): string {
  return uuidv4();
}
