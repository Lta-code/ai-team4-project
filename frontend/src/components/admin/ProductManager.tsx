import React, { useState } from 'react';
import { AlertTriangle, Edit3, Lock, Plus, Power } from 'lucide-react';
import type {
  ProductCategory,
  ProductDto,
  ProductUpsertRequest
} from '../../types/contracts';

const PRODUCT_CATEGORIES: readonly ProductCategory[] = [
  'ao_thun',
  'so_mi',
  'ao_polo',
  'quan_jeans',
  'ao_khoac',
  'quan_kaki',
  'quan_short',
  'vay',
  'do_the_thao',
  'hoodie',
  'phu_kien'
];

export interface ProductManagerProps {
  products: ProductDto[];
  isAdmin: boolean;
  onSave: (payload: ProductUpsertRequest) => Promise<boolean>;
  onToggleActive: (product: ProductDto) => Promise<void>;
}

export const ProductManager: React.FC<ProductManagerProps> = ({
  products,
  isAdmin,
  onSave,
  onToggleActive
}) => {
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [code, setCode] = useState<string>('');
  const [name, setName] = useState<string>('');
  const [category, setCategory] = useState<ProductCategory>('ao_thun');
  const [price, setPrice] = useState<string>('249000');
  const [sizes, setSizes] = useState<string>('S, M, L, XL');
  const [colors, setColors] = useState<string>('đen, trắng');
  const [material, setMaterial] = useState<string>('100% Cotton');
  const [stock, setStock] = useState<string>('15');
  const [isActive, setIsActive] = useState<boolean>(true);
  const [description, setDescription] = useState<string>('');
  const [formError, setFormError] = useState<string | null>(null);

  if (!isAdmin) {
    return (
      <div
        className="rbac-forbidden-box"
        role="alert"
        aria-live="polite"
        data-testid="product-manager-forbidden"
      >
        <Lock size={18} aria-hidden="true" />
        <div>
          <strong>[403 FORBIDDEN]</strong> Chỉ tài khoản vai trò <code>ADMIN</code> mới
          được phép thêm, sửa hoặc ngừng kinh doanh sản phẩm.
        </div>
      </div>
    );
  }

  const resetForm = (): void => {
    setEditingId(undefined);
    setCode('');
    setName('');
    setCategory('ao_thun');
    setPrice('249000');
    setSizes('S, M, L, XL');
    setColors('đen, trắng');
    setMaterial('100% Cotton');
    setStock('15');
    setIsActive(true);
    setDescription('');
    setFormError(null);
  };

  const handleSelectEdit = (p: ProductDto): void => {
    setEditingId(p.id);
    setCode(p.code);
    setName(p.name);
    setCategory(p.category);
    setPrice(String(p.priceVnd));
    setSizes(p.sizes.join(', '));
    setColors(p.colors.join(', '));
    setMaterial(p.material);
    setStock(p.stockQty === null ? '' : String(p.stockQty));
    setIsActive(p.isActive);
    setDescription(p.description);
    setFormError(null);
  };

  const handleSubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const trimmedCode = code.trim();
    const trimmedName = name.trim();
    const priceNum = Number(price);
    const stockNum = Number(stock);

    if (trimmedCode.length === 0 || trimmedName.length === 0) {
      setFormError(
        'Mã SKU và Tên sản phẩm không được để trống (400 VALIDATION_ERROR).'
      );
      return;
    }
    if (!Number.isFinite(priceNum) || priceNum <= 0) {
      setFormError('Giá sản phẩm phải lớn hơn 0 (400 VALIDATION_ERROR).');
      return;
    }
    if (!Number.isFinite(stockNum) || stockNum < 0) {
      setFormError('Số lượng tồn kho không được âm (400 VALIDATION_ERROR).');
      return;
    }

    setFormError(null);
    const ok = await onSave({
      id: editingId,
      code: trimmedCode,
      name: trimmedName,
      category,
      priceVnd: priceNum,
      sizes: sizes.split(','),
      colors: colors.split(','),
      material,
      stockQty: stock.trim() === '' ? null : stockNum,
      isActive,
      description
    });
    if (ok) {
      resetForm();
    }
  };

  return (
    <div className="catalog-layout" data-testid="product-manager">
      <div className="catalog-table-wrap">
        <div className="catalog-head">
          <h3>Danh mục Sản phẩm (Tắt isActive sẽ ẩn khỏi Bot ngay)</h3>
          <button
            type="button"
            className="btn-secondary-xs"
            onClick={resetForm}
          >
            <Plus size={13} aria-hidden="true" /> Tạo SP mới
          </button>
        </div>
        <table className="data-table">
          <thead>
            <tr>
              <th>SKU</th>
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
              <tr key={p.id} data-testid={`product-row-${p.code}`}>
                <td>
                  <code>{p.code}</code>
                </td>
                <td>{p.name}</td>
                <td>{p.category}</td>
                <td>{p.priceVnd.toLocaleString('vi-VN')}đ</td>
                <td>{p.stockQty ?? 'Chưa rõ'}</td>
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
                    onClick={() => handleSelectEdit(p)}
                  >
                    <Edit3 size={12} aria-hidden="true" /> Sửa
                  </button>
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => {
                      void onToggleActive(p);
                    }}
                  >
                    <Power size={12} aria-hidden="true" /> {p.isActive ? 'Ẩn' : 'Bật'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <form
        className="catalog-form"
        data-testid="product-form"
        onSubmit={(e) => {
          void handleSubmit(e);
        }}
      >
        <h3>
          {editingId ? `Cập nhật SP (${code})` : 'Thêm Sản phẩm mới (ADMIN)'}
        </h3>
        {formError && (
          <div
            className="input-inline-error"
            role="alert"
            aria-live="polite"
            data-testid="product-form-error"
          >
            <AlertTriangle size={13} aria-hidden="true" /> {formError}
          </div>
        )}
        <label>
          Mã SKU:
          <input
            type="text"
            aria-label="Mã SKU"
            value={code}
            onChange={(e) => {
              setCode(e.target.value);
              if (formError) setFormError(null);
            }}
            placeholder="VD: SP025"
          />
        </label>
        <label>
          Tên sản phẩm:
          <input
            type="text"
            aria-label="Tên sản phẩm"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Danh mục:
          <select
            aria-label="Danh mục"
            value={category}
            onChange={(e) => setCategory(e.target.value as ProductCategory)}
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
            aria-label="Giá VNĐ"
            value={price}
            onChange={(e) => {
              setPrice(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Size (cách nhau dấu phẩy):
          <input
            type="text"
            aria-label="Size sản phẩm"
            value={sizes}
            onChange={(e) => setSizes(e.target.value)}
          />
        </label>
        <label>
          Màu (cách nhau dấu phẩy):
          <input
            type="text"
            aria-label="Màu sắc sản phẩm"
            value={colors}
            onChange={(e) => setColors(e.target.value)}
          />
        </label>
        <label>
          Chất liệu:
          <input
            type="text"
            aria-label="Chất liệu sản phẩm"
            value={material}
            onChange={(e) => setMaterial(e.target.value)}
          />
        </label>
        <label>
          Tồn kho:
          <input
            type="number"
            aria-label="Tồn kho"
            value={stock}
            onChange={(e) => {
              setStock(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Mô tả:
          <textarea
            rows={2}
            aria-label="Mô tả sản phẩm"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </label>
        <label className="checkbox-row">
          <input
            type="checkbox"
            checked={isActive}
            onChange={(e) => setIsActive(e.target.checked)}
          />
          Đang mở bán (isActive)
        </label>
        <button type="submit" className="btn-primary">
          Lưu Sản phẩm
        </button>
      </form>
    </div>
  );
};
