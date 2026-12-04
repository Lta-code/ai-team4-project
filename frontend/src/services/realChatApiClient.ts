import { normalizeMessageMetadata } from './structuredMessage';
import type {
  CatalogProductDto,
  ProductAttributesDto,
  ProductListQuery,
  RestGuestSessionResponse,
  RestHandoffResponse,
  RestMessagesPageResponse,
  RestSendMessageRequest,
  RestSendMessageResponse
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import type { ChatApiClient } from './chatApiClient';
import { apiFetch } from './httpClient';

function toNonNegativeNumberOrNull(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value) && value >= 0) {
    return value;
  }
  if (typeof value === 'string' && value.trim().length > 0) {
    const parsed = Number(value.trim());
    if (Number.isFinite(parsed) && parsed >= 0) {
      return parsed;
    }
  }
  return null;
}

function toStringArray(value: unknown): string[] {
  if (!Array.isArray(value)) {
    return [];
  }
  return value
    .filter((item): item is string => typeof item === 'string')
    .map((item) => item.trim())
    .filter((item) => item.length > 0);
}

function stockOrNull(value: unknown): number | null {
  const number = toNonNegativeNumberOrNull(value);
  return number !== null && Number.isInteger(number) && number <= 2147483647 ? number : null;
}

function parseAttributes(raw: unknown): ProductAttributesDto {
  if (typeof raw === 'string' && raw.trim().length > 0) {
    try {
      const parsed = JSON.parse(raw) as unknown;
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        return parsed as ProductAttributesDto;
      }
    } catch (_err) {
      return {};
    }
  }
  if (raw && typeof raw === 'object' && !Array.isArray(raw)) {
    return raw as ProductAttributesDto;
  }
  return {};
}

export function normalizeCatalogProduct(
  raw: unknown,
  fallbackIndex = 0
): CatalogProductDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const original = raw as Record<string, unknown>;
  const attributes = parseAttributes(original.attributes ?? original.attributesJson ?? original.attributes_json);
  const source = (attributes.source ?? {}) as Record<string, unknown>;
  const product = (source.product ?? {}) as Record<string, unknown>;
  const sourceVariants = Array.isArray(source.variants) ? source.variants as Record<string, unknown>[] : [];
  const inventory = attributes.inventory as { status?: string; total?: number | null; colors?: string[]; sizes?: string[];
    variants?: { color: string; size: string; stockQty: number | null }[] } | undefined;
  const isFashion = typeof original.sku === 'string' && /^FP-\d{3}$/.test(original.sku);
  const canonical = inventory?.status === 'INVALID_DATA' ? [] : inventory?.variants ?? [];
  const variants = sourceVariants.map((variant) => ({
    sku: String(variant.sku), color: String(variant.color), size: String(variant.size),
    priceVnd: Number(original.price ?? variant.price),
    stockQty: isFashion
      ? stockOrNull(canonical.find(v => v.color === String(variant.color).normalize('NFC').trim().toLocaleLowerCase('vi') && v.size === String(variant.size).trim().toUpperCase())?.stockQty)
      : stockOrNull(variant.stock_quantity),
    imageUrl: String(variant.variant_image_url || product.image_url || '')
  }));
  const obj: Record<string, unknown> = {
    ...original,
    category: original.category === 'ao_so_mi' ? 'so_mi' : original.category,
    code: product.product_id ?? original.code,
    imageUrl: original.imageUrl ?? product.image_url,
    description: isFashion && inventory ? attributes.description ?? '' : attributes.description ?? original.description ?? product.description,
    material: isFashion && inventory ? attributes.material ?? '' : attributes.material ?? original.material ?? product.material,
    style: original.style ?? product.style, genderTarget: original.genderTarget ?? product.gender_target,
    season: original.season ?? product.season, specifications: original.specifications ?? product.specifications,
    aliases: original.aliases ?? (Array.isArray(source.aliases) ? source.aliases.map((entry) => (entry as { alias: string }).alias) : []),
    variants: variants.length ? variants : original.variants,
    sizes: isFashion ? inventory?.sizes ?? [] : variants.length ? [...new Set(variants.map((variant) => variant.size))] : original.sizes,
    colors: isFashion ? inventory?.colors ?? [] : variants.length ? [...new Set(variants.map((variant) => variant.color))] : original.colors,
    stockQty: isFashion ? inventory?.status === 'INVALID_DATA' ? null : inventory?.total ?? null : original.stockQty ?? original.stock_qty
  };
  const rawSku =
    typeof obj.sku === 'string' && obj.sku.trim().length > 0
      ? obj.sku.trim()
      : typeof obj.code === 'string' && obj.code.trim().length > 0
        ? obj.code.trim()
        : '';
  const rawName = typeof obj.name === 'string' ? obj.name.trim() : '';

  if (rawSku.length === 0 && rawName.length === 0) {
    return null;
  }

  const sku = rawSku || `ITEM-${fallbackIndex + 1}`;
  const id =
    typeof obj.id === 'string' && obj.id.trim().length > 0
      ? obj.id.trim()
      : `prod_${sku.toLowerCase()}`;
  const category =
    typeof obj.category === 'string' && obj.category.trim().length > 0
      ? obj.category.trim()
      : 'khac';

  const rawAttributes = parseAttributes(
    obj.attributes ?? obj.attributesJson ?? obj.attributes_json
  );
  const sizes = toStringArray(isFashion ? obj.sizes : rawAttributes.sizes ?? obj.sizes);
  const colors = toStringArray(isFashion ? obj.colors : rawAttributes.colors ?? obj.colors);
  const material =
    typeof rawAttributes.material === 'string' && rawAttributes.material.trim().length > 0
      ? rawAttributes.material.trim()
      : typeof obj.material === 'string'
        ? obj.material.trim()
        : '';
  const description =
    typeof rawAttributes.description === 'string' &&
    rawAttributes.description.trim().length > 0
      ? rawAttributes.description.trim()
      : typeof obj.description === 'string'
        ? obj.description.trim()
        : '';

  const price = toNonNegativeNumberOrNull(obj.price ?? obj.priceVnd);
  const rawStock = stockOrNull(isFashion ? obj.stockQty : obj.stockQty ?? obj.stock_qty);
  const stockQty = rawStock !== null ? Math.floor(rawStock) : null;
  const isActive =
    typeof obj.isActive === 'boolean'
      ? obj.isActive
      : typeof obj.is_active === 'boolean'
        ? obj.is_active
        : true;

  const mergedAttributes: ProductAttributesDto = Object.assign({}, rawAttributes, {
    sizes,
    colors,
    material,
    description
  });

  return {
    id,
    sku,
    code: typeof obj.code === 'string' ? obj.code : sku,
    name: rawName || `Sản phẩm ${sku}`,
    category,
    price,
    priceVnd: price,
    stockQty,
    attributes: mergedAttributes,
    sizes,
    colors,
    material,
    isActive,
    description,
    imageUrl: typeof obj.imageUrl === 'string' ? obj.imageUrl : undefined,
    variants: Array.isArray(obj.variants) ? (obj.variants as CatalogProductDto['variants']) : undefined,
    aliases: Array.isArray(obj.aliases) ? (obj.aliases as string[]) : undefined,
    style: typeof obj.style === 'string' ? obj.style : undefined,
    genderTarget: typeof obj.genderTarget === 'string' ? obj.genderTarget : undefined,
    season: typeof obj.season === 'string' ? obj.season : undefined,
    specifications:
      obj.specifications && typeof obj.specifications === 'object'
        ? (obj.specifications as CatalogProductDto['specifications'])
        : undefined
  };
}

function extractProductListPayload(raw: unknown): unknown[] {
  if (Array.isArray(raw)) {
    return raw;
  }
  if (raw && typeof raw === 'object') {
    const container = raw as Record<string, unknown>;
    const candidates = [
      container.items,
      container.content,
      container.products,
      container.data
    ];
    for (const candidate of candidates) {
      if (Array.isArray(candidate)) {
        return candidate;
      }
    }
  }
  return [];
}

export function createRealChatApiClient(): ChatApiClient {
  return {
    mode: 'real',

    async createGuestSession(): Promise<RestGuestSessionResponse> {
      const raw = await apiFetch<Partial<RestGuestSessionResponse>>(
        '/api/v1/guest-sessions',
        { method: 'POST' }
      );
      if (
        !raw ||
        typeof raw.sessionToken !== 'string' ||
        typeof raw.conversationId !== 'string'
      ) {
        throw new ApiException(503, {
          code: 'ML_UNAVAILABLE',
          message: 'Phản hồi khởi tạo phiên từ máy chủ không đúng định dạng.',
          requestId: `req_fe_${Date.now()}`
        });
      }
      return {
        sessionId: raw.sessionId,
        sessionToken: raw.sessionToken,
        conversationId: raw.conversationId,
        status: raw.status || 'BOT_ACTIVE',
        expiresAt: raw.expiresAt
      };
    },

    async getMessages(
      conversationId: string,
      token: string,
      afterSeq: number,
      limit = 50
    ): Promise<RestMessagesPageResponse> {
      const encodedId = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestMessagesPageResponse>>(
        `/api/v1/conversations/${encodedId}/messages?afterSeq=${afterSeq}&pageSize=${limit}`,
        {
          method: 'GET',
          guestToken: token
        }
      );
      const messages = Array.isArray(raw?.messages)
        ? raw.messages.map((message) => normalizeMessageMetadata({ ...message, sequenceNo: Number(message.sequenceNo) })) : [];
      const maxSeq = messages.reduce(
        (acc, item) => (item.sequenceNo > acc ? item.sequenceNo : acc),
        afterSeq
      );
      return {
        conversationId: raw?.conversationId || conversationId,
        status: raw?.status,
        messages,
        nextSeq: Number.isSafeInteger(Number(raw?.nextSeq)) ? Number(raw?.nextSeq) : maxSeq,
        hasMore: Boolean(raw?.hasMore)
      };
    },

    async sendMessage(
      conversationId: string,
      token: string,
      payload: RestSendMessageRequest
    ): Promise<RestSendMessageResponse> {
      const encodedId = encodeURIComponent(conversationId);
      return apiFetch<RestSendMessageResponse>(
        `/api/v1/conversations/${encodedId}/messages`,
        {
          method: 'POST',
          guestToken: token,
          body: payload
        }
      );
    },

    async requestHandoff(
      conversationId: string,
      token: string,
      _reason: string
    ): Promise<RestHandoffResponse> {
      const encodedId = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestHandoffResponse>>(
        `/api/v1/conversations/${encodedId}/handoff`,
        {
          method: 'POST',
          guestToken: token,
          body: {}
        }
      );
      if (raw?.status !== 'WAITING_AGENT') {
        throw new ApiException(502, {
          code: 'VALIDATION_ERROR',
          message: 'Phản hồi yêu cầu hỗ trợ từ máy chủ không đúng định dạng.',
          requestId: `req_fe_${Date.now()}`
        });
      }
      return {
        conversationId,
        status: raw.status
      };
    },

    async getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]> {
      const searchParams = new URLSearchParams();
      if (query?.category && query.category !== 'ALL') {
        searchParams.set('category', query.category === 'so_mi' ? 'ao_so_mi' : query.category);
      }
      if (query?.search && query.search.trim().length > 0) {
        searchParams.set('q', query.search.trim());
      }
      const qs = searchParams.toString();
      const path = qs.length > 0 ? `/api/v1/products?${qs}` : '/api/v1/products';

      const raw = await apiFetch<unknown>(path, { method: 'GET' });
      const rawItems = extractProductListPayload(raw);
      const normalized: CatalogProductDto[] = [];
      for (let i = 0; i < rawItems.length; i += 1) {
        const item = normalizeCatalogProduct(rawItems[i], i);
        if (item) {
          normalized.push(item);
        }
      }
      return normalized;
    }
  };
}
