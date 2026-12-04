import { useLayoutEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import { AlertCircle, ArrowDown, Bot, Check, ChevronRight, Headphones, Inbox, LoaderCircle, LockKeyhole,
  MessageSquare, PanelRightOpen, Search, Send, X } from 'lucide-react';
import type { UseStaffQueueResult } from '../../hooks/useStaffQueue';
import { MAX_MESSAGE_LENGTH, type ConversationSummaryDto, type MessageDto } from '../../types/contracts';
import { StaffContextPanel } from './StaffContextPanel';
import { Avatar, ConversationStatus, TimeLabel, conversationCode, customerName, customerType, searchKey } from './StaffUi';

function ConversationItem({ conversation, selected, onSelect }: {
  conversation: ConversationSummaryDto; selected: boolean; onSelect: () => void;
}) {
  const identity = conversation.customer ? `@${conversation.customer.username}` : conversationCode(conversation);
  return <li><button type="button" className="sw-queue-item" aria-current={selected ? 'true' : undefined} onClick={onSelect}>
    <Avatar name={conversation.customer?.fullName} />
    <span className="sw-queue-person">
      <strong>{customerName(conversation)}</strong>
      <span>{conversation.customer ? `${identity} · ${customerType(conversation)}` : identity}</span>
      {conversation.lastMessagePreview && <span className="sw-queue-preview">{conversation.lastMessagePreview}</span>}
      <ConversationStatus state={conversation.state} />
    </span>
    <span className="sw-queue-time"><TimeLabel value={conversation.updatedAt} /></span>
  </button></li>;
}

function ConversationList({ queue }: { queue: UseStaffQueueResult }) {
  const [query, setQuery] = useState('');
  const term = searchKey(query);
  const matches = (row: ConversationSummaryDto) => searchKey(`${customerName(row)} ${row.customer?.username ?? ''} ${row.id} ${conversationCode(row)}`).includes(term);
  const waiting = queue.conversations.filter(matches);
  const active = queue.activeConversation && matches(queue.activeConversation) ? queue.activeConversation : null;
  const renderItem = (row: ConversationSummaryDto) => <ConversationItem key={row.id} conversation={row}
    selected={queue.selectedConvId === row.id} onSelect={() => { void queue.selectConversation(row.id); }} />;

  return <section className="sw-queue" aria-labelledby="sw-queue-title">
    <div className="sw-queue-head">
      <h2 id="sw-queue-title">Hộp thư tư vấn</h2>
      <p>{queue.conversations.length} hội thoại chờ đã tải</p>
      <div className="sw-search">
        <Search size={16} aria-hidden="true" />
        <input type="search" aria-label="Tìm hội thoại" placeholder="Tìm tên khách hoặc mã hội thoại…" value={query} onChange={event => setQuery(event.target.value)} />
        {query && <button className="sw-icon-button" type="button" aria-label="Xóa tìm kiếm hội thoại" onClick={() => setQuery('')}><X size={14} /></button>}
      </div>
    </div>
    <div className="sw-queue-scroll" aria-busy={queue.isLoading}>
      <div className="sw-group-head"><h3>Đang chờ</h3><span aria-label={`${waiting.length} hội thoại đang hiển thị`}>{waiting.length}</span></div>
      {queue.queueError && <div className="sw-list-feedback" role="alert"><AlertCircle size={16} /> <p>{queue.queueError.message}</p>
        <button type="button" className="sw-button" onClick={() => { void queue.reloadQueue(); }} disabled={queue.isLoading}>Thử lại</button></div>}
      {queue.isLoading && !queue.conversations.length && <div className="sw-list-feedback" role="status"><LoaderCircle size={17} className="sw-spin" /> Đang tải hàng đợi…</div>}
      {waiting.length ? <ul className="sw-queue-items">{waiting.map(renderItem)}</ul> : !queue.isLoading && !queue.queueError && !term &&
        <div className="sw-queue-empty"><Inbox size={22} aria-hidden="true" /><p>Chưa có khách hàng đang chờ hỗ trợ</p></div>}
      <div className="sw-group-head"><h3>Đang xử lý</h3></div>
      {active ? <ul className="sw-queue-items">{renderItem(active)}</ul> : !term && <p className="sw-group-note">Hội thoại bạn tiếp nhận trong phiên này sẽ xuất hiện tại đây.</p>}
      {term && !waiting.length && !active && !queue.isLoading && !queue.queueError && <p className="sw-group-note">Không tìm thấy hội thoại trong dữ liệu đã tải.</p>}
    </div>
  </section>;
}

function MessageBubble({ message, conversation }: { message: MessageDto; conversation: ConversationSummaryDto }) {
  if (message.senderType === 'SYSTEM') return <li className="sw-message-system">
    <span>{message.content}</span><TimeLabel value={message.createdAt} full />
  </li>;

  const staff = message.senderType === 'STAFF';
  const bot = message.senderType === 'BOT';
  const name = bot ? 'ATELIER AI' : staff ? 'Nhân viên' : message.senderName || customerName(conversation);
  return <li className={`sw-message sw-message-${staff ? 'staff' : bot ? 'bot' : 'customer'}`}>
    {!staff && (bot ? <span className="sw-avatar sw-avatar-small sw-avatar-bot"><Bot size={15} aria-hidden="true" /></span>
      : <Avatar name={conversation.customer?.fullName} className="sw-avatar-small" />)}
    <div className="sw-message-body">
      <div className="sw-message-meta"><strong>{name}</strong><TimeLabel value={message.createdAt} full /></div>
      <div className="sw-message-bubble">{message.content}</div>
      {bot && message.suggestedProducts.length > 0 && <ul aria-label="Sản phẩm AI đã tư vấn">
        {message.suggestedProducts.map(p => <li key={p.id ?? p.sku}>
          <strong>{p.sku}</strong> — {p.name}; {p.price == null ? 'Chưa có dữ liệu giá' : `${p.price.toLocaleString('vi-VN')}đ`};
          {' '}Tổng tồn: {p.stockQty == null ? 'Chưa có thông tin tồn kho' : p.stockQty === 0 ? 'Hết hàng (0)' : p.stockQty}
          {p.matchedVariant && `; ${p.matchedVariant.color}/${p.matchedVariant.size}: ${p.matchedVariant.stockQty}`}
        </li>)}
      </ul>}
    </div>
  </li>;
}

function ConversationMessages({ conversation, queue }: { conversation: ConversationSummaryDto; queue: UseStaffQueueResult }) {
  const scroller = useRef<HTMLDivElement>(null);
  const nearEnd = useRef(true);
  const [hasNew, setHasNew] = useState(false);
  const lastMessageId = queue.convMessages[queue.convMessages.length - 1]?.id;

  function scrollToEnd() {
    const panel = scroller.current;
    if (panel) panel.scrollTop = panel.scrollHeight;
    nearEnd.current = true;
    setHasNew(false);
  }

  useLayoutEffect(() => {
    if (nearEnd.current) scrollToEnd();
    else if (lastMessageId) setHasNew(true);
  }, [lastMessageId]);

  return <div className="sw-thread">
    <div className="sw-thread-scroll" ref={scroller} onScroll={event => {
      const panel = event.currentTarget;
      nearEnd.current = panel.scrollHeight - panel.clientHeight - panel.scrollTop < 90;
      if (nearEnd.current) setHasNew(false);
    }}>
      {queue.historyError && <div className="sw-alert" role="alert"><AlertCircle size={16} />{queue.historyError.message}
        <button type="button" className="sw-button" onClick={() => { void queue.selectConversation(conversation.id); }}>Tải lại lịch sử</button></div>}
      {queue.convMessages.length > 0 ? <ol className="sw-messages" role="log" aria-label="Tin nhắn hội thoại" aria-live="polite">
        {queue.convMessages.map(message => <MessageBubble key={message.id} message={message} conversation={conversation} />)}
      </ol> : queue.isLoadingHistory && !queue.historyError ? <div className="sw-thread-empty" role="status"><LoaderCircle size={26} className="sw-spin" /> <p>Đang tải lịch sử…</p></div>
        : !queue.historyError && <div className="sw-thread-empty"><MessageSquare size={26} aria-hidden="true" /><p>Chưa có tin nhắn trong hội thoại này.</p></div>}
    </div>
    {hasNew && <button type="button" className="sw-button sw-jump" onClick={scrollToEnd}><ArrowDown size={15} /> Đến tin nhắn mới</button>}
  </div>;
}

function MessageComposer({ conversation, allowed, queue, drafts, setDraft, pending, send }: {
  conversation: ConversationSummaryDto;
  allowed: boolean;
  queue: UseStaffQueueResult;
  drafts: Record<string, string>;
  setDraft: (id: string, value: string) => void;
  pending: boolean;
  send: (id: string, draft: string) => void;
}) {
  const composing = useRef(false);
  const draft = drafts[conversation.id] ?? '';
  const length = draft.trim().length;
  const blocked = !allowed || pending;
  const invalid = length > MAX_MESSAGE_LENGTH;
  function submit(event: FormEvent) {
    event.preventDefault();
    if (!blocked && length && !invalid) send(conversation.id, draft);
  }
  function handleEnter(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key !== 'Enter' || event.shiftKey || event.nativeEvent.isComposing || composing.current || event.keyCode === 229) return;
    event.preventDefault();
    if (!event.repeat) event.currentTarget.form?.requestSubmit();
  }

  return <form className="sw-composer" onSubmit={submit} aria-label="Soạn tin tư vấn">
    <label className="sw-visually-hidden" htmlFor="sw-reply">Tin nhắn tư vấn</label>
    <textarea id="sw-reply" rows={2} placeholder="Nhập tin nhắn tư vấn…" value={draft} onChange={event => {
      setDraft(conversation.id, event.target.value);
      queue.clearReplyValidationError();
    }} disabled={blocked} onKeyDown={handleEnter} onCompositionStart={() => { composing.current = true; }}
      onCompositionEnd={() => { composing.current = false; }} aria-invalid={invalid || !!queue.replyValidationError}
      aria-describedby={invalid || queue.replyValidationError ? 'sw-reply-error' : 'sw-reply-help'} />
    {(invalid || queue.replyValidationError) && <p id="sw-reply-error" className="sw-text-error" role="alert">{invalid ? `Tin nhắn tối đa ${MAX_MESSAGE_LENGTH} ký tự.` : queue.replyValidationError}</p>}
    <div className="sw-composer-actions">
      <span id="sw-reply-help">{allowed ? <>Enter để gửi · Shift+Enter để xuống dòng <span className="sw-message-count">{length}/{MAX_MESSAGE_LENGTH}</span></>
        : <><LockKeyhole size={13} aria-hidden="true" /> Nhận xử lý để gửi tin nhắn</>}</span>
      <button type="submit" className="sw-button sw-primary" disabled={blocked || !length || invalid}>
        {pending ? <><LoaderCircle size={16} className="sw-spin" /> Đang gửi…</> : <><Send size={15} /> Gửi</>}
      </button>
    </div>
  </form>;
}

export function StaffInbox({ queue, staffId, hidden }: { queue: UseStaffQueueResult; staffId: string; hidden: boolean }) {
  const [contextOpen, setContextOpen] = useState(() => window.innerWidth >= 1180);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [sending, setSending] = useState(false);
  const sendPending = useRef(false);
  const contextToggle = useRef<HTMLButtonElement>(null);
  const conversation = queue.convDetail;
  const waiting = conversation?.state === 'WAITING_AGENT' && !conversation.assignedStaffId;
  const allowed = conversation?.state === 'AGENT_ACTIVE' && queue.activeConversation?.id === conversation.id && conversation.assignedStaffId === staffId;
  const prediction = [...queue.convMessages].reverse().find(message => message.prediction)?.prediction;

  async function send(id: string, value: string) {
    if (sendPending.current) return;
    sendPending.current = true;
    setSending(true);
    try {
      if (await queue.sendReply(value)) setDrafts(current => ({ ...current, [id]: '' }));
    } finally {
      sendPending.current = false;
      setSending(false);
    }
  }

  return <main id={hidden ? undefined : 'staff-main'} className={`sw-inbox ${contextOpen ? 'sw-context-open' : ''}`} hidden={hidden} tabIndex={-1}>
    <ConversationList queue={queue} />
    <section className="sw-chat" aria-label="Hội thoại tư vấn">
      <header className="sw-chat-header">
        {conversation ? <>
          <Avatar name={conversation.customer?.fullName} />
          <div className="sw-chat-identity"><h2>{customerName(conversation)}</h2>
            <p>{conversation.customer && <span>@{conversation.customer.username} · </span>}<span className="sw-code">{conversationCode(conversation)}</span>
              {conversation.assignedStaffName && <span> · Phụ trách: {conversation.assignedStaffName}</span>}</p></div>
          <div className="sw-chat-tools">
            <ConversationStatus state={conversation.state} />
            {waiting && <button type="button" className="sw-button sw-primary" disabled={queue.isClaiming} onClick={() => { void queue.claimSelected(); }}>
              {queue.isClaiming ? <><LoaderCircle size={15} className="sw-spin" /> Đang tiếp nhận…</> : <><Headphones size={15} /> Nhận xử lý</>}
            </button>}
            {allowed && <details className="sw-more"><summary aria-label="Thao tác hội thoại" title="Thao tác hội thoại">…</summary>
              <div className="sw-dropdown"><button type="button" disabled title="Sẽ hoàn thiện ở giai đoạn tiếp theo">Trả về AI</button>
                <button type="button" disabled title="Sẽ hoàn thiện ở giai đoạn tiếp theo">Kết thúc hội thoại</button><small>Sẽ hoàn thiện ở giai đoạn tiếp theo</small></div>
            </details>}
          </div>
        </> : <h2>Hội thoại</h2>}
        <button ref={contextToggle} type="button" className="sw-icon-button sw-context-toggle" onClick={() => setContextOpen(!contextOpen)}
          title={contextOpen ? 'Thu gọn ngữ cảnh' : 'Mở ngữ cảnh'} aria-label={contextOpen ? 'Ẩn ngữ cảnh' : 'Mở ngữ cảnh'}
          aria-expanded={contextOpen} aria-controls="staff-customer-context"><PanelRightOpen size={18} /></button>
      </header>
      {queue.error && queue.error !== queue.queueError && <div className="sw-alert" role="alert"><AlertCircle size={16} />{queue.error.message}</div>}
      {queue.notice && <div className="sw-alert sw-alert-success" role="status"><Check size={16} /> Đã tiếp nhận hội thoại.</div>}
      {conversation ? <>
        {waiting ? <div className="sw-thread-empty sw-awaiting"><span><Headphones size={24} /></span>
          <h3>Hội thoại đang chờ</h3><p>Tiếp nhận hội thoại để xem lịch sử và hỗ trợ khách hàng.</p></div>
          : <ConversationMessages key={`history:${conversation.id}`} conversation={conversation} queue={queue} />}
        <MessageComposer key={`draft:${conversation.id}`} conversation={conversation} allowed={allowed} queue={queue} drafts={drafts}
          setDraft={(id, value) => setDrafts(current => ({ ...current, [id]: value }))} pending={sending} send={(id, value) => { void send(id, value); }} />
      </> : <div className="sw-thread-empty sw-awaiting"><span><MessageSquare size={25} /></span><h3>Chọn một hội thoại để bắt đầu hỗ trợ</h3>
        <p>Hội thoại đang chờ có trong hộp thư bên trái. <ChevronRight size={13} aria-hidden="true" /></p></div>}
    </section>
    {contextOpen && <StaffContextPanel conversation={conversation} prediction={prediction} events={queue.handoffEvents}
      onClose={() => { setContextOpen(false); contextToggle.current?.focus(); }} />}
  </main>;
}
