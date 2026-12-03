import { Bot, CheckCircle2, Clock3, MessageCircle, UserRound } from 'lucide-react';
import type { ConversationState, ConversationSummaryDto } from '../../types/contracts';

const conversationStates = {
  BOT_ACTIVE: { label: 'AI đang tư vấn', tone: 'info', icon: Bot },
  WAITING_AGENT: { label: 'Đang chờ tiếp nhận', tone: 'warning', icon: Clock3 },
  AGENT_ACTIVE: { label: 'Đang tư vấn', tone: 'success', icon: MessageCircle },
  CLOSED: { label: 'Đã kết thúc', tone: 'neutral', icon: CheckCircle2 }
} satisfies Record<ConversationState, { label: string; tone: string; icon: typeof Clock3 }>;

export const conversationCode = (conversation: ConversationSummaryDto) => `#${conversation.id.slice(0, 8)}`;
export const customerName = (conversation: ConversationSummaryDto) => conversation.customer?.fullName || 'Khách vãng lai';
export const customerType = (conversation: ConversationSummaryDto) => conversation.customer ? 'Khách hàng' : 'Khách vãng lai';

export function Avatar({ name, className = '' }: { name?: string; className?: string }) {
  const initials = name?.trim().split(/\s+/).slice(-2).map(part => Array.from(part)[0]).join('').toLocaleUpperCase('vi');
  return <span aria-hidden="true" className={`sw-avatar ${className}`}>{initials || <UserRound size={17} />}</span>;
}

export function ConversationStatus({ state }: { state: ConversationState }) {
  const { label, icon: Icon, tone } = conversationStates[state];
  return <span className={`sw-pill sw-tone-${tone}`}><Icon size={13} aria-hidden="true" />{label}</span>;
}

const clock = new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit' });
const dateTime = new Intl.DateTimeFormat('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
const money = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' });

export function formatVnd(amount: number) { return money.format(amount); }

export function TimeLabel({ value, full = false }: { value?: string; full?: boolean }) {
  if (!value || !Number.isFinite(Date.parse(value))) return null;
  const date = new Date(value);
  return <time dateTime={value} title={dateTime.format(date)}>{(full ? dateTime : clock).format(date)}</time>;
}

export function searchKey(value: string): string {
  return value.normalize('NFD').replace(/\p{M}/gu, '').toLocaleLowerCase('vi').replace(/đ/g, 'd').trim();
}
