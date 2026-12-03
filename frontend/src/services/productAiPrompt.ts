import type { CatalogProductDto, ProductVariantDto } from '../types/contracts';

/** AI uses canonical SKU; legacy product.code remains the checkout identifier. */
export function productAiPrompt(product: CatalogProductDto, selected?: ProductVariantDto): string {
  const variant = selected && product.variants?.find(v =>
    v.sku === selected.sku && v.color === selected.color && v.size === selected.size
    && product.colors.some(color => color.toLocaleLowerCase('vi') === v.color.toLocaleLowerCase('vi'))
    && product.sizes.includes(v.size));
  if (variant) {
    return `${product.sku} màu ${variant.color.toLocaleLowerCase('vi')} size ${variant.size} còn bao nhiêu?`;
  }
  return `Cho mình hỏi ${product.name} (${product.sku}) có những size gì, màu gì và còn hàng không?`;
}
