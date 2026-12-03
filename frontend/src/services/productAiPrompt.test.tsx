import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import oracle from '../../../backend/src/test/resources/fp12-oracle.json';
import type { CatalogProductDto } from '../types/contracts';
import { normalizeCatalogProduct } from './realChatApiClient';
import { StorefrontApp } from '../apps/StorefrontApp';
import { ProductDetailModal } from '../components/storefront/ProductDetailModal';

let selected: CatalogProductDto;
vi.mock('../customer/CustomerAuth', () => ({ useCustomerAuth: () => ({ready: true, chatEpoch: 0}), CustomerAccountMenu: () => null }));
vi.mock('../components/ChatWidget', () => ({ ChatWidget: ({pendingPrompt}: {pendingPrompt: {text: string} | null}) => <output data-testid="prompt">{pendingPrompt?.text}</output> }));
vi.mock('../components/storefront/ProductCatalog', () => ({ ProductCatalog: ({onAskProduct}: {onAskProduct: (p: CatalogProductDto) => void}) => <button onClick={() => onAskProduct(selected)}>Ask card</button> }));
vi.mock('../components/storefront/CartCheckoutDrawer', () => ({CartCheckoutDrawer: () => null}));
vi.mock('../components/storefront/OrderTrackerModal', () => ({OrderTrackerModal: () => null}));

const products = oracle.map(p => normalizeCatalogProduct({ ...p, attributes: {source:p.source, inventory:{
  total:p.fashion.variants.reduce((n,v) => n+v.stock_qty,0),colors:p.fashion.colors,sizes:p.fashion.sizes.map(s=>s.code),
  variants:p.fashion.variants.map(v=>({...v,stockQty:v.stock_qty}))}} })!);
afterEach(cleanup);

describe('FP.1 product identity (frozen PostgreSQL oracle)', () => {
  it.each(products)('card uses canonical SKU $sku and preserves checkout legacy code', p => {
    selected = p;
    render(<StorefrontApp />);
    fireEvent.click(screen.getByText('Ask card'));
    expect(screen.getByTestId('prompt').textContent).toBe(`Cho mình hỏi ${p.name} (${p.sku}) có những size gì, màu gì và còn hàng không?`);
    expect(p.code).toMatch(/^P\d{3}$/);
    expect(p.id).not.toBe(p.code);
  });
  it.each(products)('modal forwards the exact selected variant of $sku', p => {
    const ask = vi.fn();
    render(<ProductDetailModal product={p} onAskBot={ask} onClose={vi.fn()} onAddToCart={vi.fn()} onBuyNow={vi.fn()} />);
    const chosen = p.variants!.find(v => v.stockQty !== null && v.stockQty > 0) ?? p.variants![0];
    fireEvent.click(screen.getByText('Hỏi AI thêm về mẫu này'));
    expect(ask).toHaveBeenCalledWith(p, chosen);
  });
  it('passes a newly selected pair and retains legacy cart identity', () => {
    const p = products[3], ask = vi.fn(), cart = vi.fn();
    render(<ProductDetailModal product={p} onAskBot={ask} onClose={vi.fn()} onAddToCart={cart} onBuyNow={vi.fn()} />);
    const last = p.variants![p.variants!.length-1];
    fireEvent.click(screen.getByTestId(`variant-color-${last.color}`));
    fireEvent.click(screen.getByTestId(`variant-size-${last.size}`));
    fireEvent.click(screen.getByTestId('add-to-cart-btn'));
    expect(cart).toHaveBeenCalledWith(expect.objectContaining({productCode:p.code,variantSku:last.sku,color:last.color,size:last.size}));
    fireEvent.click(screen.getByText('Hỏi AI thêm về mẫu này'));
    expect(ask).toHaveBeenCalledWith(p,last);
  });
  it('does not pass a synthetic fallback variant to AI', () => {
    const p = {...products[0], variants:[]}, ask = vi.fn();
    render(<ProductDetailModal product={p} onAskBot={ask} onClose={vi.fn()} onAddToCart={vi.fn()} onBuyNow={vi.fn()} />);
    fireEvent.click(screen.getByText('Hỏi AI thêm về mẫu này'));
    expect(ask).toHaveBeenCalledWith(p,undefined);
  });
});
