/**
 * ConversationStatusBanner.tsx
 * -----------------------------
 * Hiển thị banner trạng thái hội thoại.
 * Render null khi BOT_ACTIVE (trạng thái bình thường, không cần banner).
 */

import type { ConversationStatus } from '../../api/types';

interface Props {
  status: ConversationStatus;
}

const BANNER: Record<string, { text: string; className: string } | null> = {
  BOT_ACTIVE: null,
  WAITING_AGENT: {
    text: '⏳ Đang chờ nhân viên hỗ trợ...',
    className: 'bg-yellow-50 border-yellow-200 text-yellow-800',
  },
  AGENT_ACTIVE: {
    text: '✅ Nhân viên đang hỗ trợ bạn',
    className: 'bg-green-50 border-green-200 text-green-800',
  },
  CLOSED: {
    text: '🔒 Hội thoại đã kết thúc',
    className: 'bg-gray-50 border-gray-200 text-gray-600',
  },
};

export default function ConversationStatusBanner({ status }: Props) {
  const config = BANNER[status];
  if (!config) return null;

  return (
    <div className={`px-3 py-2 text-xs border-b ${config.className}`} role="status">
      {config.text}
    </div>
  );
}
