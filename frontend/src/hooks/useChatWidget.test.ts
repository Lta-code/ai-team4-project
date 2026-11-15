/**
 * Tests cho useChatWidget logic (không phụ thuộc React — test thuần logic).
 */

import { describe, it, expect } from 'vitest';
import { deduplicateMessages } from '../utils/dedup';
import type { Message } from '../api/types';

// ─── Helpers ─────────────────────────────────────────────────────────────────

function makeMsg(overrides: Partial<Message> & { messageId: string; sequenceNo: number }): Message {
  return {
    conversationId: 'conv-1',
    senderType: 'GUEST',
    content: 'test',
    createdAt: '2026-01-01T00:00:00Z',
    ...overrides,
  };
}

// ─── 1. Loại trùng theo messageId ────────────────────────────────────────────

describe('Loại trùng messageId', () => {
  it('giữ duy nhất một bản khi messageId trùng', () => {
    const msgs: Message[] = [
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm1', sequenceNo: 1 }), // duplicate
      makeMsg({ messageId: 'm2', sequenceNo: 2 }),
    ];
    const result = deduplicateMessages(msgs);
    expect(result).toHaveLength(2);
    expect(result.map((m) => m.messageId)).toEqual(['m1', 'm2']);
  });

  it('giữ bản có sequenceNo cao hơn khi trùng messageId', () => {
    const msgs: Message[] = [
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm1', sequenceNo: 5, content: 'updated' }), // higher seq
    ];
    const result = deduplicateMessages(msgs);
    expect(result).toHaveLength(1);
    expect(result[0].sequenceNo).toBe(5);
    expect(result[0].content).toBe('updated');
  });
});

// ─── 2. Sắp xếp theo sequenceNo ──────────────────────────────────────────────

describe('Sắp xếp theo sequenceNo', () => {
  it('sắp xếp tăng dần dù đầu vào lộn xộn', () => {
    const msgs: Message[] = [
      makeMsg({ messageId: 'm3', sequenceNo: 3 }),
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm2', sequenceNo: 2 }),
    ];
    const result = deduplicateMessages(msgs);
    expect(result.map((m) => m.sequenceNo)).toEqual([1, 2, 3]);
  });
});

// ─── 3. Backfill đúng và đủ ──────────────────────────────────────────────────

describe('Backfill logic', () => {
  it('chỉ lấy tin sau lastSeenSeq', () => {
    // Giả lập: messages trên server
    const allMessages: Message[] = [
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm2', sequenceNo: 2 }),
      makeMsg({ messageId: 'm3', sequenceNo: 3 }),
      makeMsg({ messageId: 'm4', sequenceNo: 4 }),
      makeMsg({ messageId: 'm5', sequenceNo: 5 }),
    ];

    // lastSeenSeq = 2 → chỉ lấy seq > 2
    const lastSeenSeq = 2;
    const backfilled = allMessages.filter((m) => m.sequenceNo > lastSeenSeq);

    expect(backfilled).toHaveLength(3);
    expect(backfilled.map((m) => m.sequenceNo)).toEqual([3, 4, 5]);
  });

  it('merge backfill + existing không trùng', () => {
    const existing: Message[] = [
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm2', sequenceNo: 2 }),
    ];
    const backfilled: Message[] = [
      makeMsg({ messageId: 'm3', sequenceNo: 3 }),
      makeMsg({ messageId: 'm4', sequenceNo: 4 }),
    ];

    const merged = deduplicateMessages([...existing, ...backfilled]);
    expect(merged).toHaveLength(4);
    expect(merged.map((m) => m.sequenceNo)).toEqual([1, 2, 3, 4]);
  });

  it('xử lý đúng khi backfill overlap với existing', () => {
    const existing: Message[] = [
      makeMsg({ messageId: 'm1', sequenceNo: 1 }),
      makeMsg({ messageId: 'm2', sequenceNo: 2 }),
      makeMsg({ messageId: 'm3', sequenceNo: 3 }), // overlap
    ];
    const backfilled: Message[] = [
      makeMsg({ messageId: 'm3', sequenceNo: 3 }), // trùng
      makeMsg({ messageId: 'm4', sequenceNo: 4 }),
    ];

    const merged = deduplicateMessages([...existing, ...backfilled]);
    expect(merged).toHaveLength(4);
    expect(merged.map((m) => m.sequenceNo)).toEqual([1, 2, 3, 4]);
  });
});

// ─── 4. Tin vừa gửi không hiện hai lần ──────────────────────────────────────

describe('Tin vừa gửi không hiện hai lần', () => {
  it('ACK từ REST và WS event cùng messageId chỉ hiện một lần', () => {
    const realMessageId = 'server-msg-123';

    // Tin từ ACK REST
    const ackMsg: Message = {
      messageId: realMessageId,
      conversationId: 'conv-1',
      sequenceNo: 5,
      senderType: 'GUEST',
      content: 'Hello',
      createdAt: '2026-01-01T00:00:00Z',
    };

    // Event từ WS — cùng messageId
    const wsMsg: Message = {
      messageId: realMessageId,
      conversationId: 'conv-1',
      sequenceNo: 5,
      senderType: 'GUEST',
      content: 'Hello',
      createdAt: '2026-01-01T00:00:00Z',
    };

    const merged = deduplicateMessages([ackMsg, wsMsg]);
    expect(merged).toHaveLength(1);
    expect(merged[0].messageId).toBe(realMessageId);
  });

  it('tin tạm (temp) bị thay thế khi có ACK — không còn trong danh sách', () => {
    const clientMsgId = 'client-temp-456';
    const realMessageId = 'server-msg-789';

    // Tin tạm (placeholder, dùng clientMsgId làm messageId)
    const tempMsg: Message = {
      messageId: clientMsgId, // temp id
      conversationId: 'conv-1',
      sequenceNo: 0.5, // placeholder seq
      senderType: 'GUEST',
      content: 'Hello',
      createdAt: '2026-01-01T00:00:00Z',
    };

    // ACK từ REST với messageId thực
    const ackMsg: Message = {
      messageId: realMessageId,
      conversationId: 'conv-1',
      sequenceNo: 5,
      senderType: 'GUEST',
      content: 'Hello',
      createdAt: '2026-01-01T00:00:00Z',
    };

    // Mô phỏng logic trong sendMessage: xóa temp, thêm ack
    const prev = [tempMsg];
    const withoutTemp = prev.filter((m) => m.messageId !== clientMsgId);
    const merged = deduplicateMessages([...withoutTemp, ackMsg]);

    expect(merged).toHaveLength(1);
    expect(merged[0].messageId).toBe(realMessageId);
    expect(merged[0].sequenceNo).toBe(5);
  });
});

// ─── 5. Bỏ qua event sai conversationId ─────────────────────────────────────

describe('Lọc event sai conversationId', () => {
  it('chỉ chấp nhận event đúng conversationId', () => {
    const myConvId = 'conv-mine';
    const otherConvId = 'conv-other';

    const events: Message[] = [
      { messageId: 'm1', conversationId: myConvId, sequenceNo: 1, senderType: 'BOT', content: 'A', createdAt: '' },
      { messageId: 'm2', conversationId: otherConvId, sequenceNo: 2, senderType: 'BOT', content: 'B', createdAt: '' }, // wrong conv
      { messageId: 'm3', conversationId: myConvId, sequenceNo: 3, senderType: 'BOT', content: 'C', createdAt: '' },
    ];

    // Filter: chỉ nhận event đúng conversationId
    const filtered = events.filter((e) => e.conversationId === myConvId);
    const result = deduplicateMessages(filtered);

    expect(result).toHaveLength(2);
    expect(result.every((m) => m.conversationId === myConvId)).toBe(true);
    expect(result.some((m) => m.messageId === 'm2')).toBe(false);
  });
});
