import React, { useState } from 'react';
import { Eye, ShoppingBag, Sparkles } from 'lucide-react';
import type { CatalogProductDto } from '../../types/contracts';
import { getCategoryLabel } from '../../hooks/useCatalog';

const FALLBACK_IMAGE =
  "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='400' height='480' viewBox='0 0 400 480'%3E%3Crect width='400' height='480' fill='%23f5f3ef'/%3E%3Ctext x='50%25' y='50%25' dominant-baseline='middle' text-anchor='middle' font-family='sans-serif' font-size='16' fill='%23999'%3EATELIER 4%3C/text%3E%3C/svg%3E";

export interface ProductCardProps {
  product: CatalogProductDto;
  onAskBot: (product: CatalogProductDto) => void;
  onSelectProduct?: (product: CatalogProductDto) => void;
  disabled?: boolean;
}

export const ProductCard: React.FC<ProductCardProps> = ({
  product,
  onAskBot,
  onSelectProduct,
  disabled = false
}) => {
  const [imgError, setImgError] = useState<boolean>(false);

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

  const displayImage =
    !imgError && product.imageUrl ? product.imageUrl : FALLBACK_IMAGE;

  return (
    <article
      className={`storefront-card ${!product.isActive ? 'storefront-card-inactive' : ''}`}
      data-testid={`product-card-${product.sku}`}
    >
      <div
        className="storefront-card-media"
        onClick={() => onSelectProduct?.(product)}
        role={onSelectProduct ? 'button' : undefined}
        tabIndex={onSelectProduct ? 0 : undefined}
        onKeyDown={(e) => {
          if (onSelectProduct && (e.key === 'Enter' || e.key === ' ')) {
            e.preventDefault();
            onSelectProduct(product);
          }
        }}
      >
        <img
          src={displayImage}
          alt={product.name}
          loading="lazy"
          referrerPolicy="no-referrer"
          className="storefront-card-img"
          onError={() => setImgError(true)}
        />
        <span className={`pill storefront-media-badge ${statusMeta.className}`}>
          {statusMeta.label}
        </span>
      </div>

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
        {hasStock && (
          <span className="storefront-stock-inline">
            Còn {product.stockQty} sp
          </span>
        )}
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

      <div className="storefront-card-actions">
        {onSelectProduct && (
          <button
            type="button"
            className="btn-primary storefront-buy-btn"
            data-testid={`select-product-${product.sku}`}
            disabled={disabled || !product.isActive}
            onClick={() => onSelectProduct(product)}
          >
            {product.stockQty === 0 ? (
              <>
                <Eye size={14} aria-hidden="true" /> Xem chi tiết
              </>
            ) : (
              <>
                <ShoppingBag size={14} aria-hidden="true" /> Chọn mua
              </>
            )}
          </button>
        )}
        <button
          type="button"
          className="btn-ask-bot"
          data-testid={`ask-bot-${product.sku}`}
          disabled={disabled}
          onClick={() => onAskBot(product)}
        >
          <Sparkles size={14} aria-hidden="true" /> Hỏi AI
        </button>
      </div>
    </article>
  );
};
