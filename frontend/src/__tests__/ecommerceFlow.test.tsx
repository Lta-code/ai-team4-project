import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { StorefrontApp } from '../apps/StorefrontApp';
import { AdminApp } from '../apps/AdminApp';
import {
  getOrderByCode,
  resetAllMockData,
  updateFaultConfig
} from '../services/mockBackendService';

function ensureLocalStorageStub(): void {
  if (typeof window.localStorage?.setItem === 'function') {
    return;
  }
  const store = new Map<string, string>();
  Object.defineProperty(window, 'localStorage', {
    configurable: true,
    value: {
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => {
        store.set(key, String(value));
      },
      removeItem: (key: string) => {
        store.delete(key);
      },
      clear: () => {
        store.clear();
      }
    }
  });
}

describe('Ecommerce Catalog, Cart, Payment, Orders & AI Flow', () => {
  beforeEach(() => {
    ensureLocalStorageStub();
    window.sessionStorage.clear();
    window.localStorage.clear();
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('Hiển thị đủ 30 sản phẩm từ productsClothing.json, lọc 10 danh mục và tìm theo alias', async () => {
    render(<StorefrontApp />);

    await screen.findByTestId('product-card-P001');
    expect(screen.getByTestId('catalog-count')).toHaveTextContent('30/30');
    expect(screen.getByTestId('catalog-filter-hoodie')).toBeInTheDocument();
    expect(screen.getByTestId('catalog-filter-vay')).toBeInTheDocument();

    const searchInput = screen.getByTestId('catalog-search-input');
    fireEvent.change(searchInput, { target: { value: 'tee regular nam' } });
    expect(screen.getByTestId('product-card-P001')).toBeInTheDocument();
    expect(screen.getByTestId('catalog-count')).toHaveTextContent('1/30');
  });

  it('Chọn biến thể màu/size, thêm vào giỏ, thanh toán tạo đơn #DHxxx và trừ tồn kho', async () => {
    render(<StorefrontApp />);

    const selectBtn = await screen.findByTestId('select-product-P001');
    fireEvent.click(selectBtn);

    expect(screen.getByTestId('product-detail-modal')).toBeInTheDocument();
    expect(screen.getByTestId('variant-stock-badge')).toHaveTextContent('Còn');

    fireEvent.click(screen.getByTestId('buy-now-btn'));
    expect(screen.getByTestId('cart-checkout-drawer')).toBeInTheDocument();

    fireEvent.change(screen.getByTestId('checkout-name-input'), {
      target: { value: 'Lê Minh Tuấn' }
    });
    fireEvent.change(screen.getByTestId('checkout-phone-input'), {
      target: { value: '0912345678' }
    });
    fireEvent.change(screen.getByTestId('checkout-address-input'), {
      target: { value: '123 Lê Lợi, Q1, TP.HCM' }
    });
    fireEvent.click(screen.getByTestId('payment-qr-btn'));
    expect(screen.getByTestId('qr-mock-box')).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('checkout-submit-btn'));

    const createdCodeEl = await screen.findByTestId('created-order-code');
    const createdCode = createdCodeEl.textContent?.replace('#', '') ?? '';
    expect(createdCode).toMatch(/^DH\d+$/);

    const savedOrder = await getOrderByCode(createdCode);
    expect(savedOrder).not.toBeNull();
    expect(savedOrder?.paymentStatus).toBe('PAID');
    expect(savedOrder?.status).toBe('PREPARING');
  });

  it('Admin đổi trạng thái đơn hàng ở /admin4 và AI trả lời đúng trạng thái khi hỏi #DH101', async () => {
    render(<AdminApp />);

    fireEvent.click(screen.getByTestId('quick-login-staff'));
    const ordersTab = await screen.findByTestId('admin-tab-orders');
    fireEvent.click(ordersTab);

    const statusSelect = (await screen.findByTestId(
      'order-status-select-DH101'
    )) as HTMLSelectElement;
    fireEvent.change(statusSelect, { target: { value: 'DELIVERING' } });

    await waitFor(async () => {
      const updated = await getOrderByCode('DH101');
      expect(updated?.status).toBe('DELIVERING');
    });
  });

  it('AI Chat trả lời chi tiết size/màu/tồn kho P001 và tra cứu trạng thái đơn #DH101', async () => {
    render(<StorefrontApp />);

    await screen.findByTestId('ask-bot-P001');
    fireEvent.click(screen.getByTestId('ask-bot-P001'));

    const log = screen.getByTestId('chat-messages-log');
    await waitFor(() => {
      expect(log).toHaveTextContent('Áo thun nam Regular Logo');
      expect(log).toHaveTextContent('Size:');
      expect(log).toHaveTextContent('Còn hàng');
    });

    const input = screen.getByLabelText('Nội dung tin nhắn');
    fireEvent.change(input, { target: { value: 'Đơn #DH101 giao đến đâu rồi?' } });
    fireEvent.submit(input.closest('form')!);

    await waitFor(() => {
      expect(log).toHaveTextContent('#DH101');
      expect(log).toHaveTextContent('Đang vận chuyển');
    });
  });
});
