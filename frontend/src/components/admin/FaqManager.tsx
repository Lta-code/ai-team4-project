import React, { useState } from 'react';
import { Edit3, Lock, Plus, Power } from 'lucide-react';
import type { FaqDto, FaqSubtopic, FaqUpsertRequest } from '../../types/contracts';

const FAQ_SUBTOPICS: readonly FaqSubtopic[] = [
  'SHIPPING_FEE',
  'DELIVERY_TIME',
  'COD_POLICY',
  'RETURN_TIMEFRAME',
  'RETURN_CONDITION',
  'REFUND_METHOD',
  'GENERAL'
];

export interface FaqManagerProps {
  faqs: FaqDto[];
  isAdmin: boolean;
  onSave: (payload: FaqUpsertRequest) => Promise<boolean>;
  onToggleActive: (faq: FaqDto) => Promise<void>;
}

export const FaqManager: React.FC<FaqManagerProps> = ({
  faqs,
  isAdmin,
  onSave,
  onToggleActive
}) => {
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [intent, setIntent] = useState<'SHIPPING_POLICY' | 'RETURN_POLICY'>(
    'SHIPPING_POLICY'
  );
  const [subtopic, setSubtopic] = useState<FaqSubtopic>('SHIPPING_FEE');
  const [title, setTitle] = useState<string>('');
  const [answerTemplate, setAnswerTemplate] = useState<string>('');
  const [keywords, setKeywords] = useState<string>('');
  const [isActive, setIsActive] = useState<boolean>(true);

  if (!isAdmin) {
    return (
      <div
        className="rbac-forbidden-box"
        role="alert"
        data-testid="faq-manager-forbidden"
      >
        <Lock size={18} />
        <div>
          <strong>[403 FORBIDDEN]</strong> Chỉ tài khoản vai trò <code>ADMIN</code> mới
          được phép quản trị câu hỏi FAQ và mẫu trả lời Bot.
        </div>
      </div>
    );
  }

  const resetForm = (): void => {
    setEditingId(undefined);
    setIntent('SHIPPING_POLICY');
    setSubtopic('SHIPPING_FEE');
    setTitle('');
    setAnswerTemplate('');
    setKeywords('');
    setIsActive(true);
  };

  const handleSelectEdit = (f: FaqDto): void => {
    setEditingId(f.id);
    setIntent(f.intent);
    setSubtopic(f.subtopic);
    setTitle(f.title);
    setAnswerTemplate(f.answerTemplate);
    setKeywords(f.keywords.join(', '));
    setIsActive(f.isActive);
  };

  const handleSubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await onSave({
      id: editingId,
      intent,
      subtopic,
      title,
      answerTemplate,
      keywords: keywords.split(','),
      isActive
    });
    if (ok) {
      resetForm();
    }
  };

  return (
    <div className="catalog-layout" data-testid="faq-manager">
      <div className="catalog-table-wrap">
        <div className="catalog-head">
          <h3>Quản lý FAQ theo Intent &amp; Subtopic</h3>
          <button type="button" className="btn-secondary-xs" onClick={resetForm}>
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
              <tr key={f.id} data-testid={`faq-row-${f.id}`}>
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
                    onClick={() => handleSelectEdit(f)}
                  >
                    <Edit3 size={12} /> Sửa
                  </button>
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => {
                      void onToggleActive(f);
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

      <form
        className="catalog-form"
        data-testid="faq-form"
        onSubmit={(e) => {
          void handleSubmit(e);
        }}
      >
        <h3>
          {editingId ? `Cập nhật FAQ (${subtopic})` : 'Thêm / Cập nhật FAQ (ADMIN)'}
        </h3>
        <label>
          Intent:
          <select
            aria-label="Intent FAQ"
            value={intent}
            onChange={(e) =>
              setIntent(e.target.value as 'SHIPPING_POLICY' | 'RETURN_POLICY')
            }
          >
            <option value="SHIPPING_POLICY">SHIPPING_POLICY</option>
            <option value="RETURN_POLICY">RETURN_POLICY</option>
          </select>
        </label>
        <label>
          Subtopic:
          <select
            aria-label="Subtopic FAQ"
            value={subtopic}
            onChange={(e) => setSubtopic(e.target.value as FaqSubtopic)}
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
            aria-label="Tiêu đề FAQ"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>
        <label>
          Nội dung trả lời chuẩn:
          <textarea
            rows={4}
            aria-label="Nội dung trả lời chuẩn"
            value={answerTemplate}
            onChange={(e) => setAnswerTemplate(e.target.value)}
          />
        </label>
        <label>
          Từ khóa (cách nhau dấu phẩy):
          <input
            type="text"
            value={keywords}
            onChange={(e) => setKeywords(e.target.value)}
          />
        </label>
        <label className="checkbox-row">
          <input
            type="checkbox"
            checked={isActive}
            onChange={(e) => setIsActive(e.target.checked)}
          />
          Kích hoạt (isActive)
        </label>
        <button type="submit" className="btn-primary">
          Lưu FAQ
        </button>
      </form>
    </div>
  );
};
