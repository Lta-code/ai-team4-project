import { useState } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ProductCatalog } from './ProductCatalog';
import { ChatWidget, type PendingChatPrompt } from '../ChatWidget';
import {
  createChatApiClient,
  type ChatApiClient
} from '../../services/chatApiClient';
import {
  resetAllMockData,
  updateFaultConfig
} from '../../services/mockBackendService';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../../services/stompClient';
import {
  ApiException,
  type CatalogProductDto,
  type MockNetworkFaultConfig
} from '../../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function noopStompConnect(opts: StompSubscribeOptions): StompConnectionHandle {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

const SAMPLE_PRODUCT: CatalogProductDto = {
  id: 'prod_01',
  sku: 'SP001',
  code: 'SP001',
  name: 'Áo Thun Cotton Basic Cổ Tròn',
  category: 'ao_thun',
  price: 199000,
  priceVnd: 199000,
  stockQty: 24,
  attributes: {
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'xám'],
    material: '100% Cotton Compact 220gsm',
    description: 'Form regular dễ phối đồ.'
  },
  sizes: ['S', 'M', 'L', 'XL'],
  colors: ['đen', 'trắng', 'xám'],
  material: '100% Cotton Compact 220gsm',
  isActive: true,
  description: 'Form regular dễ phối đồ.'
};

function createFakeCatalogClient(
  overrides: Partial<ChatApiClient> = {}
): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_cat_1',
      conversationId: 'conv_cat_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_cat_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'msg_cust_1',
      conversationId: 'conv_cat_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Hỏi thông tin chi tiết sản phẩm SP001 (Áo Thun Cotton Basic Cổ Tròn)',
      createdAt: '2026-11-08T10:00:00.000Z',
      immediateReply: {
        messageId: 'msg_bot_1',
        conversationId: 'conv_cat_1',
        sequenceNo: 2,
        senderType: 'BOT',
        content:
          'Thông tin chi tiết [SP001] Áo Thun Cotton Basic Cổ Tròn: Giá 199.000đ, tồn kho 24.',
        createdAt: '2026-11-08T10:00:01.000Z',
        suggestedProducts: [SAMPLE_PRODUCT],
        quickReplies: []
      }
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_cat_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([SAMPLE_PRODUCT])
  };
  return Object.assign({}, base, overrides);
}

describe('ProductCatalog & luồng Storefront -> ChatWidget (Tuần 3)', () => {
  beforeEach(() => {
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('hiển thị đúng 24 sản phẩm demo từ seed trong catalog-grid với data-testid product-card-{sku}', async () => {
    const mockClient = createChatApiClient('mock');
    render(<ProductCatalog onAskProduct={vi.fn()} apiClient={mockClient} />);

    const grid = await screen.findByTestId('catalog-grid');
    const cards = grid.querySelectorAll('[data-testid^="product-card-"]');
    expect(cards).toHaveLength(24);
    expect(screen.getByTestId('catalog-count')).toHaveTextContent('24/24');
    expect(screen.getByTestId('product-card-SP001')).toBeInTheDocument();
    expect(screen.getByTestId('product-card-SP012')).toBeInTheDocument();
    expect(screen.getByTestId('product-card-SP024')).toBeInTheDocument();
  });

  it('lọc sản phẩm theo danh mục và tìm kiếm theo SKU hoặc từ khóa', async () => {
    const mockClient = createChatApiClient('mock');
    render(<ProductCatalog onAskProduct={vi.fn()} apiClient={mockClient} />);

    await screen.findByTestId('catalog-grid');

    fireEvent.click(screen.getByTestId('catalog-filter-ao_khoac'));
    expect(screen.getByTestId('catalog-count')).toHaveTextContent('4/24');
    expect(screen.getByTestId('product-card-SP008')).toBeInTheDocument();
    expect(screen.queryByTestId('product-card-SP001')).not.toBeInTheDocument();

    fireEvent.click(screen.getByTestId('catalog-filter-ALL'));
    const searchInput = screen.getByTestId('catalog-search-input');
    fireEvent.change(searchInput, { target: { value: 'SP020' } });

    expect(screen.getByTestId('catalog-count')).toHaveTextContent('1/24');
    expect(screen.getByTestId('product-card-SP020')).toBeInTheDocument();
    expect(screen.getByTestId('product-card-SP020')).toHaveTextContent('Hết hàng');

    fireEvent.change(searchInput, { target: { value: 'khong_co_san_pham_nay' } });
    expect(screen.getByTestId('catalog-empty')).toBeInTheDocument();
  });

  it('bấm nút "Hỏi Bot về sản phẩm này" truyền đúng sản phẩm kèm SKU ra callback', async () => {
    const mockClient = createChatApiClient('mock');
    const onAskProduct = vi.fn();
    render(<ProductCatalog onAskProduct={onAskProduct} apiClient={mockClient} />);

    const askBtn = await screen.findByTestId('ask-bot-SP006');
    fireEvent.click(askBtn);

    expect(onAskProduct).toHaveBeenCalledTimes(1);
    expect(onAskProduct).toHaveBeenCalledWith(
      expect.objectContaining({
        sku: 'SP006',
        price: 449000,
        isActive: true
      })
    );
  });

  it('luồng bấm "Hỏi Bot về sản phẩm này" gửi câu hỏi kèm SKU vào ChatWidget và hiển thị phản hồi Bot', async () => {
    const fakeClient = createFakeCatalogClient();

    function StorefrontChatHarness() {
      const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
      return (
        <div>
          <ProductCatalog
            apiClient={fakeClient}
            onAskProduct={(product) => {
              setPendingPrompt({
                id: 1,
                text: `Hỏi thông tin chi tiết sản phẩm ${product.sku} (${product.name})`
              });
            }}
          />
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={fakeClient}
            stompConnect={noopStompConnect}
            pendingPrompt={pendingPrompt}
            onPendingPromptConsumed={() => setPendingPrompt(null)}
          />
        </div>
      );
    }

    render(<StorefrontChatHarness />);

    const askBtn = await screen.findByTestId('ask-bot-SP001');
    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.click(askBtn);

    await waitFor(() => {
      expect(fakeClient.sendMessage).toHaveBeenCalledTimes(1);
    });
    const sentPayload = (fakeClient.sendMessage as ReturnType<typeof vi.fn>).mock
      .calls[0][2] as { content: string };
    expect(sentPayload.content).toContain('SP001');

    const suggestedCard = await screen.findByTestId('suggested-product-SP001');
    expect(suggestedCard).toBeInTheDocument();
    expect(suggestedCard).toHaveTextContent(/199[.,]000đ/);
  });

  it('hiển thị thông báo lỗi an toàn khi getProducts thất bại và cho phép bấm Thử lại', async () => {
    const getProducts = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(503, {
          code: 'ML_UNAVAILABLE',
          message: 'Không thể kết nối API sản phẩm.',
          requestId: 'req_prod_503'
        })
      )
      .mockResolvedValueOnce([SAMPLE_PRODUCT]);
    const fakeClient = createFakeCatalogClient({ getProducts });

    render(<ProductCatalog onAskProduct={vi.fn()} apiClient={fakeClient} />);

    expect(await screen.findByTestId('catalog-error')).toHaveTextContent(
      'Không thể kết nối API sản phẩm.'
    );

    fireEvent.click(screen.getByRole('button', { name: /Thử lại/i }));

    expect(await screen.findByTestId('product-card-SP001')).toBeInTheDocument();
    expect(getProducts).toHaveBeenCalledTimes(2);
  });
});
