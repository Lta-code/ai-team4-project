import type { BotReplyKind, RestMessageDto, SuggestedProductDto } from '../types/contracts';

const kinds: BotReplyKind[] = ['PRODUCT', 'FAQ', 'CLARIFY', 'GENERAL', 'FALLBACK'];
const object = (v: unknown): v is Record<string, unknown> => Boolean(v) && typeof v === 'object' && !Array.isArray(v);
const text = (v: unknown, max = 240): v is string => typeof v === 'string' && v.trim().length > 0 && v.length <= max;
const quantity = (v: unknown): v is number => typeof v === 'number' && Number.isSafeInteger(v) && v >= 0 && v <= 2147483647;
const price = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 9999999999.99;
function strings(v: unknown): string[] {
  if (v === undefined || v === null) return [];
  if (!Array.isArray(v) || v.length > 32 || v.some(x => !text(x, 80))) throw new Error('Invalid options');
  return [...new Set(v as string[])];
}
function card(raw: unknown, strict: boolean): SuggestedProductDto {
  if (!object(raw)) throw new Error('Invalid product');
  if (strict && (!text(raw.id,80) || !text(raw.sku,80) || !/^FP-\d{3}$/.test(raw.sku) || !text(raw.name))) throw new Error('Invalid identity');
  const value: SuggestedProductDto = {
    id: text(raw.id,80) ? raw.id : undefined, sku: text(raw.sku,80) ? raw.sku : undefined,
    code: text(raw.code,80) ? raw.code : undefined, name: text(raw.name) ? raw.name : undefined,
    category: text(raw.category,120) ? raw.category : undefined,
    price: price(raw.price ?? raw.priceVnd) ? (raw.price ?? raw.priceVnd) as number : null,
    stockQty: quantity(raw.stockQty) ? raw.stockQty : null,
    colors: strings(object(raw.attributes) ? raw.attributes.colors ?? raw.colors : raw.colors),
    sizes: strings(object(raw.attributes) ? raw.attributes.sizes ?? raw.sizes : raw.sizes),
    isActive: typeof raw.isActive === 'boolean' ? raw.isActive : undefined
  };
  if (raw.matchedVariant != null) {
    const pair = raw.matchedVariant;
    if (!object(pair) || !text(pair.color,80) || !text(pair.size,80) || !quantity(pair.stockQty)
      || !value.colors?.includes(pair.color) || !value.sizes?.includes(pair.size)
      || value.stockQty != null && pair.stockQty > value.stockQty) throw new Error('Invalid pair');
    value.matchedVariant = { color: pair.color, size: pair.size, stockQty: pair.stockQty };
  }
  return value;
}

/** Real REST uses versioned snapshots only. Legacy preserves existing Mock/test contracts. */
export function normalizeMessageMetadata<T extends RestMessageDto>(message: T, legacy = false): T {
  const { suggestedProducts, quickReplies, quickReplyActions, replyKind, metadataVersion, resultInfo, ...plain } = message;
  const fallback = plain as T;
  if (message.senderType !== 'BOT') return fallback;
  if (metadataVersion == null && !legacy) return fallback;
  try {
    if (metadataVersion != null && metadataVersion !== 1) throw new Error('Unsupported metadata');
    if (replyKind !== undefined && !kinds.includes(replyKind)) throw new Error('Invalid kind');
    if (suggestedProducts !== undefined && !Array.isArray(suggestedProducts)) throw new Error('Invalid products');
    if ((suggestedProducts?.length ?? 0) > 3 && metadataVersion != null) throw new Error('Invalid display limit');
    const products = (suggestedProducts ?? []).slice(0, 3).map(p => card(p, metadataVersion === 1));
    if (new Set(products.map(p => p.id ?? p.sku)).size !== products.length) throw new Error('Duplicate products');
    if (quickReplies !== undefined && (!Array.isArray(quickReplies) || quickReplies.some(q => !text(q,1000)))) throw new Error('Invalid legacy actions');
    if (quickReplyActions !== undefined && (!Array.isArray(quickReplyActions) || quickReplyActions.length > 3
      || quickReplyActions.some(q => !object(q) || !text(q.label,80) || !text(q.message,1000)))) throw new Error('Invalid actions');
    if (resultInfo != null && (!object(resultInfo) || resultInfo.displayedCount !== products.length
      || typeof resultInfo.hasMore !== 'boolean' || resultInfo.matchedCount !== null
      && (!quantity(resultInfo.matchedCount) || resultInfo.matchedCount < products.length))) throw new Error('Invalid result info');
    return { ...plain, metadataVersion, replyKind, suggestedProducts: products, quickReplies: [...new Set(quickReplies ?? [])].slice(0,3),
      quickReplyActions: quickReplyActions?.map(q => ({ label: q.label, message: q.message })), resultInfo } as T;
  } catch {
    console.warn('Bỏ qua metadata hội thoại không hợp lệ; giữ nguyên nội dung văn bản.');
    return fallback;
  }
}
