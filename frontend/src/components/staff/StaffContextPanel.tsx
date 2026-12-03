import { ChevronDown, History, PanelRightClose, Sparkles, UserRound } from 'lucide-react';
import type { ConversationSummaryDto, ExtractedSlotsDto, HandoffEventDto, IntentPredictionDto } from '../../types/contracts';
import { Avatar, ConversationStatus, TimeLabel, conversationCode, customerName, customerType, formatVnd } from './StaffUi';

const eventLabels = { REQUESTED: 'Yêu cầu gặp nhân viên', CLAIMED: 'Đã tiếp nhận', RETURNED: 'Chuyển lại cho AI', CLOSED: 'Đã kết thúc' };
const decisionLabels = { AUTO_REPLY: 'Trả lời tự động', HANDOFF: 'Chuyển nhân viên', CLARIFY: 'Hỏi thêm thông tin' };

function slotRows(slots: ExtractedSlotsDto): [string, string | null][] {
  return [['Danh mục', slots.category], ['Ngân sách', slots.maxPriceVnd != null ? formatVnd(slots.maxPriceVnd) : null],
    ['Cỡ', slots.size], ['Màu', slots.color], ['Mã sản phẩm', slots.productCode]];
}

export function StaffContextPanel({ conversation, prediction, events, onClose }: {
  conversation: ConversationSummaryDto | null;
  prediction?: IntentPredictionDto | null;
  events: HandoffEventDto[];
  onClose: () => void;
}) {
  return <aside id="staff-customer-context" className="sw-context" aria-labelledby="sw-context-title">
    <header className="sw-panel-heading">
      <h2 id="sw-context-title">Ngữ cảnh khách hàng</h2>
      <button className="sw-icon-button" type="button" onClick={onClose} aria-label="Thu gọn ngữ cảnh" title="Thu gọn ngữ cảnh"><PanelRightClose size={17} /></button>
    </header>
    <div className="sw-context-scroll">
      <section className="sw-context-section">
        <h3><UserRound size={16} aria-hidden="true" /> Hồ sơ khách hàng</h3>
        {conversation ? <>
          <div className="sw-profile">
            <Avatar name={conversation.customer?.fullName} className="sw-avatar-large" />
            <strong>{customerName(conversation)}</strong>
            <span>{conversation.customer ? `@${conversation.customer.username}` : conversationCode(conversation)}</span>
          </div>
          <dl className="sw-definitions">
            <dt>Loại khách</dt><dd>{customerType(conversation)}</dd>
            <dt>Hội thoại</dt><dd className="sw-code">{conversationCode(conversation)}</dd>
            <dt>Trạng thái</dt><dd><ConversationStatus state={conversation.state} /></dd>
            {conversation.assignedStaffName && <><dt>Phụ trách</dt><dd>{conversation.assignedStaffName}</dd></>}
          </dl>
        </> : <p>Chọn hội thoại để xem hồ sơ.</p>}
      </section>
      <details className="sw-context-section sw-disclosure" open>
        <summary><Sparkles size={16} aria-hidden="true" /> AI Inspector <ChevronDown className="sw-chevron" size={15} aria-hidden="true" /></summary>
        {prediction ? <dl className="sw-definitions">
          <dt>Ý định</dt><dd>{prediction.intent}</dd>
          {Number.isFinite(prediction.confidence) && <><dt>Độ tin cậy</dt><dd>{new Intl.NumberFormat('vi', { style: 'percent', maximumFractionDigits: 1 }).format(prediction.confidence)}</dd></>}
          {prediction.modelVersion && <><dt>Mô hình</dt><dd>{prediction.modelVersion}</dd></>}
          <dt>Quyết định</dt><dd>{decisionLabels[prediction.decision]}</dd>
          {slotRows(prediction.extractedSlots).map(([label, value]) => value && <div className="sw-definition-row" key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
          {prediction.safetyReason && <><dt>Lý do an toàn</dt><dd>{prediction.safetyReason}</dd></>}
        </dl> : <p>Thông tin phân tích AI chưa được cung cấp trong phiên bản hiện tại.</p>}
      </details>
      <details className="sw-context-section sw-disclosure" open>
        <summary><History size={16} aria-hidden="true" /> Nhật ký chuyển tiếp <ChevronDown className="sw-chevron" size={15} aria-hidden="true" /></summary>
        {events.length ? <ol className="sw-timeline">{events.map(event => <li key={event.id}>
          <strong>{eventLabels[event.eventType]}</strong>
          <small>{event.actorName} <TimeLabel value={event.createdAt} /></small>
          {event.reason && <p>{event.reason}</p>}
        </li>)}</ol> : <p>Lịch sử chuyển tiếp sẽ được bổ sung.</p>}
      </details>
    </div>
  </aside>;
}
