import React from 'react';
import { Sparkles } from 'lucide-react';
import type { CatalogProductDto } from '../../types/contracts';
import { getCategoryLabel } from '../../hooks/useCatalog';

export interface ProductCardProps {
  product: CatalogProductDto;
  onAskBot: (product: CatalogProductDto) => void;
  disabled?: boolean;
}

export const ProductCard: React.FC<ProductCardProps> = ({
  product,
  onAskBot,
  disabled = false
}) => {
  const hasPrice =
    typeof product.price === 'number' &&
    Number.isFinite(product.price) &&
    product.price >= 0;
  const hasStock =
    typeof product.stockQty === 'number' &&
    Number.isFinite(product.stockQty) &&
    product.stockQty >= 0;

  const sizes =
    product.attributes.sizes && product.attributes.sizes.length > 0
      ? product.attributes.sizes
      : product.sizes;
  const colors =
    product.attributes.colors && product.attributes.colors.length > 0
      ? product.attributes.colors
      : product.colors;
  const material = product.attributes.material || product.material;

  const statusMeta = !product.isActive
    ? { label: 'Ngừng bán', className: 'pill-inactive' }
    : !hasStock
      ? { label: 'Thiếu dữ liệu', className: 'pill-warning' }
      : product.stockQty === 0
        ? { label: 'Hết hàng', className: 'pill-inactive' }
        : { label: 'Còn hàng', className: 'pill-active' };

  return (
    <article
      className={`storefront-card ${!product.isActive ? 'storefront-card-inactive' : ''}`}
      data-testid={`product-card-${product.sku}`}
    >
      <div className="storefront-card-top">
        <span className="storefront-cat-badge">{getCategoryLabel(product.category)}</span>
        <span className="storefront-sku">{product.sku}</span>
      </div>

      <h3 className="storefront-name">{product.name}</h3>

      <div className="storefront-price-row">
        <span className="storefront-price">
          {hasPrice
            ? `${(product.price as number).toLocaleString('vi-VN')}đ`
            : 'Chưa có dữ liệu giá'}
        </span>
        <span className={`pill ${statusMeta.className}`}>{statusMeta.label}</span>
      </div>

      {product.description && (
        <p className="storefront-desc">{product.description}</p>
      )}

      <div className="storefront-attr-chips">
        {sizes.length > 0 && (
          <span className="attr-chip">Size: {sizes.join(', ')}</span>
        )}
        {colors.length > 0 && (
          <span className="attr-chip">Màu: {colors.join(', ')}</span>
        )}
        {material && <span className="attr-chip">{material}</span>}
      </div>

      <div className="storefront-stock-line">
        Tồn kho:{' '}
        {hasStock ? `${product.stockQty} sản phẩm` : 'Chưa có dữ liệu tồn kho'}
      </div>

      <button
        type="button"
        className="btn-ask-bot"
        data-testid={`ask-bot-${product.sku}`}
        disabled={disabled}
        onClick={() => onAskBot(product)}
      >
        <Sparkles size={14} aria-hidden="true" /> Hỏi AI về sản phẩm này
      </button>
    </article>
  );
};
