import { useCallback, useEffect, useMemo, useState } from 'react';
import type {
  ApiErrorResponse,
  CatalogProductDto,
  ProductCategory
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';

export const CATEGORY_OPTIONS: readonly {
  value: ProductCategory | 'ALL';
  label: string;
}[] = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'ao_thun', label: 'Áo thun' },
  { value: 'so_mi', label: 'Sơ mi' },
  { value: 'quan_jeans', label: 'Quần jeans' },
  { value: 'ao_khoac', label: 'Áo khoác' },
  { value: 'phu_kien', label: 'Phụ kiện' }
];

const CATEGORY_LABEL_MAP: Record<string, string> = {
  ao_thun: 'Áo thun',
  so_mi: 'Sơ mi',
  quan_jeans: 'Quần jeans',
  ao_khoac: 'Áo khoác',
  phu_kien: 'Phụ kiện'
};

export function getCategoryLabel(category: string): string {
  return CATEGORY_LABEL_MAP[category] || category;
}

export interface UseCatalogOptions {
  apiClient?: ChatApiClient;
  syncRevision?: number;
}

export interface UseCatalogResult {
  products: CatalogProductDto[];
  filteredProducts: CatalogProductDto[];
  selectedCategory: ProductCategory | 'ALL';
  setSelectedCategory: (category: ProductCategory | 'ALL') => void;
  searchQuery: string;
  setSearchQuery: (query: string) => void;
  isLoading: boolean;
  error: ApiErrorResponse | null;
  reload: () => Promise<void>;
}

export function useCatalog(options: UseCatalogOptions = {}): UseCatalogResult {
  const apiClient = options.apiClient ?? chatApiClient;
  const syncRevision = options.syncRevision ?? 0;

  const [products, setProducts] = useState<CatalogProductDto[]>([]);
  const [selectedCategory, setSelectedCategory] = useState<ProductCategory | 'ALL'>('ALL');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<ApiErrorResponse | null>(null);

  const loadProducts = useCallback(async (): Promise<void> => {
    setIsLoading(true);
    setError(null);
    try {
      const list = await apiClient.getProducts();
      setProducts(list);
    } catch (err) {
      if (err instanceof ApiException) {
        setError(err.payload);
      } else {
        setError({
          code: 'ML_UNAVAILABLE',
          message: 'Không thể tải danh mục sản phẩm. Vui lòng thử lại.',
          requestId: `req_catalog_${Date.now()}`
        });
      }
    } finally {
      setIsLoading(false);
    }
  }, [apiClient]);

  useEffect(() => {
    let cancelled = false;

    const run = async (): Promise<void> => {
      setIsLoading(true);
      setError(null);
      try {
        const list = await apiClient.getProducts();
        if (!cancelled) {
          setProducts(list);
        }
      } catch (err) {
        if (!cancelled) {
          if (err instanceof ApiException) {
            setError(err.payload);
          } else {
            setError({
              code: 'ML_UNAVAILABLE',
              message: 'Không thể tải danh mục sản phẩm. Vui lòng thử lại.',
              requestId: `req_catalog_${Date.now()}`
            });
          }
        }
      } finally {
        if (!cancelled) {
          setIsLoading(false);
        }
      }
    };

    void run();

    return () => {
      cancelled = true;
    };
  }, [apiClient, syncRevision]);

  const filteredProducts = useMemo(() => {
    const keyword = searchQuery.trim().toLowerCase();
    return products.filter((item) => {
      if (selectedCategory !== 'ALL' && item.category !== selectedCategory) {
        return false;
      }
      if (keyword.length === 0) {
        return true;
      }
      const haystack = [
        item.sku,
        item.code,
        item.name,
        item.material,
        item.description,
        item.colors.join(' '),
        getCategoryLabel(item.category)
      ]
        .join(' ')
        .toLowerCase();
      return haystack.includes(keyword);
    });
  }, [products, searchQuery, selectedCategory]);

  return {
    products,
    filteredProducts,
    selectedCategory,
    setSelectedCategory,
    searchQuery,
    setSearchQuery,
    isLoading,
    error,
    reload: loadProducts
  };
}
