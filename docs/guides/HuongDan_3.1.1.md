# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 3 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 3 (05/11–11/11/2026)** của **TV3 (Lê Trí Anh — Frontend Lead)** theo `TaiLieu/Đặc tả Bài Toán.pdf` v2.0 (Mục 1.4, 7.3, 8.1, 8.4, 9.4, 9.5, 13/W3) và `docs/HuongDan_MASTER_Plan.md`, chạy nối tiếp ngay sau khi hoàn tất `HuongDan 2.1.1.md`.
- **Triết lý thiết kế (Ponytail — Tối giản, Không phá vỡ W1/W2, Khớp hợp đồng):**
  1. **Không cài thêm thư viện ngoài**, không sửa `package.json`, `vite.config.ts`, `tsconfig.json`, `httpClient.ts`, `mockBackendService.ts`, `AdminDashboard.tsx`, `styles.css`.
  2. Mở rộng `seedData.ts` lên đúng **24 sản phẩm demo** (`SP001`–`SP024`) thuộc đủ 5 danh mục sẵn có (`ao_thun`, `so_mi`, `quan_jeans`, `ao_khoac`, `phu_kien`), bổ sung đầy đủ trường chuẩn DB/API (`sku`, `price`, `stockQty`, `attributes`, `isActive`) mà vẫn tương thích ngược 100% với `AdminDashboard.tsx` & `mockBackendService.ts`.
  3. Tách gọn `realChatApiClient.ts` (gọi REST `/api/v1/...`, gồm `GET /api/v1/products` kèm bộ chuẩn hóa `normalizeCatalogProduct`) và nối vào `chatApiClient.ts` (`VITE_API_MODE=mock|real`).
  4. Xây dựng Headless Hook `useCatalog.ts` (không JSX) + 2 component thuần hiển thị `storefront/ProductCatalog.tsx`, `storefront/ProductCard.tsx` khóa `data-testid` (`catalog-grid`, `product-card-{sku}`), hỗ trợ lọc danh mục/tìm kiếm và nút **"Hỏi Bot về sản phẩm này"** bắn thẳng câu hỏi kèm SKU vào `ChatWidget`.
  5. Hoàn thiện hiển thị phản hồi Bot trong `ChatWidget.tsx` (thẻ sản phẩm gợi ý, thẻ câu trả lời FAQ, nút quick-reply cho `CLARIFY`, hiển thị an toàn khi thiếu giá/tồn kho hoặc `503 ML_UNAVAILABLE`) + mở rộng bộ test Vitest lên **15 test cases** (`ProductCatalog.test.tsx` + `ChatWidget.test.tsx`).

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. **Điều kiện tiên quyết:** Repo đã chạy hoàn tất `HuongDan 2.1.1.md` (đã cài `vitest@2.1.8`, `jsdom@25.0.1`, `@testing-library/react@16.0.1`, `@testing-library/jest-dom@6.6.3` và có `frontend/src/services/httpClient.ts`, `frontend/src/test/setup.ts`).
2. Thực hiện tuần tự từ **Bước 1** đến **Bước 15** tại **PHẦN E** theo đúng thứ tự phụ thuộc.
3. **Chế độ ghi đè sạch 100%:** Cả file `[NEW]` ở **PHẦN C** lẫn file `[MODIFY]` ở **PHẦN D** đều được xuất **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** (không có `// ... giữ nguyên`, không dùng diff theo số dòng). Worker Model ghi đè trực tiếp toàn bộ nội dung từng file, tuyệt đối không bỏ sót dòng nào hoặc sửa tên `data-testid`.
4. Sau mỗi Checkpoint, chạy đúng lệnh PowerShell kiểm tra (`npx tsc --noEmit`, `npm test`, `npm run build`). Bước cuối bắt buộc cập nhật `AI_Usage_Log/W3_TV3_LeTriAnh_Log.md`.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & IMPORTS)

### A.1. Cây thư mục tác động (Tổng cộng 15 files: 7 `[NEW]`, 8 `[MODIFY]`)

```text
ai-team4-project/
├── README.md                                          [MODIFY] Cập nhật hướng dẫn Tuần 3 (Storefront 24 SP, GET /api/v1/products, Vitest)
├── AI_Usage_Log/
│   └── W3_TV3_LeTriAnh_Log.md                         [NEW]    Nhật ký sử dụng AI Tuần 3 chuẩn 11 cột
└── frontend/
    └── src/
        ├── main.tsx                                   [MODIFY] Import thêm ./styles/storefront.css
        ├── App.tsx                                    [MODIFY] Thêm chế độ STOREFRONT (Catalog + Widget), nối nút Hỏi Bot kèm SKU
        ├── styles/
        │   └── storefront.css                         [NEW]    CSS tách riêng cho Storefront Catalog, ProductCard, FAQ/CLARIFY/Fallback
        ├── types/
        │   └── contracts.ts                           [MODIFY] Giữ nguyên W1/W2; thêm ProductAttributesDto, CatalogProductDto, SuggestedProductDto, ProductListQuery, BotReplyKind
        ├── mocks/
        │   └── seedData.ts                            [MODIFY] Mở rộng INITIAL_PRODUCTS lên đúng 24 sản phẩm (SP001–SP024) đủ sku/price/stockQty/attributes/isActive
        ├── services/
        │   ├── realChatApiClient.ts                   [NEW]    Triển khai ChatApiClient chế độ real (gồm GET /api/v1/products + normalizeCatalogProduct)
        │   └── chatApiClient.ts                       [MODIFY] Thêm getProducts() cho mock|real, dùng createRealChatApiClient, suy luận replyKind/faqTitle/decision
        ├── hooks/
        │   └── useCatalog.ts                          [NEW]    Headless hook tải/lọc/tìm kiếm 24 sản phẩm demo qua ChatApiClient.getProducts()
        └── components/
            ├── ChatWidget.tsx                         [MODIFY] Nhận pendingPrompt từ Storefront; hoàn thiện thẻ SP an toàn, FAQ, CLARIFY quick-replies, 503 ML_UNAVAILABLE
            ├── ChatWidget.test.tsx                    [MODIFY] Giữ 6 test W2 + thêm 4 test W3 (SP thiếu dữ liệu, FAQ/CLARIFY, 503 ML_UNAVAILABLE, pendingPrompt)
            └── storefront/
                ├── ProductCard.tsx                    [NEW]    Thẻ sản phẩm (data-testid="product-card-{sku}") + nút "Hỏi Bot về sản phẩm này"
                ├── ProductCatalog.tsx                 [NEW]    Danh mục 24 SP (data-testid="catalog-grid"), lọc danh mục, tìm kiếm SKU/tên
                └── ProductCatalog.test.tsx            [NEW]    5 test Vitest cho ProductCatalog & luồng bấm hỏi sản phẩm -> ChatWidget -> Bot trả lời
```

**Các file giữ nguyên tuyệt đối (không chạm tới):** `frontend/package.json`, `frontend/tsconfig.json`, `frontend/vite.config.ts`, `frontend/index.html`, `frontend/.env.example`, `frontend/src/vite-env.d.ts`, `frontend/src/services/httpClient.ts`, `frontend/src/services/mockBackendService.ts`, `frontend/src/components/AdminDashboard.tsx`, `frontend/src/styles.css`, `frontend/src/test/setup.ts`.

### A.2. Thư viện & Điều kiện môi trường

Không cần cài đặt thêm bất kỳ package nào ở Tuần 3. Chỉ cần xác minh `node_modules` sau Tuần 2 đã có đủ `vitest@2.1.8`, `jsdom@25.0.1`, `@testing-library/react@16.0.1`, `@testing-library/jest-dom@6.6.3`:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npx tsc --noEmit
```

### A.3. Bản đồ Import/Export (Import Map)

| File nguồn | Export cung cấp (Exact) | Import từ file khác |
| :--- | :--- | :--- |
| `frontend/src/types/contracts.ts` | Giữ 100% export W1 & W2 + **Named exports mới:** `ProductAttributesDto`, `CatalogProductDto`, `SuggestedProductDto`, `ProductListQuery`, `BotReplyKind` | Không import file nội bộ |
| `frontend/src/mocks/seedData.ts` | Giữ 100% export W1: `INITIAL_PRODUCTS` (24 items), `INITIAL_FAQS`, `INITIAL_STAFF_USERS`, `createInitialConversations`, `createInitialMessages`, `createInitialHandoffEvents` | `../types/contracts`: `ConversationSummaryDto`, `FaqDto`, `HandoffEventDto`, `MessageDto`, `ProductDto`, `StaffUserDto` |
| `frontend/src/services/realChatApiClient.ts` | **Named exports:** `normalizeCatalogProduct`, `createRealChatApiClient` | `../types/contracts`: `ApiException`, `CatalogProductDto`, `ProductAttributesDto`, `ProductListQuery`, `RestGuestSessionResponse`, `RestHandoffResponse`, `RestMessagesPageResponse`, `RestSendMessageRequest`, `RestSendMessageResponse`<br>`./httpClient`: `apiFetch`<br>`./chatApiClient` (type-only): `ChatApiClient` |
| `frontend/src/services/chatApiClient.ts` | **Named exports:** `ApiMode`, `ChatRealtimeUpdate`, `ChatApiClient`, `getApiMode`, `toRestMessage`, `createChatApiClient`, `chatApiClient` | `../types/contracts`: `BotReplyKind`, `CatalogProductDto`, `ConversationState`, `MessageDto`, `PredictionDecision`, `ProductListQuery`, `RestGuestSessionResponse`, `RestHandoffResponse`, `RestMessageDto`, `RestMessagesPageResponse`, `RestSendMessageRequest`, `RestSendMessageResponse`<br>`./mockBackendService`: `createNewGuestSession`, `getMessagesAfterSeq`, `listProducts`, `requestHumanHandoff`, `sendCustomerMessage`, `subscribeRealtime`<br>`./realChatApiClient`: `createRealChatApiClient`, `normalizeCatalogProduct` |
| `frontend/src/hooks/useCatalog.ts` | **Named exports:** `CATEGORY_OPTIONS`, `getCategoryLabel`, `UseCatalogOptions`, `UseCatalogResult`, `useCatalog` | `'react'`: `{ useCallback, useEffect, useMemo, useState }`<br>`../types/contracts`: `ApiErrorResponse`, `ApiException`, `CatalogProductDto`, `ProductCategory`<br>`../services/chatApiClient`: `ChatApiClient`, `chatApiClient` |
| `frontend/src/components/storefront/ProductCard.tsx` | **Named exports:** `ProductCardProps`, `ProductCard` | `'react'`: `React`<br>`'lucide-react'`: `{ MessageSquare, ShoppingBag }`<br>`../../types/contracts`: `CatalogProductDto`<br>`../../hooks/useCatalog`: `getCategoryLabel` |
| `frontend/src/components/storefront/ProductCatalog.tsx` | **Named exports:** `ProductCatalogProps`, `ProductCatalog` | `'react'`: `React`<br>`'lucide-react'`: `{ AlertTriangle, RefreshCw, Search, Store }`<br>`../../types/contracts`: `CatalogProductDto`<br>`../../services/chatApiClient`: `ChatApiClient`<br>`../../hooks/useCatalog`: `CATEGORY_OPTIONS`, `useCatalog`<br>`./ProductCard`: `ProductCard` |
| `frontend/src/components/ChatWidget.tsx` | **Named exports:** `PendingChatPrompt`, `ChatWidgetProps`, `mergeWidgetMessages`, `ChatWidget` | `'react'`: `React`, `{ useCallback, useEffect, useRef, useState }`<br>`'lucide-react'`: `{ AlertTriangle, CheckCircle2, Clock, Copy, Headset, HelpCircle, MessageSquare, PlusCircle, RefreshCw, RotateCcw, Send, ShoppingBag, Wifi, WifiOff }`<br>`../types/contracts`: `ApiErrorResponse`, `ApiException`, `ConversationState`, `MAX_MESSAGE_LENGTH`, `MockNetworkFaultConfig`, `RestMessageDto`, `SuggestedProductDto`, `WidgetMessageItem`<br>`../services/chatApiClient`: `ChatApiClient`, `chatApiClient`<br>`../services/mockBackendService`: `generateClientMessageId` |
| `frontend/src/App.tsx` | **Default export:** `App` | `'react'`: `{ useRef, useEffect, useState }`<br>`'lucide-react'`: `{ Columns, Cpu, Gauge, LayoutDashboard, MessageSquare, RotateCcw, ShieldOff, Store, Wifi, WifiOff }`<br>`./types/contracts`: `ApiErrorResponse`, `CatalogProductDto`, `MockNetworkFaultConfig`<br>`./services/mockBackendService`: `getFaultConfig`, `resetAllMockData`, `updateFaultConfig`<br>`./services/chatApiClient`: `getApiMode`<br>`./components/ChatWidget`: `ChatWidget`, `PendingChatPrompt`<br>`./components/AdminDashboard`: `AdminDashboard`<br>`./components/storefront/ProductCatalog`: `ProductCatalog` |
| `frontend/src/main.tsx` | Entry point (không export) | `'react'`, `'react-dom/client'`, `./App`, `./styles.css`, `./styles/storefront.css` |
| `frontend/src/components/storefront/ProductCatalog.test.tsx` | Test suite Vitest (không export) | `'react'`: `{ useState }`<br>`'vitest'`: `{ beforeEach, describe, expect, it, vi }`<br>`'@testing-library/react'`: `{ fireEvent, render, screen, waitFor }`<br>`./ProductCatalog`: `ProductCatalog`<br>`../ChatWidget`: `ChatWidget`, `PendingChatPrompt`<br>`../../services/chatApiClient`: `ChatApiClient`, `createChatApiClient`<br>`../../services/mockBackendService`: `resetAllMockData`, `updateFaultConfig`<br>`../../types/contracts`: `ApiException`, `CatalogProductDto`, `MockNetworkFaultConfig` |
| `frontend/src/components/ChatWidget.test.tsx` | Test suite Vitest (không export) | `'vitest'`: `{ describe, expect, it, vi }`<br>`'@testing-library/react'`: `{ fireEvent, render, screen, waitFor }`<br>`./ChatWidget`: `ChatWidget`, `mergeWidgetMessages`<br>`../types/contracts`: `ApiException`, `MAX_MESSAGE_LENGTH`, `MockNetworkFaultConfig`, `RestSendMessageResponse`, `WidgetMessageItem`<br>`../services/chatApiClient`: `ChatApiClient` |

---

## PHẦN B: HỢP ĐỒNG DỮ LIỆU & KHUNG XƯƠNG HÀM (CONTRACTS & SKELETONS)

### B.1. Hợp đồng Dữ liệu & Khóa `data-testid` (Tuần 3)

1. **Mở rộng tương thích ngược `ProductDto` và chuẩn hóa `CatalogProductDto` / `SuggestedProductDto` (`frontend/src/types/contracts.ts`):**
   - `ProductDto` giữ nguyên toàn bộ 11 trường W1 (`id`, `code`, `name`, `category`, `priceVnd`, `sizes`, `colors`, `material`, `stockQty`, `isActive`, `description`) để `AdminDashboard.tsx` và `mockBackendService.ts` biên dịch không lỗi, đồng thời bổ sung `sku?: string`, `price?: number`, `attributes?: ProductAttributesDto`.
   - Toàn bộ 24 sản phẩm trong `seedData.ts` điền đầy đủ cả 5 trường chuẩn Mục 7.3 (`sku`, `price`, `stockQty`, `attributes`, `isActive`) lẫn trường W1 (`code`, `priceVnd`, `sizes`, `colors`, `material`, `description`).
   - `CatalogProductDto` là kiểu đầu ra duy nhất của `ChatApiClient.getProducts()`: đảm bảo luôn có `sku`, `price: number | null`, `stockQty: number | null`, `attributes: ProductAttributesDto`, `isActive: boolean` (giá/tồn kho là `null` khi Backend thật trả thiếu, tuyệt đối không bịa số theo BR-04/FR-07).
   - `SuggestedProductDto` cho phép mọi trường optional/nullable để `ChatWidget` hiển thị an toàn ngay cả khi Backend trả về thẻ sản phẩm thiếu dữ liệu.
   - `RestMessageDto` bổ sung 3 trường optional (`replyKind?: BotReplyKind`, `faqTitle?: string | null`, `decision?: PredictionDecision | null`) phục vụ hiển thị phân biệt rõ thẻ sản phẩm, FAQ và nút quick-reply `CLARIFY`.
2. **Danh sách `data-testid` khóa cứng cho kiểm thử tự động:**
   - Storefront Catalog: `catalog-grid`, `product-card-{sku}`, `ask-bot-{sku}`, `catalog-search-input`, `catalog-filter-{category}`, `catalog-count`, `catalog-loading`, `catalog-error`, `catalog-empty`.
   - Chat Widget (giữ đủ W2 + mở rộng W3): `chat-message`, `input-validation-error`, `char-counter`, `bot-suggested-products`, `suggested-product-{sku}`, `bot-faq-answer`, `bot-quick-replies`, `bot-clarify-hint`, `quick-reply-btn`, `bot-safe-fallback`, `ml-unavailable-fallback`, `btn-fallback-handoff`.

### B.2. Đặc tả chi tiết từng hàm (Function Contracts & Inline Pseudocode)

#### 1. `frontend/src/services/realChatApiClient.ts`
- `normalizeCatalogProduct(raw: unknown, fallbackIndex = 0): CatalogProductDto | null`
  - **Bước 1:** Kiểm tra `raw` là object hợp lệ; trích `sku` (ưu tiên `raw.sku`, fallback `raw.code`), `name`, `id` (fallback `prod_${sku || fallbackIndex}`). Nếu cả `sku` và `name` đều rỗng thì trả `null`.
  - **Bước 2:** Parse `attributes` từ `raw.attributes ?? raw.attributesJson ?? raw.attributes_json` (hỗ trợ cả object lẫn JSON string an toàn trong `try/catch`). Trích mảng chuỗi `sizes`, `colors` và chuỗi `material`, `description` (ưu tiên `attributes`, fallback field cấp trên).
  - **Bước 3:** Parse `price` từ `raw.price ?? raw.priceVnd`: chỉ nhận số hữu hạn `>= 0`, ngược lại trả `null` (không tự điền `0`). Tương tự cho `stockQty` từ `raw.stockQty ?? raw.stock_qty`: chỉ nhận số nguyên hữu hạn `>= 0`, ngược lại `null`.
  - **Bước 4:** Trích `isActive` từ `raw.isActive ?? raw.is_active` (mặc định `true`). Trả đối tượng `CatalogProductDto` chuẩn.
- `createRealChatApiClient(): ChatApiClient`
  - Giữ đủ 4 hàm W2 (`createGuestSession`, `getMessages`, `sendMessage`, `requestHandoff`) gọi qua `apiFetch`.
  - Bổ sung `getProducts(query?: ProductListQuery)`: xây dựng query string optional (`category`, `search`, `activeOnly`), gọi `GET /api/v1/products`, tự động bóc mảng dù Backend trả mảng trần `[...]` hay object bọc `{ items | content | products | data }`, chuẩn hóa từng phần tử qua `normalizeCatalogProduct`.

#### 2. `frontend/src/services/chatApiClient.ts`
- `toRestMessage(msg: MessageDto): RestMessageDto`
  - Giữ ánh xạ W2 (`id -> messageId`, `seq -> sequenceNo`).
  - Với tin `BOT`: tự nhận diện `replyKind` (`'FAQ'` nếu nội dung khớp `[Tiêu đề FAQ] Nội dung` và không có `suggestedProducts`; `'PRODUCT'` nếu có `suggestedProducts`; `'CLARIFY'` nếu có `quickReplies` mà không có sản phẩm) để UI hiển thị đúng định dạng.
- `createMockChatApiClient().getProducts(query?: ProductListQuery)`
  - Gọi `listProducts(Boolean(query?.activeOnly))`, chuẩn hóa qua `normalizeCatalogProduct`, sau đó áp lọc `category` (nếu khác `'ALL'`) và `search` (nếu có).

#### 3. `frontend/src/hooks/useCatalog.ts`
- `useCatalog({ apiClient = chatApiClient, syncRevision = 0 })`
  - **Bước 1:** Gọi `apiClient.getProducts()` trong `useEffect` (có cờ `cancelled` tránh cập nhật state sau unmount), đồng thời phơi bày hàm `reload()`.
  - **Bước 2:** Lưu state `products`, `selectedCategory` (`'ALL'`), `searchQuery` (`''`), `isLoading`, `error`.
  - **Bước 3:** Tính `filteredProducts` bằng `useMemo`: lọc theo `selectedCategory` và tìm kiếm không phân biệt hoa/thường trên `sku`, `name`, `material`, `colors`, `description`.

#### 4. `frontend/src/components/ChatWidget.tsx`
- Tiêu thụ `pendingPrompt?: PendingChatPrompt | null`:
  - Dùng `lastConsumedPromptIdRef` chặn gửi trùng trong React StrictMode; đợi phiên sẵn sàng (`!isLoadingSession && conversationId && sessionToken && !sessionExpired`), tự gọi `dispatchSend(pendingPrompt.text)` đúng 1 lần và báo ngược `onPendingPromptConsumed(pendingPrompt.id)`.
- Hiển thị phản hồi Bot an toàn:
  - **FAQ:** nhận diện qua `msg.faqTitle` / `msg.replyKind === 'FAQ'` / mẫu `[Tiêu đề] Nội dung`, hiển thị khối `data-testid="bot-faq-answer"` có huy hiệu `Chính sách / FAQ`.
  - **Thẻ sản phẩm gợi ý:** render trong `data-testid="bot-suggested-products"`; kiểm tra từng trường `price`/`stockQty`/`sizes`/`colors`; thiếu giá hiện `"Chưa có dữ liệu giá"`, thiếu tồn kho hiện `"Chưa có dữ liệu tồn kho"` (không crash, không bịa).
  - **Quick-reply `CLARIFY`:** hiển thị dòng gợi ý `data-testid="bot-clarify-hint"` khi `decision === 'CLARIFY' || replyKind === 'CLARIFY'` và các nút `data-testid="quick-reply-btn"` bấm gửi trực tiếp.
  - **Thiếu nội dung / `503 ML_UNAVAILABLE`:** tin `BOT` rỗng không kèm dữ liệu hiển thị `data-testid="bot-safe-fallback"`; khi lỗi `503 ML_UNAVAILABLE`, giữ nguyên tin nhắn khách (không mất tin), hiển thị khối `data-testid="ml-unavailable-fallback"` cùng nút `"Chuyển nhân viên hỗ trợ"` (`data-testid="btn-fallback-handoff"`) nếu phiên vẫn ở `BOT_ACTIVE`.

---

## PHẦN C: CODE ĐẦY ĐỦ 100% CHO CÁC FILE MỚI (`[NEW]`)

### C.1. Tầng Real REST Client (`frontend/src/services/realChatApiClient.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/services/realChatApiClient.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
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
  const obj = raw as Record<string, unknown>;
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
  const sizes = toStringArray(rawAttributes.sizes ?? obj.sizes);
  const colors = toStringArray(rawAttributes.colors ?? obj.colors);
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
  const rawStock = toNonNegativeNumberOrNull(obj.stockQty ?? obj.stock_qty);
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
    code: sku,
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
    description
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
        `/api/v1/conversations/${encodedId}/messages?afterSeq=${afterSeq}&limit=${limit}`,
        {
          method: 'GET',
          guestToken: token
        }
      );
      const messages = Array.isArray(raw?.messages) ? raw.messages : [];
      const maxSeq = messages.reduce(
        (acc, item) => (item.sequenceNo > acc ? item.sequenceNo : acc),
        afterSeq
      );
      return {
        conversationId: raw?.conversationId || conversationId,
        status: raw?.status,
        messages,
        nextSeq: typeof raw?.nextSeq === 'number' ? raw.nextSeq : maxSeq,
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
      reason: string
    ): Promise<RestHandoffResponse> {
      const encodedId = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestHandoffResponse>>(
        `/api/v1/conversations/${encodedId}/handoff`,
        {
          method: 'POST',
          guestToken: token,
          body: { reason }
        }
      );
      return {
        conversationId: raw?.conversationId || conversationId,
        status: raw?.status || 'WAITING_AGENT'
      };
    },

    async getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]> {
      const searchParams = new URLSearchParams();
      if (query?.category && query.category !== 'ALL') {
        searchParams.set('category', query.category);
      }
      if (query?.search && query.search.trim().length > 0) {
        searchParams.set('search', query.search.trim());
      }
      if (query?.activeOnly) {
        searchParams.set('activeOnly', 'true');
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
```

---

### C.2. Headless Hook Danh mục Sản phẩm (`frontend/src/hooks/useCatalog.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/hooks/useCatalog.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { useCallback, useEffect, useMemo, useState } from 'react';
import type {
  ApiErrorResponse,
  CatalogProductDto,
  ProductCategory
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';

export const CATEGORY_OPTIONS: readonly {
  value: ProductCategory | 'ALL';
  label: string;
}[] = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'ao_thun', label: 'Áo thun' },
  { value: 'so_mi', label: 'Sơ mi' },
  { value: 'quan_jeans', label: 'Quần jeans' },
  { value: 'ao_khoac', label: 'Áo khoác' },
  { value: 'phu_kien', label: 'Phụ kiện' }
];

const CATEGORY_LABEL_MAP: Record<string, string> = {
  ao_thun: 'Áo thun',
  so_mi: 'Sơ mi',
  quan_jeans: 'Quần jeans',
  ao_khoac: 'Áo khoác',
  phu_kien: 'Phụ kiện'
};

export function getCategoryLabel(category: string): string {
  return CATEGORY_LABEL_MAP[category] || category;
}

export interface UseCatalogOptions {
  apiClient?: ChatApiClient;
  syncRevision?: number;
}

export interface UseCatalogResult {
  products: CatalogProductDto[];
  filteredProducts: CatalogProductDto[];
  selectedCategory: ProductCategory | 'ALL';
  setSelectedCategory: (category: ProductCategory | 'ALL') => void;
  searchQuery: string;
  setSearchQuery: (query: string) => void;
  isLoading: boolean;
  error: ApiErrorResponse | null;
  reload: () => Promise<void>;
}

export function useCatalog(options: UseCatalogOptions = {}): UseCatalogResult {
  const apiClient = options.apiClient ?? chatApiClient;
  const syncRevision = options.syncRevision ?? 0;

  const [products, setProducts] = useState<CatalogProductDto[]>([]);
  const [selectedCategory, setSelectedCategory] = useState<ProductCategory | 'ALL'>('ALL');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<ApiErrorResponse | null>(null);

  const loadProducts = useCallback(async (): Promise<void> => {
    setIsLoading(true);
    setError(null);
    try {
      const list = await apiClient.getProducts();
      setProducts(list);
    } catch (err) {
      if (err instanceof ApiException) {
        setError(err.payload);
      } else {
        setError({
          code: 'ML_UNAVAILABLE',
          message: 'Không thể tải danh mục sản phẩm. Vui lòng thử lại.',
          requestId: `req_catalog_${Date.now()}`
        });
      }
    } finally {
      setIsLoading(false);
    }
  }, [apiClient]);

  useEffect(() => {
    let cancelled = false;

    const run = async (): Promise<void> => {
      setIsLoading(true);
      setError(null);
      try {
        const list = await apiClient.getProducts();
        if (!cancelled) {
          setProducts(list);
        }
      } catch (err) {
        if (!cancelled) {
          if (err instanceof ApiException) {
            setError(err.payload);
          } else {
            setError({
              code: 'ML_UNAVAILABLE',
              message: 'Không thể tải danh mục sản phẩm. Vui lòng thử lại.',
              requestId: `req_catalog_${Date.now()}`
            });
          }
        }
      } finally {
        if (!cancelled) {
          setIsLoading(false);
        }
      }
    };

    void run();

    return () => {
      cancelled = true;
    };
  }, [apiClient, syncRevision]);

  const filteredProducts = useMemo(() => {
    const keyword = searchQuery.trim().toLowerCase();
    return products.filter((item) => {
      if (selectedCategory !== 'ALL' && item.category !== selectedCategory) {
        return false;
      }
      if (keyword.length === 0) {
        return true;
      }
      const haystack = [
        item.sku,
        item.code,
        item.name,
        item.material,
        item.description,
        item.colors.join(' '),
        getCategoryLabel(item.category)
      ]
        .join(' ')
        .toLowerCase();
      return haystack.includes(keyword);
    });
  }, [products, searchQuery, selectedCategory]);

  return {
    products,
    filteredProducts,
    selectedCategory,
    setSelectedCategory,
    searchQuery,
    setSearchQuery,
    isLoading,
    error,
    reload: loadProducts
  };
}
```

---

### C.3. Component Thẻ Sản phẩm Storefront (`frontend/src/components/storefront/ProductCard.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/storefront/ProductCard.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React from 'react';
import { MessageSquare, ShoppingBag } from 'lucide-react';
import type { CatalogProductDto } from '../../types/contracts';
import { getCategoryLabel } from '../../hooks/useCatalog';

export interface ProductCardProps {
  product: CatalogProductDto;
  onAskBot: (product: CatalogProductDto) => void;
  disabled?: boolean;
}

export const ProductCard: React.FC<ProductCardProps> = ({
  product,
  onAskBot,
  disabled = false
}) => {
  const hasPrice =
    typeof product.price === 'number' &&
    Number.isFinite(product.price) &&
    product.price >= 0;
  const hasStock =
    typeof product.stockQty === 'number' &&
    Number.isFinite(product.stockQty) &&
    product.stockQty >= 0;

  const sizes =
    product.attributes.sizes && product.attributes.sizes.length > 0
      ? product.attributes.sizes
      : product.sizes;
  const colors =
    product.attributes.colors && product.attributes.colors.length > 0
      ? product.attributes.colors
      : product.colors;
  const material = product.attributes.material || product.material;

  const statusMeta = !product.isActive
    ? { label: 'Ngừng bán', className: 'pill-inactive' }
    : !hasStock
      ? { label: 'Chưa rõ tồn', className: 'pill-warning' }
      : product.stockQty === 0
        ? { label: 'Hết hàng', className: 'pill-inactive' }
        : { label: 'Còn hàng', className: 'pill-active' };

  return (
    <article
      className={`storefront-card ${!product.isActive ? 'storefront-card-inactive' : ''}`}
      data-testid={`product-card-${product.sku}`}
    >
      <div className="storefront-card-top">
        <span className="storefront-sku">
          <ShoppingBag size={13} /> {product.sku}
        </span>
        <span className={`pill ${statusMeta.className}`}>{statusMeta.label}</span>
      </div>

      <div className="storefront-cat">{getCategoryLabel(product.category)}</div>
      <h3 className="storefront-name">{product.name}</h3>

      <div className="storefront-price">
        {hasPrice
          ? `${(product.price as number).toLocaleString('vi-VN')}đ`
          : 'Chưa có dữ liệu giá'}
      </div>

      {product.description && (
        <p className="storefront-desc">{product.description}</p>
      )}

      <div className="storefront-attrs">
        <div>
          <strong>Size:</strong> {sizes.length > 0 ? sizes.join(', ') : 'Đang cập nhật'}
        </div>
        <div>
          <strong>Màu:</strong> {colors.length > 0 ? colors.join(', ') : 'Đang cập nhật'}
        </div>
        <div>
          <strong>Chất liệu:</strong> {material || 'Đang cập nhật'}
        </div>
        <div>
          <strong>Tồn kho:</strong>{' '}
          {hasStock ? `${product.stockQty} sản phẩm` : 'Chưa có dữ liệu tồn kho'}
        </div>
      </div>

      <button
        type="button"
        className="btn-ask-bot"
        data-testid={`ask-bot-${product.sku}`}
        disabled={disabled}
        onClick={() => onAskBot(product)}
      >
        <MessageSquare size={14} /> Hỏi Bot về sản phẩm này
      </button>
    </article>
  );
};
```

---

### C.4. Component Danh mục Sản phẩm Storefront (`frontend/src/components/storefront/ProductCatalog.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/storefront/ProductCatalog.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React from 'react';
import { AlertTriangle, RefreshCw, Search, Store } from 'lucide-react';
import type { CatalogProductDto } from '../../types/contracts';
import type { ChatApiClient } from '../../services/chatApiClient';
import { CATEGORY_OPTIONS, useCatalog } from '../../hooks/useCatalog';
import { ProductCard } from './ProductCard';

export interface ProductCatalogProps {
  onAskProduct: (product: CatalogProductDto) => void;
  apiClient?: ChatApiClient;
  syncRevision?: number;
}

export const ProductCatalog: React.FC<ProductCatalogProps> = ({
  onAskProduct,
  apiClient,
  syncRevision = 0
}) => {
  const {
    products,
    filteredProducts,
    selectedCategory,
    setSelectedCategory,
    searchQuery,
    setSearchQuery,
    isLoading,
    error,
    reload
  } = useCatalog({ apiClient, syncRevision });

  return (
    <section className="panel storefront-panel">
      <header className="panel-header storefront-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <Store size={18} />
            <div>
              <h2>Danh mục Sản phẩm Demo (Storefront)</h2>
              <div className="sub-meta" data-testid="catalog-count">
                Hiển thị {filteredProducts.length}/{products.length} sản phẩm
              </div>
            </div>
          </div>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={isLoading}
            onClick={() => {
              void reload();
            }}
          >
            <RefreshCw size={12} /> Tải lại
          </button>
        </div>

        <div className="storefront-toolbar">
          <label className="storefront-search">
            <Search size={14} />
            <input
              type="search"
              aria-label="Tìm kiếm sản phẩm"
              data-testid="catalog-search-input"
              placeholder="Tìm theo tên, mã SKU (VD: SP001), màu, chất liệu..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </label>

          <div className="storefront-filters">
            {CATEGORY_OPTIONS.map((opt) => (
              <button
                key={opt.value}
                type="button"
                data-testid={`catalog-filter-${opt.value}`}
                className={`filter-chip ${selectedCategory === opt.value ? 'active' : ''}`}
                onClick={() => setSelectedCategory(opt.value)}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>
      </header>

      {isLoading ? (
        <div className="empty-state" data-testid="catalog-loading">
          Đang tải danh mục sản phẩm...
        </div>
      ) : error ? (
        <div className="alert-banner alert-error" role="alert" data-testid="catalog-error">
          <AlertTriangle size={16} />
          <div className="banner-error-body">
            <div>
              <strong>[{error.code}]</strong> {error.message}
            </div>
            <button
              type="button"
              className="btn-retry-xs"
              onClick={() => {
                void reload();
              }}
            >
              Thử lại
            </button>
          </div>
        </div>
      ) : filteredProducts.length === 0 ? (
        <div className="empty-state" data-testid="catalog-empty">
          Không tìm thấy sản phẩm phù hợp với bộ lọc hiện tại.
        </div>
      ) : (
        <div className="catalog-grid" data-testid="catalog-grid">
          {filteredProducts.map((product) => (
            <ProductCard
              key={product.id}
              product={product}
              onAskBot={onAskProduct}
            />
          ))}
        </div>
      )}
    </section>
  );
};
```

---

### C.5. Stylesheet Tách riêng cho Storefront & Phản hồi Bot (`frontend/src/styles/storefront.css`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/styles/storefront.css` và copy nguyên trạng 100% khối code dưới đây.**

```css
.workspace-grid.mode-storefront {
  grid-template-columns: minmax(460px, 1.35fr) minmax(380px, 0.95fr);
}

@media (max-width: 1080px) {
  .workspace-grid.mode-storefront {
    grid-template-columns: 1fr;
  }
}

.storefront-toolbar {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.storefront-search {
  display: flex;
  align-items: center;
  gap: 6px;
  background: #ffffff;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 6px 10px;
  color: var(--muted);
}

.storefront-search input {
  flex: 1;
  border: none;
  outline: none;
  font-size: 13px;
  background: transparent;
  color: var(--text);
}

.storefront-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.catalog-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px;
  padding: 12px;
  overflow-y: auto;
  max-height: 540px;
  background: #f8fafc;
  flex: 1;
}

.storefront-card {
  background: #ffffff;
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.storefront-card-inactive {
  opacity: 0.78;
  background: #f8fafc;
}

.storefront-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
}

.storefront-sku {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 700;
  color: var(--primary);
}

.storefront-cat {
  font-size: 11px;
  color: var(--muted);
  font-weight: 600;
}

.storefront-name {
  margin: 0;
  font-size: 13px;
  line-height: 1.35;
}

.storefront-price {
  font-size: 14px;
  font-weight: 700;
  color: var(--danger);
}

.storefront-desc {
  margin: 0;
  font-size: 11px;
  color: var(--muted);
  line-height: 1.4;
}

.storefront-attrs {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 11px;
  color: var(--muted);
  padding-top: 4px;
  border-top: 1px dashed var(--border);
}

.btn-ask-bot {
  margin-top: auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 7px 10px;
  border-radius: 6px;
  border: 1px solid var(--primary);
  background: #eff6ff;
  color: var(--primary-hover);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.btn-ask-bot:hover:not(:disabled) {
  background: var(--primary);
  color: #ffffff;
}

.pill-warning {
  background: #fef3c7;
  color: #92400e;
}

.bot-faq-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  border-radius: 6px;
  background: #f0f9ff;
  border: 1px solid #bae6fd;
}

.bot-faq-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  font-weight: 700;
  color: #0369a1;
}

.quick-replies-section {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.clarify-hint {
  font-size: 11px;
  font-weight: 600;
  color: #92400e;
}

.bot-safe-fallback {
  font-size: 12px;
  color: var(--muted);
  font-style: italic;
}

.ml-fallback-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  font-size: 12px;
}

.ml-fallback-waiting {
  font-weight: 600;
  color: #92400e;
}
```

---

### C.6. Bộ Kiểm thử Vitest cho `ProductCatalog` & Luồng Hỏi Sản phẩm (`frontend/src/components/storefront/ProductCatalog.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/storefront/ProductCatalog.test.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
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
        content: 'Thông tin chi tiết [SP001] Áo Thun Cotton Basic Cổ Tròn: Giá 199.000đ, tồn kho 24.',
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
```

---

### C.7. File Nhật ký Sử dụng AI Tuần 3 (`AI_Usage_Log/W3_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `AI_Usage_Log/W3_TV3_LeTriAnh_Log.md` từ mẫu dưới đây. Sau khi hoàn tất Bước 14, cập nhật thời điểm thực thi, tên model thực thi và kết quả output thật của `tsc --noEmit`, `npm test`, `npm run build` vào dòng `AI-W3-TV3-002` (TUYỆT ĐỐI giữ nguyên mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`).**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 3 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 3 (05/11–11/11/2026) — Danh mục 24 sản phẩm demo (`GET /api/v1/products`), `useCatalog` + Storefront UI, hoàn thiện hiển thị phản hồi Bot (`PRODUCT` / `FAQ` / `CLARIFY` / `503 ML_UNAVAILABLE`) và bộ kiểm thử Vitest
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian quan sát, prompt gốc, file sinh ra, lệnh chạy) được ghi nhận trực tiếp; các cột đánh giá và kiểm chứng cá nhân giữ nhãn `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` theo Mục II `AI_Midterm_Project.pdf`.

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W3-TV3-001` | `2026-11-29 16:10–16:25 (+07:00)` | Antigravity AI Assistant | Lập Hồ sơ Thi công Kỹ thuật Tuần 3 `HuongDan 3.1.1.md` bám sát `docs/HuongDan_MASTER_Plan.md`, `HuongDan 2.1.1.md` và `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 1.4, 8.1, 9.5, W3 TV3) theo nguyên tắc `planning-and-task-breakdown` & `ponytail` | `"/agent-skills:planning-and-task-breakdown /ponytail Đọc docs/HuongDan_MASTER_Plan.md, HuongDan 2.1.1.md và TaiLieu/Đặc tả Bài Toán.pdf (Mục 1.4, 8.1, 9.5, W3 của TV3). Hãy xuất trọn vẹn file HuongDan 3.1.1.md ở thư mục gốc theo đúng bố cục 5 phần (A: File Tree & Import Map, B: Contracts & Skeletons, C: Code đầy đủ 100%, D: File cập nhật, E: Checklist PowerShell + ghi AI_Usage_Log/W3_TV3_LeTriAnh_Log.md). Phạm vi Tuần 3 (bám sát trạng thái sau khi chạy xong HuongDan 2.1.1.md): 1. Mở rộng dữ liệu seed trong frontend/src/mocks/seedData.ts lên đúng 24 sản phẩm demo (thuộc các danh mục sẵn có, đủ trường sku, price, stockQty, attributes, isActive). 2. Thêm getProducts() vào tầng chatApiClient / realChatApiClient (gọi GET /api/v1/products, hỗ trợ chuyển VITE_API_MODE=mock|real). 3. Tạo hook frontend/src/hooks/useCatalog.ts và 2 component frontend/src/components/storefront/ProductCatalog.tsx, ProductCard.tsx (hiển thị 24 sản phẩm, lọc theo danh mục/tìm kiếm, có nút 'Hỏi Bot về sản phẩm này' bắn thẳng câu hỏi kèm SKU vào ChatWidget). Giữ đủ data-testid (catalog-grid, product-card-{sku}). 4. Hoàn thiện hiển thị phản hồi Bot trong ChatWidget (thẻ sản phẩm gợi ý, câu trả lời FAQ, nút quick-reply cho CLARIFY, và hiển thị an toàn khi thiếu dữ liệu hoặc 503 ML_UNAVAILABLE). 5. Bổ sung test Vitest cho ProductCatalog và luồng bấm hỏi sản phẩm -> Bot trả lời. Ràng buộc để Worker chạy nối tiếp không lỗi: Tuyệt đối KHÔNG viết tắt // ... giữ nguyên ở bất kỳ file nào; Với các file cần sửa lại từ W2, xuất NGUYÊN NỘI DUNG FILE MỚI để Worker ghi đè sạch; Giữ code tối giản theo Ponytail; bước cuối Phần E phải chạy pass npx tsc --noEmit, npm test, npm run build."` | AI đọc đầy đủ Master Plan, `HuongDan 2.1.1.md`, `Đặc tả Bài Toán.pdf` và mã nguồn `frontend/`, thiết kế kiến trúc tối giản giữ nguyên `mockBackendService.ts`/`AdminDashboard.tsx` và xuất trọn vẹn `HuongDan 3.1.1.md` gồm 5 phần A–E (7 file `[NEW]`, 8 file `[MODIFY]` ghi đè nguyên file 100%, 15 bước checklist PowerShell). | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Rà soát HuongDan 3.1.1.md đối chiếu Mục 1.4, 8.1, 8.4, 9.5 Đặc tả Bài Toán.pdf]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu 24 sản phẩm demo, data-testid và 15 test cases Vitest]` | Đã tạo `HuongDan 3.1.1.md` sẵn sàng giao Worker Model thi công nối tiếp sau Tuần 2. |
| `AI-W3-TV3-002` | `[Worker Model điền thời điểm thực thi]` | `[Worker Model điền tên công cụ/model]` | Thực thi 15 bước trong `HuongDan 3.1.1.md` để hoàn thiện Catalog 24 sản phẩm, kết nối `GET /api/v1/products`, nâng cấp phản hồi Bot và chạy bộ test Vitest | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 3.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 15), chạy npx tsc --noEmit, npm test và npm run build, báo cáo kết quả thực tế."` | `[Worker Model điền tóm tắt file đã tạo/cập nhật và output thực tế của tsc, vitest, vite build]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự kiểm tra luồng Storefront -> Hỏi Bot kèm SKU, hiển thị FAQ/CLARIFY/thiếu dữ liệu/503 ML_UNAVAILABLE]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy npx tsc --noEmit, npm test, npm run build và test tay trên trình duyệt]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

## PHẦN D: FILE CẬP NHẬT — NGUYÊN NỘI DUNG FILE MỚI 100% (`[MODIFY]` — CLEAN OVERWRITE)

> **Lưu ý cho Worker Model:** Toàn bộ 8 file dưới đây đều là **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** (không dùng diff, không có đoạn rút gọn). Ghi đè trọn vẹn từng file để tránh lệch điểm neo so với trạng thái sau `HuongDan 2.1.1.md`.

### D.1. File `frontend/src/types/contracts.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/types/contracts.ts` bằng khối code dưới đây.**

```typescript
export type IntentLabel =
  | 'PRODUCT_SEARCH'
  | 'PRODUCT_INFO'
  | 'SHIPPING_POLICY'
  | 'RETURN_POLICY'
  | 'HUMAN_SUPPORT'
  | 'OTHER';

export type FaqSubtopic =
  | 'SHIPPING_FEE'
  | 'DELIVERY_TIME'
  | 'COD_POLICY'
  | 'RETURN_TIMEFRAME'
  | 'RETURN_CONDITION'
  | 'REFUND_METHOD'
  | 'GENERAL';

export type ConversationState =
  | 'BOT_ACTIVE'
  | 'WAITING_AGENT'
  | 'AGENT_ACTIVE'
  | 'CLOSED';

export type SenderType = 'CUSTOMER' | 'BOT' | 'STAFF' | 'SYSTEM';

export type PredictionDecision = 'AUTO_REPLY' | 'HANDOFF' | 'CLARIFY';

export type HandoffEventType = 'REQUESTED' | 'CLAIMED' | 'RETURNED' | 'CLOSED';

export type StaffRole = 'STAFF' | 'ADMIN';

export type ProductCategory =
  | 'ao_thun'
  | 'so_mi'
  | 'quan_jeans'
  | 'ao_khoac'
  | 'phu_kien';

export type ApiErrorCode =
  | 'VALIDATION_ERROR'
  | 'SESSION_EXPIRED'
  | 'FORBIDDEN'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'RATE_LIMITED'
  | 'ML_UNAVAILABLE'
  | 'WS_DISCONNECTED';

export interface ApiErrorResponse {
  code: ApiErrorCode;
  message: string;
  requestId: string;
  details?: Record<string, string | number | boolean>;
}

export class MockApiException extends Error {
  public readonly httpStatus: number;
  public readonly payload: ApiErrorResponse;

  constructor(httpStatus: number, payload: ApiErrorResponse) {
    super(payload.message);
    this.name = 'MockApiException';
    this.httpStatus = httpStatus;
    this.payload = payload;
  }
}

export interface ExtractedSlotsDto {
  category: ProductCategory | null;
  maxPriceVnd: number | null;
  size: string | null;
  color: string | null;
  productCode: string | null;
}

export interface ProductAttributesDto {
  sizes?: string[];
  colors?: string[];
  material?: string;
  description?: string;
  [key: string]: unknown;
}

export interface ProductDto {
  id: string;
  code: string;
  sku?: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  price?: number;
  sizes: string[];
  colors: string[];
  material: string;
  attributes?: ProductAttributesDto;
  stockQty: number;
  isActive: boolean;
  description: string;
}

export interface CatalogProductDto {
  id: string;
  sku: string;
  code: string;
  name: string;
  category: ProductCategory | string;
  price: number | null;
  priceVnd: number | null;
  stockQty: number | null;
  attributes: ProductAttributesDto;
  sizes: string[];
  colors: string[];
  material: string;
  isActive: boolean;
  description: string;
}

export interface SuggestedProductDto {
  id?: string;
  sku?: string;
  code?: string;
  name?: string;
  category?: ProductCategory | string;
  price?: number | null;
  priceVnd?: number | null;
  stockQty?: number | null;
  attributes?: ProductAttributesDto | null;
  sizes?: string[];
  colors?: string[];
  material?: string;
  isActive?: boolean;
  description?: string;
}

export interface ProductListQuery {
  category?: ProductCategory | 'ALL';
  search?: string;
  activeOnly?: boolean;
}

export interface FaqDto {
  id: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
  updatedAt: string;
}

export interface StaffUserDto {
  id: string;
  fullName: string;
  email: string;
  role: StaffRole;
}

export interface CustomerSessionDto {
  sessionId: string;
  sessionToken: string;
  conversationId: string;
  guestDisplayName: string;
  createdAt: string;
}

export interface IntentPredictionDto {
  id: string;
  messageId: string;
  intent: IntentLabel;
  subtopic: FaqSubtopic | null;
  confidence: number;
  decision: PredictionDecision;
  safetyOverrideApplied: boolean;
  safetyReason: string | null;
  extractedSlots: ExtractedSlotsDto;
  latencyMs: number;
  modelVersion: string;
  createdAt: string;
}

export interface HandoffEventDto {
  id: string;
  conversationId: string;
  eventType: HandoffEventType;
  actorType: SenderType;
  actorId: string | null;
  actorName: string;
  reason: string;
  createdAt: string;
}

export interface MessageDto {
  id: string;
  conversationId: string;
  seq: number;
  clientMessageId: string | null;
  senderType: SenderType;
  senderName: string;
  content: string;
  createdAt: string;
  prediction: IntentPredictionDto | null;
  suggestedProducts: ProductDto[];
  quickReplies: string[];
}

export interface ConversationSummaryDto {
  id: string;
  customerSessionId: string;
  guestDisplayName: string;
  state: ConversationState;
  assignedStaffId: string | null;
  assignedStaffName: string | null;
  lastSeq: number;
  lastMessagePreview: string;
  lastIntent: IntentLabel | null;
  lastDecision: PredictionDecision | null;
  unreadForStaff: number;
  updatedAt: string;
}

export interface GuestSessionInitResponse {
  session: CustomerSessionDto;
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
}

export interface SendMessageRequest {
  sessionToken: string;
  clientMessageId: string;
  content: string;
}

export interface SendMessageResponse {
  conversation: ConversationSummaryDto;
  customerMessage: MessageDto;
  immediateReplyMessage: MessageDto | null;
  isDuplicateReplay: boolean;
  scheduledBotReplyPending: boolean;
  mlFallbackError: ApiErrorResponse | null;
}

export interface BackfillMessagesResponse {
  conversation: ConversationSummaryDto;
  missedMessages: MessageDto[];
  latestSeq: number;
  nextSeq: number;
  hasMore: boolean;
}

export interface HandoffRequestPayload {
  sessionToken: string;
  reason: string;
}

export interface ClaimConversationRequest {
  staffUserId: string;
}

export interface StaffReplyRequest {
  staffUserId: string;
  clientMessageId: string;
  content: string;
}

export interface ReturnToBotRequest {
  staffUserId: string;
  reason: string;
}

export interface CloseConversationRequest {
  staffUserId: string;
  reason: string;
}

export interface ProductUpsertRequest {
  id?: string;
  code: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  sizes: string[];
  colors: string[];
  material: string;
  stockQty: number;
  isActive: boolean;
  description: string;
}

export interface FaqUpsertRequest {
  id?: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
}

export interface MockNetworkFaultConfig {
  simulateWsDisconnected: boolean;
  simulateMlOutage: boolean;
  simulateSessionExpired: boolean;
  simulateRateLimited: boolean;
  artificialLatencyMs: number;
}

export interface RealtimeEventEnvelope {
  type:
    | 'MESSAGE_CREATED'
    | 'CONVERSATION_UPDATED'
    | 'FAULT_CONFIG_UPDATED'
    | 'STORE_RESET';
  conversationId: string;
  conversation: ConversationSummaryDto | null;
  message: MessageDto | null;
  timestamp: string;
}

export const MAX_MESSAGE_LENGTH = 1000;

export { MockApiException as ApiException };

export type ChatDeliveryStatus = 'pending' | 'acked' | 'failed';

export type BotReplyKind = 'PRODUCT' | 'FAQ' | 'CLARIFY' | 'FALLBACK' | 'GENERAL';

export interface RestGuestSessionResponse {
  sessionId?: string;
  sessionToken: string;
  conversationId: string;
  status: ConversationState;
  expiresAt?: string;
}

export interface RestMessageDto {
  messageId: string;
  conversationId: string;
  sequenceNo: number;
  clientMessageId?: string | null;
  senderType: SenderType;
  senderName?: string;
  content: string;
  createdAt: string;
  suggestedProducts?: SuggestedProductDto[];
  quickReplies?: string[];
  replyKind?: BotReplyKind;
  faqTitle?: string | null;
  decision?: PredictionDecision | null;
}

export interface RestMessagesPageResponse {
  conversationId: string;
  status?: ConversationState;
  messages: RestMessageDto[];
  nextSeq: number;
  hasMore: boolean;
}

export interface RestSendMessageRequest {
  clientMessageId: string;
  content: string;
}

export interface RestSendMessageResponse extends RestMessageDto {
  isReplay?: boolean;
  conversationStatus?: ConversationState;
  immediateReply?: RestMessageDto | null;
  mlFallbackError?: ApiErrorResponse | null;
}

export interface RestHandoffResponse {
  conversationId: string;
  status: ConversationState;
}

export interface WidgetMessageItem extends RestMessageDto {
  deliveryStatus: ChatDeliveryStatus;
  errorCode?: ApiErrorCode;
  errorMessage?: string;
}
```

---

### D.2. File `frontend/src/mocks/seedData.ts` (`[MODIFY]` — Ghi đè toàn bộ file, đúng 24 sản phẩm demo)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/mocks/seedData.ts` bằng khối code dưới đây (đủ 24 sản phẩm `SP001`–`SP024`).**

```typescript
import type {
  ConversationSummaryDto,
  FaqDto,
  HandoffEventDto,
  MessageDto,
  ProductDto,
  StaffUserDto
} from '../types/contracts';

export const INITIAL_PRODUCTS: ProductDto[] = [
  {
    id: 'prod_01',
    code: 'SP001',
    sku: 'SP001',
    name: 'Áo Thun Cotton Basic Cổ Tròn',
    category: 'ao_thun',
    priceVnd: 199000,
    price: 199000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'xám'],
    material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['đen', 'trắng', 'xám'],
      material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
      description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
    },
    stockQty: 24,
    isActive: true,
    description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
  },
  {
    id: 'prod_02',
    code: 'SP002',
    sku: 'SP002',
    name: 'Áo Thun Boxy Oversize Heavy',
    category: 'ao_thun',
    priceVnd: 259000,
    price: 259000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Cotton 260gsm dày dặn đứng form',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'be', 'xanh navy'],
      material: 'Cotton 260gsm dày dặn đứng form',
      description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
    },
    stockQty: 15,
    isActive: true,
    description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
  },
  {
    id: 'prod_03',
    code: 'SP003',
    sku: 'SP003',
    name: 'Áo Thun Polo Pique Phối Bo',
    category: 'ao_thun',
    priceVnd: 329000,
    price: 329000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh rêu', 'đen'],
    material: 'Vải cá sấu Cotton Pique thoáng khí',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL', 'XXL'],
      colors: ['trắng', 'xanh rêu', 'đen'],
      material: 'Vải cá sấu Cotton Pique thoáng khí',
      description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
    },
    stockQty: 18,
    isActive: true,
    description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
  },
  {
    id: 'prod_04',
    code: 'SP004',
    sku: 'SP004',
    name: 'Áo Sơ Mi Oxford Tay Dài',
    category: 'so_mi',
    priceVnd: 369000,
    price: 369000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh dương', 'be'],
    material: 'Cotton Oxford chống nhăn nhẹ',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['trắng', 'xanh dương', 'be'],
      material: 'Cotton Oxford chống nhăn nhẹ',
      description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
    },
    stockQty: 14,
    isActive: true,
    description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
  },
  {
    id: 'prod_05',
    code: 'SP005',
    sku: 'SP005',
    name: 'Áo Sơ Mi Đũi Cổ Tàu Mát Mẻ',
    category: 'so_mi',
    priceVnd: 289000,
    price: 289000,
    sizes: ['M', 'L', 'XL'],
    colors: ['trắng', 'be', 'xám'],
    material: 'Linen pha Cotton mềm nhẹ',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['trắng', 'be', 'xám'],
      material: 'Linen pha Cotton mềm nhẹ',
      description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
    },
    stockQty: 9,
    isActive: true,
    description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
  },
  {
    id: 'prod_06',
    code: 'SP006',
    sku: 'SP006',
    name: 'Quần Jeans Slimfit Co Giãn',
    category: 'quan_jeans',
    priceVnd: 449000,
    price: 449000,
    sizes: ['28', '29', '30', '31', '32', '34'],
    colors: ['xanh dương', 'đen', 'xám'],
    material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
    attributes: {
      sizes: ['28', '29', '30', '31', '32', '34'],
      colors: ['xanh dương', 'đen', 'xám'],
      material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
      description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
    },
    stockQty: 20,
    isActive: true,
    description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
  },
  {
    id: 'prod_07',
    code: 'SP007',
    sku: 'SP007',
    name: 'Quần Jeans Ống Suông Straight',
    category: 'quan_jeans',
    priceVnd: 489000,
    price: 489000,
    sizes: ['29', '30', '31', '32'],
    colors: ['xanh navy', 'xanh dương', 'đen'],
    material: '100% Cotton Denim wash vintage 12oz',
    attributes: {
      sizes: ['29', '30', '31', '32'],
      colors: ['xanh navy', 'xanh dương', 'đen'],
      material: '100% Cotton Denim wash vintage 12oz',
      description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
    },
    stockQty: 11,
    isActive: true,
    description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
  },
  {
    id: 'prod_08',
    code: 'SP008',
    sku: 'SP008',
    name: 'Áo Khoác Dù Windbreaker 2 Lớp',
    category: 'ao_khoac',
    priceVnd: 499000,
    price: 499000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'xanh rêu', 'xám'],
      material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
      description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
    },
    stockQty: 12,
    isActive: true,
    description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
  },
  {
    id: 'prod_09',
    code: 'SP009',
    sku: 'SP009',
    name: 'Áo Khoác Hoodie Nỉ Bông Zip',
    category: 'ao_khoac',
    priceVnd: 549000,
    price: 549000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xám', 'đen', 'đỏ đô'],
    material: 'Nỉ Cotton 380gsm giữ ấm tốt',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['xám', 'đen', 'đỏ đô'],
      material: 'Nỉ Cotton 380gsm giữ ấm tốt',
      description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
    },
    stockQty: 7,
    isActive: true,
    description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
  },
  {
    id: 'prod_010',
    code: 'SP010',
    sku: 'SP010',
    name: 'Nón Lưỡi Trai Kaki Thêu Chữ',
    category: 'phu_kien',
    priceVnd: 139000,
    price: 139000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'be', 'xanh navy'],
      material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
      description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
    },
    stockQty: 30,
    isActive: true,
    description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
  },
  {
    id: 'prod_011',
    code: 'SP011',
    sku: 'SP011',
    name: 'Túi Tote Canvas Chống Thấm Nhẹ',
    category: 'phu_kien',
    priceVnd: 179000,
    price: 179000,
    sizes: ['FREESIZE'],
    colors: ['be', 'đen'],
    material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['be', 'đen'],
      material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
      description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
    },
    stockQty: 22,
    isActive: true,
    description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
  },
  {
    id: 'prod_012',
    code: 'SP012',
    sku: 'SP012',
    name: 'Áo Thun Thể Thao DryFit (Mẫu Cũ)',
    category: 'ao_thun',
    priceVnd: 159000,
    price: 159000,
    sizes: ['M', 'L'],
    colors: ['xanh dương', 'đen'],
    material: 'Polyester thoáng khí nhanh khô',
    attributes: {
      sizes: ['M', 'L'],
      colors: ['xanh dương', 'đen'],
      material: 'Polyester thoáng khí nhanh khô',
      description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
    },
    stockQty: 0,
    isActive: false,
    description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
  },
  {
    id: 'prod_013',
    code: 'SP013',
    sku: 'SP013',
    name: 'Áo Thun Raglan Phối Tay Thể Thao',
    category: 'ao_thun',
    priceVnd: 229000,
    price: 229000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh navy', 'xám'],
    material: 'Cotton 230gsm co giãn 4 chiều mềm mịn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['trắng', 'xanh navy', 'xám'],
      material: 'Cotton 230gsm co giãn 4 chiều mềm mịn',
      description: 'Tay raglan phối màu năng động, dễ vận động hằng ngày.'
    },
    stockQty: 19,
    isActive: true,
    description: 'Tay raglan phối màu năng động, dễ vận động hằng ngày.'
  },
  {
    id: 'prod_014',
    code: 'SP014',
    sku: 'SP014',
    name: 'Áo Thun Cổ Tim Slimfit Mềm Mịn',
    category: 'ao_thun',
    priceVnd: 219000,
    price: 219000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'nâu'],
    material: 'Cotton pha Modal mát mịn thân thiện da',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['đen', 'trắng', 'nâu'],
      material: 'Cotton pha Modal mát mịn thân thiện da',
      description: 'Dáng ôm gọn tôn vai, mặc lót blazer hoặc mặc rời đều đẹp.'
    },
    stockQty: 16,
    isActive: true,
    description: 'Dáng ôm gọn tôn vai, mặc lót blazer hoặc mặc rời đều đẹp.'
  },
  {
    id: 'prod_015',
    code: 'SP015',
    sku: 'SP015',
    name: 'Áo Sơ Mi Flannel Kẻ Caro Cổ Điển',
    category: 'so_mi',
    priceVnd: 349000,
    price: 349000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đỏ đô', 'xanh navy', 'xám'],
    material: 'Cotton Flannel chải bông nhẹ giữ form',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đỏ đô', 'xanh navy', 'xám'],
      material: 'Cotton Flannel chải bông nhẹ giữ form',
      description: 'Có thể mặc cài nút hoặc khoác ngoài áo thun basic.'
    },
    stockQty: 13,
    isActive: true,
    description: 'Có thể mặc cài nút hoặc khoác ngoài áo thun basic.'
  },
  {
    id: 'prod_016',
    code: 'SP016',
    sku: 'SP016',
    name: 'Áo Sơ Mi Cuban Cổ Vest Tay Ngắn',
    category: 'so_mi',
    priceVnd: 319000,
    price: 319000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['be', 'đen', 'xanh rêu'],
    material: 'Rayon pha Linen rũ nhẹ ít nhăn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['be', 'đen', 'xanh rêu'],
      material: 'Rayon pha Linen rũ nhẹ ít nhăn',
      description: 'Cổ mở phóng khoáng phù hợp đi biển và dạo phố cuối tuần.'
    },
    stockQty: 17,
    isActive: true,
    description: 'Cổ mở phóng khoáng phù hợp đi biển và dạo phố cuối tuần.'
  },
  {
    id: 'prod_017',
    code: 'SP017',
    sku: 'SP017',
    name: 'Áo Sơ Mi Poplin Công Sở Chống Nhăn',
    category: 'so_mi',
    priceVnd: 399000,
    price: 399000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh dương'],
    material: 'Cotton Poplin 2 lớp xử lý hạn chế nhăn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL', 'XXL'],
      colors: ['trắng', 'xanh dương'],
      material: 'Cotton Poplin 2 lớp xử lý hạn chế nhăn',
      description: 'Bề mặt vải mịn phẳng, giữ nếp cổ áo suốt ngày dài làm việc.'
    },
    stockQty: 10,
    isActive: true,
    description: 'Bề mặt vải mịn phẳng, giữ nếp cổ áo suốt ngày dài làm việc.'
  },
  {
    id: 'prod_018',
    code: 'SP018',
    sku: 'SP018',
    name: 'Quần Jeans Baggy Ống Rộng Vintage',
    category: 'quan_jeans',
    priceVnd: 519000,
    price: 519000,
    sizes: ['28', '29', '30', '31', '32'],
    colors: ['xanh dương', 'xám', 'đen'],
    material: '100% Cotton Denim 13oz wash nhẹ',
    attributes: {
      sizes: ['28', '29', '30', '31', '32'],
      colors: ['xanh dương', 'xám', 'đen'],
      material: '100% Cotton Denim 13oz wash nhẹ',
      description: 'Form baggy rộng thoải mái, chuẩn phong cách streetwear.'
    },
    stockQty: 14,
    isActive: true,
    description: 'Form baggy rộng thoải mái, chuẩn phong cách streetwear.'
  },
  {
    id: 'prod_019',
    code: 'SP019',
    sku: 'SP019',
    name: 'Quần Jeans Tapered Wash Xám Khói',
    category: 'quan_jeans',
    priceVnd: 469000,
    price: 469000,
    sizes: ['29', '30', '31', '32', '34'],
    colors: ['xám', 'đen'],
    material: 'Denim 99% Cotton + 1% Elastane đứng dáng',
    attributes: {
      sizes: ['29', '30', '31', '32', '34'],
      colors: ['xám', 'đen'],
      material: 'Denim 99% Cotton + 1% Elastane đứng dáng',
      description: 'Đùi thoải mái và thu gọn dần xuống cổ chân, dễ phối sneaker.'
    },
    stockQty: 8,
    isActive: true,
    description: 'Đùi thoải mái và thu gọn dần xuống cổ chân, dễ phối sneaker.'
  },
  {
    id: 'prod_020',
    code: 'SP020',
    sku: 'SP020',
    name: 'Quần Jeans Cargo Túi Hộp Cá Tính',
    category: 'quan_jeans',
    priceVnd: 529000,
    price: 529000,
    sizes: ['29', '30', '31', '32'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Denim Twill dày dặn bền màu',
    attributes: {
      sizes: ['29', '30', '31', '32'],
      colors: ['đen', 'xanh rêu', 'xám'],
      material: 'Denim Twill dày dặn bền màu',
      description: 'Thiết kế 6 túi hộp tiện lợi, hiện tạm hết hàng chờ nhập đợt mới.'
    },
    stockQty: 0,
    isActive: true,
    description: 'Thiết kế 6 túi hộp tiện lợi, hiện tạm hết hàng chờ nhập đợt mới.'
  },
  {
    id: 'prod_021',
    code: 'SP021',
    sku: 'SP021',
    name: 'Áo Khoác Bomber Kaki Lót Lụa',
    category: 'ao_khoac',
    priceVnd: 589000,
    price: 589000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'be'],
    material: 'Kaki Cotton 2 lớp lót lụa mềm mịn',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'xanh rêu', 'be'],
      material: 'Kaki Cotton 2 lớp lót lụa mềm mịn',
      description: 'Bo cổ tay dày dặn, khóa kéo kim loại chắc chắn, có túi trong.'
    },
    stockQty: 9,
    isActive: true,
    description: 'Bo cổ tay dày dặn, khóa kéo kim loại chắc chắn, có túi trong.'
  },
  {
    id: 'prod_022',
    code: 'SP022',
    sku: 'SP022',
    name: 'Áo Khoác Denim Trucker Wash Nhẹ',
    category: 'ao_khoac',
    priceVnd: 629000,
    price: 629000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xanh dương', 'đen'],
    material: '100% Cotton Denim 13.5oz chắc chắn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['xanh dương', 'đen'],
      material: '100% Cotton Denim 13.5oz chắc chắn',
      description: 'Form trucker cổ điển với 2 túi ngực nút đồng bền bỉ.'
    },
    stockQty: 6,
    isActive: true,
    description: 'Form trucker cổ điển với 2 túi ngực nút đồng bền bỉ.'
  },
  {
    id: 'prod_023',
    code: 'SP023',
    sku: 'SP023',
    name: 'Thắt Lưng Da Bò Khóa Kim Cổ Điển',
    category: 'phu_kien',
    priceVnd: 249000,
    price: 249000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'nâu'],
    material: 'Da bò nguyên tấm bản 3.2cm + Khóa hợp kim mờ',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'nâu'],
      material: 'Da bò nguyên tấm bản 3.2cm + Khóa hợp kim mờ',
      description: 'Dễ cắt chỉnh chiều dài theo vòng eo, phù hợp quần jeans và quần tây.'
    },
    stockQty: 25,
    isActive: true,
    description: 'Dễ cắt chỉnh chiều dài theo vòng eo, phù hợp quần jeans và quần tây.'
  },
  {
    id: 'prod_024',
    code: 'SP024',
    sku: 'SP024',
    name: 'Balo Laptop Chống Nước 15.6 Inch',
    category: 'phu_kien',
    priceVnd: 429000,
    price: 429000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'xám', 'xanh navy'],
    material: 'Vải Oxford trượt nước + Đệm chống sốc 3 lớp',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'xám', 'xanh navy'],
      material: 'Vải Oxford trượt nước + Đệm chống sốc 3 lớp',
      description: 'Ngăn riêng laptop 15.6 inch, quai đeo trợ lực thoáng lưng.'
    },
    stockQty: 11,
    isActive: true,
    description: 'Ngăn riêng laptop 15.6 inch, quai đeo trợ lực thoáng lưng.'
  }
];

export const INITIAL_FAQS: FaqDto[] = [
  {
    id: 'faq_01',
    intent: 'SHIPPING_POLICY',
    subtopic: 'SHIPPING_FEE',
    title: 'Phí giao hàng tiêu chuẩn & Miễn phí vận chuyển',
    answerTemplate:
      'Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
    keywords: ['phí ship', 'phí giao hàng', 'freeship', 'miễn phí vận chuyển'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_02',
    intent: 'SHIPPING_POLICY',
    subtopic: 'DELIVERY_TIME',
    title: 'Thời gian giao hàng dự kiến',
    answerTemplate:
      'Thời gian giao hàng từ 1-2 ngày làm việc đối với nội thành TP.HCM/Hà Nội và 3-5 ngày làm việc đối với các tỉnh thành khác.',
    keywords: ['bao lâu', 'mấy ngày', 'thời gian giao', 'khi nào nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_03',
    intent: 'SHIPPING_POLICY',
    subtopic: 'COD_POLICY',
    title: 'Chính sách thanh toán khi nhận hàng (COD) & Kiểm hàng',
    answerTemplate:
      'Shop hỗ trợ thanh toán COD toàn quốc và cho phép đồng kiểm ngoại quan (kiểm tra đúng mẫu, đúng size, không rách) trước khi thanh toán.',
    keywords: ['cod', 'thu hộ', 'kiểm hàng', 'thanh toán khi nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_04',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_TIMEFRAME',
    title: 'Thời hạn hỗ trợ đổi size / đổi trả sản phẩm',
    answerTemplate:
      'Khách hàng được hỗ trợ đổi size hoặc đổi sản phẩm lỗi trong vòng 07 ngày kể từ ngày nhận hàng thành công.',
    keywords: ['mấy ngày', 'bao nhiêu ngày', 'thời hạn đổi trả'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_05',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_CONDITION',
    title: 'Điều kiện sản phẩm đủ chuẩn đổi trả',
    answerTemplate:
      'Sản phẩm đổi trả cần còn nguyên tem mác, chưa qua giặt ủi, không dính mùi lạ hoặc hư hỏng do tác động bên ngoài.',
    keywords: ['điều kiện đổi trả', 'còn tem', 'chưa giặt', 'nhãn mác'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_06',
    intent: 'RETURN_POLICY',
    subtopic: 'REFUND_METHOD',
    title: 'Hình thức & Thời gian hoàn tiền',
    answerTemplate:
      'Shop hoàn tiền qua chuyển khoản ngân hàng hoặc ví điện tử trong 24-48 giờ làm việc sau khi kho xác nhận đã nhận lại hàng.',
    keywords: ['hoàn tiền', 'chuyển khoản', 'tiền về'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  }
];

export const INITIAL_STAFF_USERS: StaffUserDto[] = [
  {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  },
  {
    id: 'ADMIN_01',
    fullName: 'Lê Trí Anh',
    email: 'trianh.admin@team4shop.vn',
    role: 'ADMIN'
  }
];

export function createInitialConversations(): ConversationSummaryDto[] {
  return [
    {
      id: 'conv_seed_wait_01',
      customerSessionId: 'sess_seed_wait_01',
      guestDisplayName: 'Khách hàng #098',
      state: 'WAITING_AGENT',
      assignedStaffId: null,
      assignedStaffName: null,
      lastSeq: 2,
      lastMessagePreview: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
      lastIntent: 'HUMAN_SUPPORT',
      lastDecision: 'HANDOFF',
      unreadForStaff: 1,
      updatedAt: '2026-10-26T09:10:00.000Z'
    },
    {
      id: 'conv_seed_closed_02',
      customerSessionId: 'sess_seed_closed_02',
      guestDisplayName: 'Khách hàng #097',
      state: 'CLOSED',
      assignedStaffId: 'STAFF_01',
      assignedStaffName: 'Nguyễn Minh Khoa',
      lastSeq: 3,
      lastMessagePreview: 'Nhân viên đã đóng hội thoại (Đã hoàn tất tư vấn).',
      lastIntent: 'SHIPPING_POLICY',
      lastDecision: 'AUTO_REPLY',
      unreadForStaff: 0,
      updatedAt: '2026-10-26T08:40:00.000Z'
    }
  ];
}

export function createInitialMessages(): Record<string, MessageDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'msg_seed_1',
        conversationId: 'conv_seed_wait_01',
        seq: 1,
        clientMessageId: 'seed_cli_1',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #098',
        content: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
        createdAt: '2026-10-26T09:09:50.000Z',
        prediction: {
          id: 'pred_seed_1',
          messageId: 'msg_seed_1',
          intent: 'HUMAN_SUPPORT',
          subtopic: null,
          confidence: 0.99,
          decision: 'HANDOFF',
          safetyOverrideApplied: true,
          safetyReason: 'HARD_RULE_PERSONAL_ORDER',
          extractedSlots: {
            category: null,
            maxPriceVnd: null,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 14,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T09:09:51.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_2',
        conversationId: 'conv_seed_wait_01',
        seq: 2,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content:
          'Yêu cầu liên quan đến mã đơn hàng cá nhân (#DH102) đã được chuyển ngay sang hàng đợi nhân viên.',
        createdAt: '2026-10-26T09:10:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'msg_seed_3',
        conversationId: 'conv_seed_closed_02',
        seq: 1,
        clientMessageId: 'seed_cli_2',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #097',
        content: 'Đơn trên 500k có được freeship không shop?',
        createdAt: '2026-10-26T08:30:00.000Z',
        prediction: {
          id: 'pred_seed_2',
          messageId: 'msg_seed_3',
          intent: 'SHIPPING_POLICY',
          subtopic: 'SHIPPING_FEE',
          confidence: 0.91,
          decision: 'AUTO_REPLY',
          safetyOverrideApplied: false,
          safetyReason: null,
          extractedSlots: {
            category: null,
            maxPriceVnd: 500000,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 18,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T08:30:01.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_4',
        conversationId: 'conv_seed_closed_02',
        seq: 2,
        clientMessageId: null,
        senderType: 'BOT',
        senderName: 'Trợ lý AI',
        content:
          '[Phí giao hàng tiêu chuẩn & Miễn phí vận chuyển] Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
        createdAt: '2026-10-26T08:30:02.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_5',
        conversationId: 'conv_seed_closed_02',
        seq: 3,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content: 'Nhân viên Nguyễn Minh Khoa đã đóng hội thoại (Đã hoàn tất tư vấn).',
        createdAt: '2026-10-26T08:40:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ]
  };
}

export function createInitialHandoffEvents(): Record<string, HandoffEventDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'ho_seed_1',
        conversationId: 'conv_seed_wait_01',
        eventType: 'REQUESTED',
        actorType: 'SYSTEM',
        actorId: null,
        actorName: 'Hệ thống Safety Rule',
        reason: 'Phát hiện mã đơn hàng cá nhân (HARD_RULE_PERSONAL_ORDER)',
        createdAt: '2026-10-26T09:10:00.000Z'
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'ho_seed_2',
        conversationId: 'conv_seed_closed_02',
        eventType: 'CLOSED',
        actorType: 'STAFF',
        actorId: 'STAFF_01',
        actorName: 'Nguyễn Minh Khoa',
        reason: 'Đã hoàn tất tư vấn',
        createdAt: '2026-10-26T08:40:00.000Z'
      }
    ]
  };
}
```

---

### D.3. File `frontend/src/services/chatApiClient.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/services/chatApiClient.ts` bằng khối code dưới đây.**

```typescript
import type {
  BotReplyKind,
  CatalogProductDto,
  ConversationState,
  MessageDto,
  PredictionDecision,
  ProductListQuery,
  RestGuestSessionResponse,
  RestHandoffResponse,
  RestMessageDto,
  RestMessagesPageResponse,
  RestSendMessageRequest,
  RestSendMessageResponse
} from '../types/contracts';
import {
  createNewGuestSession,
  getMessagesAfterSeq,
  listProducts,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from './mockBackendService';
import {
  createRealChatApiClient,
  normalizeCatalogProduct
} from './realChatApiClient';

export type ApiMode = 'mock' | 'real';

export interface ChatRealtimeUpdate {
  message?: RestMessageDto;
  status?: ConversationState;
  reset?: boolean;
}

export interface ChatApiClient {
  readonly mode: ApiMode;
  createGuestSession(): Promise<RestGuestSessionResponse>;
  getMessages(
    conversationId: string,
    token: string,
    afterSeq: number,
    limit?: number
  ): Promise<RestMessagesPageResponse>;
  sendMessage(
    conversationId: string,
    token: string,
    payload: RestSendMessageRequest
  ): Promise<RestSendMessageResponse>;
  requestHandoff(
    conversationId: string,
    token: string,
    reason: string
  ): Promise<RestHandoffResponse>;
  getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]>;
  subscribeEvents?(
    conversationId: string,
    onUpdate: (update: ChatRealtimeUpdate) => void
  ): () => void;
}

export function getApiMode(): ApiMode {
  const raw = (import.meta.env.VITE_API_MODE || 'mock').trim().toLowerCase();
  return raw === 'real' ? 'real' : 'mock';
}

function inferBotReplyMeta(msg: MessageDto): {
  replyKind?: BotReplyKind;
  faqTitle?: string | null;
  decision?: PredictionDecision | null;
} {
  if (msg.senderType !== 'BOT') {
    return {};
  }
  const hasProducts = msg.suggestedProducts.length > 0;
  const hasQuickReplies = msg.quickReplies.length > 0;
  const faqMatch = msg.content.match(/^\[([^\]]+)\]\s+([\s\S]+)$/);

  if (faqMatch && !hasProducts) {
    return {
      replyKind: 'FAQ',
      faqTitle: faqMatch[1].trim(),
      decision: 'AUTO_REPLY'
    };
  }
  if (hasProducts) {
    return {
      replyKind: 'PRODUCT',
      faqTitle: null,
      decision: 'AUTO_REPLY'
    };
  }
  if (hasQuickReplies) {
    return {
      replyKind: 'CLARIFY',
      faqTitle: null,
      decision: 'CLARIFY'
    };
  }
  return {
    replyKind: 'GENERAL',
    faqTitle: null,
    decision: null
  };
}

export function toRestMessage(msg: MessageDto): RestMessageDto {
  const botMeta = inferBotReplyMeta(msg);
  return {
    messageId: msg.id,
    conversationId: msg.conversationId,
    sequenceNo: msg.seq,
    clientMessageId: msg.clientMessageId,
    senderType: msg.senderType,
    senderName: msg.senderName,
    content: msg.content,
    createdAt: msg.createdAt,
    suggestedProducts: msg.suggestedProducts,
    quickReplies: msg.quickReplies,
    replyKind: botMeta.replyKind,
    faqTitle: botMeta.faqTitle,
    decision: botMeta.decision
  };
}

function createMockChatApiClient(): ChatApiClient {
  return {
    mode: 'mock',

    async createGuestSession(): Promise<RestGuestSessionResponse> {
      const res = await createNewGuestSession();
      return {
        sessionId: res.session.sessionId,
        sessionToken: res.session.sessionToken,
        conversationId: res.conversation.id,
        status: res.conversation.state
      };
    },

    async getMessages(
      conversationId: string,
      token: string,
      afterSeq: number,
      limit = 20
    ): Promise<RestMessagesPageResponse> {
      const res = await getMessagesAfterSeq(conversationId, token, afterSeq, limit);
      const messages = res.missedMessages.map(toRestMessage);
      return {
        conversationId: res.conversation.id,
        status: res.conversation.state,
        messages,
        nextSeq: res.nextSeq,
        hasMore: res.hasMore
      };
    },

    async sendMessage(
      conversationId: string,
      token: string,
      payload: RestSendMessageRequest
    ): Promise<RestSendMessageResponse> {
      const res = await sendCustomerMessage(conversationId, {
        sessionToken: token,
        clientMessageId: payload.clientMessageId,
        content: payload.content
      });
      const base = toRestMessage(res.customerMessage);
      return Object.assign({}, base, {
        isReplay: res.isDuplicateReplay,
        conversationStatus: res.conversation.state,
        immediateReply: res.immediateReplyMessage
          ? toRestMessage(res.immediateReplyMessage)
          : null,
        mlFallbackError: res.mlFallbackError
      });
    },

    async requestHandoff(
      conversationId: string,
      token: string,
      reason: string
    ): Promise<RestHandoffResponse> {
      const updated = await requestHumanHandoff(conversationId, {
        sessionToken: token,
        reason
      });
      return {
        conversationId: updated.id,
        status: updated.state
      };
    },

    async getProducts(query?: ProductListQuery): Promise<CatalogProductDto[]> {
      const rawProducts = await listProducts(Boolean(query?.activeOnly));
      const normalized: CatalogProductDto[] = [];
      for (let i = 0; i < rawProducts.length; i += 1) {
        const item = normalizeCatalogProduct(rawProducts[i], i);
        if (item) {
          normalized.push(item);
        }
      }

      const categoryFilter = query?.category;
      const keyword = (query?.search || '').trim().toLowerCase();

      return normalized.filter((item) => {
        if (categoryFilter && categoryFilter !== 'ALL' && item.category !== categoryFilter) {
          return false;
        }
        if (keyword.length > 0) {
          const text = `${item.sku} ${item.name} ${item.material} ${item.description}`.toLowerCase();
          if (!text.includes(keyword)) {
            return false;
          }
        }
        return true;
      });
    },

    subscribeEvents(
      conversationId: string,
      onUpdate: (update: ChatRealtimeUpdate) => void
    ): () => void {
      return subscribeRealtime((event) => {
        if (event.type === 'STORE_RESET') {
          onUpdate({ reset: true });
          return;
        }
        if (event.conversationId !== conversationId) {
          return;
        }
        const update: ChatRealtimeUpdate = {};
        if (event.conversation) {
          update.status = event.conversation.state;
        }
        if (event.message) {
          update.message = toRestMessage(event.message);
        }
        if (update.status !== undefined || update.message !== undefined) {
          onUpdate(update);
        }
      });
    }
  };
}

export function createChatApiClient(modeOverride?: ApiMode): ChatApiClient {
  const mode = modeOverride || getApiMode();
  return mode === 'real' ? createRealChatApiClient() : createMockChatApiClient();
}

export const chatApiClient: ChatApiClient = createChatApiClient();
```

---

### D.4. File `frontend/src/components/ChatWidget.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/components/ChatWidget.tsx` bằng khối code dưới đây, TUYỆT ĐỐI KHÔNG bỏ bớt `data-testid`.**

```typescript
import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  Headset,
  HelpCircle,
  MessageSquare,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Send,
  ShoppingBag,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  MockNetworkFaultConfig,
  RestMessageDto,
  SuggestedProductDto,
  WidgetMessageItem
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MAX_BACKFILL_PAGES = 20;

export interface PendingChatPrompt {
  id: number;
  text: string;
}

export interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
  apiClient?: ChatApiClient;
  pendingPrompt?: PendingChatPrompt | null;
  onPendingPromptConsumed?: (promptId: number) => void;
}

interface StoredGuestSession {
  sessionId?: string;
  sessionToken: string;
  conversationId: string;
  status: ConversationState;
}

interface LastAttemptMeta {
  clientMessageId: string;
  content: string;
}

function defaultSenderName(senderType: RestMessageDto['senderType']): string {
  switch (senderType) {
    case 'CUSTOMER':
      return 'Bạn';
    case 'BOT':
      return 'Trợ lý AI';
    case 'STAFF':
      return 'Nhân viên tư vấn';
    case 'SYSTEM':
      return 'Hệ thống';
  }
}

function toAckedWidgetItem(msg: RestMessageDto): WidgetMessageItem {
  return {
    messageId: msg.messageId,
    conversationId: msg.conversationId,
    sequenceNo: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || defaultSenderName(msg.senderType),
    content: typeof msg.content === 'string' ? msg.content : '',
    createdAt: msg.createdAt,
    suggestedProducts: Array.isArray(msg.suggestedProducts) ? msg.suggestedProducts : [],
    quickReplies: Array.isArray(msg.quickReplies) ? msg.quickReplies : [],
    replyKind: msg.replyKind,
    faqTitle: msg.faqTitle,
    decision: msg.decision,
    deliveryStatus: 'acked'
  };
}

function parseFaqContent(
  msg: WidgetMessageItem
): { title: string; body: string } | null {
  if (msg.senderType !== 'BOT') {
    return null;
  }
  const content = (msg.content || '').trim();
  const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
  if (msg.faqTitle && msg.faqTitle.trim().length > 0) {
    const cleanTitle = msg.faqTitle.trim();
    const prefix = `[${cleanTitle}]`;
    const body = content.startsWith(prefix)
      ? content.slice(prefix.length).trim()
      : content;
    return {
      title: cleanTitle,
      body: body || content
    };
  }
  if (!hasProducts) {
    const match = content.match(/^\[([^\]]+)\]\s+([\s\S]+)$/);
    if (match) {
      return {
        title: match[1].trim(),
        body: match[2].trim()
      };
    }
  }
  return null;
}

export function mergeWidgetMessages(
  existing: WidgetMessageItem[],
  incoming: WidgetMessageItem[]
): WidgetMessageItem[] {
  const byId: Record<string, WidgetMessageItem> = {};

  for (const item of existing) {
    byId[item.messageId] = item;
  }

  for (const item of incoming) {
    if (item.deliveryStatus === 'acked' && item.clientMessageId) {
      const tempKey = `temp:${item.clientMessageId}`;
      if (byId[tempKey]) {
        delete byId[tempKey];
      }
    }
    const current = byId[item.messageId];
    if (
      current &&
      current.deliveryStatus === 'acked' &&
      item.deliveryStatus !== 'acked'
    ) {
      continue;
    }
    byId[item.messageId] = item;
  }

  return Object.values(byId).sort((a, b) => {
    const aAcked = a.deliveryStatus === 'acked';
    const bAcked = b.deliveryStatus === 'acked';
    if (aAcked && bAcked) {
      if (a.sequenceNo !== b.sequenceNo) {
        return a.sequenceNo - b.sequenceNo;
      }
      return a.createdAt.localeCompare(b.createdAt);
    }
    if (aAcked && !bAcked) {
      return -1;
    }
    if (!aAcked && bAcked) {
      return 1;
    }
    return a.createdAt.localeCompare(b.createdAt);
  });
}

function readStoredGuestSession(): StoredGuestSession | null {
  try {
    const raw = window.sessionStorage.getItem(GUEST_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StoredGuestSession>;
    if (
      parsed &&
      typeof parsed.sessionToken === 'string' &&
      parsed.sessionToken.length > 0 &&
      typeof parsed.conversationId === 'string' &&
      parsed.conversationId.length > 0
    ) {
      return {
        sessionId: parsed.sessionId,
        sessionToken: parsed.sessionToken,
        conversationId: parsed.conversationId,
        status: parsed.status || 'BOT_ACTIVE'
      };
    }
    return null;
  } catch (_err) {
    return null;
  }
}

function writeStoredGuestSession(session: StoredGuestSession): void {
  try {
    window.sessionStorage.setItem(GUEST_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

function clearStoredGuestSession(): void {
  try {
    window.sessionStorage.removeItem(GUEST_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

async function backfillAllPages(
  client: ChatApiClient,
  conversationId: string,
  token: string,
  startAfterSeq: number
): Promise<{
  messages: RestMessageDto[];
  latestSeq: number;
  status?: ConversationState;
}> {
  let cursor = startAfterSeq;
  let pages = 0;
  let latestStatus: ConversationState | undefined;
  const collected: RestMessageDto[] = [];

  while (pages < MAX_BACKFILL_PAGES) {
    const page = await client.getMessages(conversationId, token, cursor);
    if (page.status) {
      latestStatus = page.status;
    }
    for (const m of page.messages) {
      collected.push(m);
    }
    const maxInPage = page.messages.reduce(
      (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
      cursor
    );
    const nextCursor = Math.max(page.nextSeq, maxInPage);
    if (!page.hasMore || nextCursor <= cursor) {
      cursor = nextCursor;
      break;
    }
    cursor = nextCursor;
    pages += 1;
  }

  return {
    messages: collected,
    latestSeq: cursor,
    status: latestStatus
  };
}

function formatStateLabel(state: ConversationState): string {
  switch (state) {
    case 'BOT_ACTIVE':
      return 'BOT ĐANG HỖ TRỢ';
    case 'WAITING_AGENT':
      return 'CHỜ NHÂN VIÊN';
    case 'AGENT_ACTIVE':
      return 'NHÂN VIÊN ĐANG CHAT';
    case 'CLOSED':
      return 'ĐÃ ĐÓNG (CLOSED)';
  }
}

export const ChatWidget: React.FC<ChatWidgetProps> = ({
  faultConfig,
  syncRevision,
  onErrorNotice,
  apiClient = chatApiClient,
  pendingPrompt = null,
  onPendingPromptConsumed
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversationId, setConversationId] = useState<string>('');
  const [conversationStatus, setConversationStatus] =
    useState<ConversationState>('BOT_ACTIVE');
  const [messages, setMessages] = useState<WidgetMessageItem[]>([]);
  const [draftText, setDraftText] = useState<string>('');
  const [inputError, setInputError] = useState<string | null>(null);
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [sessionExpired, setSessionExpired] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);

  const conversationIdRef = useRef<string>('');
  const sessionTokenRef = useRef<string>('');
  const draftTextRef = useRef<string>(draftText);
  const lastSeenSeqRef = useRef<number>(0);
  const lastConsumedPromptIdRef = useRef<number | null>(null);
  const prevWsDisconnectedRef = useRef<boolean>(faultConfig.simulateWsDisconnected);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  draftTextRef.current = draftText;

  useEffect(() => {
    conversationIdRef.current = conversationId;
  }, [conversationId]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages]);

  const notifyError = useCallback(
    (payload: ApiErrorResponse): void => {
      setBannerError(payload);
      if (onErrorNotice) {
        onErrorNotice(payload);
      }
    },
    [onErrorNotice]
  );

  const handleSessionExpired = useCallback(
    (payload: ApiErrorResponse): void => {
      clearStoredGuestSession();
      setSessionExpired(true);
      setSessionToken('');
      setSyncNotice(null);
      notifyError(payload);
    },
    [notifyError]
  );

  const startFreshSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSessionExpired(false);
    setMessages([]);
    setLastAttempt(null);
    setDraftText('');
    lastSeenSeqRef.current = 0;

    try {
      const created = await apiClient.createGuestSession();
      const nextStatus: ConversationState = created.status || 'BOT_ACTIVE';
      setSessionToken(created.sessionToken);
      setConversationId(created.conversationId);
      setConversationStatus(nextStatus);
      writeStoredGuestSession({
        sessionId: created.sessionId,
        sessionToken: created.sessionToken,
        conversationId: created.conversationId,
        status: nextStatus
      });

      const initialPage = await backfillAllPages(
        apiClient,
        created.conversationId,
        created.sessionToken,
        0
      );
      if (initialPage.status) {
        setConversationStatus(initialPage.status);
        writeStoredGuestSession({
          sessionId: created.sessionId,
          sessionToken: created.sessionToken,
          conversationId: created.conversationId,
          status: initialPage.status
        });
      }
      setMessages(mergeWidgetMessages([], initialPage.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = initialPage.latestSeq;
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError]);

  const bootstrapSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSyncNotice(null);
    setSessionExpired(false);

    const saved = readStoredGuestSession();
    if (!saved) {
      await startFreshSession();
      return;
    }

    try {
      const loaded = await backfillAllPages(
        apiClient,
        saved.conversationId,
        saved.sessionToken,
        0
      );
      const effectiveStatus = loaded.status || saved.status || 'BOT_ACTIVE';
      setSessionToken(saved.sessionToken);
      setConversationId(saved.conversationId);
      setConversationStatus(effectiveStatus);
      writeStoredGuestSession({
        sessionId: saved.sessionId,
        sessionToken: saved.sessionToken,
        conversationId: saved.conversationId,
        status: effectiveStatus
      });
      setMessages(mergeWidgetMessages([], loaded.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = loaded.latestSeq;
      setLastAttempt(null);
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          setMessages([]);
          handleSessionExpired(err.payload);
        } else if (err.payload.code === 'NOT_FOUND' && apiClient.mode === 'mock') {
          clearStoredGuestSession();
          await startFreshSession();
          return;
        } else {
          setMessages([]);
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError, startFreshSession]);

  useEffect(() => {
    void bootstrapSession();
  }, [bootstrapSession, syncRevision]);

  useEffect(() => {
    if (!conversationId || !apiClient.subscribeEvents) {
      return;
    }
    return apiClient.subscribeEvents(conversationId, (update) => {
      if (update.reset) {
        void bootstrapSession();
        return;
      }
      if (faultRef.current.simulateWsDisconnected) {
        return;
      }
      if (update.status) {
        setConversationStatus(update.status);
        if (sessionTokenRef.current && conversationIdRef.current) {
          writeStoredGuestSession({
            sessionToken: sessionTokenRef.current,
            conversationId: conversationIdRef.current,
            status: update.status
          });
        }
      }
      if (update.message) {
        const acked = toAckedWidgetItem(update.message);
        setMessages((prev) => mergeWidgetMessages(prev, [acked]));
        if (acked.sequenceNo > lastSeenSeqRef.current) {
          lastSeenSeqRef.current = acked.sequenceNo;
        }
      }
    });
  }, [apiClient, bootstrapSession, conversationId]);

  const syncIncrementalBackfill = useCallback(
    async (reasonLabel: string): Promise<void> => {
      const targetConvId = conversationIdRef.current;
      const targetToken = sessionTokenRef.current;
      if (!targetConvId || !targetToken) {
        return;
      }
      const afterSeq = lastSeenSeqRef.current;
      try {
        const res = await backfillAllPages(apiClient, targetConvId, targetToken, afterSeq);
        if (res.status) {
          setConversationStatus(res.status);
          writeStoredGuestSession({
            sessionToken: targetToken,
            conversationId: targetConvId,
            status: res.status
          });
        }
        if (res.messages.length > 0) {
          setMessages((prev) =>
            mergeWidgetMessages(prev, res.messages.map(toAckedWidgetItem))
          );
          lastSeenSeqRef.current = res.latestSeq;
          setSyncNotice(
            `${reasonLabel}: Đồng bộ bù ${res.messages.length} tin nhắn mới (afterSeq=${afterSeq} -> #${res.latestSeq}).`
          );
        } else {
          setSyncNotice(`${reasonLabel}: Dữ liệu đang đồng bộ mới nhất.`);
        }
      } catch (err) {
        if (err instanceof ApiException) {
          if (err.payload.code === 'SESSION_EXPIRED') {
            handleSessionExpired(err.payload);
          } else {
            notifyError(err.payload);
          }
        }
      }
    },
    [apiClient, handleSessionExpired, notifyError]
  );

  useEffect(() => {
    const wasDisconnected = prevWsDisconnectedRef.current;
    const isNowConnected = !faultConfig.simulateWsDisconnected;
    prevWsDisconnectedRef.current = faultConfig.simulateWsDisconnected;

    if (wasDisconnected && isNowConnected && !sessionExpired) {
      void syncIncrementalBackfill('Đã khôi phục kết nối');
    }
  }, [faultConfig.simulateWsDisconnected, sessionExpired, syncIncrementalBackfill]);

  const dispatchSend = useCallback(
    async (
      rawText: string,
      explicitClientMessageId?: string,
      isRetry = false,
      isIdempotencyProbe = false
    ): Promise<void> => {
      if (!conversationId || !sessionToken || sessionExpired) {
        return;
      }

      const trimmed = rawText.trim();
      if (!isRetry && !isIdempotencyProbe) {
        if (trimmed.length === 0) {
          setInputError('Vui lòng nhập nội dung tin nhắn (1–1000 ký tự).');
          return;
        }
        if (trimmed.length > MAX_MESSAGE_LENGTH) {
          setInputError(
            `Tin nhắn vượt quá giới hạn ${MAX_MESSAGE_LENGTH} ký tự (${trimmed.length}/${MAX_MESSAGE_LENGTH}).`
          );
          return;
        }
      }

      setInputError(null);
      setBannerError(null);
      if (!isIdempotencyProbe) {
        setSyncNotice(null);
      }

      const clientMessageId = explicitClientMessageId || generateClientMessageId();
      const tempMessageId = `temp:${clientMessageId}`;

      if (!isIdempotencyProbe) {
        const optimisticBubble: WidgetMessageItem = {
          messageId: tempMessageId,
          conversationId,
          sequenceNo: Number.MAX_SAFE_INTEGER,
          clientMessageId,
          senderType: 'CUSTOMER',
          senderName: 'Bạn',
          content: trimmed,
          createdAt: new Date().toISOString(),
          suggestedProducts: [],
          quickReplies: [],
          deliveryStatus: 'pending'
        };
        setMessages((prev) => mergeWidgetMessages(prev, [optimisticBubble]));
        if (!isRetry && rawText === draftTextRef.current) {
          setDraftText('');
        }
      }

      try {
        const res = await apiClient.sendMessage(conversationId, sessionToken, {
          clientMessageId,
          content: trimmed
        });

        const ackedCustomer: WidgetMessageItem = {
          messageId: res.messageId,
          conversationId: res.conversationId || conversationId,
          sequenceNo: res.sequenceNo,
          clientMessageId: res.clientMessageId || clientMessageId,
          senderType: res.senderType || 'CUSTOMER',
          senderName: res.senderName || defaultSenderName(res.senderType || 'CUSTOMER'),
          content: res.content && res.content.length > 0 ? res.content : trimmed,
          createdAt: res.createdAt,
          suggestedProducts: res.suggestedProducts || [],
          quickReplies: res.quickReplies || [],
          replyKind: res.replyKind,
          faqTitle: res.faqTitle,
          decision: res.decision,
          deliveryStatus: 'acked'
        };

        const incomingBatch: WidgetMessageItem[] = [ackedCustomer];
        if (res.immediateReply) {
          incomingBatch.push(toAckedWidgetItem(res.immediateReply));
        }

        setMessages((prev) => mergeWidgetMessages(prev, incomingBatch));

        const maxAddedSeq = incomingBatch.reduce(
          (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
          lastSeenSeqRef.current
        );
        lastSeenSeqRef.current = maxAddedSeq;

        if (res.conversationStatus) {
          setConversationStatus(res.conversationStatus);
          writeStoredGuestSession({
            sessionToken,
            conversationId,
            status: res.conversationStatus
          });
        }

        setLastAttempt({ clientMessageId, content: trimmed });

        if (res.isReplay) {
          setSyncNotice(
            `Idempotency Replay (200 OK): clientMessageId "${clientMessageId}" trả lại tin cũ, không nhân đôi.`
          );
        } else if (res.mlFallbackError) {
          notifyError(res.mlFallbackError);
        }
      } catch (err) {
        if (!(err instanceof ApiException)) {
          return;
        }

        const code = err.payload.code;

        if (code === 'VALIDATION_ERROR') {
          setInputError(err.payload.message);
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          return;
        }

        if (code === 'FORBIDDEN') {
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          notifyError(err.payload);
          return;
        }

        if (!isIdempotencyProbe) {
          setMessages((prev) =>
            prev.map((m) =>
              m.messageId === tempMessageId
                ? Object.assign({}, m, {
                    deliveryStatus: 'failed' as const,
                    errorCode: code,
                    errorMessage: err.payload.message
                  })
                : m
            )
          );
        }

        if (code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
          return;
        }

        notifyError(err.payload);

        if (code === 'CONFLICT') {
          void syncIncrementalBackfill('Đồng bộ lại sau 409 CONFLICT');
        }
      }
    },
    [
      apiClient,
      conversationId,
      handleSessionExpired,
      notifyError,
      sessionExpired,
      sessionToken,
      syncIncrementalBackfill
    ]
  );

  useEffect(() => {
    if (
      !pendingPrompt ||
      pendingPrompt.id === lastConsumedPromptIdRef.current ||
      isLoadingSession ||
      !conversationId ||
      !sessionToken ||
      sessionExpired
    ) {
      return;
    }
    lastConsumedPromptIdRef.current = pendingPrompt.id;
    void dispatchSend(pendingPrompt.text);
    if (onPendingPromptConsumed) {
      onPendingPromptConsumed(pendingPrompt.id);
    }
  }, [
    conversationId,
    dispatchSend,
    isLoadingSession,
    onPendingPromptConsumed,
    pendingPrompt,
    sessionExpired,
    sessionToken
  ]);

  const handleFormSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void dispatchSend(draftText);
  };

  const handleRetryMessage = (failedItem: WidgetMessageItem): void => {
    if (!failedItem.clientMessageId) {
      return;
    }
    void dispatchSend(failedItem.content, failedItem.clientMessageId, true, false);
  };

  const handleRequestHandoff = async (): Promise<void> => {
    if (!conversationId || !sessionToken || sessionExpired) {
      return;
    }
    setBannerError(null);
    try {
      const updated = await apiClient.requestHandoff(
        conversationId,
        sessionToken,
        'Khách hàng bấm nút Gặp nhân viên tư vấn trên Widget'
      );
      setConversationStatus(updated.status);
      writeStoredGuestSession({
        sessionToken,
        conversationId,
        status: updated.status
      });
      setSyncNotice('Đã chuyển cuộc hội thoại sang hàng đợi nhân viên tư vấn.');
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    }
  };

  const handleStartNewSessionClick = async (): Promise<void> => {
    clearStoredGuestSession();
    await startFreshSession();
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (lịch sử phiên cũ đã được tách sạch).');
  };

  const renderSuggestedProductCard = (
    product: SuggestedProductDto,
    index: number
  ): React.ReactElement => {
    const rawSku = (product.sku || product.code || '').trim();
    const displaySku = rawSku || 'Chưa rõ mã';
    const displayName = (product.name || '').trim() || 'Sản phẩm chưa cập nhật tên';
    const rawPrice = product.price ?? product.priceVnd;
    const hasValidPrice =
      typeof rawPrice === 'number' && Number.isFinite(rawPrice) && rawPrice >= 0;
    const hasValidStock =
      typeof product.stockQty === 'number' &&
      Number.isFinite(product.stockQty) &&
      product.stockQty >= 0;
    const sizes = product.attributes?.sizes ?? product.sizes ?? [];
    const colors = product.attributes?.colors ?? product.colors ?? [];
    const cardKey = product.id || rawSku || `suggested_${index}`;

    return (
      <div
        key={cardKey}
        className="product-card"
        data-testid={`suggested-product-${rawSku || index}`}
      >
        <div className="product-card-header">
          <span className="product-code">
            <ShoppingBag size={13} /> {displaySku}
          </span>
          <span className="product-price">
            {hasValidPrice
              ? `${(rawPrice as number).toLocaleString('vi-VN')}đ`
              : 'Chưa có dữ liệu giá'}
          </span>
        </div>
        <div className="product-name">
          {displayName}{' '}
          {product.isActive === false && (
            <span className="pill pill-inactive">Ngừng bán</span>
          )}
        </div>
        <div className="product-meta">
          <span>Size: {sizes.length > 0 ? sizes.join(', ') : 'Đang cập nhật'}</span>
          <span>Màu: {colors.length > 0 ? colors.join(', ') : 'Đang cập nhật'}</span>
          <span>
            Tồn kho:{' '}
            {hasValidStock
              ? product.stockQty === 0
                ? 'Hết hàng (0)'
                : `Còn ${product.stockQty}`
              : 'Chưa có dữ liệu tồn kho'}
          </span>
        </div>
        {rawSku.length > 0 && product.isActive !== false && (
          <button
            type="button"
            className="btn-link-xs"
            disabled={sessionExpired || conversationStatus === 'CLOSED'}
            onClick={() => {
              void dispatchSend(`Xem chi tiết ${rawSku}`);
            }}
          >
            Hỏi chi tiết {rawSku}
          </button>
        )}
      </div>
    );
  };

  const renderMessageBody = (msg: WidgetMessageItem): React.ReactElement => {
    const trimmed = (msg.content || '').trim();
    const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
    const hasQuickReplies = Boolean(msg.quickReplies && msg.quickReplies.length > 0);

    if (
      msg.senderType === 'BOT' &&
      trimmed.length === 0 &&
      !hasProducts &&
      !hasQuickReplies
    ) {
      return (
        <div className="bot-safe-fallback" data-testid="bot-safe-fallback">
          Hiện chưa đủ dữ liệu xác thực để trả lời câu hỏi này. Bạn có thể bấm
          &quot;Gặp nhân viên&quot; để được hỗ trợ trực tiếp.
        </div>
      );
    }

    const faqInfo = parseFaqContent(msg);
    if (faqInfo) {
      return (
        <div className="bot-faq-card" data-testid="bot-faq-answer">
          <div className="bot-faq-badge">
            <HelpCircle size={13} /> Chính sách / FAQ: {faqInfo.title}
          </div>
          <div className="msg-content">{faqInfo.body}</div>
        </div>
      );
    }

    return <div className="msg-content">{msg.content}</div>;
  };

  const isOverLimit = draftText.length > MAX_MESSAGE_LENGTH;
  const currentSeqDisplay = lastSeenSeqRef.current;

  return (
    <section className="panel widget-panel">
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} />
            <div>
              <h2>Chat Widget Khách hàng (widget-web)</h2>
              <div className="sub-meta">
                Mode: <code>{apiClient.mode.toUpperCase()}</code> | Phiên:{' '}
                <code>{conversationId || 'chưa có'}</code> | seq:{' '}
                <code>#{currentSeqDisplay}</code>
              </div>
            </div>
          </div>
          <div className="header-badges">
            <span className={`state-badge state-${conversationStatus.toLowerCase()}`}>
              {formatStateLabel(conversationStatus)}
            </span>
            <span
              className={`ws-badge ${
                faultConfig.simulateWsDisconnected ? 'ws-offline' : 'ws-online'
              }`}
            >
              {faultConfig.simulateWsDisconnected ? (
                <>
                  <WifiOff size={13} /> WS DISCONNECTED
                </>
              ) : (
                <>
                  <Wifi size={13} /> WS CONNECTED
                </>
              )}
            </span>
          </div>
        </div>
        <div className="header-actions-row">
          <span className="token-note">
            Auth: <code>Authorization: Guest &lt;token&gt;</code> (lưu{' '}
            <code>sessionStorage</code>)
          </span>
          <div className="btn-group">
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void syncIncrementalBackfill('Đồng bộ thủ công');
              }}
              disabled={!conversationId || sessionExpired}
            >
              <RefreshCw size={12} /> Đồng bộ afterSeq
            </button>
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleStartNewSessionClick();
              }}
            >
              <PlusCircle size={12} /> Hội thoại mới
            </button>
          </div>
        </div>
      </header>

      {faultConfig.simulateWsDisconnected && (
        <div className="alert-banner alert-warning">
          <WifiOff size={15} />
          <span>
            Mất kết nối WebSocket (/ws/chat). Tin nhắn vẫn gửi qua REST và sẽ tự động bù
            bằng <code>afterSeq</code> khi có mạng lại.
          </span>
        </div>
      )}

      {syncNotice && (
        <div className="alert-banner alert-success">
          <CheckCircle2 size={15} />
          <span>{syncNotice}</span>
        </div>
      )}

      {bannerError && (
        <div className="alert-banner alert-error" role="alert">
          <AlertTriangle size={15} />
          <div className="banner-error-body">
            <div>
              <strong>[{bannerError.code}]</strong> {bannerError.message}{' '}
              <span className="req-id">(reqId: {bannerError.requestId})</span>
            </div>
            {(sessionExpired || bannerError.code === 'NOT_FOUND') && (
              <button
                type="button"
                className="btn-new-session"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={13} /> Bắt đầu phiên mới
              </button>
            )}
            {bannerError.code === 'ML_UNAVAILABLE' && (
              <div className="ml-fallback-actions" data-testid="ml-unavailable-fallback">
                <span>Tin nhắn của bạn vẫn được giữ an toàn, không bị mất.</span>
                {conversationStatus === 'BOT_ACTIVE' && !sessionExpired ? (
                  <button
                    type="button"
                    className="btn-handoff"
                    data-testid="btn-fallback-handoff"
                    onClick={() => {
                      void handleRequestHandoff();
                    }}
                  >
                    <Headset size={13} /> Chuyển nhân viên hỗ trợ
                  </button>
                ) : conversationStatus === 'WAITING_AGENT' ? (
                  <span className="ml-fallback-waiting">
                    Hội thoại đã được đưa vào hàng đợi nhân viên tư vấn.
                  </span>
                ) : null}
              </div>
            )}
          </div>
        </div>
      )}

      <div className="messages-container">
        {isLoadingSession ? (
          <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
        ) : messages.length === 0 ? (
          <div className="empty-state">
            Chưa có tin nhắn nào. Hãy nhập câu hỏi hoặc bấm hỏi từ Danh mục sản phẩm.
          </div>
        ) : (
          messages.map((msg) => {
            const isRetryable =
              msg.deliveryStatus === 'failed' &&
              !sessionExpired &&
              conversationStatus !== 'CLOSED' &&
              msg.errorCode !== 'SESSION_EXPIRED' &&
              msg.errorCode !== 'NOT_FOUND' &&
              Boolean(msg.clientMessageId);

            const isClarify =
              msg.decision === 'CLARIFY' || msg.replyKind === 'CLARIFY';

            return (
              <div
                key={msg.messageId}
                data-testid="chat-message"
                data-seq={msg.sequenceNo}
                data-status={msg.deliveryStatus}
                className={`msg-row msg-${msg.senderType.toLowerCase()} msg-delivery-${msg.deliveryStatus}`}
              >
                <div className="msg-bubble">
                  <div className="msg-meta">
                    <span className="msg-sender">
                      {msg.senderName || defaultSenderName(msg.senderType)}
                    </span>
                    <span className="msg-seq">
                      {msg.deliveryStatus === 'acked'
                        ? `seq #${msg.sequenceNo}`
                        : 'chờ cấp seq'}{' '}
                      • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                    </span>
                  </div>

                  {renderMessageBody(msg)}

                  {msg.senderType === 'CUSTOMER' && (
                    <div className="delivery-status-row">
                      {msg.deliveryStatus === 'pending' && (
                        <span className="delivery-pill delivery-pending">
                          <Clock size={11} /> Đang gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'acked' && (
                        <span className="delivery-pill delivery-acked">
                          <CheckCircle2 size={11} /> Đã gửi
                        </span>
                      )}
                      {msg.deliveryStatus === 'failed' && (
                        <span className="delivery-pill delivery-failed">
                          <AlertTriangle size={11} /> Gửi thất bại
                        </span>
                      )}
                      {isRetryable && (
                        <button
                          type="button"
                          className="btn-retry-xs"
                          onClick={() => handleRetryMessage(msg)}
                        >
                          <RotateCcw size={11} /> Thử lại
                        </button>
                      )}
                    </div>
                  )}

                  {msg.suggestedProducts && msg.suggestedProducts.length > 0 && (
                    <div
                      className="suggested-products-grid"
                      data-testid="bot-suggested-products"
                    >
                      {msg.suggestedProducts.map(renderSuggestedProductCard)}
                    </div>
                  )}

                  {msg.quickReplies && msg.quickReplies.length > 0 && (
                    <div
                      className="quick-replies-section"
                      data-testid="bot-quick-replies"
                    >
                      {isClarify && (
                        <div className="clarify-hint" data-testid="bot-clarify-hint">
                          Cần làm rõ thêm — chọn nhanh gợi ý bên dưới:
                        </div>
                      )}
                      <div className="quick-replies-wrap">
                        {msg.quickReplies.map((qr) => (
                          <button
                            key={qr}
                            type="button"
                            data-testid="quick-reply-btn"
                            className="quick-reply-chip"
                            disabled={sessionExpired || conversationStatus === 'CLOSED'}
                            onClick={() => {
                              void dispatchSend(qr);
                            }}
                          >
                            {qr}
                          </button>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              </div>
            );
          })
        )}
        <div ref={messagesEndRef} />
      </div>

      {apiClient.mode === 'mock' && (
        <div className="idempotency-bar">
          <span className="idem-label">
            Kiểm thử Idempotency (<code>clientMessageId</code>):
          </span>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={!lastAttempt || sessionExpired}
            onClick={() => {
              if (lastAttempt) {
                void dispatchSend(
                  lastAttempt.content,
                  lastAttempt.clientMessageId,
                  false,
                  true
                );
              }
            }}
          >
            <Copy size={12} /> Replay cùng Key (200)
          </button>
          <button
            type="button"
            className="btn-secondary-xs"
            disabled={!lastAttempt || sessionExpired}
            onClick={() => {
              if (lastAttempt) {
                const altered = `${lastAttempt.content} [nội dung khác]`;
                void dispatchSend(altered, lastAttempt.clientMessageId, false, true);
              }
            }}
          >
            <AlertTriangle size={12} /> Conflict cùng Key (409)
          </button>
        </div>
      )}

      <div className="composer-wrapper">
        {inputError && (
          <div
            className="input-inline-error"
            role="alert"
            data-testid="input-validation-error"
          >
            <AlertTriangle size={13} /> {inputError}
          </div>
        )}
        <form className="chat-composer" onSubmit={handleFormSubmit}>
          <input
            type="text"
            aria-label="Nội dung tin nhắn"
            className={`chat-input ${inputError || isOverLimit ? 'chat-input-invalid' : ''}`}
            placeholder={
              sessionExpired
                ? 'Phiên đã hết hạn — bấm "Bắt đầu phiên mới" để tiếp tục'
                : conversationStatus === 'CLOSED'
                  ? 'Hội thoại đã CLOSED — bấm "Hội thoại mới" để tạo phiên khác'
                  : 'Nhập câu hỏi (ví dụ: Tìm áo thun đen size L dưới 300k)...'
            }
            value={draftText}
            onChange={(e) => {
              setDraftText(e.target.value);
              if (inputError) {
                setInputError(null);
              }
            }}
            disabled={isLoadingSession || sessionExpired}
          />
          <span
            data-testid="char-counter"
            className={`char-counter ${isOverLimit ? 'char-counter-over' : ''}`}
          >
            {draftText.length}/{MAX_MESSAGE_LENGTH}
          </span>
          <button
            type="submit"
            className="btn-primary"
            disabled={isLoadingSession || sessionExpired}
          >
            <Send size={15} /> Gửi
          </button>
          <button
            type="button"
            className="btn-handoff"
            disabled={
              isLoadingSession ||
              sessionExpired ||
              !conversationId ||
              conversationStatus === 'CLOSED' ||
              conversationStatus === 'WAITING_AGENT' ||
              conversationStatus === 'AGENT_ACTIVE'
            }
            onClick={() => {
              void handleRequestHandoff();
            }}
          >
            <Headset size={15} /> Gặp nhân viên
          </button>
        </form>
      </div>
    </section>
  );
};
```

---

### D.5. File `frontend/src/App.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/App.tsx` bằng khối code dưới đây.**

```typescript
import { useEffect, useRef, useState } from 'react';
import {
  Columns,
  Cpu,
  Gauge,
  LayoutDashboard,
  MessageSquare,
  RotateCcw,
  ShieldOff,
  Store,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  CatalogProductDto,
  MockNetworkFaultConfig
} from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { getApiMode } from './services/chatApiClient';
import { ChatWidget, type PendingChatPrompt } from './components/ChatWidget';
import { AdminDashboard } from './components/AdminDashboard';
import { ProductCatalog } from './components/storefront/ProductCatalog';

type ViewMode = 'STOREFRONT' | 'SPLIT' | 'WIDGET_ONLY' | 'ADMIN_ONLY';

export default function App() {
  const apiMode = getApiMode();
  const isRealMode = apiMode === 'real';
  const [viewMode, setViewMode] = useState<ViewMode>('STOREFRONT');
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
  const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
  const promptCounterRef = useRef<number>(0);

  useEffect(() => {
    setFaultConfig(getFaultConfig());
  }, [syncRevision]);

  const handleToggleFault = (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ): void => {
    const nextValue = !faultConfig[key];
    const patch: Partial<MockNetworkFaultConfig> = {};
    patch[key] = nextValue;
    const updated = updateFaultConfig(patch);
    setFaultConfig(updated);
  };

  const handleLatencyChange = (ms: number): void => {
    const updated = updateFaultConfig({ artificialLatencyMs: ms });
    setFaultConfig(updated);
  };

  const handleResetMockData = (): void => {
    resetAllMockData();
    setFaultConfig(getFaultConfig());
    setLastWidgetError(null);
    setPendingPrompt(null);
    setSyncRevision((prev) => prev + 1);
  };

  const handleAskProduct = (product: CatalogProductDto): void => {
    promptCounterRef.current += 1;
    setPendingPrompt({
      id: promptCounterRef.current,
      text: `Hỏi thông tin chi tiết sản phẩm ${product.sku} (${product.name})`
    });
    if (viewMode === 'ADMIN_ONLY') {
      setViewMode('STOREFRONT');
    }
  };

  return (
    <div className="app-shell">
      <header className="top-simulator-bar">
        <div className="brand-block">
          <h1>
            AI Team 4 — Tuần 3 Storefront Catalog &amp; Bot Auto-Reply (TV3: Lê Trí Anh){' '}
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </h1>
          <p>
            {isRealMode
              ? 'Storefront và Chat Widget đang gọi REST thật (/api/v1/products, /api/v1/conversations) qua Vite proxy.'
              : 'Chế độ Mock cục bộ (VITE_API_MODE=mock) với 24 sản phẩm demo, phản hồi Bot (SP/FAQ/CLARIFY) và giả lập 503 ML_UNAVAILABLE.'}
          </p>
        </div>

        <div className="view-mode-switch">
          <button
            type="button"
            className={`mode-btn ${viewMode === 'STOREFRONT' ? 'active' : ''}`}
            onClick={() => setViewMode('STOREFRONT')}
          >
            <Store size={14} /> Cửa hàng + Chat (W3)
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'SPLIT' ? 'active' : ''}`}
            onClick={() => setViewMode('SPLIT')}
          >
            <Columns size={14} /> Song song (Widget + Admin)
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'WIDGET_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('WIDGET_ONLY')}
          >
            <MessageSquare size={14} /> Chỉ Chat Widget
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'ADMIN_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('ADMIN_ONLY')}
          >
            <LayoutDashboard size={14} /> Chỉ Admin Console
          </button>
        </div>

        <div className="fault-controls">
          <button
            type="button"
            className={`fault-btn ${
              faultConfig.simulateWsDisconnected ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateWsDisconnected')}
          >
            {faultConfig.simulateWsDisconnected ? (
              <WifiOff size={14} />
            ) : (
              <Wifi size={14} />
            )}
            {faultConfig.simulateWsDisconnected
              ? 'WS: Đang ngắt (Bấm để nối & Backfill)'
              : 'WS: Đang nối (/ws/chat)'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => handleToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} /> ML Service: {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${
              faultConfig.simulateSessionExpired ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateSessionExpired')}
          >
            <ShieldOff size={14} /> Token:{' '}
            {faultConfig.simulateSessionExpired ? '401 Hết hạn' : 'Hợp lệ'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            className={`fault-btn ${
              faultConfig.simulateRateLimited ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateRateLimited')}
          >
            <Gauge size={14} /> Rate Limit:{' '}
            {faultConfig.simulateRateLimited ? '429 Chặn' : 'Bình thường'}
          </button>

          <label className="latency-select">
            <Gauge size={13} /> Độ trễ:
            <select
              disabled={isRealMode}
              value={faultConfig.artificialLatencyMs}
              onChange={(e) => handleLatencyChange(Number(e.target.value))}
            >
              <option value={0}>0ms</option>
              <option value={250}>250ms</option>
              <option value={1200}>1200ms (Test Claim Race)</option>
            </select>
          </label>

          <button
            type="button"
            disabled={isRealMode}
            className="btn-reset-all"
            onClick={handleResetMockData}
          >
            <RotateCcw size={14} /> Reset Mock Data
          </button>
        </div>

        {lastWidgetError && (
          <div className="global-error-strip">
            Lỗi Widget gần nhất: <code>{lastWidgetError.code}</code> —{' '}
            {lastWidgetError.message}
          </div>
        )}
      </header>

      <main className={`workspace-grid mode-${viewMode.toLowerCase()}`}>
        {viewMode === 'STOREFRONT' && (
          <ProductCatalog
            onAskProduct={handleAskProduct}
            syncRevision={syncRevision}
          />
        )}
        {(viewMode === 'STOREFRONT' ||
          viewMode === 'SPLIT' ||
          viewMode === 'WIDGET_ONLY') && (
          <ChatWidget
            faultConfig={faultConfig}
            syncRevision={syncRevision}
            onErrorNotice={(err) => setLastWidgetError(err)}
            pendingPrompt={pendingPrompt}
            onPendingPromptConsumed={() => setPendingPrompt(null)}
          />
        )}
        {(viewMode === 'SPLIT' || viewMode === 'ADMIN_ONLY') && (
          <AdminDashboard syncRevision={syncRevision} />
        )}
      </main>
    </div>
  );
}
```

---

### D.6. File `frontend/src/main.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/main.tsx` bằng khối code dưới đây.**

```typescript
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './styles.css';
import './styles/storefront.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
```

---

### D.7. File `frontend/src/components/ChatWidget.test.tsx` (`[MODIFY]` — Ghi đè toàn bộ file, 10 test cases)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `frontend/src/components/ChatWidget.test.tsx` bằng khối code dưới đây.**

```typescript
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget, mergeWidgetMessages } from './ChatWidget';
import {
  ApiException,
  MAX_MESSAGE_LENGTH,
  type MockNetworkFaultConfig,
  type RestSendMessageResponse,
  type WidgetMessageItem
} from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function createDeferred<T>() {
  let resolveFn!: (value: T) => void;
  let rejectFn!: (reason?: unknown) => void;
  const promise = new Promise<T>((resolve, reject) => {
    resolveFn = resolve;
    rejectFn = reject;
  });
  return { promise, resolve: resolveFn, reject: rejectFn };
}

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_test_1',
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'msg_srv_default',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      createdAt: '2026-11-01T10:00:00.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('ChatWidget W2 + W3 (REST Mục 8, Optimistic UI, Bot Replies, Fallback 503)', () => {
  it('hiển thị trạng thái pending khi đang gửi và chuyển sang acked sau khi server xác nhận', async () => {
    const deferred = createDeferred<RestSendMessageResponse>();
    const sendMessage = vi.fn().mockReturnValue(deferred.promise);
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Xin chào shop' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByText('Đang gửi')).toBeInTheDocument();
    expect(screen.getByText('Xin chào shop')).toBeInTheDocument();

    deferred.resolve({
      messageId: 'srv_msg_1',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      createdAt: '2026-11-01T10:00:05.000Z'
    });

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });
    expect(screen.queryByText('Đang gửi')).not.toBeInTheDocument();
    expect(screen.getByText('Xin chào shop')).toBeInTheDocument();
    const items = screen.getAllByTestId('chat-message');
    expect(items).toHaveLength(1);
    expect(items[0]).toHaveAttribute('data-seq', '1');
    expect(items[0]).toHaveAttribute('data-status', 'acked');
  });

  it('chuyển trạng thái failed khi lỗi 429 và bấm Thử lại giữ nguyên clientMessageId', async () => {
    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(429, {
          code: 'RATE_LIMITED',
          message: 'Gửi quá nhanh, chờ giây lát.',
          requestId: 'req_429'
        })
      )
      .mockResolvedValueOnce({
        messageId: 'srv_msg_retry_1',
        conversationId: 'conv_test_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'Phí giao hàng bao nhiêu?',
        createdAt: '2026-11-01T10:01:00.000Z'
      });
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Phí giao hàng bao nhiêu?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByText('Gửi thất bại')).toBeInTheDocument();
    const retryBtn = screen.getByRole('button', { name: /Thử lại/i });
    expect(retryBtn).toBeInTheDocument();

    const firstPayload = sendMessage.mock.calls[0][2] as {
      clientMessageId: string;
      content: string;
    };

    fireEvent.click(retryBtn);

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });
    expect(sendMessage).toHaveBeenCalledTimes(2);
    const secondPayload = sendMessage.mock.calls[1][2] as {
      clientMessageId: string;
      content: string;
    };
    expect(secondPayload.clientMessageId).toBe(firstPayload.clientMessageId);
    expect(secondPayload.content).toBe('Phí giao hàng bao nhiêu?');
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
  });

  it('F5 backfill qua GET /messages?afterSeq=0 theo vòng lặp hasMore, loại trùng messageId và sắp xếp tăng dần sequenceNo', async () => {
    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_saved',
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE'
      })
    );

    const createGuestSession = vi.fn();
    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_saved',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin số 2',
            createdAt: '2026-11-01T10:00:02.000Z'
          },
          {
            messageId: 'm_1',
            conversationId: 'conv_saved',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Tin số 1',
            createdAt: '2026-11-01T10:00:01.000Z'
          }
        ],
        nextSeq: 2,
        hasMore: true
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_saved',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_saved',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin số 2',
            createdAt: '2026-11-01T10:00:02.000Z'
          },
          {
            messageId: 'm_3',
            conversationId: 'conv_saved',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin số 3',
            createdAt: '2026-11-01T10:00:03.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: false
      });

    const client = createFakeClient({ createGuestSession, getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    await waitFor(() => {
      expect(screen.getAllByTestId('chat-message')).toHaveLength(3);
    });

    expect(createGuestSession).not.toHaveBeenCalled();
    expect(getMessages).toHaveBeenCalledTimes(2);
    expect(getMessages).toHaveBeenNthCalledWith(1, 'conv_saved', 'tok_saved', 0);
    expect(getMessages).toHaveBeenNthCalledWith(2, 'conv_saved', 'tok_saved', 2);

    const seqs = screen
      .getAllByTestId('chat-message')
      .map((el) => el.getAttribute('data-seq'));
    expect(seqs).toEqual(['1', '2', '3']);
  });

  it('validate inline 400 cho nội dung rỗng và vượt 1000 ký tự kèm bộ đếm ký tự', async () => {
    const sendMessage = vi.fn();
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: '   ' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(screen.getByTestId('input-validation-error')).toBeInTheDocument();
    expect(sendMessage).not.toHaveBeenCalled();

    const tooLong = 'a'.repeat(MAX_MESSAGE_LENGTH + 1);
    fireEvent.change(input, { target: { value: tooLong } });
    expect(screen.getByTestId('char-counter')).toHaveTextContent(
      `${MAX_MESSAGE_LENGTH + 1}/${MAX_MESSAGE_LENGTH}`
    );

    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(screen.getByTestId('input-validation-error')).toHaveTextContent('1000');
    expect(sendMessage).not.toHaveBeenCalled();
  });

  it('xử lý 401 SESSION_EXPIRED: xóa sessionStorage, khóa gửi và không tự chuyển lịch sử cũ sang phiên mới', async () => {
    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_old',
        conversationId: 'conv_old',
        status: 'BOT_ACTIVE'
      })
    );

    const createGuestSession = vi.fn().mockResolvedValue({
      sessionToken: 'tok_fresh',
      conversationId: 'conv_fresh',
      status: 'BOT_ACTIVE'
    });

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_old',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'old_m_1',
            conversationId: 'conv_old',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới',
            createdAt: '2026-11-01T09:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_fresh',
        status: 'BOT_ACTIVE',
        messages: [],
        nextSeq: 0,
        hasMore: false
      });

    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(401, {
        code: 'SESSION_EXPIRED',
        message: 'Phiên guest đã hết hạn.',
        requestId: 'req_401'
      })
    );

    const client = createFakeClient({
      createGuestSession,
      getMessages,
      sendMessage
    });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    expect(
      await screen.findByText('Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới')
    ).toBeInTheDocument();

    const input = screen.getByLabelText('Nội dung tin nhắn');
    fireEvent.change(input, { target: { value: 'Thử gửi khi token hết hạn' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    const newSessionBtn = await screen.findByRole('button', {
      name: /Bắt đầu phiên mới/i
    });
    expect(newSessionBtn).toBeInTheDocument();
    expect(window.sessionStorage.getItem('ai_chat_guest_session_v1')).toBeNull();
    expect(createGuestSession).not.toHaveBeenCalled();
    expect(input).toBeDisabled();

    fireEvent.click(newSessionBtn);

    await waitFor(() => {
      expect(createGuestSession).toHaveBeenCalledTimes(1);
    });
    await waitFor(() => {
      expect(
        screen.queryByText('Lịch sử phiên cũ tuyệt đối không chuyển sang phiên mới')
      ).not.toBeInTheDocument();
    });
    const storedRaw = window.sessionStorage.getItem('ai_chat_guest_session_v1');
    expect(storedRaw).toContain('conv_fresh');
  });

  it('mergeWidgetMessages thay thế bubble temp lạc quan khi bản acked khớp clientMessageId', () => {
    const tempItem: WidgetMessageItem = {
      messageId: 'temp:key_1',
      conversationId: 'conv_1',
      sequenceNo: Number.MAX_SAFE_INTEGER,
      clientMessageId: 'key_1',
      senderType: 'CUSTOMER',
      senderName: 'Bạn',
      content: 'Hello',
      createdAt: '2026-11-01T10:00:00.000Z',
      deliveryStatus: 'pending'
    };
    const ackedItem: WidgetMessageItem = {
      messageId: 'srv_1',
      conversationId: 'conv_1',
      sequenceNo: 5,
      clientMessageId: 'key_1',
      senderType: 'CUSTOMER',
      senderName: 'Bạn',
      content: 'Hello',
      createdAt: '2026-11-01T10:00:01.000Z',
      deliveryStatus: 'acked'
    };

    const merged = mergeWidgetMessages([tempItem], [ackedItem]);
    expect(merged).toHaveLength(1);
    expect(merged[0].messageId).toBe('srv_1');
    expect(merged[0].deliveryStatus).toBe('acked');
    expect(merged[0].sequenceNo).toBe(5);
  });

  it('hiển thị thẻ sản phẩm gợi ý và hiển thị an toàn khi thiếu dữ liệu giá/tồn kho', async () => {
    const getMessages = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'bot_prod_1',
          conversationId: 'conv_test_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content: 'Mình tìm thấy 2 mẫu phù hợp:',
          createdAt: '2026-11-08T09:00:00.000Z',
          suggestedProducts: [
            {
              id: 'prod_01',
              sku: 'SP001',
              name: 'Áo Thun Cotton Basic',
              price: 199000,
              stockQty: 24,
              sizes: ['M', 'L'],
              colors: ['đen']
            },
            {
              id: 'prod_missing',
              sku: 'SP999',
              name: 'Mẫu chưa cập nhật giá tồn',
              price: null,
              stockQty: null
            }
          ],
          quickReplies: []
        },
        {
          messageId: 'bot_empty_1',
          conversationId: 'conv_test_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: '   ',
          createdAt: '2026-11-08T09:00:05.000Z',
          suggestedProducts: [],
          quickReplies: []
        }
      ],
      nextSeq: 2,
      hasMore: false
    });
    const client = createFakeClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const cardFull = await screen.findByTestId('suggested-product-SP001');
    expect(cardFull).toHaveTextContent(/199[.,]000đ/);
    expect(cardFull).toHaveTextContent('Còn 24');

    const cardMissing = screen.getByTestId('suggested-product-SP999');
    expect(cardMissing).toHaveTextContent('Chưa có dữ liệu giá');
    expect(cardMissing).toHaveTextContent('Chưa có dữ liệu tồn kho');

    expect(screen.getByTestId('bot-safe-fallback')).toBeInTheDocument();
  });

  it('hiển thị thẻ FAQ chuẩn và nút quick-reply CLARIFY bấm để gửi tiếp', async () => {
    const getMessages = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'bot_faq_1',
          conversationId: 'conv_test_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content:
            '[Phí giao hàng tiêu chuẩn] Phí giao hàng đồng giá 25.000đ nội thành.',
          createdAt: '2026-11-08T09:05:00.000Z',
          replyKind: 'FAQ',
          faqTitle: 'Phí giao hàng tiêu chuẩn',
          suggestedProducts: [],
          quickReplies: []
        },
        {
          messageId: 'bot_clarify_1',
          conversationId: 'conv_test_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Bạn muốn hỏi cụ thể mục nào về giao hàng?',
          createdAt: '2026-11-08T09:05:02.000Z',
          replyKind: 'CLARIFY',
          decision: 'CLARIFY',
          suggestedProducts: [],
          quickReplies: ['Phí giao hàng bao nhiêu?', 'Giao hàng mất bao lâu?']
        }
      ],
      nextSeq: 2,
      hasMore: false
    });
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'cust_qr_1',
      conversationId: 'conv_test_1',
      sequenceNo: 3,
      senderType: 'CUSTOMER',
      content: 'Phí giao hàng bao nhiêu?',
      createdAt: '2026-11-08T09:05:10.000Z'
    });
    const client = createFakeClient({ getMessages, sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const faqBlock = await screen.findByTestId('bot-faq-answer');
    expect(faqBlock).toHaveTextContent('Phí giao hàng tiêu chuẩn');
    expect(faqBlock).toHaveTextContent('25.000đ nội thành');

    expect(screen.getByTestId('bot-clarify-hint')).toBeInTheDocument();
    const qrButtons = screen.getAllByTestId('quick-reply-btn');
    expect(qrButtons).toHaveLength(2);

    fireEvent.click(qrButtons[0]);

    await waitFor(() => {
      expect(sendMessage).toHaveBeenCalledTimes(1);
    });
    const payload = sendMessage.mock.calls[0][2] as { content: string };
    expect(payload.content).toBe('Phí giao hàng bao nhiêu?');
  });

  it('hiển thị an toàn khi 503 ML_UNAVAILABLE: không mất tin khách và cho phép chuyển nhân viên', async () => {
    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(503, {
        code: 'ML_UNAVAILABLE',
        message: 'Dịch vụ AI tạm thời không phản hồi (503).',
        requestId: 'req_503'
      })
    );
    const requestHandoff = vi.fn().mockResolvedValue({
      conversationId: 'conv_test_1',
      status: 'WAITING_AGENT'
    });
    const client = createFakeClient({ sendMessage, requestHandoff });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });

    fireEvent.change(input, { target: { value: 'Tư vấn áo khoác chống nước' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByTestId('ml-unavailable-fallback')).toBeInTheDocument();
    expect(screen.getByText('Tư vấn áo khoác chống nước')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Thử lại/i })).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('btn-fallback-handoff'));

    await waitFor(() => {
      expect(requestHandoff).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByText('CHỜ NHÂN VIÊN')).toBeInTheDocument();
  });

  it('tự động gửi câu hỏi kèm SKU đúng 1 lần khi nhận pendingPrompt từ Storefront', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'msg_from_store_1',
      conversationId: 'conv_test_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Hỏi thông tin chi tiết sản phẩm SP004 (Áo Sơ Mi Oxford Tay Dài)',
      createdAt: '2026-11-08T10:15:00.000Z'
    });
    const onConsumed = vi.fn();
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        pendingPrompt={{
          id: 42,
          text: 'Hỏi thông tin chi tiết sản phẩm SP004 (Áo Sơ Mi Oxford Tay Dài)'
        }}
        onPendingPromptConsumed={onConsumed}
      />
    );

    await waitFor(() => {
      expect(sendMessage).toHaveBeenCalledTimes(1);
    });
    const sent = sendMessage.mock.calls[0][2] as { content: string };
    expect(sent.content).toContain('SP004');
    expect(onConsumed).toHaveBeenCalledWith(42);
  });
});
```

---

### D.8. File `README.md` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ nội dung file `README.md` ở thư mục gốc bằng khối nội dung dưới đây.**

````markdown
# ai-team4-project — Hệ thống Web Chat CSKH & Tư vấn Sản phẩm Tích hợp AI (Nhóm 4)

Dự án đồ án giữa kỳ / xây dựng hệ thống Web Chat Thương mại Điện tử kết hợp Trợ lý AI phân loại ý định (Intent Classification), trích xuất thuộc tính sản phẩm (Slot Extraction) và chuyển tiếp liền mạch sang nhân viên tư vấn (Human Handoff).

## Phân công Thành viên (Nhóm 4)

| Thành viên | Vai trò chính | Phụ trách kỹ thuật |
| :--- | :--- | :--- |
| **TV1 — Bảo** | AI / ML Lead | Bộ dữ liệu huấn luyện, fastText, đánh giá mô hình, FastAPI `/predict` |
| **TV2 — Dũng** | Backend Lead | Spring Boot, PostgreSQL, REST + WebSocket STOMP `/ws/chat`, State Machine & Decision Engine |
| **TV3 — Lê Trí Anh** | Frontend Lead | Wireframe, kịch bản hành trình, React Storefront + `widget-web` & `admin-web`, STOMP/Backfill client |
| **TV4 — Lê Bá Tùng Dương** | Data & QA Coordinator | Chuẩn hóa dữ liệu, bảo mật/E2E/RTM, tổng hợp `AI_Usage_Log` |

## Cấu trúc Mã nguồn & Tài liệu (Tuần 1 – Tuần 3 / TV3)

- `TaiLieu/`: Đặc tả bài toán (`Đặc tả Bài Toán.pdf` v2.0) và hướng dẫn đồ án (`AI_Midterm_Project.pdf`).
- `docs/HuongDan_MASTER_Plan.md`: Kiến trúc đích Frontend theo mô hình Headless Hooks & `data-testid`.
- `docs/W1_TV3_Wireframe_Va_Scenarios.md`: Wireframe chi tiết cho Chat Widget, Staff/Admin Console và 8 kịch bản kiểm thử hành trình (`SC-01` đến `SC-08`).
- `frontend/`: Ứng dụng React + TypeScript + Vite gồm:
  - **Storefront Catalog (W3):** 24 sản phẩm demo (`SP001`–`SP024`) tải qua `GET /api/v1/products`, lọc theo danh mục & tìm kiếm, nút **"Hỏi Bot về sản phẩm này"** bắn thẳng câu hỏi kèm SKU sang `ChatWidget`.
  - **Chat Widget (W2–W3):** REST chuẩn Mục 8, Optimistic UI (`pending`/`acked`/`failed` + retry giữ nguyên `clientMessageId`), F5 backfill `afterSeq` vòng lặp `hasMore`, hiển thị thẻ sản phẩm gợi ý an toàn, thẻ FAQ, quick-reply `CLARIFY` và fallback `503 ML_UNAVAILABLE`.
  - **Admin Console (W1):** Hàng đợi handoff, claim, AI Inspector và CRUD Sản phẩm/FAQ.
- `AI_Usage_Log/`: Mẫu chuẩn 11 cột (`TEMPLATE.md`) và nhật ký thực tế từng tuần của thành viên.

## Hướng dẫn Chạy Frontend (Tuần 1 – Tuần 3 — Mock / Real REST)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173` (mặc định mở chế độ **Cửa hàng + Chat (W3)** hiển thị song song 24 sản phẩm demo và Chat Widget).

### Chuyển chế độ `VITE_API_MODE`
- Copy `frontend/.env.example` thành `frontend/.env.local`.
- `VITE_API_MODE=mock` (mặc định): Storefront & Chat Widget chạy qua `mockBackendService` chuẩn hóa theo REST Mục 8 (24 sản phẩm seed, FAQ, CLARIFY, 503 fallback), không cần Backend.
- `VITE_API_MODE=real`: Gọi trực tiếp `/api/v1/products`, `/api/v1/guest-sessions`, `/api/v1/conversations/...` qua Vite proxy tới `VITE_PROXY_TARGET` (mặc định `http://127.0.0.1:8080`).

### Lệnh kiểm tra chất lượng Frontend

```powershell
cd frontend
npx tsc --noEmit
npm test
npm run build
```

## Quy trình Ghi Nhật ký Sử dụng AI (`AI_Usage_Log`)

Mỗi lần sử dụng AI để sinh code, tài liệu hoặc gỡ lỗi, thành viên cập nhật ngay một dòng mới vào `AI_Usage_Log/W<tuần>_TV<số>_<TenKhongDau>_Log.md` theo đúng 11 cột trong `AI_Usage_Log/TEMPLATE.md`, tự tay chạy lệnh kiểm chứng thực tế và không tự động bịa đặt kết quả đánh giá.
````

---

## PHẦN E: KỊCH BẢN THỰC THI TUẦN TỰ (ATOMIC STEP-BY-STEP CHECKLIST)

Worker Model thực hiện tuần tự từ **Bước 1** đến **Bước 15** tại thư mục gốc `D:\A_Code\ai-team4-project`. Không bỏ bước; chỉ sang giai đoạn tiếp theo khi Checkpoint đạt 100%.

### Giai đoạn 1: Xác minh nền Tuần 2 & Nâng cấp Contracts + Seed 24 Sản phẩm (Bước 1–4)

- **Bước 1 — Xác minh trạng thái sạch sau `HuongDan 2.1.1.md`**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    Get-Item src\services\httpClient.ts, src\services\chatApiClient.ts, src\test\setup.ts | Select-Object Name, Length
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Cả 3 file nền W2 tồn tại và `npx tsc --noEmit` trả exit code `0`.

- **Bước 2 — Cập nhật `frontend/src/types/contracts.ts` (Ghi đè toàn bộ file)**
  - `[Thao tác]`: Ghi đè toàn bộ file `frontend/src/types/contracts.ts` theo **PHẦN D — Mục D.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\types\contracts.ts -Pattern "ProductAttributesDto|CatalogProductDto|SuggestedProductDto|ProductListQuery|BotReplyKind"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ 5 định danh mới, không xóa bất kỳ type W1/W2 nào.

- **Bước 3 — Mở rộng `frontend/src/mocks/seedData.ts` lên đúng 24 sản phẩm demo (Ghi đè toàn bộ file)**
  - `[Thao tác]`: Ghi đè toàn bộ file `frontend/src/mocks/seedData.ts` theo **PHẦN D — Mục D.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    (Select-String -Path D:\A_Code\ai-team4-project\frontend\src\mocks\seedData.ts -Pattern "sku: 'SP\d{3}'").Count
    ```
  - `[Tiêu chí Pass]`: Kết quả trả ra đúng **`24`**.

- **Bước 4 — Checkpoint Giai đoạn 1 (Typecheck giữ nguyên tương thích `mockBackendService.ts` & `AdminDashboard.tsx`)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi biên dịch TypeScript.

---

### Giai đoạn 2: Tầng API `realChatApiClient` / `chatApiClient` + Headless Hook `useCatalog` (Bước 5–8)

- **Bước 5 — Tạo `frontend/src/services/realChatApiClient.ts`**
  - `[Thao tác]`: Tạo file mới theo nguyên trạng **PHẦN C — Mục C.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\realChatApiClient.ts -Pattern "normalizeCatalogProduct|createRealChatApiClient|/api/v1/products"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ `normalizeCatalogProduct`, `createRealChatApiClient`, `/api/v1/products`.

- **Bước 6 — Cập nhật `frontend/src/services/chatApiClient.ts` (Ghi đè toàn bộ file)**
  - `[Thao tác]`: Ghi đè toàn bộ file `frontend/src/services/chatApiClient.ts` theo **PHẦN D — Mục D.3**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\chatApiClient.ts -Pattern "getProducts|createRealChatApiClient|inferBotReplyMeta"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 3 định danh `getProducts`, `createRealChatApiClient`, `inferBotReplyMeta`.

- **Bước 7 — Tạo Headless Hook `frontend/src/hooks/useCatalog.ts`**
  - `[Thao tác]`: Tạo file mới theo nguyên trạng **PHẦN C — Mục C.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\hooks\useCatalog.ts -Pattern "export const CATEGORY_OPTIONS|export function getCategoryLabel|export function useCatalog"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ 3 export chuẩn, file không chứa JSX.

- **Bước 8 — Tạo Storefront UI `ProductCard.tsx`, `ProductCatalog.tsx` và `storefront.css`**
  - `[Thao tác]`: Tạo 3 file mới theo nguyên trạng **PHẦN C — Mục C.3, C.4, C.5**:
    - `frontend/src/components/storefront/ProductCard.tsx`
    - `frontend/src/components/storefront/ProductCatalog.tsx`
    - `frontend/src/styles/storefront.css`
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\storefront\ProductCatalog.tsx, D:\A_Code\ai-team4-project\frontend\src\components\storefront\ProductCard.tsx -Pattern "catalog-grid|product-card-|Hỏi Bot về sản phẩm này"
    ```
  - `[Tiêu chí Pass]`: Đủ `catalog-grid`, `product-card-`, và nút `"Hỏi Bot về sản phẩm này"`.

---

### Giai đoạn 3: Hoàn thiện `ChatWidget`, Ghép Storefront vào `App.tsx` & `main.tsx` (Bước 9–11)

- **Bước 9 — Cập nhật `frontend/src/components/ChatWidget.tsx` (Ghi đè toàn bộ file)**
  - `[Thao tác]`: Ghi đè toàn bộ file `frontend/src/components/ChatWidget.tsx` theo **PHẦN D — Mục D.4**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.tsx -Pattern "PendingChatPrompt|bot-faq-answer|bot-clarify-hint|bot-safe-fallback|ml-unavailable-fallback|suggested-product-"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ 6 điểm đánh dấu hoàn thiện phản hồi Bot & fallback 503.

- **Bước 10 — Cập nhật `frontend/src/App.tsx` và `frontend/src/main.tsx` (Ghi đè toàn bộ file)**
  - `[Thao tác]`: Ghi đè toàn bộ `frontend/src/App.tsx` (**PHẦN D — Mục D.5**) và `frontend/src/main.tsx` (**PHẦN D — Mục D.6**).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\App.tsx, D:\A_Code\ai-team4-project\frontend\src\main.tsx -Pattern "ProductCatalog|pendingPrompt|storefront\.css"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ `ProductCatalog`, `pendingPrompt`, `storefront.css`.

- **Bước 11 — Cập nhật `ChatWidget.test.tsx`, tạo `ProductCatalog.test.tsx` và cập nhật `README.md`**
  - `[Thao tác]`:
    1. Ghi đè toàn bộ `frontend/src/components/ChatWidget.test.tsx` theo **PHẦN D — Mục D.7**.
    2. Tạo mới `frontend/src/components/storefront/ProductCatalog.test.tsx` theo **PHẦN C — Mục C.6**.
    3. Ghi đè toàn bộ `README.md` theo **PHẦN D — Mục D.8**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.test.tsx, D:\A_Code\ai-team4-project\frontend\src\components\storefront\ProductCatalog.test.tsx | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Cả 2 file test tồn tại và dung lượng > 0 byte.

---

### Giai đoạn 4: Nghiệm thu Toàn phần & Ghi Nhật ký AI Tuần 3 (Bước 12–15)

- **Bước 12 — Kiểm tra không phá vỡ `AdminDashboard.tsx` và `mockBackendService.ts`**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    Get-Item frontend\src\components\AdminDashboard.tsx, frontend\src\services\mockBackendService.ts | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Cả 2 file nguyên vẹn so với cuối Tuần 2 (không sửa breaking).

- **Bước 13 — Chạy kiểm thử tự động Vitest toàn dự án**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm test
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, **`2 passed` test files**, **`15 passed` tests** (`ChatWidget.test.tsx`: 10 tests, `ProductCatalog.test.tsx`: 5 tests).

- **Bước 14 — Checkpoint Cuối: Chạy đồng thời Typecheck + Vitest + Production Build**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`:
    1. `npx tsc --noEmit` → exit code `0`, 0 lỗi TypeScript strict (`noUnusedLocals`, `noUnusedParameters`).
    2. `npm test` → exit code `0`, `2 passed` files / `15 passed` tests.
    3. `npm run build` → exit code `0`, sinh `frontend/dist/index.html` và bundle không lỗi.

- **Bước 15 — Tạo & Cập nhật Nhật ký AI Tuần 3 (`AI_Usage_Log/W3_TV3_LeTriAnh_Log.md`)**
  - `[Thao tác]`:
    1. Tạo file `AI_Usage_Log/W3_TV3_LeTriAnh_Log.md` từ mẫu nguyên trạng tại **PHẦN C — Mục C.7**.
    2. Điền thời điểm thực thi thực tế, tên model thực thi và output thật từ **Bước 14** (`npx tsc --noEmit`, `npm test`, `npm run build`) vào dòng `AI-W3-TV3-002`.
    3. **Tuyệt đối giữ nguyên** tất cả các ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` (không tự bịa đặt nhận xét hoặc xác nhận cá nhân).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W3_TV3_LeTriAnh_Log.md
    Select-String -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W3_TV3_LeTriAnh_Log.md -Pattern "AI-W3-TV3-001|AI-W3-TV3-002"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, có đủ 11 cột chuẩn và cả 2 mã tương tác `AI-W3-TV3-001`, `AI-W3-TV3-002`.
