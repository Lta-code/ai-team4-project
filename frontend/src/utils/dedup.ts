import type { Message } from '../api/types';

/**
 * Loại trùng tin nhắn theo messageId và sắp xếp theo sequenceNo tăng dần.
 */
export function deduplicateMessages(messages: Message[]): Message[] {
  const seen = new Map<string, Message>();
  for (const msg of messages) {
    // Giữ bản có sequenceNo mới nhất nếu trùng messageId
    const existing = seen.get(msg.messageId);
    if (!existing || msg.sequenceNo > existing.sequenceNo) {
      seen.set(msg.messageId, msg);
    }
  }
  return Array.from(seen.values()).sort((a, b) => a.sequenceNo - b.sequenceNo);
}
