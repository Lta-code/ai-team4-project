import { describe, it, expect } from 'vitest';
import { generateClientMessageId } from './uuid';

describe('generateClientMessageId', () => {
  it('sinh ra chuỗi UUID v4 hợp lệ', () => {
    const id = generateClientMessageId();
    expect(id).toBeDefined();
    // Regex chuẩn cho UUID v4
    const uuidV4Regex = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    expect(uuidV4Regex.test(id)).toBe(true);
  });

  it('mỗi lần gọi sinh ra một id duy nhất', () => {
    const id1 = generateClientMessageId();
    const id2 = generateClientMessageId();
    expect(id1).not.toBe(id2);
  });
});
