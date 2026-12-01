import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { StorefrontApp } from '../apps/StorefrontApp';
import { AdminApp } from '../apps/AdminApp';
import {
  getFaultConfig,
  hydrateMockStateFromStorage,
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

describe('Dual Web Split (/client4 Storefront vs /admin4 Admin Portal)', () => {
  beforeEach(() => {
    ensureLocalStorageStub();
    window.sessionStorage.clear();
    window.localStorage.clear();
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('StorefrontApp (/client4) không lộ bất kỳ nút quản trị, QA Tools hay chữ kỹ thuật AI nào', async () => {
    const { container } = render(<StorefrontApp />);

    await screen.findByTestId('ask-bot-P001');
    const pageText = container.textContent ?? '';

    const forbiddenStrings = [
      'Đăng nhập Nhân viên',
      'Song song',
      'QA Tools',
      'API: MOCK',
      'fastText',
      'ZERO HALLUCINATION',
      'ATOMIC CLAIM 409',
      'Engine Ready',
      'AI Live Preview'
    ];

    for (const forbidden of forbiddenStrings) {
      expect(pageText).not.toContain(forbidden);
    }

    expect(screen.queryByTestId('qa-drawer-toggle')).toBeNull();
    expect(screen.getByText('ATELIER 4')).toBeInTheDocument();
  });

  it('AdminApp (/admin4) hiển thị cổng quản trị + QA Tools và không có chế độ Song song', () => {
    const { container } = render(<AdminApp />);
    const pageText = container.textContent ?? '';

    expect(pageText).toContain('Admin Portal');
    expect(pageText).not.toContain('Song song');
    expect(pageText).not.toContain('Cửa hàng + AI');

    const qaBtn = screen.getByTestId('qa-drawer-toggle');
    fireEvent.click(qaBtn);
    expect(screen.getByTestId('qa-simulator-drawer')).toBeInTheDocument();
  });

  it('Cross-tab Mock sync lưu và nạp lại faultConfig từ localStorage', async () => {
    updateFaultConfig({ simulateMlOutage: true, artificialLatencyMs: 120 });

    const raw = window.localStorage.getItem('ai_team4_mock_db_v2');
    expect(raw).not.toBeNull();

    // Giả lập tab khác đọc lại snapshot từ localStorage
    expect(hydrateMockStateFromStorage()).toBe(true);
    await waitFor(() => {
      expect(getFaultConfig().simulateMlOutage).toBe(true);
      expect(getFaultConfig().artificialLatencyMs).toBe(120);
    });
  });
});
