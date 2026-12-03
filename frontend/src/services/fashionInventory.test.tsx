import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { normalizeCatalogProduct } from './realChatApiClient';
import { ProductDetailModal } from '../components/storefront/ProductDetailModal';
import { productAiPrompt } from './productAiPrompt';

function raw(stock: number | null, status = 'KNOWN_POSITIVE') {
  return {id:'database-id',sku:'FP-001',name:'Mẫu thử',price:'249000',stock_qty:999,
    attributes:{sizes:['XL'],colors:['sai'], inventory:{status,total:stock,colors:['đen'],sizes:['M'],
      variants:[{color:'đen',size:'M',stockQty:stock}]},
      source:{product:{product_id:'P001'},variants:[{sku:'P001-D-M',color:'Đen',size:'M',stock_quantity:999}]}}};
}
describe('FP.2 canonical inventory projection', () => {
  it.each([0,17,null])('uses only authoritative stock=%s, never source or row aggregate', stock => {
    const p=normalizeCatalogProduct(raw(stock))!;
    expect(p.stockQty).toBe(stock);expect(p.variants![0].stockQty).toBe(stock);
    expect(p.colors).toEqual(['đen']);expect(p.sizes).toEqual(['M']);expect(p.code).toBe('P001');
  });
  it('does not turn missing canonical inventory into source quantity or zero', () => {
    const data=raw(17); delete (data.attributes as {inventory?:unknown}).inventory;
    const p=normalizeCatalogProduct(data)!;
    expect(p.stockQty).toBeNull();expect(p.variants![0].stockQty).toBeNull();
    expect(productAiPrompt(p,p.variants![0])).toContain('có những size gì');
  });
  it('discloses unknown stock and prevents a checkout that asserts availability', () => {
    const p=normalizeCatalogProduct(raw(null,'UNKNOWN'))!;
    render(<ProductDetailModal product={p} onClose={vi.fn()} onAskBot={vi.fn()} onAddToCart={vi.fn()} onBuyNow={vi.fn()} />);
    expect(screen.getByTestId('variant-stock-badge')).toHaveTextContent('Chưa xác định tồn kho');
    expect(screen.getByTestId('add-to-cart-btn')).toBeDisabled();expect(screen.getByTestId('buy-now-btn')).toBeDisabled();
  });
  it('invalid projection never surfaces a positive number', () => {
    const p=normalizeCatalogProduct(raw(17,'INVALID_DATA'))!;
    expect(p.stockQty).toBeNull();expect(p.variants![0].stockQty).toBeNull();
  });
});
