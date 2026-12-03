import React, { useEffect, useMemo, useState } from 'react';
import { Minus, Plus, ShoppingBag, Sparkles, X, Zap } from 'lucide-react';
import type { CartItem, CatalogProductDto, ProductVariantDto } from '../../types/contracts';
import { getCategoryLabel } from '../../hooks/useCatalog';

const FALLBACK_IMAGE =
  "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='400' height='480' viewBox='0 0 400 480'%3E%3Crect width='400' height='480' fill='%23f5f3ef'/%3E%3Ctext x='50%25' y='50%25' dominant-baseline='middle' text-anchor='middle' font-family='sans-serif' font-size='16' fill='%23999'%3EATELIER 4%3C/text%3E%3C/svg%3E";

export interface ProductDetailModalProps {
  product: CatalogProductDto | null;
  onClose: () => void;
  onAddToCart: (item: CartItem) => void;
  onBuyNow: (item: CartItem) => void;
  onAskBot: (product: CatalogProductDto, variant?: ProductVariantDto) => void;
}

export const ProductDetailModal: React.FC<ProductDetailModalProps> = ({
  product,
  onClose,
  onAddToCart,
  onBuyNow,
  onAskBot
}) => {
  const variants = useMemo<ProductVariantDto[]>(() => {
    if (!product) return [];
    if (product.variants && product.variants.length > 0) {
      return product.variants;
    }
    return [
      {
        sku: product.sku,
        color: product.colors[0] ?? 'Mặc định',
        size: product.sizes[0] ?? 'FREESIZE',
        priceVnd: product.priceVnd ?? product.price ?? 0,
        stockQty: product.stockQty,
        imageUrl: product.imageUrl ?? FALLBACK_IMAGE
      }
    ];
  }, [product]);

  const colors = useMemo(
    () => Array.from(new Set(variants.map((v) => v.color))),
    [variants]
  );

  const [selectedColor, setSelectedColor] = useState<string>('');
  const [selectedSize, setSelectedSize] = useState<string>('');
  const [quantity, setQuantity] = useState<number>(1);
  const [imgError, setImgError] = useState<boolean>(false);

  useEffect(() => {
    if (!product) return;
    const firstInStock = variants.find((v) => v.stockQty !== null && v.stockQty > 0) ?? variants[0];
    setSelectedColor(firstInStock?.color ?? '');
    setSelectedSize(firstInStock?.size ?? '');
    setQuantity(1);
    setImgError(false);
  }, [product, variants]);

  const availableSizesForColor = useMemo(
    () => variants.filter((v) => v.color === selectedColor),
    [variants, selectedColor]
  );

  const activeVariant = useMemo(
    () =>
      variants.find(
        (v) => v.color === selectedColor && v.size === selectedSize
      ) ??
      availableSizesForColor[0] ??
      variants[0],
    [variants, selectedColor, selectedSize, availableSizesForColor]
  );

  if (!product || !activeVariant) {
    return null;
  }

  const stockUnknown = activeVariant.stockQty === null;
  const maxStock = activeVariant.stockQty === null ? 0 : Math.max(0, activeVariant.stockQty);
  const isOutOfStock = stockUnknown || maxStock === 0 || !product.isActive;
  const displayImage =
    !imgError && (activeVariant.imageUrl || product.imageUrl)
      ? activeVariant.imageUrl || product.imageUrl || FALLBACK_IMAGE
      : FALLBACK_IMAGE;

  const buildCartItem = (): CartItem => ({
    productId: product.id,
    productCode: product.code,
    productName: product.name,
    variantSku: activeVariant.sku,
    color: activeVariant.color,
    size: activeVariant.size,
    unitPriceVnd: activeVariant.priceVnd,
    maxStockQty: maxStock,
    quantity: Math.min(quantity, maxStock),
    imageUrl: activeVariant.imageUrl || product.imageUrl
  });

  return (
    <div
      className="storefront-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label={`Chi tiết ${product.name}`}
      data-testid="product-detail-modal"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="storefront-modal-card">
        <button
          type="button"
          className="storefront-modal-close"
          aria-label="Đóng chi tiết sản phẩm"
          data-testid="close-product-detail"
          onClick={onClose}
        >
          <X size={18} aria-hidden="true" />
        </button>

        <div className="product-detail-grid">
          <div className="product-detail-media">
            <img
              src={displayImage}
              alt={`${product.name} - ${activeVariant.color}`}
              referrerPolicy="no-referrer"
              className="product-detail-img"
              onError={() => setImgError(true)}
            />
          </div>

          <div className="product-detail-info">
            <div className="storefront-card-top">
              <span className="storefront-cat-badge">
                {getCategoryLabel(product.category)}
              </span>
              <span className="storefront-sku">{activeVariant.sku}</span>
            </div>

            <h2 className="product-detail-title">{product.name}</h2>

            <div className="product-detail-price-row">
              <span className="product-detail-price">
                {activeVariant.priceVnd.toLocaleString('vi-VN')}đ
              </span>
              <span
                className={`pill ${isOutOfStock ? 'pill-inactive' : 'pill-active'}`}
                data-testid="variant-stock-badge"
              >
                {stockUnknown ? 'Chưa xác định tồn kho' : isOutOfStock ? 'Hết hàng' : `Còn ${maxStock} sản phẩm`}
              </span>
            </div>

            <p className="product-detail-desc">{product.description}</p>

            <div className="product-detail-meta">
              {product.material && <span>Chất liệu: {product.material}</span>}
              {product.style && <span>Phong cách: {product.style}</span>}
              {product.specifications?.fit && (
                <span>Form: {product.specifications.fit}</span>
              )}
              {product.specifications?.care && (
                <span>Bảo quản: {product.specifications.care}</span>
              )}
            </div>

            <div className="variant-selector-block">
              <div className="variant-label">
                Màu sắc: <strong>{selectedColor}</strong>
              </div>
              <div className="variant-pills">
                {colors.map((color) => (
                  <button
                    key={color}
                    type="button"
                    data-testid={`variant-color-${color}`}
                    disabled={!variants.some((variant) => variant.color === color && variant.stockQty !== null && variant.stockQty > 0)}
                    className={`filter-chip ${selectedColor === color ? 'active' : ''}`}
                    onClick={() => {
                      setSelectedColor(color);
                      setImgError(false);
                      const matching = variants.filter((v) => v.color === color);
                      if (!matching.some((v) => v.size === selectedSize && v.stockQty !== null && v.stockQty > 0)) {
                        const firstAvail =
                          matching.find((v) => v.stockQty !== null && v.stockQty > 0) ?? matching[0];
                        if (firstAvail) setSelectedSize(firstAvail.size);
                      }
                      setQuantity(1);
                    }}
                  >
                    {color}
                  </button>
                ))}
              </div>
            </div>

            <div className="variant-selector-block">
              <div className="variant-label">
                Kích cỡ: <strong>{selectedSize}</strong>
              </div>
              <div className="variant-pills">
                {availableSizesForColor.map((v) => (
                  <button
                    key={v.sku}
                    type="button"
                    data-testid={`variant-size-${v.size}`}
                    disabled={v.stockQty === null || v.stockQty <= 0}
                    className={`filter-chip ${selectedSize === v.size ? 'active' : ''} ${v.stockQty === 0 ? 'chip-muted' : ''}`}
                    onClick={() => {
                      setSelectedSize(v.size);
                      setQuantity(1);
                    }}
                  >
                    {v.size} ({v.stockQty === null ? 'Chưa rõ' : v.stockQty > 0 ? v.stockQty : 'Hết'})
                  </button>
                ))}
              </div>
            </div>

            {!isOutOfStock && (
              <div className="variant-qty-row">
                <span>Số lượng:</span>
                <div className="qty-stepper">
                  <button
                    type="button"
                    aria-label="Giảm số lượng"
                    disabled={quantity <= 1}
                    onClick={() => setQuantity((q) => Math.max(1, q - 1))}
                  >
                    <Minus size={14} />
                  </button>
                  <span data-testid="detail-qty-value">{quantity}</span>
                  <button
                    type="button"
                    aria-label="Tăng số lượng"
                    disabled={quantity >= maxStock}
                    onClick={() => setQuantity((q) => Math.min(maxStock, q + 1))}
                  >
                    <Plus size={14} />
                  </button>
                </div>
              </div>
            )}

            <div className="product-detail-actions">
              <button
                type="button"
                className="btn-outline"
                data-testid="add-to-cart-btn"
                disabled={isOutOfStock}
                onClick={() => {
                  onAddToCart(buildCartItem());
                  onClose();
                }}
              >
                <ShoppingBag size={15} aria-hidden="true" /> Thêm vào giỏ
              </button>
              <button
                type="button"
                className="btn-primary"
                data-testid="buy-now-btn"
                disabled={isOutOfStock}
                onClick={() => {
                  onBuyNow(buildCartItem());
                  onClose();
                }}
              >
                <Zap size={15} aria-hidden="true" /> Mua ngay
              </button>
            </div>

            <button
              type="button"
              className="btn-ask-bot product-detail-ask-btn"
              onClick={() => {
                onAskBot(product, product.variants?.find(v => v.color === selectedColor && v.size === selectedSize));
                onClose();
              }}
            >
              <Sparkles size={14} aria-hidden="true" /> Hỏi AI thêm về mẫu này
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
