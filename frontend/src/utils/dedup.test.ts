import { describe, it, expect } from 'vitest';
import { deduplicateMessages } from './dedup';
import type { Message } from '../api/types';

describe('deduplicateMessages', () => {
  it('loại bỏ các tin nhắn có cùng messageId và giữ thứ tự sequenceNo tăng dần', () => {
    const raw: Message[] = [
      {
        messageId: 'm1',
        conversationId: 'c1',
        sequenceNo: 1,
        senderType: 'GUEST',
        content: 'Xin chào',
        createdAt: '2026-01-01T00:00:00Z',
      },
      {
        messageId: 'm2',
        conversationId: 'c1',
        sequenceNo: 2,
        senderType: 'BOT',
        content: 'Chào bạn',
        createdAt: '2026-01-01T00:00:05Z',
      },
      {
        messageId: 'm1', // trùng messageId
        conversationId: 'c1',
        sequenceNo: 1,
        senderType: 'GUEST',
        content: 'Xin chào',
        createdAt: '2026-01-01T00:00:00Z',
      },
      {
        messageId: 'm3',
        conversationId: 'c1',
        sequenceNo: 3,
        senderType: 'GUEST',
        content: 'Tôi muốn hỏi',
        createdAt: '2026-01-01T00:00:10Z',
      },
    ];

    const result = deduplicateMessages(raw);
    expect(result).toHaveLength(3);
    expect(result.map((m) => m.messageId)).toEqual(['m1', 'm2', 'm3']);
    expect(result.map((m) => m.sequenceNo)).toEqual([1, 2, 3]);
  });

  it('sắp xếp đúng sequenceNo ngay cả khi danh sách đầu vào bị lộn xộn', () => {
    const raw: Message[] = [
      {
        messageId: 'm3',
        conversationId: 'c1',
        sequenceNo: 3,
        senderType: 'GUEST',
        content: 'C',
        createdAt: '2026-01-01T00:00:10Z',
      },
      {
        messageId: 'm1',
        conversationId: 'c1',
        sequenceNo: 1,
        senderType: 'GUEST',
        content: 'A',
        createdAt: '2026-01-01T00:00:00Z',
      },
      {
        messageId: 'm2',
        conversationId: 'c1',
        sequenceNo: 2,
        senderType: 'BOT',
        content: 'B',
        createdAt: '2026-01-01T00:00:05Z',
      },
    ];

    const result = deduplicateMessages(raw);
    expect(result.map((m) => m.sequenceNo)).toEqual([1, 2, 3]);
  });

  it('trả về mảng rỗng nếu đầu vào rỗng', () => {
    expect(deduplicateMessages([])).toEqual([]);
  });
});
