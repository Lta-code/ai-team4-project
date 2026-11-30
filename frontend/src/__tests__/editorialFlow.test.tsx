import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import App from '../App';
import { resetAllMockData, updateFaultConfig } from '../services/mockBackendService';

describe('Lockstep 3-Stage Morphing Dock (GiaoDien 1.1.2)', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('FIX-01..03: chào BOT mặc định vẫn chỉ mở Stage 2; click-outside thu Stage 1; gửi tin mở Stage 3; + Hội thoại mới về Stage 2', async () => {
    render(<App />);

    const dock = screen.getByLabelText('Hộp thoại Chat Khách hàng');
    const glassPanel = screen.getByTestId('fin-glass-panel');
    const suggestions = screen.getByTestId('floating-suggestion-pills');

    // Stage 1: collapsed
    expect(dock).toHaveAttribute('data-stage', 'collapsed');
    expect(glassPanel).toHaveAttribute('aria-hidden', 'true');
    expect(suggestions).toHaveAttribute('aria-hidden', 'true');

    // Wait for initial BOT welcome message (seq #1) so hasCustomerMessage is false while messages.length === 1
    const log = screen.getByTestId('chat-messages-log');
    await waitFor(() => {
      expect(log).toHaveTextContent('Trợ lý AI');
    });

    // FIX-02: Focus pill with only BOT welcome -> opens Stage 2 (suggestions), NOT Stage 3
    const pillInput = screen.getByLabelText('Nội dung tin nhắn');
    fireEvent.focus(pillInput);
    expect(dock).toHaveAttribute('data-stage', 'suggestions');
    expect(suggestions).toHaveAttribute('aria-hidden', 'false');
    expect(glassPanel).toHaveAttribute('aria-hidden', 'true');

    // Click-outside from Stage 2 -> collapses cleanly back to Stage 1
    fireEvent.mouseDown(document.body);
    expect(dock).toHaveAttribute('data-stage', 'collapsed');
    expect(suggestions).toHaveAttribute('aria-hidden', 'true');

    // Re-open Stage 2 & click a suggestion chip -> transitions to Stage 3 (expanded)
    fireEvent.focus(pillInput);
    expect(dock).toHaveAttribute('data-stage', 'suggestions');
    const shippingChip = screen.getByRole('button', {
      name: /Shop giao hàng trong mấy ngày\?/i
    });
    await waitFor(() => expect(shippingChip).not.toBeDisabled());
    fireEvent.click(shippingChip);

    await waitFor(() => {
      expect(dock).toHaveAttribute('data-stage', 'expanded');
    });
    expect(glassPanel).toHaveAttribute('aria-hidden', 'false');
    expect(suggestions).toHaveAttribute('aria-hidden', 'true');
    await waitFor(() => {
      expect(log).toHaveTextContent('Shop giao hàng trong mấy ngày?');
    });

    // Collapse back to Stage 1, then focus again -> now hasCustomerMessage === true so opens Stage 3
    fireEvent.click(screen.getByTestId('widget-collapse-btn'));
    expect(dock).toHaveAttribute('data-stage', 'collapsed');
    fireEvent.focus(screen.getByLabelText('Nội dung tin nhắn'));
    expect(dock).toHaveAttribute('data-stage', 'expanded');

    // Open session dropdown -> "+ Hội thoại mới" -> resets to Stage 2 ('suggestions')
    fireEvent.click(screen.getByTestId('session-dropdown-trigger'));
    fireEvent.click(screen.getByTestId('new-session-menu-btn'));

    await waitFor(() => {
      expect(dock).toHaveAttribute('data-stage', 'suggestions');
    });
    expect(glassPanel).toHaveAttribute('aria-hidden', 'true');
    expect(suggestions).toHaveAttribute('aria-hidden', 'false');
  });

  it('Bấm "Hỏi AI về sản phẩm này" mở thẳng Stage 3 và gửi đúng SKU/tên sản phẩm', async () => {
    render(<App />);

    const dock = screen.getByLabelText('Hộp thoại Chat Khách hàng');
    const askBtn = await screen.findByTestId('ask-bot-SP001');
    fireEvent.click(askBtn);

    await waitFor(() => {
      expect(dock).toHaveAttribute('data-stage', 'expanded');
    });
    const log = screen.getByTestId('chat-messages-log');
    await waitFor(() => {
      expect(log).toHaveTextContent('SP001');
      expect(log).toHaveTextContent('Áo Thun Cotton Basic Cổ Tròn');
    });
  });
});
