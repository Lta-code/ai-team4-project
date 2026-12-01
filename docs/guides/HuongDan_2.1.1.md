# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 2 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 2 (29/10–04/11/2026)** của **TV3 (Lê Trí Anh — Frontend Lead)** theo `TaiLieu/Đặc tả Bài Toán.pdf` v2.0 (Mục 8, Mục 11.4, Mục 13/W2) và bản Spec đã duyệt.
- **Triết lý thiết kế (Ponytail — Tối giản & Khớp hợp đồng):**
  1. Giữ nguyên **100%** kiểu dữ liệu W1 và `AdminDashboard.tsx` / `seedData.ts` (không sửa breaking sang màn hình quản trị).
  2. Tách đúng 2 file service gọn (`httpClient.ts` dùng native `fetch` + `chatApiClient.ts` chuyển đổi `VITE_API_MODE=mock|real`), không cài `axios`, không tạo thư mục adapter thừa.
  3. Nâng cấp `ChatWidget.tsx` chuẩn REST Mục 8 (`messageId`, `sequenceNo`, `status`, `nextSeq`, `hasMore`), Optimistic UI (`pending` / `acked` / `failed` + Thử lại giữ nguyên `clientMessageId`), validate inline `400 VALIDATION_ERROR` + bộ đếm ký tự, F5 backfill vòng lặp `hasMore`, và xử lý đủ 8 mã lỗi Mục 8.4 (đặc biệt `401 SESSION_EXPIRED`).
  4. Bộ 5 component tests Vitest + React Testing Library cho send state, retry idempotent, dedupe/sort + `hasMore`, inline `400`, và `401 SESSION_EXPIRED`.

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. Thực hiện tuần tự từ **Bước 1** đến **Bước 16** tại **PHẦN E** theo đúng thứ tự phụ thuộc.
2. Với các file `[NEW]` ở **PHẦN C**: copy nguyên trạng **100%** mã nguồn, không bỏ sót dòng nào.
3. Với các file `[MODIFY]` ở **PHẦN D**: chỉ sửa tại đúng điểm neo (Anchor) đã trích dẫn nguyên văn từ code hiện có trên repo.
4. Sau mỗi nhóm bước (Checkpoint), bắt buộc chạy lệnh PowerShell kiểm tra (`npx tsc --noEmit`, `npm test`, `npm run build`) trước khi đi tiếp.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & IMPORTS)

### A.1. Cây thư mục tác động (Tổng cộng 15 files: 7 `[NEW]`, 8 `[MODIFY]`)

```text
ai-team4-project/
├── README.md                                   [MODIFY] Bổ sung hướng dẫn Tuần 2 (mock/real mode, proxy, Vitest)
├── AI_Usage_Log/
│   └── W2_TV3_LeTriAnh_Log.md                  [NEW]    Nhật ký sử dụng AI Tuần 2 chuẩn 11 cột
└── frontend/
    ├── .env.example                            [NEW]    Cấu hình mẫu VITE_API_MODE, VITE_API_BASE_URL, VITE_PROXY_TARGET
    ├── package.json                            [MODIFY] Thêm script test + 4 devDependencies Vitest/RTL
    ├── vite.config.ts                          [MODIFY] Thêm proxy /api + cấu hình test jsdom
    └── src/
        ├── vite-env.d.ts                       [NEW]    Khai báo kiểu ImportMetaEnv cho Vite strict TS
        ├── types/
        │   └── contracts.ts                    [MODIFY] Giữ nguyên type W1; thêm REST Mục 8 DTO + WidgetMessageItem + ApiException
        ├── services/
        │   ├── httpClient.ts                   [NEW]    Native fetch wrapper + Authorization: Guest + timeout + map 8 lỗi Mục 8.4
        │   ├── chatApiClient.ts                [NEW]    Interface ChatApiClient + nhánh mock (adapter) / real
        │   └── mockBackendService.ts           [MODIFY] Thêm optional limit vào getMessagesAfterSeq + trả nextSeq, hasMore
        ├── test/
        │   └── setup.ts                        [NEW]    jest-dom matcher + polyfill scrollIntoView + cleanup sessionStorage
        ├── components/
        │   ├── ChatWidget.tsx                  [MODIFY] Dùng ChatApiClient, Optimistic UI, inline 400, backfill hasMore, 8 lỗi Mục 8.4
        │   └── ChatWidget.test.tsx             [NEW]    5 component tests bằng Vitest + React Testing Library
        ├── App.tsx                             [MODIFY] Hiển thị badge API Mode (MOCK/REAL), khóa nút fault-mock khi mode=real
        └── styles.css                          [MODIFY] Style cho pending/acked/failed, retry, char counter, inline error, expired box
```

**Các file giữ nguyên không chạm tới:** `frontend/tsconfig.json`, `frontend/index.html`, `frontend/src/main.tsx`, `frontend/src/mocks/seedData.ts`, `frontend/src/components/AdminDashboard.tsx`.

### A.2. Thư viện & Lệnh cài đặt (Cố định phiên bản tương thích `vite@5.4.10` & `react@18.3.1`)

Tại thư mục `D:\A_Code\ai-team4-project\frontend`, chạy chính xác lệnh sau trong PowerShell:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npm install --save-dev --save-exact vitest@2.1.8 jsdom@25.0.1 @testing-library/react@16.0.1 @testing-library/jest-dom@6.6.3
```

> Lưu ý: Không nâng `vitest` lên v3 để tránh xung đột peer dependency với `vite@5.4.10`.

### A.3. Bản đồ Import/Export (Import Map)

| File nguồn | Export cung cấp (Exact) | Import từ file khác |
| :--- | :--- | :--- |
| `frontend/src/types/contracts.ts` | Giữ nguyên 100% export W1 + **Named exports mới:** `MAX_MESSAGE_LENGTH`, `ApiException` (alias của `MockApiException`), `ChatDeliveryStatus`, `RestGuestSessionResponse`, `RestMessageDto`, `RestMessagesPageResponse`, `RestSendMessageRequest`, `RestSendMessageResponse`, `RestHandoffResponse`, `WidgetMessageItem` | Không import file nội bộ |
| `frontend/src/services/httpClient.ts` | **Named exports:** `ApiFetchOptions`, `normalizeHttpError`, `apiFetch` | `../types/contracts`: `ApiErrorCode`, `ApiErrorResponse`, `ApiException` |
| `frontend/src/services/mockBackendService.ts` | Giữ nguyên 100% export W1 (`getMessagesAfterSeq` thêm tham số optional `limit?: number` và trả thêm `nextSeq`, `hasMore`) | Giữ nguyên import W1 |
| `frontend/src/services/chatApiClient.ts` | **Named exports:** `ApiMode`, `ChatRealtimeUpdate`, `ChatApiClient`, `getApiMode`, `toRestMessage`, `createChatApiClient`, `chatApiClient` | `../types/contracts`: `ConversationState`, `MessageDto`, `RestGuestSessionResponse`, `RestHandoffResponse`, `RestMessageDto`, `RestMessagesPageResponse`, `RestSendMessageRequest`, `RestSendMessageResponse`<br>`./httpClient`: `apiFetch`<br>`./mockBackendService`: `createNewGuestSession`, `getMessagesAfterSeq`, `requestHumanHandoff`, `sendCustomerMessage`, `subscribeRealtime` |
| `frontend/src/components/ChatWidget.tsx` | **Named exports:** `ChatWidgetProps`, `mergeWidgetMessages`, `ChatWidget` | `'react'`: `React`, `{ useCallback, useEffect, useRef, useState }`<br>`'lucide-react'`: `{ AlertTriangle, CheckCircle2, Clock, Copy, Headset, MessageSquare, PlusCircle, RefreshCw, RotateCcw, Send, ShoppingBag, Wifi, WifiOff }`<br>`'../types/contracts'`: `ApiErrorResponse`, `ApiException`, `ConversationState`, `MAX_MESSAGE_LENGTH`, `MockNetworkFaultConfig`, `ProductDto`, `RestMessageDto`, `WidgetMessageItem`<br>`'../services/chatApiClient'`: `ChatApiClient`, `chatApiClient`<br>`'../services/mockBackendService'`: `generateClientMessageId` |
| `frontend/src/App.tsx` | **Default export:** `App` | Giữ nguyên import W1 + `./services/chatApiClient`: `getApiMode` |
| `frontend/src/test/setup.ts` | Side-effect test setup (không export) | `'@testing-library/jest-dom/vitest'`, `'@testing-library/react'` (`cleanup`), `'vitest'` (`afterEach`) |
| `frontend/src/components/ChatWidget.test.tsx` | Test suite Vitest (không export) | `'vitest'` (`describe`, `expect`, `it`, `vi`), `'@testing-library/react'` (`fireEvent`, `render`, `screen`, `waitFor`), `'./ChatWidget'` (`ChatWidget`, `mergeWidgetMessages`), `'../types/contracts'` (`ApiException`, `MAX_MESSAGE_LENGTH`, `MockNetworkFaultConfig`, `RestSendMessageResponse`), `'../services/chatApiClient'` (`ChatApiClient`) |

---

## PHẦN B: HỢP ĐỒNG DỮ LIỆU & KHUNG XƯƠNG HÀM (CONTRACTS & SKELETONS)

### B.1. Cấu trúc dữ liệu & State bổ sung (`frontend/src/types/contracts.ts`)

1. **Hằng số & Exception thống nhất:**
   - `MAX_MESSAGE_LENGTH = 1000` (dùng chung cho validation client + hiển thị bộ đếm ký tự).
   - `export { MockApiException as ApiException };` (1 class Exception duy nhất cho cả `mockBackendService`, `httpClient`, `ChatWidget`, `AdminDashboard`).
2. **Mở rộng tương thích ngược `BackfillMessagesResponse` (W1 → W2):**
   - Giữ `conversation`, `missedMessages`, `latestSeq`; bổ sung `nextSeq: number` và `hasMore: boolean`.
3. **Bộ DTO chuẩn REST Mục 8 (`Đặc tả Bài Toán.pdf` trang 33–36):**
   - `RestGuestSessionResponse`: `{ sessionId?: string; sessionToken: string; conversationId: string; status: ConversationState; expiresAt?: string }`
   - `RestMessageDto`: `{ messageId: string; conversationId: string; sequenceNo: number; clientMessageId?: string | null; senderType: SenderType; senderName?: string; content: string; createdAt: string; suggestedProducts?: ProductDto[]; quickReplies?: string[] }`
   - `RestMessagesPageResponse`: `{ conversationId: string; status?: ConversationState; messages: RestMessageDto[]; nextSeq: number; hasMore: boolean }`
   - `RestSendMessageRequest`: `{ clientMessageId: string; content: string }`
   - `RestSendMessageResponse`: kế thừa `RestMessageDto` (5 trường bắt buộc Mục 8.2: `messageId`, `conversationId`, `sequenceNo`, `senderType`, `createdAt`) + các trường optional phục vụ replay/mock (`isReplay?`, `conversationStatus?`, `immediateReply?`, `mlFallbackError?`).
   - `RestHandoffResponse`: `{ conversationId: string; status: ConversationState }`
4. **State hiển thị Optimistic UI trong `ChatWidget`:**
   - `ChatDeliveryStatus`: `'pending' | 'acked' | 'failed'`
   - `WidgetMessageItem`: kế thừa `RestMessageDto` + `{ deliveryStatus: ChatDeliveryStatus; errorCode?: ApiErrorCode; errorMessage?: string }`.
   - Storage shape trong `sessionStorage` (`ai_chat_guest_session_v1`): `{ sessionToken: string; conversationId: string; status: ConversationState; sessionId?: string }`.

### B.2. Đặc tả chi tiết từng hàm (Function Contracts & Inline Pseudocode)

#### 1. `frontend/src/services/httpClient.ts`
- `normalizeHttpError(httpStatus: number, rawBody: unknown): ApiException`
  - **Bước 1:** Kiểm tra `rawBody` có phải object chứa `code` nằm trong tập 8 `ApiErrorCode` hợp lệ và `message` dạng chuỗi không rỗng.
  - **Bước 2:** Nếu có, lọc `details` loại bỏ mọi khóa chứa `stack`, `trace`, `token`, `secret`, `password` (chống lộ thông tin nhạy cảm theo Mục 8.5), lấy `requestId` (fallback `req_client_${Date.now()}`), trả `new ApiException(httpStatus, payload)`.
  - **Bước 3:** Nếu body không đúng chuẩn JSON error, ánh xạ theo `httpStatus`:
    - `400` → `'VALIDATION_ERROR'`
    - `401` → `'SESSION_EXPIRED'`
    - `403` → `'FORBIDDEN'`
    - `404` → `'NOT_FOUND'`
    - `409` → `'CONFLICT'`
    - `429` → `'RATE_LIMITED'`
    - `503` / `504` / `0` / khác → `'ML_UNAVAILABLE'`
    và trả `new ApiException(httpStatus, { code, message, requestId })` với thông báo an toàn tiếng Việt.
- `apiFetch<T>(path: string, options?: ApiFetchOptions): Promise<T>`
  - **Bước 1:** Tạo `AbortController` và đặt `setTimeout` hủy sau `options?.timeoutMs ?? 10000` ms.
  - **Bước 2:** Ghép `url = baseUrl + path` (với `baseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '')`). Tạo headers `Accept: application/json`, gắn `Authorization: Guest ${options.guestToken}` nếu có `guestToken`, gắn `Content-Type: application/json` nếu có `body`.
  - **Bước 3:** Gọi `fetch(url, ...)`. Nếu `fetch` ném lỗi mạng hoặc `AbortError`, ném `new ApiException(503, { code: 'ML_UNAVAILABLE', message: 'Không thể kết nối máy chủ hoặc quá thời gian chờ. Vui lòng thử lại.', requestId })`.
  - **Bước 4:** Đọc body an toàn (`text()` rồi `JSON.parse` trong `try/catch`). Nếu `!response.ok`, ném `normalizeHttpError(response.status, parsedBody)`.
  - **Bước 5:** Nếu `response.ok`, giải phóng timer trong `finally` và trả `parsedBody as T`.

#### 2. `frontend/src/services/chatApiClient.ts`
- `getApiMode(): ApiMode`
  - Đọc `import.meta.env.VITE_API_MODE`. Nếu trim + lowercase bằng `'real'` trả `'real'`, ngược lại trả `'mock'`.
- `toRestMessage(m: MessageDto): RestMessageDto`
  - Ánh xạ tường minh `id -> messageId`, `seq -> sequenceNo`, giữ nguyên `conversationId`, `clientMessageId`, `senderType`, `senderName`, `content`, `createdAt`, `suggestedProducts`, `quickReplies`.
- `createChatApiClient(modeOverride?: ApiMode): ChatApiClient`
  - **Nhánh `'mock'`:**
    - `createGuestSession`: gọi `createNewGuestSession()`, trả `{ sessionId, sessionToken, conversationId, status }`.
    - `getMessages(conversationId, token, afterSeq, limit = 20)`: gọi `getMessagesAfterSeq(conversationId, token, afterSeq, limit)`, chuyển từng phần tử qua `toRestMessage`, trả `{ conversationId, status, messages, nextSeq, hasMore }`.
    - `sendMessage(conversationId, token, payload)`: gọi `sendCustomerMessage(...)`, chuyển `customerMessage` qua `toRestMessage` và đính kèm `isReplay`, `conversationStatus`, `immediateReply`, `mlFallbackError`.
    - `requestHandoff(conversationId, token, reason)`: gọi `requestHumanHandoff(...)`, trả `{ conversationId, status }`.
    - `subscribeEvents(conversationId, onEvent)`: đăng ký `subscribeRealtime`, chuyển đổi `STORE_RESET` / `MESSAGE_CREATED` / `CONVERSATION_UPDATED` về `{ message?, status?, reset? }`.
  - **Nhánh `'real'`:**
    - `createGuestSession`: `apiFetch('/api/v1/guest-sessions', { method: 'POST' })`, chuẩn hóa `status: raw.status || 'BOT_ACTIVE'`.
    - `getMessages(conversationId, token, afterSeq, limit = 50)`: `apiFetch('/api/v1/conversations/' + encodeURIComponent(conversationId) + '/messages?afterSeq=' + afterSeq + '&limit=' + limit, { method: 'GET', guestToken: token })`, chuẩn hóa `messages`, `nextSeq`, `hasMore`.
    - `sendMessage(conversationId, token, payload)`: `apiFetch('/api/v1/conversations/' + encodeURIComponent(conversationId) + '/messages', { method: 'POST', guestToken: token, body: payload })`.
    - `requestHandoff(conversationId, token, reason)`: `apiFetch('/api/v1/conversations/' + encodeURIComponent(conversationId) + '/handoff', { method: 'POST', guestToken: token, body: { reason } })`, chuẩn hóa `status: raw.status || 'WAITING_AGENT'`.
    - Không cung cấp `subscribeEvents` (`undefined`).

#### 3. `frontend/src/components/ChatWidget.tsx`
- `mergeWidgetMessages(existing: WidgetMessageItem[], incoming: WidgetMessageItem[]): WidgetMessageItem[]`
  - **Bước 1:** Duyệt `existing` nạp vào map theo khóa `messageId`.
  - **Bước 2:** Duyệt `incoming`: nếu bản mới là `'acked'` và mang `clientMessageId`, xóa khóa tạm `temp:${clientMessageId}` (nếu tồn tại) khỏi map để không trùng tin; sau đó ghi đè `map[item.messageId] = item` (bản `'acked'` luôn thắng bản `'pending'`/`'failed'` nếu trùng khóa).
  - **Bước 3:** Sắp xếp mảng kết quả: tin `'acked'` đứng trước theo `sequenceNo` tăng dần; tin `'pending'`/`'failed'` đứng sau theo `createdAt` tăng dần.
- `backfillAllPages(client, conversationId, token, startAfterSeq)`
  - **Bước 1:** Khởi tạo `cursor = startAfterSeq`, `pages = 0`, `MAX_PAGES = 20`, `collected = []`, `latestStatus = undefined`.
  - **Bước 2:** Lặp `while (pages < MAX_PAGES)`: gọi `client.getMessages(conversationId, token, cursor)`, gom `page.messages` vào `collected`, cập nhật `latestStatus` nếu có `page.status`.
  - **Bước 3:** Tính `maxInPage` (lớn nhất của `sequenceNo` trong `page.messages`), `nextCursor = Math.max(page.nextSeq, maxInPage)`. Nếu `!page.hasMore || nextCursor <= cursor` thì `break` (chặn vòng lặp vô hạn). Ngược lại `cursor = nextCursor`, `pages += 1`.
  - **Bước 4:** Trả `{ messages: collected, latestSeq: cursor, status: latestStatus }`.
- `dispatchSend(content, clientMessageId, isRetry, skipOptimistic)`
  - **Bước 1:** Nếu không phải retry và không phải test idempotency đặc biệt: validate `trimmed.length` trong `[1, MAX_MESSAGE_LENGTH]`. Sai → đặt `inputError`, không gọi API.
  - **Bước 2:** Chèn hoặc cập nhật bubble lạc quan `temp:${clientMessageId}` về trạng thái `'pending'`. Nếu gửi mới từ ô nhập thì xóa trắng `draftText`.
  - **Bước 3:** Gọi `apiClient.sendMessage(...)`. Thành công → ghép bản `'acked'` (giữ lại `content` gốc nếu BE chỉ trả 5 field Mục 8.2), cập nhật `lastSeenSeqRef`, xử lý `isReplay` / `mlFallbackError`.
  - **Bước 4:** Thất bại (`ApiException`): xử lý chính xác theo 8 mã lỗi Mục 8.4:
    - `400 VALIDATION_ERROR`: xóa bubble tạm, hiển thị `inputError` cạnh ô nhập.
    - `401 SESSION_EXPIRED`: xóa `sessionStorage`, đặt `sessionExpired = true`, khóa composer, hiển thị nút `"Bắt đầu phiên mới"`, đánh dấu bubble `'failed'`.
    - `403 FORBIDDEN`: xóa bubble tạm, hiển thị banner từ chối quyền.
    - `404 NOT_FOUND`: đánh dấu `'failed'`, hiển thị thông báo an toàn không lộ ID.
    - `409 CONFLICT`: đánh dấu `'failed'`, hiển thị banner và gọi `backfillAllPages` để đồng bộ lại trạng thái hội thoại.
    - `429 RATE_LIMITED` / `503 ML_UNAVAILABLE` / `WS_DISCONNECTED`: đánh dấu `'failed'` kèm `errorCode`, giữ nút **"Thử lại"** dùng lại nguyên `clientMessageId`.

---

## PHẦN C: CODE LÕI GIẢI SẴN 100% CHO CÁC FILE MỚI (DROP-IN HARD LOGIC)

### C.1. Cấu hình Biến Môi trường Mẫu (`frontend/.env.example`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/.env.example`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

```dotenv
# Chế độ gọi API cho Chat Widget: mock (mặc định, không cần Backend) hoặc real (nối Spring Boot)
VITE_API_MODE=mock

# Để trống khi chạy dev local để Vite tự proxy /api sang VITE_PROXY_TARGET (tránh lỗi CORS)
VITE_API_BASE_URL=

# Địa chỉ Spring Boot Backend của TV2 (Dũng)
VITE_PROXY_TARGET=http://127.0.0.1:8080
```

---

### C.2. Khai báo Kiểu Môi trường Vite (`frontend/src/vite-env.d.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/src/vite-env.d.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

```typescript
/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_MODE?: string;
  readonly VITE_API_BASE_URL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
```

---

### C.3. Tầng HTTP Client Chuẩn REST & Error Contract (`frontend/src/services/httpClient.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/src/services/httpClient.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

```typescript
import type { ApiErrorCode, ApiErrorResponse } from '../types/contracts';
import { ApiException } from '../types/contracts';

export interface ApiFetchOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  guestToken?: string;
  body?: unknown;
  timeoutMs?: number;
}

const VALID_ERROR_CODES: readonly ApiErrorCode[] = [
  'VALIDATION_ERROR',
  'SESSION_EXPIRED',
  'FORBIDDEN',
  'NOT_FOUND',
  'CONFLICT',
  'RATE_LIMITED',
  'ML_UNAVAILABLE',
  'WS_DISCONNECTED'
];

const SENSITIVE_KEY_PATTERN = /stack|trace|token|secret|password|authorization/i;

function isValidErrorCode(value: unknown): value is ApiErrorCode {
  return (
    typeof value === 'string' &&
    VALID_ERROR_CODES.includes(value as ApiErrorCode)
  );
}

function createClientRequestId(): string {
  const rand = Math.floor(Math.random() * 1000000).toString(36);
  return `req_fe_${Date.now()}_${rand}`;
}

function sanitizeDetails(
  raw: unknown
): Record<string, string | number | boolean> | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return undefined;
  }
  const source = raw as Record<string, unknown>;
  const safe: Record<string, string | number | boolean> = {};
  let hasEntries = false;

  for (const key of Object.keys(source)) {
    if (SENSITIVE_KEY_PATTERN.test(key)) {
      continue;
    }
    const val = source[key];
    if (
      typeof val === 'string' ||
      typeof val === 'number' ||
      typeof val === 'boolean'
    ) {
      safe[key] = val;
      hasEntries = true;
    }
  }

  return hasEntries ? safe : undefined;
}

function defaultErrorByHttpStatus(httpStatus: number): {
  code: ApiErrorCode;
  message: string;
} {
  switch (httpStatus) {
    case 400:
      return {
        code: 'VALIDATION_ERROR',
        message: 'Dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra lại nội dung.'
      };
    case 401:
      return {
        code: 'SESSION_EXPIRED',
        message: 'Phiên làm việc đã hết hạn. Vui lòng bắt đầu phiên chat mới.'
      };
    case 403:
      return {
        code: 'FORBIDDEN',
        message: 'Bạn không có quyền truy cập vào cuộc hội thoại này.'
      };
    case 404:
      return {
        code: 'NOT_FOUND',
        message: 'Không tìm thấy cuộc hội thoại hoặc bạn không có quyền xem.'
      };
    case 409:
      return {
        code: 'CONFLICT',
        message: 'Trạng thái hội thoại đã thay đổi hoặc yêu cầu bị xung đột.'
      };
    case 429:
      return {
        code: 'RATE_LIMITED',
        message: 'Bạn gửi tin nhắn quá nhanh. Vui lòng chờ giây lát trước khi thử lại.'
      };
    case 503:
    case 504:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Dịch vụ tạm thời gián đoạn (503). Vui lòng thử lại sau ít giây.'
      };
    default:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Hệ thống tạm thời gặp sự cố kết nối. Vui lòng thử lại.'
      };
  }
}

export function normalizeHttpError(
  httpStatus: number,
  rawBody: unknown
): ApiException {
  if (rawBody && typeof rawBody === 'object' && !Array.isArray(rawBody)) {
    const obj = rawBody as Record<string, unknown>;
    if (isValidErrorCode(obj.code) && typeof obj.message === 'string' && obj.message.trim().length > 0) {
      const payload: ApiErrorResponse = {
        code: obj.code,
        message: obj.message.trim(),
        requestId:
          typeof obj.requestId === 'string' && obj.requestId.trim().length > 0
            ? obj.requestId.trim()
            : createClientRequestId(),
        details: sanitizeDetails(obj.details)
      };
      return new ApiException(httpStatus, payload);
    }
  }

  const fallback = defaultErrorByHttpStatus(httpStatus);
  return new ApiException(httpStatus, {
    code: fallback.code,
    message: fallback.message,
    requestId: createClientRequestId()
  });
}

export async function apiFetch<T>(
  path: string,
  options: ApiFetchOptions = {}
): Promise<T> {
  const baseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '');
  const url = `${baseUrl}${path}`;
  const timeoutMs = options.timeoutMs ?? 10000;
  const controller = new AbortController();
  const timer = setTimeout(() => {
    controller.abort();
  }, timeoutMs);

  const headers: Record<string, string> = {
    Accept: 'application/json'
  };
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (options.guestToken && options.guestToken.trim().length > 0) {
    headers.Authorization = `Guest ${options.guestToken.trim()}`;
  }

  try {
    const response = await fetch(url, {
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal
    });

    const rawText = await response.text();
    let parsedBody: unknown = null;
    if (rawText.trim().length > 0) {
      try {
        parsedBody = JSON.parse(rawText) as unknown;
      } catch (_parseErr) {
        parsedBody = null;
      }
    }

    if (!response.ok) {
      throw normalizeHttpError(response.status, parsedBody);
    }

    return parsedBody as T;
  } catch (err) {
    if (err instanceof ApiException) {
      throw err;
    }
    throw new ApiException(503, {
      code: 'ML_UNAVAILABLE',
      message:
        'Không thể kết nối tới máy chủ hoặc quá thời gian chờ. Vui lòng thử lại.',
      requestId: createClientRequestId()
    });
  } finally {
    clearTimeout(timer);
  }
}
```

---

### C.4. Tầng ChatApiClient Hỗ trợ `VITE_API_MODE=mock|real` (`frontend/src/services/chatApiClient.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/src/services/chatApiClient.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

```typescript
import type {
  ConversationState,
  MessageDto,
  RestGuestSessionResponse,
  RestHandoffResponse,
  RestMessageDto,
  RestMessagesPageResponse,
  RestSendMessageRequest,
  RestSendMessageResponse
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { apiFetch } from './httpClient';
import {
  createNewGuestSession,
  getMessagesAfterSeq,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from './mockBackendService';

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
  subscribeEvents?(
    conversationId: string,
    onUpdate: (update: ChatRealtimeUpdate) => void
  ): () => void;
}

export function getApiMode(): ApiMode {
  const raw = (import.meta.env.VITE_API_MODE || 'mock').trim().toLowerCase();
  return raw === 'real' ? 'real' : 'mock';
}

export function toRestMessage(msg: MessageDto): RestMessageDto {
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
    quickReplies: msg.quickReplies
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

function createRealChatApiClient(): ChatApiClient {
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

### C.5. Cấu hình Môi trường Kiểm thử Vitest (`frontend/src/test/setup.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/src/test/setup.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

```typescript
import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';

if (typeof Element !== 'undefined' && !Element.prototype.scrollIntoView) {
  Element.prototype.scrollIntoView = () => {
    return;
  };
}

afterEach(() => {
  cleanup();
  window.sessionStorage.clear();
});
```

---

### C.6. Bộ Component Tests Vitest (`frontend/src/components/ChatWidget.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `frontend/src/components/ChatWidget.test.tsx`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi.**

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
    })
  };
  return Object.assign({}, base, overrides);
}

describe('ChatWidget W2 (REST Mục 8, Optimistic UI, Retry, Backfill, 401)', () => {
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
});
```

---

### C.7. File Nhật ký Sử dụng AI Tuần 2 (`AI_Usage_Log/W2_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào file mới `AI_Usage_Log/W2_TV3_LeTriAnh_Log.md`, sau khi hoàn tất Bước 15 hãy điền thời điểm thực thi, tên model thực thi và output thật vào dòng `AI-W2-TV3-002` (giữ nguyên các ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`).**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 2 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 2 (29/10–04/11/2026) — Chuẩn hóa REST Mục 8, `ChatApiClient` (`mock|real`), Optimistic UI & Component Tests Vitest
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian quan sát, prompt gốc, file sinh ra, lệnh chạy) được ghi nhận trực tiếp; các cột đánh giá và kiểm chứng cá nhân giữ nhãn `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` theo Mục II `AI_Midterm_Project.pdf`.

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W2-TV3-001` | `2026-11-29 15:36–15:48 (+07:00)` | Antigravity AI Assistant | Thiết kế Spec Tuần 2 TV3 theo chuẩn REST Mục 8 & xuất Hồ sơ Thi công `HuongDan 2.1.1.md` (áp dụng `spec-driven-development`, `ponytail`, `planning-and-task-breakdown`) | **Lượt 1 (Spec):** `"/agent-skills:spec-driven-development /ponytail Đọc TaiLieu/Đặc tả Bài Toán.pdf (Mục 8 & kế hoạch W2 của TV3) cùng trạng thái hiện tại trong frontend/ (đối chiếu thêm graphify-out/GRAPH_REPORT.md nếu có). Mục tiêu: Lập bản thiết kế kỹ thuật (Spec) cho Tuần 2 của TV3 — Frontend Lead: 1. Chuẩn hóa DTO/Adapter sang chuẩn REST Mục 8 (messageId, sequenceNo, status, nextSeq, hasMore) mà không làm gãy AdminDashboard.tsx của Tuần 1. 2. Tách tầng ChatApiClient hỗ trợ chuyển VITE_API_MODE=mock|real (kèm httpClient.ts gắn header Authorization: Guest <token>, proxy /api trong vite.config.ts, xử lý đủ 8 mã lỗi Mục 8.4). 3. Nâng cấp ChatWidget.tsx: Optimistic UI (pending/acked/failed + nút Thử lại giữ nguyên clientMessageId), validate inline 400 VALIDATION_ERROR kèm đếm ký tự, F5 backfill qua GET /messages?afterSeq=0 theo vòng lặp hasMore, xử lý 401 SESSION_EXPIRED. 4. Bộ UI/Component test tối thiểu bằng Vitest cho send state, retry idempotent, dedupe và 401. Áp dụng nguyên tắc Ponytail: thiết kế tối giản, không đẻ abstraction thừa. Trình bày bản chốt ngắn gọn (File Tree, Import Map, Interface, các điểm rủi ro) và DỪNG LẠI chờ tôi duyệt trước khi xuất file hướng dẫn."`<br><br>**Lượt 2 (Handoff Spec):** `"/agent-skills:planning-and-task-breakdown Đã duyệt thiết kế trên. Hãy xuất ra file HuongDan 2.1.1.md ở thư mục gốc theo đúng bố cục 5 phần..."` | AI đọc `Đặc tả Bài Toán.pdf` (Mục 8, 11.4, 13/W2) và mã nguồn `frontend/`, chốt Spec tối giản và xuất `HuongDan 2.1.1.md` đầy đủ 5 phần A–E gồm code trọn vẹn cho 7 file mới, Exact Diff cho 8 file cũ và checklist 16 bước có lệnh kiểm tra `tsc --noEmit`, `vitest`, `vite build`. | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Rà soát lại HuongDan 2.1.1.md với Mục 8.1–8.5 Đặc tả Bài Toán.pdf]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu từng payload Mục 8.2/8.4 và kiểm tra không sửa breaking AdminDashboard.tsx]` | Đã tạo `HuongDan 2.1.1.md` sẵn sàng giao Worker Model thi công. |
| `AI-W2-TV3-002` | `[Worker Model điền thời điểm thực thi]` | `[Worker Model điền tên công cụ/model]` | Thực thi 16 bước trong `HuongDan 2.1.1.md` để nâng cấp `frontend/` lên chuẩn REST Mục 8 và chạy bộ test Vitest | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 2.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 16), chạy npx tsc --noEmit, npm test và npm run build, báo cáo kết quả thực tế."` | `[Worker Model điền tóm tắt file đã tạo/sửa và output thực tế của tsc, vitest, vite build]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự giải thích lại cơ chế Optimistic UI, dedupe mergeWidgetMessages, vòng lặp hasMore và xử lý 401]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy npx tsc --noEmit, npm test, npm run build và test tay trên trình duyệt]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

## PHẦN D: CHỈ DẪN PHẪU THUẬT FILE CŨ (EXACT DIFF / ANCHOR POINTS)

### D.1. File `frontend/package.json` (`[MODIFY]`)

- **Vị trí 1 (Anchor hiện có tại dòng 6–11):**
```json
  "scripts": {
    "dev": "vite",
    "build": "tsc --noEmit && vite build",
    "preview": "vite preview",
    "typecheck": "tsc --noEmit"
  },
```
- **Thao tác 1:** Thay thế khối trên bằng:
```json
  "scripts": {
    "dev": "vite",
    "build": "tsc --noEmit && vite build",
    "preview": "vite preview",
    "typecheck": "tsc --noEmit",
    "test": "vitest run"
  },
```

- **Vị trí 2 (Anchor hiện có tại dòng 17–24):**
```json
  "devDependencies": {
    "@types/react": "18.3.12",
    "@types/react-dom": "18.3.1",
    "@vitejs/plugin-react": "4.3.3",
    "typescript": "5.6.3",
    "vite": "5.4.10"
  }
}
```
- **Thao tác 2:** Sau khi chạy lệnh cài đặt tại **Mục A.2** (hoặc cập nhật trực tiếp trước khi chạy `npm install`), khối `devDependencies` phải có đủ 9 gói cố định phiên bản:
```json
  "devDependencies": {
    "@testing-library/jest-dom": "6.6.3",
    "@testing-library/react": "16.0.1",
    "@types/react": "18.3.12",
    "@types/react-dom": "18.3.1",
    "@vitejs/plugin-react": "4.3.3",
    "jsdom": "25.0.1",
    "typescript": "5.6.3",
    "vite": "5.4.10",
    "vitest": "2.1.8"
  }
}
```

---

### D.2. File `frontend/vite.config.ts` (`[MODIFY]`)

- **Vị trí (Anchor hiện có toàn bộ dòng 1–10):**
```typescript
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    host: '127.0.0.1'
  }
});
```
- **Thao tác:** Thay thế hoàn toàn bằng khối sau (dùng `loadEnv` từ `'vite'` và `defineConfig` từ `'vitest/config'` để không cần `@types/node`):

> **[CHỈ THỊ CHO WORKER MODEL]: Thay thế toàn bộ file `frontend/vite.config.ts` bằng khối code dưới đây.**

```typescript
import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '');
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080';

  return {
    plugins: [react()],
    server: {
      port: 5173,
      host: '127.0.0.1',
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true
        }
      }
    },
    test: {
      environment: 'jsdom',
      setupFiles: './src/test/setup.ts'
    }
  };
});
```

---

### D.3. File `frontend/src/types/contracts.ts` (`[MODIFY]`)

- **Vị trí 1 (Anchor hiện có tại dòng 192–196):**
```typescript
export interface BackfillMessagesResponse {
  conversation: ConversationSummaryDto;
  missedMessages: MessageDto[];
  latestSeq: number;
}
```
- **Thao tác 1:** Thay thế khối trên bằng (bổ sung `nextSeq` và `hasMore`, giữ nguyên toàn bộ field cũ):
```typescript
export interface BackfillMessagesResponse {
  conversation: ConversationSummaryDto;
  missedMessages: MessageDto[];
  latestSeq: number;
  nextSeq: number;
  hasMore: boolean;
}
```

- **Vị trí 2 (Anchor hiện có tại cuối file, dòng 255–265):**
```typescript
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
```
- **Thao tác 2:** **Chèn xuống dưới** khối `RealtimeEventEnvelope` ở cuối file đoạn code sau:

```typescript

export const MAX_MESSAGE_LENGTH = 1000;

export { MockApiException as ApiException };

export type ChatDeliveryStatus = 'pending' | 'acked' | 'failed';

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
  suggestedProducts?: ProductDto[];
  quickReplies?: string[];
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

### D.4. File `frontend/src/services/mockBackendService.ts` (`[MODIFY]`)

- **Vị trí (Anchor hiện có tại dòng 400–418):**
```typescript
export async function getMessagesAfterSeq(
  conversationId: string,
  sessionToken: string,
  afterSeq: number
): Promise<BackfillMessagesResponse> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(conversationId, sessionToken);
  const allMsgs = messagesStore[conversationId] || [];
  const missed = allMsgs
    .filter((m) => m.seq > afterSeq)
    .sort((a, b) => a.seq - b.seq)
    .map(cloneMessage);

  return {
    conversation: cloneConversation(conversation),
    missedMessages: missed,
    latestSeq: conversation.lastSeq
  };
}
```
- **Thao tác:** Thay thế hàm `getMessagesAfterSeq` bằng phiên bản hỗ trợ phân trang `limit` + `nextSeq` + `hasMore` (giữ nguyên toàn bộ các hàm còn lại trong file):

```typescript
export async function getMessagesAfterSeq(
  conversationId: string,
  sessionToken: string,
  afterSeq: number,
  limit?: number
): Promise<BackfillMessagesResponse> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(conversationId, sessionToken);
  const allMsgs = messagesStore[conversationId] || [];
  const allMissed = allMsgs
    .filter((m) => m.seq > afterSeq)
    .sort((a, b) => a.seq - b.seq);

  const hasLimit = typeof limit === 'number' && limit > 0;
  const pageRaw = hasLimit ? allMissed.slice(0, limit) : allMissed;
  const missed = pageRaw.map(cloneMessage);
  const nextSeq = missed.length > 0 ? missed[missed.length - 1].seq : afterSeq;
  const hasMore = hasLimit && allMissed.length > limit;

  return {
    conversation: cloneConversation(conversation),
    missedMessages: missed,
    latestSeq: conversation.lastSeq,
    nextSeq,
    hasMore
  };
}
```

---

### D.5. File `frontend/src/components/ChatWidget.tsx` (`[MODIFY]`)

- **Vị trí (Anchor đầu file dòng 1–35 và cuối file dòng 550–559):**
  - Dòng 1: `import React, { useEffect, useRef, useState } from 'react';`
  - Dòng 34: `interface ChatWidgetProps {`
  - Dòng 558–559: `  );` / `};`
- **Thao tác:** Thay thế toàn bộ nội dung file `frontend/src/components/ChatWidget.tsx` bằng phiên bản Tuần 2 hoàn chỉnh dưới đây (đã tách hoàn toàn sang `ChatApiClient`, thêm Optimistic UI, nút Thử lại giữ `clientMessageId`, inline validation `400` + char counter, backfill vòng lặp `hasMore`, xử lý đủ 8 mã lỗi Mục 8.4).

> **[CHỈ THỊ CHO WORKER MODEL]: Thay thế toàn bộ file `frontend/src/components/ChatWidget.tsx` bằng khối code dưới đây, TUYỆT ĐỐI KHÔNG tự ý bỏ bớt thuộc tính hoặc `data-testid`.**

```typescript
import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  Headset,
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
  ProductDto,
  RestMessageDto,
  WidgetMessageItem
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MAX_BACKFILL_PAGES = 20;

export interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
  apiClient?: ChatApiClient;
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
    content: msg.content,
    createdAt: msg.createdAt,
    suggestedProducts: msg.suggestedProducts || [],
    quickReplies: msg.quickReplies || [],
    deliveryStatus: 'acked'
  };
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
  apiClient = chatApiClient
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
  const statusRef = useRef<ConversationState>('BOT_ACTIVE');
  const lastSeenSeqRef = useRef<number>(0);
  const prevWsDisconnectedRef = useRef<boolean>(faultConfig.simulateWsDisconnected);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    conversationIdRef.current = conversationId;
  }, [conversationId]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    statusRef.current = conversationStatus;
  }, [conversationStatus]);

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
        } else if (err.payload.code === 'FORBIDDEN') {
          setMessages([]);
          notifyError(err.payload);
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

  const dispatchSend = async (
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
      if (!isRetry && rawText === draftText) {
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
  };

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

  const renderProductCard = (product: ProductDto): React.ReactElement => (
    <div key={product.id} className="product-card">
      <div className="product-card-header">
        <span className="product-code">
          <ShoppingBag size={13} /> {product.code}
        </span>
        <span className="product-price">{product.priceVnd.toLocaleString('vi-VN')}đ</span>
      </div>
      <div className="product-name">{product.name}</div>
      <div className="product-meta">
        <span>Size: {product.sizes.join(', ')}</span>
        <span>Màu: {product.colors.join(', ')}</span>
        <span>Tồn: {product.stockQty}</span>
      </div>
      <button
        type="button"
        className="btn-link-xs"
        disabled={sessionExpired || conversationStatus === 'CLOSED'}
        onClick={() => {
          void dispatchSend(`Xem chi tiết ${product.code}`);
        }}
      >
        Hỏi chi tiết {product.code}
      </button>
    </div>
  );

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
          </div>
        </div>
      )}

      <div className="messages-container">
        {isLoadingSession ? (
          <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
        ) : messages.length === 0 ? (
          <div className="empty-state">
            Chưa có tin nhắn nào. Hãy nhập câu hỏi bên dưới để bắt đầu.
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
                  <div className="msg-content">{msg.content}</div>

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
                    <div className="suggested-products-grid">
                      {msg.suggestedProducts.map(renderProductCard)}
                    </div>
                  )}
                  {msg.quickReplies && msg.quickReplies.length > 0 && (
                    <div className="quick-replies-wrap">
                      {msg.quickReplies.map((qr) => (
                        <button
                          key={qr}
                          type="button"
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

### D.6. File `frontend/src/App.tsx` (`[MODIFY]`)

- **Vị trí 1 (Anchor hiện có tại dòng 13–21):**
```typescript
import type { ApiErrorResponse, MockNetworkFaultConfig } from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { ChatWidget } from './components/ChatWidget';
import { AdminDashboard } from './components/AdminDashboard';
```
- **Thao tác 1:** Thêm import `getApiMode` ngay sau dòng `mockBackendService`:
```typescript
import type { ApiErrorResponse, MockNetworkFaultConfig } from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { getApiMode } from './services/chatApiClient';
import { ChatWidget } from './components/ChatWidget';
import { AdminDashboard } from './components/AdminDashboard';
```

- **Vị trí 2 (Anchor hiện có tại dòng 24–31):**
```typescript
export default function App() {
  const [viewMode, setViewMode] = useState<ViewMode>('SPLIT');
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
```
- **Thao tác 2:** Bổ sung biến `apiMode` và `isRealMode`:
```typescript
export default function App() {
  const apiMode = getApiMode();
  const isRealMode = apiMode === 'real';
  const [viewMode, setViewMode] = useState<ViewMode>('SPLIT');
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
```

- **Vị trí 3 (Anchor hiện có tại dòng 65–71):**
```typescript
        <div className="brand-block">
          <h1>AI Team 4 — Tuần 1 Mock Prototype (TV3: Lê Trí Anh)</h1>
          <p>
            Giả lập toàn bộ REST + WebSocket STOMP + State Machine + RBAC không cần chờ
            Backend
          </p>
        </div>
```
- **Thao tác 3:** Thay thế tiêu đề + hiển thị rõ `VITE_API_MODE`:
```typescript
        <div className="brand-block">
          <h1>
            AI Team 4 — Tuần 2 Widget REST Client & Prototype (TV3: Lê Trí Anh){' '}
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </h1>
          <p>
            {isRealMode
              ? 'Chat Widget đang gọi REST thật (/api/v1/...) qua Vite proxy; Admin Console tạm dùng Mock W1 đến Tuần 4.'
              : 'Chế độ Mock cục bộ (VITE_API_MODE=mock) chuẩn hóa theo REST Mục 8.'}
          </p>
        </div>
```

- **Vị trí 4 (Anchor hiện có tại dòng 115–164):**
```typescript
          <button
            type="button"
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => handleToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} /> ML Service: {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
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
            className="btn-reset-all"
            onClick={handleResetMockData}
          >
            <RotateCcw size={14} /> Reset Mock Data
          </button>
```
- **Thao tác 4:** Thêm `disabled={isRealMode}` cho 4 nút/select mô phỏng mock trên (`simulateMlOutage`, `simulateSessionExpired`, `simulateRateLimited`, `latency-select`, `btn-reset-all`) để tránh gây hiểu nhầm khi chạy `VITE_API_MODE=real`:
```typescript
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
```

---

### D.7. File `frontend/src/styles.css` (`[MODIFY]`)

- **Vị trí (Anchor hiện có tại cuối file, dòng 685–690):**
```css
.empty-state,
.empty-mini {
  padding: 16px;
  text-align: center;
  color: var(--muted);
}
```
- **Thao tác:** **Chèn xuống dưới** khối trên (cuối file `frontend/src/styles.css`):

```css

.mode-pill {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  vertical-align: middle;
  margin-left: 6px;
}

.mode-pill-mock {
  background: #e0f2fe;
  color: #0369a1;
}

.mode-pill-real {
  background: #dcfce7;
  color: #166534;
}

.banner-error-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.btn-new-session {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 6px;
  border: 1px solid #dc2626;
  background: #dc2626;
  color: #ffffff;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.msg-delivery-pending .msg-bubble {
  opacity: 0.78;
}

.msg-delivery-failed .msg-bubble {
  border-color: #f87171;
  background: #fef2f2;
}

.delivery-status-row {
  margin-top: 6px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  font-size: 11px;
}

.delivery-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-weight: 600;
}

.delivery-pending {
  color: var(--warning);
}

.delivery-acked {
  color: var(--success);
}

.delivery-failed {
  color: var(--danger);
}

.btn-retry-xs {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 5px;
  border: 1px solid #dc2626;
  background: #ffffff;
  color: #dc2626;
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

.composer-wrapper {
  display: flex;
  flex-direction: column;
  border-top: 1px solid var(--border);
  background: #ffffff;
}

.composer-wrapper .chat-composer {
  border-top: none;
  align-items: center;
}

.input-inline-error {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px 0;
  color: var(--danger);
  font-size: 12px;
  font-weight: 600;
}

.chat-input-invalid {
  border-color: var(--danger);
  outline-color: var(--danger);
}

.char-counter {
  font-size: 11px;
  color: var(--muted);
  white-space: nowrap;
}

.char-counter-over {
  color: var(--danger);
  font-weight: 700;
}
```

---

### D.8. File `README.md` (`[MODIFY]`)

- **Vị trí (Anchor hiện có tại dòng 21–41):**
```markdown
## Hướng dẫn Chạy Nhanh Frontend Mock Prototype (Tuần 1)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`. Giao diện cung cấp chế độ **Split View** (Chat Widget bên trái + Admin Console bên phải) cùng **Simulator Control Bar** ở phía trên để kiểm thử:
1. Lọc sản phẩm theo Slot (`PRODUCT_SEARCH` / `PRODUCT_INFO`).
2. Hỏi đáp chính sách có làm rõ nhánh phụ (`CLARIFY` -> `SHIPPING_FEE`, `DELIVERY_TIME`, `COD_POLICY`, `RETURN_TIMEFRAME`, `RETURN_CONDITION`, `REFUND_METHOD`).
3. Hard Safety Override (`#DH...`, khiếu nại, gặp nhân viên) và chống Race Condition Bot/Staff.
4. Idempotency theo `clientMessageId` (`200 Replay` vs `409 Conflict`).
5. Rớt kết nối WebSocket `/ws/chat` và tự động bù tin bằng `afterSeq`.
6. Chuyển đổi tài khoản `STAFF_01 (STAFF)` và `ADMIN_01 (ADMIN)` để kiểm chứng `403 FORBIDDEN`.

## Quy trình Ghi Nhật ký Sử dụng AI (`AI_Usage_Log`)

Mỗi lần sử dụng AI để sinh code, tài liệu hoặc gỡ lỗi, thành viên cập nhật ngay một dòng mới vào `AI_Usage_Log/W<tuần>_TV<số>_<TenKhongDau>_Log.md` theo đúng 11 cột trong `AI_Usage_Log/TEMPLATE.md`, tự tay chạy lệnh kiểm chứng thực tế và không tự động bịa đặt kết quả đánh giá.
```
- **Thao tác:** Thay thế đoạn từ dòng 21 đến dòng 41 bằng nội dung bổ sung Tuần 2 (chuyển chế độ `mock|real`, proxy `/api`, chạy test Vitest):

````markdown
## Hướng dẫn Chạy Frontend (Tuần 1 & Tuần 2 — Mock / Real REST)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`.

### Chuyển chế độ `VITE_API_MODE` (Tuần 2)
- Copy `frontend/.env.example` thành `frontend/.env.local`.
- `VITE_API_MODE=mock` (mặc định): Chat Widget chạy qua `mockBackendService` chuẩn hóa theo REST Mục 8 (`messageId`, `sequenceNo`, `status`, `nextSeq`, `hasMore`), không cần Backend.
- `VITE_API_MODE=real`: Chat Widget gọi trực tiếp `/api/v1/...` (gắn header `Authorization: Guest <token>`) qua Vite proxy tới `VITE_PROXY_TARGET` (mặc định `http://127.0.0.1:8080`).

### Lệnh kiểm tra chất lượng Frontend (Tuần 2)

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

Worker Model thực hiện tuần tự từ **Bước 1** đến **Bước 16** tại thư mục gốc `D:\A_Code\ai-team4-project`. Không bỏ bước; chỉ chuyển sang giai đoạn tiếp theo khi Checkpoint đạt 100%.

### Giai đoạn 1: Nền tảng Môi trường, Dependencies & Test Runner (Bước 1–5)

- **Bước 1 — Tạo `frontend/.env.example` và `frontend/src/vite-env.d.ts`**
  - `[Thao tác]`: Tạo mới 2 file theo đúng **PHẦN C — Mục C.1 và C.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\.env.example, D:\A_Code\ai-team4-project\frontend\src\vite-env.d.ts | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Cả 2 file tồn tại, dung lượng > 0 byte.

- **Bước 2 — Cập nhật `frontend/package.json` và cài đặt 4 gói Vitest/RTL cố định version**
  - `[Thao tác]`: Thêm `"test": "vitest run"` vào `scripts` theo **PHẦN D — Mục D.1**, sau đó chạy lệnh cài đặt tại **PHẦN A — Mục A.2**:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm install --save-dev --save-exact vitest@2.1.8 jsdom@25.0.1 @testing-library/react@16.0.1 @testing-library/jest-dom@6.6.3
    ```
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Content -Raw D:\A_Code\ai-team4-project\frontend\package.json | ConvertFrom-Json | Select-Object -ExpandProperty devDependencies
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, `devDependencies` chứa đủ `vitest: "2.1.8"`, `jsdom: "25.0.1"`, `@testing-library/react: "16.0.1"`, `@testing-library/jest-dom: "6.6.3"`, và `scripts.test` là `"vitest run"`.

- **Bước 3 — Cập nhật `frontend/vite.config.ts` (Proxy `/api` + cấu hình Vitest `jsdom`)**
  - `[Thao tác]`: Thay thế nội dung theo **PHẦN D — Mục D.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\vite.config.ts -Pattern "vitest/config|'/api'|jsdom"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ 3 mẫu `vitest/config`, `'/api'`, `jsdom`.

- **Bước 4 — Tạo `frontend/src/test/setup.ts`**
  - `[Thao tác]`: Tạo mới file theo **PHẦN C — Mục C.5**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\src\test\setup.ts
    ```
  - `[Tiêu chí Pass]`: File tồn tại.

- **Bước 5 — Checkpoint Giai đoạn 1 (Typecheck nền)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi biên dịch TypeScript.

---

### Giai đoạn 2: Chuẩn hóa Hợp đồng REST Mục 8 & Tầng `ChatApiClient` (Bước 6–9)

- **Bước 6 — Mở rộng `frontend/src/types/contracts.ts` (giữ nguyên toàn bộ type W1)**
  - `[Thao tác]`: Áp dụng đúng 2 điểm neo tại **PHẦN D — Mục D.3**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\types\contracts.ts -Pattern "MAX_MESSAGE_LENGTH|RestMessageDto|RestMessagesPageResponse|WidgetMessageItem|ApiException"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 5 định danh mới, không xóa bất kỳ interface W1 nào.

- **Bước 7 — Cập nhật `getMessagesAfterSeq` trong `frontend/src/services/mockBackendService.ts`**
  - `[Thao tác]`: Thay thế duy nhất hàm `getMessagesAfterSeq` theo điểm neo tại **PHẦN D — Mục D.4**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0` (cả `AdminDashboard.tsx` lẫn `ChatWidget.tsx` hiện tại đều không vỡ).

- **Bước 8 — Tạo `frontend/src/services/httpClient.ts`**
  - `[Thao tác]`: Copy nguyên trạng **PHẦN C — Mục C.3** vào `frontend/src/services/httpClient.ts`.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\httpClient.ts -Pattern "Authorization = \`Guest|normalizeHttpError|apiFetch"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ header `Authorization: Guest`, `normalizeHttpError` và `apiFetch`.

- **Bước 9 — Tạo `frontend/src/services/chatApiClient.ts` & Checkpoint Giai đoạn 2**
  - `[Thao tác]`: Copy nguyên trạng **PHẦN C — Mục C.4** vào `frontend/src/services/chatApiClient.ts`.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi type hoặc `noUnusedLocals`.

---

### Giai đoạn 3: Nâng cấp Giao diện `ChatWidget.tsx`, `App.tsx`, `styles.css` (Bước 10–12)

- **Bước 10 — Nâng cấp `frontend/src/components/ChatWidget.tsx`**
  - `[Thao tác]`: Thay thế toàn bộ file theo **PHẦN D — Mục D.5**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.tsx -Pattern "mergeWidgetMessages|backfillAllPages|char-counter|input-validation-error|Bắt đầu phiên mới"
    ```
  - `[Tiêu chí Pass]`: Đủ 5 dấu mốc hàm/UI cốt lõi.

- **Bước 11 — Cập nhật `frontend/src/App.tsx` và `frontend/src/styles.css`**
  - `[Thao tác]`: Áp dụng đúng 4 điểm neo cho `App.tsx` (**PHẦN D — Mục D.6**) và chèn CSS cuối file `styles.css` (**PHẦN D — Mục D.7**).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`.

- **Bước 12 — Kiểm tra toàn vẹn `AdminDashboard.tsx` (Không sửa breaking W1)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    Get-Item frontend\src\components\AdminDashboard.tsx | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: `AdminDashboard.tsx` giữ nguyên nguyên trạng W1 (`33799` bytes) và biên dịch sạch cùng `tsc --noEmit`.

---

### Giai đoạn 4: Component Tests Vitest, Tài liệu & Nghiệm thu Toàn phần (Bước 13–16)

- **Bước 13 — Tạo `frontend/src/components/ChatWidget.test.tsx`**
  - `[Thao tác]`: Copy nguyên trạng **PHẦN C — Mục C.6** vào `frontend/src/components/ChatWidget.test.tsx`.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm test
    ```
  - `[Tiêu chí Pass]`: Vitest chạy pass **6/6 test cases** (`pending -> acked`, `failed -> Retry giữ nguyên clientMessageId`, `F5 backfill hasMore + dedupe/sort sequenceNo`, `inline 400 + char counter`, `401 SESSION_EXPIRED không tự chuyển lịch sử`, `mergeWidgetMessages thay bubble temp`), exit code `0`.

- **Bước 14 — Cập nhật `README.md`**
  - `[Thao tác]`: Sửa theo đúng điểm neo tại **PHẦN D — Mục D.8**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\README.md -Pattern "VITE_API_MODE|npm test"
    ```
  - `[Tiêu chí Pass]`: Khớp cả `VITE_API_MODE` và `npm test`.

- **Bước 15 — Checkpoint Cuối: Chạy đồng thời Typecheck + Vitest + Production Build**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`:
    1. `npx tsc --noEmit` → exit code `0`, 0 lỗi.
    2. `npm test` → exit code `0`, `1 passed` test file, `6 passed` tests.
    3. `npm run build` → exit code `0`, sinh `frontend/dist/index.html` và assets không lỗi.

- **Bước 16 — Tạo & Cập nhật Nhật ký AI Tuần 2 (`AI_Usage_Log/W2_TV3_LeTriAnh_Log.md`)**
  - `[Thao tác]`:
    1. Tạo file `AI_Usage_Log/W2_TV3_LeTriAnh_Log.md` từ **PHẦN C — Mục C.7**.
    2. Điền đúng thời gian chạy thực tế, tên model thực thi và kết quả output thật của **Bước 15** (`tsc --noEmit`, `npm test`, `npm run build`) vào dòng `AI-W2-TV3-002`.
    3. **Tuyệt đối giữ nguyên** mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` (không tự bịa đặt nhận xét hay xác nhận cá nhân).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W2_TV3_LeTriAnh_Log.md
    Select-String -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W2_TV3_LeTriAnh_Log.md -Pattern "AI-W2-TV3-001|AI-W2-TV3-002"
    ```
  - `[Tiêu chí Pass]`: File tồn tại và có đủ cả 2 mã tương tác `AI-W2-TV3-001` và `AI-W2-TV3-002`.
