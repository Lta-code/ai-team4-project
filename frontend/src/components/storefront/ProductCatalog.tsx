import React from 'react';
import { AlertTriangle, RefreshCw, Search } from 'lucide-react';
import type { CatalogProductDto } from '../../types/contracts';
import type { ChatApiClient } from '../../services/chatApiClient';
import { CATEGORY_OPTIONS, useCatalog } from '../../hooks/useCatalog';
import { ProductCard } from './ProductCard';

export interface ProductCatalogProps {
  onAskProduct: (product: CatalogProductDto) => void;
  onSelectProduct?: (product: CatalogProductDto) => void;
  apiClient?: ChatApiClient;
  syncRevision?: number;
}

export const ProductCatalog: React.FC<ProductCatalogProps> = ({
  onAskProduct,
  onSelectProduct,
  apiClient,
  syncRevision = 0
}) => {
  const {
    products,
    filteredProducts,
    selectedCategory,
    setSelectedCategory,
    searchQuery,
    setSearchQuery,
    isLoading,
    error,
    reload
  } = useCatalog({ apiClient, syncRevision });

  return (
    <section className="panel storefront-panel">
      <header className="storefront-header-editorial">
        <div className="storefront-heading-row">
          <div>
            <h2>Danh mục Sản phẩm</h2>
            <div className="sub-meta" data-testid="catalog-count">
              Hiển thị {filteredProducts.length}/{products.length} sản phẩm
            </div>
          </div>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={isLoading}
            onClick={() => {
              void reload();
            }}
          >
            <RefreshCw size={12} aria-hidden="true" /> Tải lại
          </button>
        </div>

        <div className="storefront-toolbar">
          <label className="storefront-search">
            <Search size={14} aria-hidden="true" />
            <input
              type="search"
              aria-label="Tìm kiếm sản phẩm"
              data-testid="catalog-search-input"
              placeholder="Tìm theo tên, mã SP (VD: P001), alias, màu, chất liệu..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </label>

          <div className="storefront-filters">
            {CATEGORY_OPTIONS.map((opt) => (
              <button
                key={opt.value}
                type="button"
                data-testid={`catalog-filter-${opt.value}`}
                className={`filter-chip ${selectedCategory === opt.value ? 'active' : ''}`}
                onClick={() => setSelectedCategory(opt.value)}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>
      </header>

      {isLoading ? (
        <div className="empty-state" data-testid="catalog-loading">
          Đang tải danh mục sản phẩm...
        </div>
      ) : error ? (
        <div className="alert-banner alert-error" role="alert" data-testid="catalog-error">
          <AlertTriangle size={16} aria-hidden="true" />
          <div className="banner-error-body">
            <div>
              <strong>[{error.code}]</strong> {error.message}
            </div>
            <button
              type="button"
              className="btn-retry-xs"
              onClick={() => {
                void reload();
              }}
            >
              Thử lại
            </button>
          </div>
        </div>
      ) : filteredProducts.length === 0 ? (
        <div className="empty-state" data-testid="catalog-empty">
          Không tìm thấy sản phẩm phù hợp với bộ lọc hiện tại.
        </div>
      ) : (
        <div className="catalog-grid" data-testid="catalog-grid">
          {filteredProducts.map((product) => (
            <ProductCard
              key={product.id}
              product={product}
              onAskBot={onAskProduct}
              onSelectProduct={onSelectProduct}
            />
          ))}
        </div>
      )}
    </section>
  );
};
