import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import dataset from '../../../backend/scripts/seed/fashion/fashion-demo-v1.0.0.json';
import oracle from '../../../backend/src/test/resources/fp12-oracle.json';
import { StorefrontApp } from '../apps/StorefrontApp';
import { createRealChatApiClient } from '../services/realChatApiClient';
import { orderApiClient } from '../services/orderApiClient';
import { createStaffApiClient } from '../services/staffApiClient';
import { resetAllMockData, updateFaultConfig } from '../services/mockBackendService';
import type { StaffAuthSession } from '../types/contracts';

vi.mock('../components/ChatWidget', () => ({ ChatWidget: () => null }));
vi.mock('../services/chatApiClient', async (importOriginal) => {
  const original = await importOriginal<typeof import('../services/chatApiClient')>();
  const real = await import('../services/realChatApiClient');
  return { ...original, chatApiClient: real.createRealChatApiClient() };
});

const categories: Record<string, string> = {
  'Áo thun': 'ao_thun', 'Áo sơ mi': 'ao_so_mi', 'Áo polo': 'ao_polo', 'Áo khoác': 'ao_khoac',
  'Quần jeans': 'quan_jeans', 'Quần kaki': 'quan_kaki', 'Quần short': 'quan_short', 'Váy': 'vay',
  'Đồ thể thao': 'do_the_thao', 'Hoodie': 'hoodie'
};
const rows = dataset.source.products.map((product) => ({
  id: `database-${product.product_id}`, sku: `FP-${product.product_id.slice(1)}`,
  name: product.product_name, category: categories[product.category],
  price: String(dataset.source.variants.find((variant) => variant.product_id === product.product_id)!.price),
  stockQty: null, isActive: true,
  attributes: { material:product.material,description:product.description,inventory: {
    total: oracle.find(p=>p.legacy===product.product_id)!.fashion.variants.reduce((n,v)=>n+v.stock_qty,0),
    colors: oracle.find(p=>p.legacy===product.product_id)!.fashion.colors,
    sizes: oracle.find(p=>p.legacy===product.product_id)!.fashion.sizes.map(s=>s.code),
    variants: oracle.find(p=>p.legacy===product.product_id)!.fashion.variants.map(v=>({...v,stockQty:v.stock_qty}))
  }, source: { product, variants: dataset.source.variants.filter((variant) => variant.product_id === product.product_id),
    aliases: dataset.source.aliases.filter((alias) => alias.product_id === product.product_id) } }
}));
const response = (body: unknown) => ({ ok: true, status: 200, text: async () => JSON.stringify(body) });
const fetchMock = vi.fn();

describe('Fashion PostgreSQL catalog to demo checkout', () => {
  beforeEach(() => {
    vi.stubEnv('VITE_API_MODE', 'real');
    const storage = new Map<string, string>();
    Object.defineProperty(window, 'localStorage', { configurable: true, value: {
      getItem: (key: string) => storage.get(key) ?? null, setItem: (key: string, value: string) => storage.set(key, value),
      removeItem: (key: string) => storage.delete(key), clear: () => storage.clear()
    } });
    resetAllMockData(); updateFaultConfig({ artificialLatencyMs: 0 });
    fetchMock.mockReset().mockResolvedValue(response({ products: rows }));
    vi.stubGlobal('fetch', fetchMock);
  });
  afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals(); });

  it('maps all 30 products / 180 variants / 60 aliases without treating NULL aggregate stock as sold out', async () => {
    const products = await createRealChatApiClient().getProducts();
    expect(products).toHaveLength(30);
    expect(products.flatMap((product) => product.variants ?? [])).toHaveLength(180);
    expect(products.flatMap((product) => product.aliases ?? [])).toHaveLength(60);
    expect(products[0]).toMatchObject({ id: rows[0].id, code: 'P001', name: rows[0].name,
      imageUrl: dataset.source.products[0].image_url, material: dataset.source.products[0].material });
    expect(products[0].stockQty).toBeGreaterThan(0);
    expect(products.find((product) => product.code === 'P004')?.category).toBe('so_mi');
  });

  it('filters/searches real fashion rows and supports add-to-cart plus buy-now with available variants', async () => {
    render(<StorefrontApp />);
    expect(await screen.findByTestId('product-card-FP-001')).toBeInTheDocument();
    expect(screen.getByTestId('catalog-count')).toHaveTextContent('30/30');
    fireEvent.click(screen.getByTestId('catalog-filter-so_mi'));
    expect(screen.getAllByTestId(/^product-card-/)).toHaveLength(3);
    fireEvent.click(screen.getByTestId('catalog-filter-ALL'));
    fireEvent.change(screen.getByTestId('catalog-search-input'), { target: { value: dataset.source.aliases[0].alias } });
    expect(screen.getByTestId('product-card-FP-001')).toBeInTheDocument();
    fireEvent.click(screen.getByTestId('select-product-FP-001'));
    expect(screen.getByTestId('variant-stock-badge')).not.toHaveTextContent('Hết hàng');
    fireEvent.click(screen.getByTestId('add-to-cart-btn'));
    expect(screen.getByTestId('cart-badge-count')).toHaveTextContent('1');
    // Add-to-cart closes the detail; opening it again exercises Buy Now independently.
    if (!screen.queryByTestId('buy-now-btn')) fireEvent.click(screen.getByTestId('select-product-FP-001'));
    fireEvent.click(screen.getByTestId('buy-now-btn'));
    expect(screen.getByTestId('cart-checkout-drawer')).toBeInTheDocument();
    fireEvent.change(screen.getByTestId('checkout-name-input'), { target: { value: 'Demo Customer' } });
    fireEvent.change(screen.getByTestId('checkout-phone-input'), { target: { value: '0901234567' } });
    fireEvent.change(screen.getByTestId('checkout-address-input'), { target: { value: 'Demo Hanoi' } });
    fireEvent.click(screen.getByTestId('checkout-submit-btn'));
    const code = await screen.findByTestId('created-order-code');
    const order = await orderApiClient.getOrderByCode(code.textContent!);
    expect(order?.status).toBe('PENDING');
    expect(order?.items[0]).toMatchObject({ productId: rows[0].id, productName: rows[0].name });
    expect(order?.items[0].unitPriceVnd).toBe(Number(rows[0].price));
  });

  it('sends only supported Admin Product/FAQ fields and preserves the fashion SKU on edit', async () => {
    const session: StaffAuthSession = { token: 'admin-token', user: { id: 'admin-id', role: 'ADMIN', email: 'admin@example.test', fullName: 'Admin' } };
    const client = createStaffApiClient('real');
    fetchMock.mockResolvedValueOnce(response(rows[3]));
    await client.saveProduct(session, { id: rows[3].id, code: 'P004', name: 'Updated shirt', category: 'so_mi', priceVnd: 299000,
      stockQty: 10, isActive: true, sizes: ['M'], colors: ['Trắng'], material: 'Cotton', description: 'Demo shirt' });
    const body = JSON.parse(fetchMock.mock.calls[0][1].body);
    expect(body).toMatchObject({ category: 'ao_so_mi', price: '299000.00' });
    expect(body).not.toHaveProperty('sku'); expect(body).not.toHaveProperty('priceVnd'); expect(body).not.toHaveProperty('code');
    fetchMock.mockResolvedValueOnce(response({ id: 'faq-id', intentCode: 'SHIPPING_POLICY', subtopic: 'SHIPPING_FEE', question: 'Phí ship?', answerTemplate: 'Demo', isActive: true }));
    await client.saveFaq(session, { intent: 'SHIPPING_POLICY', subtopic: 'SHIPPING_FEE', title: 'Phí ship?', answerTemplate: 'Demo', keywords: ['ship'], isActive: true });
    expect(Object.keys(JSON.parse(fetchMock.mock.calls[1][1].body)).sort())
      .toEqual(['answerTemplate', 'intentCode', 'isActive', 'question', 'subtopic']);
  });
});
