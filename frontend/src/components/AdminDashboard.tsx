import React, { useCallback, useEffect, useState } from 'react';
import {
  Check,
  Edit3,
  HelpCircle,
  Package,
  Plus,
  Power,
  RotateCcw,
  Send,
  ShieldAlert,
  Users,
  XCircle
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  FaqDto,
  FaqSubtopic,
  HandoffEventDto,
  IntentLabel,
  IntentPredictionDto,
  MessageDto,
  ProductCategory,
  ProductDto,
  StaffUserDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  claimConversation,
  closeConversation,
  generateClientMessageId,
  getConversationMessagesForStaff,
  getStaffConversations,
  getStaffUsers,
  listFaqs,
  listProducts,
  returnConversationToBot,
  sendStaffMessage,
  subscribeRealtime,
  upsertFaq,
  upsertProduct
} from '../services/mockBackendService';

interface AdminDashboardProps {
  syncRevision: number;
}

type AdminTab = 'QUEUE' | 'PRODUCTS' | 'FAQS';

const PRODUCT_CATEGORIES: ProductCategory[] = [
  'ao_thun',
  'so_mi',
  'quan_jeans',
  'ao_khoac',
  'phu_kien'
];

const FAQ_SUBTOPICS: FaqSubtopic[] = [
  'SHIPPING_FEE',
  'DELIVERY_TIME',
  'COD_POLICY',
  'RETURN_TIMEFRAME',
  'RETURN_CONDITION',
  'REFUND_METHOD',
  'GENERAL'
];

function formatIntentLabel(intent: IntentLabel | null): string {
  if (!intent) {
    return 'CHƯA PHÂN LOẠI';
  }
  const map: Record<IntentLabel, string> = {
    PRODUCT_SEARCH: 'PRODUCT_SEARCH (Tìm sản phẩm)',
    PRODUCT_INFO: 'PRODUCT_INFO (Chi tiết SP)',
    SHIPPING_POLICY: 'SHIPPING_POLICY (Giao hàng)',
    RETURN_POLICY: 'RETURN_POLICY (Đổi trả)',
    HUMAN_SUPPORT: 'HUMAN_SUPPORT (Gặp nhân viên)',
    OTHER: 'OTHER (Khác)'
  };
  return map[intent];
}

export const AdminDashboard: React.FC<AdminDashboardProps> = ({ syncRevision }) => {
  const [staffUsers] = useState<StaffUserDto[]>(() => getStaffUsers());
  const [selectedStaffId, setSelectedStaffId] = useState<string>('STAFF_01');
  const [activeTab, setActiveTab] = useState<AdminTab>('QUEUE');
  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>('ALL');
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [staffReplyText, setStaffReplyText] = useState<string>('');

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [faqs, setFaqs] = useState<FaqDto[]>([]);
  const [adminError, setAdminError] = useState<ApiErrorResponse | null>(null);
  const [adminSuccess, setAdminSuccess] = useState<string | null>(null);

  const [editingProductId, setEditingProductId] = useState<string | undefined>(undefined);
  const [prodCode, setProdCode] = useState<string>('');
  const [prodName, setProdName] = useState<string>('');
  const [prodCategory, setProdCategory] = useState<ProductCategory>('ao_thun');
  const [prodPrice, setProdPrice] = useState<string>('249000');
  const [prodSizes, setProdSizes] = useState<string>('S, M, L, XL');
  const [prodColors, setProdColors] = useState<string>('đen, trắng');
  const [prodMaterial, setProdMaterial] = useState<string>('100% Cotton');
  const [prodStock, setProdStock] = useState<string>('15');
  const [prodActive, setProdActive] = useState<boolean>(true);
  const [prodDesc, setProdDesc] = useState<string>('');

  const [editingFaqId, setEditingFaqId] = useState<string | undefined>(undefined);
  const [faqIntent, setFaqIntent] = useState<'SHIPPING_POLICY' | 'RETURN_POLICY'>(
    'SHIPPING_POLICY'
  );
  const [faqSubtopic, setFaqSubtopic] = useState<FaqSubtopic>('SHIPPING_FEE');
  const [faqTitle, setFaqTitle] = useState<string>('');
  const [faqAnswer, setFaqAnswer] = useState<string>('');
  const [faqKeywords, setFaqKeywords] = useState<string>('');
  const [faqActive, setFaqActive] = useState<boolean>(true);

  const selectedStaff =
    staffUsers.find((u) => u.id === selectedStaffId) || staffUsers[0];

  const loadQueueAndCatalog = useCallback(async (): Promise<void> => {
    try {
      const [convList, prodList, faqList] = await Promise.all([
        getStaffConversations(selectedStaffId, stateFilter),
        listProducts(false),
        listFaqs(false)
      ]);
      setConversations(convList);
      setProducts(prodList);
      setFaqs(faqList);

      if (convList.length > 0) {
        const stillExists = convList.some((c) => c.id === selectedConvId);
        const targetId = stillExists ? selectedConvId : convList[0].id;
        setSelectedConvId(targetId);
        const detail = await getConversationMessagesForStaff(targetId, selectedStaffId);
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } else {
        setSelectedConvId('');
        setConvDetail(null);
        setConvMessages([]);
        setHandoffEvents([]);
      }
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  }, [selectedStaffId, stateFilter, selectedConvId]);

  useEffect(() => {
    void loadQueueAndCatalog();
  }, [loadQueueAndCatalog, syncRevision]);

  useEffect(() => {
    const unsubscribe = subscribeRealtime((event) => {
      if (
        event.type === 'MESSAGE_CREATED' ||
        event.type === 'CONVERSATION_UPDATED' ||
        event.type === 'STORE_RESET'
      ) {
        void loadQueueAndCatalog();
      }
    });
    return unsubscribe;
  }, [loadQueueAndCatalog]);

  const handleSelectConversation = async (convId: string): Promise<void> => {
    setSelectedConvId(convId);
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const detail = await getConversationMessagesForStaff(convId, selectedStaffId);
      setConvDetail(detail.conversation);
      setConvMessages(detail.messages);
      setHandoffEvents(detail.handoffEvents);
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleClaim = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await claimConversation(convDetail.id, { staffUserId: selectedStaffId });
      setAdminSuccess(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${selectedStaff.fullName}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleSendStaffReply = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await sendStaffMessage(convDetail.id, {
        staffUserId: selectedStaffId,
        clientMessageId: generateClientMessageId(),
        content: staffReplyText
      });
      setStaffReplyText('');
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleReturnToBot = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await returnConversationToBot(convDetail.id, {
        staffUserId: selectedStaffId,
        reason: 'Nhân viên trả phiên về Bot hỗ trợ tiếp'
      });
      setAdminSuccess(`Đã chuyển ${convDetail.id} về trạng thái BOT_ACTIVE.`);
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleCloseConversation = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await closeConversation(convDetail.id, {
        staffUserId: selectedStaffId,
        reason: 'Nhân viên xác nhận đã giải quyết xong'
      });
      setAdminSuccess(`Đã đóng hội thoại ${convDetail.id} (CLOSED).`);
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const resetProductForm = (): void => {
    setEditingProductId(undefined);
    setProdCode('');
    setProdName('');
    setProdCategory('ao_thun');
    setProdPrice('249000');
    setProdSizes('S, M, L, XL');
    setProdColors('đen, trắng');
    setProdMaterial('100% Cotton');
    setProdStock('15');
    setProdActive(true);
    setProdDesc('');
  };

  const handleEditProductSelect = (p: ProductDto): void => {
    setEditingProductId(p.id);
    setProdCode(p.code);
    setProdName(p.name);
    setProdCategory(p.category);
    setProdPrice(String(p.priceVnd));
    setProdSizes(p.sizes.join(', '));
    setProdColors(p.colors.join(', '));
    setProdMaterial(p.material);
    setProdStock(String(p.stockQty));
    setProdActive(p.isActive);
    setProdDesc(p.description);
    setAdminError(null);
    setAdminSuccess(null);
  };

  const handleSaveProduct = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const saved = await upsertProduct(selectedStaffId, {
        id: editingProductId,
        code: prodCode,
        name: prodName,
        category: prodCategory,
        priceVnd: Number(prodPrice),
        sizes: prodSizes.split(','),
        colors: prodColors.split(','),
        material: prodMaterial,
        stockQty: Number(prodStock),
        isActive: prodActive,
        description: prodDesc
      });
      setAdminSuccess(
        `Đã lưu sản phẩm [${saved.code}] ${saved.name} (isActive=${String(saved.isActive)}).`
      );
      resetProductForm();
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleToggleProductActive = async (p: ProductDto): Promise<void> => {
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const updated = await upsertProduct(selectedStaffId, {
        id: p.id,
        code: p.code,
        name: p.name,
        category: p.category,
        priceVnd: p.priceVnd,
        sizes: p.sizes,
        colors: p.colors,
        material: p.material,
        stockQty: p.stockQty,
        isActive: !p.isActive,
        description: p.description
      });
      setAdminSuccess(
        `Đã đổi trạng thái ${updated.code} thành ${updated.isActive ? 'ĐANG BÁN' : 'NGỪNG BÁN'}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const resetFaqForm = (): void => {
    setEditingFaqId(undefined);
    setFaqIntent('SHIPPING_POLICY');
    setFaqSubtopic('SHIPPING_FEE');
    setFaqTitle('');
    setFaqAnswer('');
    setFaqKeywords('');
    setFaqActive(true);
  };

  const handleEditFaqSelect = (f: FaqDto): void => {
    setEditingFaqId(f.id);
    setFaqIntent(f.intent);
    setFaqSubtopic(f.subtopic);
    setFaqTitle(f.title);
    setFaqAnswer(f.answerTemplate);
    setFaqKeywords(f.keywords.join(', '));
    setFaqActive(f.isActive);
    setAdminError(null);
    setAdminSuccess(null);
  };

  const handleSaveFaq = async (e: React.FormEvent<HTMLFormElement>): Promise<void> => {
    e.preventDefault();
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const saved = await upsertFaq(selectedStaffId, {
        id: editingFaqId,
        intent: faqIntent,
        subtopic: faqSubtopic,
        title: faqTitle,
        answerTemplate: faqAnswer,
        keywords: faqKeywords.split(','),
        isActive: faqActive
      });
      setAdminSuccess(
        `Đã lưu FAQ "${saved.title}" (${saved.subtopic}, isActive=${String(saved.isActive)}).`
      );
      resetFaqForm();
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleToggleFaqActive = async (f: FaqDto): Promise<void> => {
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const updated = await upsertFaq(selectedStaffId, {
        id: f.id,
        intent: f.intent,
        subtopic: f.subtopic,
        title: f.title,
        answerTemplate: f.answerTemplate,
        keywords: f.keywords,
        isActive: !f.isActive
      });
      setAdminSuccess(
        `Đã đổi trạng thái FAQ "${updated.subtopic}" thành ${updated.isActive ? 'ACTIVE' : 'DISABLED'}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const latestPrediction: IntentPredictionDto | null = (() => {
    for (let idx = convMessages.length - 1; idx >= 0; idx -= 1) {
      if (convMessages[idx].prediction !== null) {
        return convMessages[idx].prediction;
      }
    }
    return null;
  })();

  return (
    <section className="panel admin-panel">
      <header className="panel-header admin-header">
        <div className="header-title-row">
          <div>
            <h2>Staff / Admin Console (admin-web)</h2>
            <div className="sub-meta">
              Tài khoản đang thao tác: <strong>{selectedStaff.fullName}</strong> (
              <code>{selectedStaff.role}</code>)
            </div>
          </div>
          <div className="role-switcher">
            <label htmlFor="staff-role-select">Đổi tài khoản (RBAC):</label>
            <select
              id="staff-role-select"
              value={selectedStaffId}
              onChange={(e) => {
                setSelectedStaffId(e.target.value);
                setAdminError(null);
                setAdminSuccess(null);
              }}
            >
              {staffUsers.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.id} — {u.fullName} ({u.role})
                </option>
              ))}
            </select>
          </div>
        </div>

        <nav className="admin-tabs">
          <button
            type="button"
            className={`tab-btn ${activeTab === 'QUEUE' ? 'active' : ''}`}
            onClick={() => setActiveTab('QUEUE')}
          >
            <Users size={15} /> Hàng đợi & Chat ({conversations.length})
          </button>
          <button
            type="button"
            className={`tab-btn ${activeTab === 'PRODUCTS' ? 'active' : ''}`}
            onClick={() => setActiveTab('PRODUCTS')}
          >
            <Package size={15} /> Sản phẩm ({products.length})
          </button>
          <button
            type="button"
            className={`tab-btn ${activeTab === 'FAQS' ? 'active' : ''}`}
            onClick={() => setActiveTab('FAQS')}
          >
            <HelpCircle size={15} /> FAQ ({faqs.length})
          </button>
        </nav>
      </header>

      {adminError && (
        <div className="alert-banner alert-error">
          <ShieldAlert size={16} />
          <div>
            <strong>[{adminError.code}]</strong> {adminError.message}{' '}
            <span className="req-id">(reqId: {adminError.requestId})</span>
          </div>
        </div>
      )}

      {adminSuccess && (
        <div className="alert-banner alert-success">
          <Check size={15} />
          <span>{adminSuccess}</span>
        </div>
      )}

      {activeTab === 'QUEUE' && (
        <div className="queue-layout">
          <aside className="queue-sidebar">
            <div className="filter-pills">
              {(
                ['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const
              ).map((st) => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${stateFilter === st ? 'active' : ''}`}
                  onClick={() => setStateFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
            <div className="queue-list">
              {conversations.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  className={`queue-item ${selectedConvId === c.id ? 'selected' : ''}`}
                  onClick={() => {
                    void handleSelectConversation(c.id);
                  }}
                >
                  <div className="queue-item-top">
                    <strong>{c.guestDisplayName}</strong>
                    <span className={`state-badge state-${c.state.toLowerCase()}`}>
                      {c.state}
                    </span>
                  </div>
                  <div className="queue-item-preview">{c.lastMessagePreview}</div>
                  <div className="queue-item-bottom">
                    <span>seq #{c.lastSeq}</span>
                    {c.unreadForStaff > 0 && (
                      <span className="unread-pill">{c.unreadForStaff} mới</span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          </aside>

          <div className="queue-detail">
            {convDetail ? (
              <>
                <div className="detail-toolbar">
                  <div>
                    <strong>{convDetail.id}</strong> — Phụ trách:{' '}
                    <code>{convDetail.assignedStaffName || 'Chưa gán'}</code>
                  </div>
                  <div className="btn-group">
                    <button
                      type="button"
                      className="btn-claim"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleClaim();
                      }}
                    >
                      <Check size={14} /> Nhận xử lý (Claim)
                    </button>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleReturnToBot();
                      }}
                    >
                      <RotateCcw size={14} /> Trả về Bot
                    </button>
                    <button
                      type="button"
                      className="btn-danger-xs"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleCloseConversation();
                      }}
                    >
                      <XCircle size={14} /> Đóng hội thoại
                    </button>
                  </div>
                </div>

                <div className="detail-body-split">
                  <div className="staff-chat-column">
                    <div className="staff-messages-box">
                      {convMessages.map((m) => (
                        <div
                          key={m.id}
                          className={`msg-row msg-${m.senderType.toLowerCase()}`}
                        >
                          <div className="msg-bubble">
                            <div className="msg-meta">
                              <span className="msg-sender">{m.senderName}</span>
                              <span className="msg-seq">seq #{m.seq}</span>
                            </div>
                            <div className="msg-content">{m.content}</div>
                          </div>
                        </div>
                      ))}
                    </div>

                    <form className="staff-reply-form" onSubmit={handleSendStaffReply}>
                      <input
                        type="text"
                        placeholder={
                          convDetail.state === 'AGENT_ACTIVE'
                            ? 'Nhập tin nhắn Staff gửi khách hàng...'
                            : 'Bấm "Nhận xử lý (Claim)" trước khi nhắn cho khách'
                        }
                        value={staffReplyText}
                        onChange={(e) => setStaffReplyText(e.target.value)}
                        disabled={convDetail.state === 'CLOSED'}
                      />
                      <button
                        type="submit"
                        className="btn-primary"
                        disabled={convDetail.state === 'CLOSED'}
                      >
                        <Send size={14} /> Gửi Staff
                      </button>
                    </form>
                  </div>

                  <aside className="inspector-column">
                    <h4>AI Prediction & Extracted Slots</h4>
                    {latestPrediction ? (
                      <div className="inspector-card">
                        <div>
                          <strong>Intent:</strong>{' '}
                          <code>{formatIntentLabel(latestPrediction.intent)}</code>
                        </div>
                        <div>
                          <strong>Subtopic:</strong>{' '}
                          <code>{latestPrediction.subtopic || 'null'}</code>
                        </div>
                        <div>
                          <strong>Decision:</strong>{' '}
                          <code>{latestPrediction.decision}</code> (
                          {(latestPrediction.confidence * 100).toFixed(0)}%)
                        </div>
                        <div>
                          <strong>Safety Override:</strong>{' '}
                          <code>
                            {latestPrediction.safetyOverrideApplied
                              ? latestPrediction.safetyReason
                              : 'false'}
                          </code>
                        </div>
                        <div className="slots-box">
                          <strong>Slots:</strong>
                          <pre>
                            {JSON.stringify(latestPrediction.extractedSlots, null, 2)}
                          </pre>
                        </div>
                      </div>
                    ) : (
                      <div className="empty-mini">
                        Chưa có tin nhắn khách được phân loại.
                      </div>
                    )}

                    <h4>Handoff Events Audit ({handoffEvents.length})</h4>
                    <div className="audit-list">
                      {handoffEvents.length === 0 ? (
                        <div className="empty-mini">Chưa có sự kiện chuyển tiếp.</div>
                      ) : (
                        handoffEvents.map((ev) => (
                          <div key={ev.id} className="audit-item">
                            <div>
                              <strong>{ev.eventType}</strong> — {ev.actorName}
                            </div>
                            <div>{ev.reason}</div>
                          </div>
                        ))
                      )}
                    </div>
                  </aside>
                </div>
              </>
            ) : (
              <div className="empty-state">Không có hội thoại nào khớp bộ lọc.</div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'PRODUCTS' && (
        <div className="catalog-layout">
          <div className="catalog-table-wrap">
            <div className="catalog-head">
              <h3>Danh mục Sản phẩm (Tắt isActive sẽ ẩn khỏi Bot ngay)</h3>
              <button
                type="button"
                className="btn-secondary-xs"
                onClick={resetProductForm}
              >
                <Plus size={13} /> Tạo SP mới
              </button>
            </div>
            <table className="data-table">
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Tên sản phẩm</th>
                  <th>Danh mục</th>
                  <th>Giá</th>
                  <th>Tồn</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {products.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <code>{p.code}</code>
                    </td>
                    <td>{p.name}</td>
                    <td>{p.category}</td>
                    <td>{p.priceVnd.toLocaleString('vi-VN')}đ</td>
                    <td>{p.stockQty}</td>
                    <td>
                      <span
                        className={`pill ${p.isActive ? 'pill-active' : 'pill-inactive'}`}
                      >
                        {p.isActive ? 'ACTIVE' : 'HIDDEN'}
                      </span>
                    </td>
                    <td className="table-actions">
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => handleEditProductSelect(p)}
                      >
                        <Edit3 size={12} /> Sửa
                      </button>
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => {
                          void handleToggleProductActive(p);
                        }}
                      >
                        <Power size={12} /> {p.isActive ? 'Ẩn' : 'Bật'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form className="catalog-form" onSubmit={handleSaveProduct}>
            <h3>
              {editingProductId
                ? `Cập nhật SP (${prodCode})`
                : 'Thêm Sản phẩm mới (Yêu cầu ADMIN)'}
            </h3>
            <label>
              Mã SP:
              <input
                type="text"
                value={prodCode}
                onChange={(e) => setProdCode(e.target.value)}
                placeholder="VD: SP013"
              />
            </label>
            <label>
              Tên sản phẩm:
              <input
                type="text"
                value={prodName}
                onChange={(e) => setProdName(e.target.value)}
              />
            </label>
            <label>
              Danh mục:
              <select
                value={prodCategory}
                onChange={(e) => setProdCategory(e.target.value as ProductCategory)}
              >
                {PRODUCT_CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Giá (VNĐ):
              <input
                type="number"
                value={prodPrice}
                onChange={(e) => setProdPrice(e.target.value)}
              />
            </label>
            <label>
              Size (cách nhau dấu phẩy):
              <input
                type="text"
                value={prodSizes}
                onChange={(e) => setProdSizes(e.target.value)}
              />
            </label>
            <label>
              Màu (cách nhau dấu phẩy):
              <input
                type="text"
                value={prodColors}
                onChange={(e) => setProdColors(e.target.value)}
              />
            </label>
            <label>
              Chất liệu:
              <input
                type="text"
                value={prodMaterial}
                onChange={(e) => setProdMaterial(e.target.value)}
              />
            </label>
            <label>
              Tồn kho:
              <input
                type="number"
                value={prodStock}
                onChange={(e) => setProdStock(e.target.value)}
              />
            </label>
            <label>
              Mô tả:
              <textarea
                rows={2}
                value={prodDesc}
                onChange={(e) => setProdDesc(e.target.value)}
              />
            </label>
            <label className="checkbox-row">
              <input
                type="checkbox"
                checked={prodActive}
                onChange={(e) => setProdActive(e.target.checked)}
              />
              Đang mở bán (`isActive`)
            </label>
            <button type="submit" className="btn-primary">
              Lưu Sản phẩm
            </button>
          </form>
        </div>
      )}

      {activeTab === 'FAQS' && (
        <div className="catalog-layout">
          <div className="catalog-table-wrap">
            <div className="catalog-head">
              <h3>Quản lý FAQ theo Intent & Subtopic</h3>
              <button type="button" className="btn-secondary-xs" onClick={resetFaqForm}>
                <Plus size={13} /> Tạo FAQ mới
              </button>
            </div>
            <table className="data-table">
              <thead>
                <tr>
                  <th>Intent</th>
                  <th>Subtopic</th>
                  <th>Tiêu đề</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {faqs.map((f) => (
                  <tr key={f.id}>
                    <td>
                      <code>{f.intent}</code>
                    </td>
                    <td>
                      <code>{f.subtopic}</code>
                    </td>
                    <td>{f.title}</td>
                    <td>
                      <span
                        className={`pill ${f.isActive ? 'pill-active' : 'pill-inactive'}`}
                      >
                        {f.isActive ? 'ACTIVE' : 'DISABLED'}
                      </span>
                    </td>
                    <td className="table-actions">
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => handleEditFaqSelect(f)}
                      >
                        <Edit3 size={12} /> Sửa
                      </button>
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => {
                          void handleToggleFaqActive(f);
                        }}
                      >
                        <Power size={12} /> {f.isActive ? 'Tắt' : 'Bật'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form className="catalog-form" onSubmit={handleSaveFaq}>
            <h3>
              {editingFaqId
                ? `Cập nhật FAQ (${faqSubtopic})`
                : 'Thêm / Cập nhật FAQ (Yêu cầu ADMIN)'}
            </h3>
            <label>
              Intent:
              <select
                value={faqIntent}
                onChange={(e) =>
                  setFaqIntent(
                    e.target.value as 'SHIPPING_POLICY' | 'RETURN_POLICY'
                  )
                }
              >
                <option value="SHIPPING_POLICY">SHIPPING_POLICY</option>
                <option value="RETURN_POLICY">RETURN_POLICY</option>
              </select>
            </label>
            <label>
              Subtopic:
              <select
                value={faqSubtopic}
                onChange={(e) => setFaqSubtopic(e.target.value as FaqSubtopic)}
              >
                {FAQ_SUBTOPICS.map((sub) => (
                  <option key={sub} value={sub}>
                    {sub}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Tiêu đề FAQ:
              <input
                type="text"
                value={faqTitle}
                onChange={(e) => setFaqTitle(e.target.value)}
              />
            </label>
            <label>
              Nội dung trả lời chuẩn:
              <textarea
                rows={4}
                value={faqAnswer}
                onChange={(e) => setFaqAnswer(e.target.value)}
              />
            </label>
            <label>
              Từ khóa (cách nhau dấu phẩy):
              <input
                type="text"
                value={faqKeywords}
                onChange={(e) => setFaqKeywords(e.target.value)}
              />
            </label>
            <label className="checkbox-row">
              <input
                type="checkbox"
                checked={faqActive}
                onChange={(e) => setFaqActive(e.target.checked)}
              />
              Kích hoạt (`isActive`)
            </label>
            <button type="submit" className="btn-primary">
              Lưu FAQ
            </button>
          </form>
        </div>
      )}
    </section>
  );
};
