/**
 * WsStatusIndicator.tsx
 * ----------------------
 * Hiển thị trạng thái kết nối WebSocket.
 */

import type { WsStatus } from '../../lib/chatConnection';

interface Props {
  status: WsStatus;
}

const CONFIG: Record<WsStatus, { label: string; color: string; animate: boolean }> = {
  connecting: { label: 'Đang kết nối...', color: 'bg-yellow-400', animate: true },
  connected: { label: 'Đã kết nối', color: 'bg-green-500', animate: false },
  disconnected: { label: 'Mất kết nối', color: 'bg-red-500', animate: false },
};

export default function WsStatusIndicator({ status }: Props) {
  const { label, color, animate } = CONFIG[status];

  return (
    <div className="flex items-center gap-1.5 text-xs text-gray-500 select-none">
      <span
        className={`inline-block w-2 h-2 rounded-full ${color} ${animate ? 'animate-pulse' : ''}`}
        aria-hidden="true"
      />
      <span>{label}</span>
    </div>
  );
}
