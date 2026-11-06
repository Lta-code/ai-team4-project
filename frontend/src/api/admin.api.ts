import { apiClient } from './client';
import type {
  Product,
  CreateProductRequest,
  UpdateProductRequest,
  Faq,
  CreateFaqRequest,
  UpdateFaqRequest,
} from './types';

/**
 * API cho quản trị viên.
 */
export const adminApi = {
  // ─── Products ────────────────────────────────

  /** Lấy danh sách sản phẩm (public) */
  getProducts(): Promise<Product[]> {
    return apiClient<Product[]>('/api/v1/products');
  },

  /** Tạo sản phẩm mới */
  createProduct(body: CreateProductRequest): Promise<Product> {
    return apiClient<Product>('/api/v1/admin/products', {
      method: 'POST',
      body,
    });
  },

  /** Cập nhật sản phẩm */
  updateProduct(id: string, body: UpdateProductRequest): Promise<Product> {
    return apiClient<Product>(`/api/v1/admin/products/${id}`, {
      method: 'PATCH',
      body,
    });
  },

  // ─── FAQs ────────────────────────────────────

  /** Lấy danh sách FAQ */
  getFaqs(): Promise<Faq[]> {
    return apiClient<Faq[]>('/api/v1/admin/faqs');
  },

  /** Tạo FAQ mới */
  createFaq(body: CreateFaqRequest): Promise<Faq> {
    return apiClient<Faq>('/api/v1/admin/faqs', {
      method: 'POST',
      body,
    });
  },

  /** Cập nhật FAQ */
  updateFaq(id: string, body: UpdateFaqRequest): Promise<Faq> {
    return apiClient<Faq>(`/api/v1/admin/faqs/${id}`, {
      method: 'PATCH',
      body,
    });
  },
};
