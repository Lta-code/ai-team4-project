import { apiClient } from './client';
import type { LoginRequest, LoginResponse } from './types';

/**
 * API xác thực — tách riêng để dễ thay đổi khi backend chốt cơ chế auth.
 * Hiện giả định: POST login → nhận JWT → lưu localStorage.
 */
export const authApi = {
  /** Đăng nhập staff hoặc admin */
  login(body: LoginRequest): Promise<LoginResponse> {
    return apiClient<LoginResponse>('/api/v1/auth/login', {
      method: 'POST',
      body,
    });
  },

  /** Đăng xuất — xóa token phía client (server invalidate nếu có) */
  logout(): void {
    try {
      localStorage.removeItem('authToken');
      localStorage.removeItem('authRole');
      localStorage.removeItem('authName');
    } catch {
      // Bỏ qua lỗi storage
    }
  },

  /** Lưu thông tin đăng nhập vào localStorage */
  saveAuth(data: LoginResponse): void {
    try {
      localStorage.setItem('authToken', data.token);
      localStorage.setItem('authRole', data.role);
      localStorage.setItem('authName', data.name);
    } catch {
      // Bỏ qua lỗi storage
    }
  },

  /** Kiểm tra đã đăng nhập chưa */
  isAuthenticated(): boolean {
    try {
      return !!localStorage.getItem('authToken');
    } catch {
      return false;
    }
  },

  /** Lấy role hiện tại */
  getRole(): string | null {
    try {
      return localStorage.getItem('authRole');
    } catch {
      return null;
    }
  },

  /** Lấy tên hiện tại */
  getName(): string | null {
    try {
      return localStorage.getItem('authName');
    } catch {
      return null;
    }
  },
};
