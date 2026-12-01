# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 4 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 4 (12/11–18/11/2026)** của **TV3 (Lê Trí Anh — Frontend Lead)** theo `TaiLieu/Đặc tả Bài Toán.pdf` v2.0 (Mục 5.4, 5.5, 6.8, 8.1, 8.3, 8.4, 13/W4) và `docs/HuongDan_MASTER_Plan.md`, chạy nối tiếp chính xác sau khi hoàn tất `HuongDan 3.1.1.md`.
- **Triết lý thiết kế (Ponytail — Tối giản, Headless Hooks, Khớp hợp đồng):**
  1. Cài duy nhất 1 thư viện chuẩn `@stomp/stompjs@7.0.0` (native WebSocket STOMP, không kéo SockJS polyfill), bổ sung proxy `/ws` (`ws: true`) trong `vite.config.ts` và cấu hình destination/login path qua `.env.example`.
  2. Xây dựng `stompClient.ts` hỗ trợ đồng nhất 2 chế độ `mock | real`: truyền token qua STOMP `CONNECT` header (không đưa token lên URL), xử lý mất kết nối (`WS_DISCONNECTED`), tự reconnect theo exponential backoff, và kích hoạt vòng lặp `GET /messages?afterSeq=<lastSeenSeq>` (hết `hasMore`) + khử trùng `messageId` + sort `sequenceNo` tăng dần khi nối lại.
  3. Tách toàn bộ API nhân viên/quản trị sang `staffApiClient.ts` (`mock | real`, gắn `Authorization: Bearer <token>`) và toàn bộ state/hành vi sang 2 headless hook `useStaffQueue.ts`, `useAdminCatalog.ts` (không JSX).
  4. Tách UI quản trị gọn thành `AdminLogin.tsx`, `ProductManager.tsx`, `FaqManager.tsx` và `admin/AdminDashboard.tsx`: phân quyền rõ `STAFF` (chỉ Hàng đợi & Chat, chặn `403 FORBIDDEN` khi đụng CRUD) vs `ADMIN` (đủ CRUD Sản phẩm/FAQ); xử lý `409 CONFLICT` khi Claim (thông báo rõ + tự reload hàng đợi giữ nguyên cảnh báo).
  5. Bổ sung 2 bộ kiểm thử Vitest mới (`reconnectBackfill.test.tsx`, `staffQueueAndRbac.test.tsx`) nâng tổng lên **4 test files / 23 test cases** (giữ nguyên toàn bộ 15 tests W2–W3 và tất cả `data-testid` đã khóa).

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. **Điều kiện tiên quyết:** Repo đã chạy hoàn tất `HuongDan 2.1.1.md` và `HuongDan 3.1.1.md` (`npx tsc --noEmit`, `npm test` 15/15 pass, `npm run build` pass).
2. Thực hiện tuần tự từ **Bước 1** đến **Bước 18** tại **PHẦN E** theo đúng thứ tự phụ thuộc.
3. **Chế độ ghi đè sạch 100%:** Cả file `[NEW]` ở **PHẦN C** lẫn file `[MODIFY]` ở **PHẦN D** đều xuất **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** (tuyệt đối không rút gọn, không dùng diff lệch điểm neo).
4. Sau mỗi Checkpoint, chạy lệnh PowerShell kiểm tra (`npx tsc --noEmit`, `npm test`, `npm run build`). Bước cuối bắt buộc cập nhật `AI_Usage_Log/W4_TV3_LeTriAnh_Log.md`.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & IMPORTS)

### A.1. Cây thư mục tác động (Tổng cộng 25 files: 12 `[NEW]`, 13 `[MODIFY]`)

```text
ai-team4-project/
├── README.md                                            [MODIFY] Cập nhật hướng dẫn Tuần 4 (STOMP /ws/chat, Staff Login, RBAC, 23 Vitest tests)
├── AI_Usage_Log/
│   └── W4_TV3_LeTriAnh_Log.md                           [NEW]    Nhật ký sử dụng AI Tuần 4 chuẩn 11 cột
└── frontend/
    ├── .env.example                                     [MODIFY] Thêm VITE_WS_ENDPOINT, VITE_WS_GUEST_DESTINATION, VITE_WS_STAFF_DESTINATION, VITE_STAFF_LOGIN_PATH
    ├── package.json                                     [MODIFY] Cố định @stomp/stompjs@7.0.0 trong dependencies
    ├── vite.config.ts                                   [MODIFY] Bổ sung proxy /ws (ws: true) cùng /api
    └── src/
        ├── vite-env.d.ts                                [MODIFY] Khai báo kiểu cho 4 biến VITE_WS_* và VITE_STAFF_LOGIN_PATH
        ├── main.tsx                                     [MODIFY] Import thêm ./styles/admin.css
        ├── App.tsx                                      [MODIFY] Import AdminDashboard từ ./components/admin/AdminDashboard, cập nhật header Tuần 4
        ├── styles/
        │   └── admin.css                                [NEW]    Style tách riêng cho AdminLogin, RBAC notice, WS reconnecting badge
        ├── types/
        │   └── contracts.ts                             [MODIFY] Giữ nguyên W1–W3; thêm WsConnectionState, StaffLoginRequest, StaffAuthSession
        ├── services/
        │   ├── httpClient.ts                            [MODIFY] Hỗ trợ thêm staffToken -> header Authorization: Bearer <token>
        │   ├── stompClient.ts                           [NEW]    STOMP client (mock|real), CONNECT header token, exponential backoff, onReconnected
        │   └── staffApiClient.ts                        [NEW]    REST/Mock client cho Staff Login, Queue, Claim, Reply, Return/Close, Admin CRUD Product/FAQ
        ├── hooks/
        │   ├── useStaffQueue.ts                         [NEW]    Headless hook quản lý hàng đợi, claim (409 reload), reply, return/close, STOMP live sync
        │   └── useAdminCatalog.ts                       [NEW]    Headless hook quản trị CRUD Sản phẩm & FAQ (RBAC ADMIN vs STAFF 403)
        ├── components/
        │   ├── ChatWidget.tsx                           [MODIFY] Kết nối stompClient.ts, hiển thị WS_DISCONNECTED/RECONNECTING, tự backfill afterSeq khi nối lại
        │   ├── ChatWidget.test.tsx                      [MODIFY] Truyền noopStompConnect trong test đơn vị W2/W3 (giữ đủ 10 test cases)
        │   ├── AdminDashboard.tsx                       [MODIFY] Re-export 1 dòng tới ./admin/AdminDashboard để tương thích ngược tuyệt đối
        │   ├── storefront/
        │   │   └── ProductCatalog.test.tsx              [MODIFY] Truyền noopStompConnect trong StorefrontChatHarness (giữ đủ 5 test cases)
        │   └── admin/
        │       ├── AdminLogin.tsx                       [NEW]    Form đăng nhập Staff/Admin tách biệt (+ nút chọn nhanh tài khoản demo khi mode=mock)
        │       ├── ProductManager.tsx                   [NEW]    Quản lý CRUD Sản phẩm (chặn STAFF bằng thông báo 403 FORBIDDEN)
        │       ├── FaqManager.tsx                       [NEW]    Quản lý CRUD FAQ (chặn STAFF bằng thông báo 403 FORBIDDEN)
        │       └── AdminDashboard.tsx                   [NEW]    Điều phối đăng nhập, phân quyền tab STAFF vs ADMIN, nối useStaffQueue & useAdminCatalog
        └── __tests__/
            ├── reconnectBackfill.test.tsx               [NEW]    4 tests Vitest cho STOMP backoff, payload parser, WS_DISCONNECTED -> reconnect backfill afterSeq
            └── staffQueueAndRbac.test.tsx               [NEW]    4 tests Vitest cho RBAC STAFF 403 vs ADMIN, Claim 409 reload hàng đợi, và luồng UC-05
```

**Các file giữ nguyên tuyệt đối (không chạm tới):** `frontend/tsconfig.json`, `frontend/index.html`, `frontend/src/test/setup.ts`, `frontend/src/styles.css`, `frontend/src/styles/storefront.css`, `frontend/src/mocks/seedData.ts`, `frontend/src/services/mockBackendService.ts`, `frontend/src/services/chatApiClient.ts`, `frontend/src/services/realChatApiClient.ts`, `frontend/src/hooks/useCatalog.ts`, `frontend/src/components/storefront/ProductCard.tsx`, `frontend/src/components/storefront/ProductCatalog.tsx`.

### A.2. Thư viện & Lệnh cài đặt (Cố định phiên bản `@stomp/stompjs@7.0.0`)

Tại thư mục `D:\A_Code\ai-team4-project\frontend`, chạy chính xác lệnh sau trong PowerShell:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npm install --save-exact @stomp/stompjs@7.0.0
```

### A.3. Bản đồ Import/Export (Import Map)

| File nguồn | Export cung cấp (Exact) | Import từ file khác |
| :--- | :--- | :--- |
| `frontend/src/types/contracts.ts` | Giữ 100% export W1–W3 + **Named exports mới:** `WsConnectionState`, `StaffLoginRequest`, `StaffAuthSession` | Không import file nội bộ |
| `frontend/src/services/httpClient.ts` | Giữ nguyên `ApiFetchOptions` (+ `staffToken?: string`), `normalizeHttpError`, `apiFetch` | `../types/contracts`: `ApiErrorCode`, `ApiErrorResponse`, `ApiException` |
| `frontend/src/services/stompClient.ts` | **Named exports:** `StompChatEvent`, `StompSubscribeOptions`, `StompConnectionHandle`, `computeReconnectBackoffMs`, `resolveWsBrokerUrl`, `resolveStompDestination`, `parseStompPayload`, `createNoopStompHandle`, `connectChatStomp` | `'@stomp/stompjs'`: `Client`, `IMessage`<br>`../types/contracts`: `ConversationState`, `RestMessageDto`, `WsConnectionState`<br>`./chatApiClient`: `ApiMode`, `getApiMode`, `toRestMessage`<br>`./mockBackendService`: `subscribeRealtime` |
| `frontend/src/services/staffApiClient.ts` | **Named exports:** `STAFF_SESSION_STORAGE_KEY`, `StaffConversationDetailResponse`, `StaffApiClient`, `getStaffLoginPath`, `getDemoStaffAccounts`, `readStoredStaffSession`, `writeStoredStaffSession`, `clearStoredStaffSession`, `createStaffApiClient`, `staffApiClient` | `../types/contracts`: `ApiException`, `ConversationState`, `ConversationSummaryDto`, `FaqDto`, `FaqSubtopic`, `FaqUpsertRequest`, `HandoffEventDto`, `MessageDto`, `ProductCategory`, `ProductDto`, `ProductUpsertRequest`, `RestMessageDto`, `RestMessagesPageResponse`, `StaffAuthSession`, `StaffLoginRequest`, `StaffUserDto`<br>`./chatApiClient`: `ApiMode`, `getApiMode`<br>`./httpClient`: `apiFetch`<br>`./mockBackendService`: `claimConversation`, `closeConversation`, `getConversationMessagesForStaff`, `getStaffConversations`, `getStaffUsers`, `listFaqs`, `listProducts`, `returnConversationToBot`, `sendStaffMessage`, `upsertFaq`, `upsertProduct` |
| `frontend/src/hooks/useStaffQueue.ts` | **Named exports:** `UseStaffQueueOptions`, `UseStaffQueueResult`, `useStaffQueue` | `'react'`: `{ useCallback, useEffect, useRef, useState }`<br>`../types/contracts`: `ApiErrorResponse`, `ApiException`, `ConversationState`, `ConversationSummaryDto`, `HandoffEventDto`, `MessageDto`, `StaffAuthSession`, `WsConnectionState`<br>`../services/staffApiClient`: `StaffApiClient`, `staffApiClient`<br>`../services/stompClient`: `StompConnectionHandle`, `StompSubscribeOptions`, `connectChatStomp`<br>`../services/mockBackendService`: `generateClientMessageId` |
| `frontend/src/hooks/useAdminCatalog.ts` | **Named exports:** `UseAdminCatalogOptions`, `UseAdminCatalogResult`, `useAdminCatalog` | `'react'`: `{ useCallback, useEffect, useState }`<br>`../types/contracts`: `ApiErrorResponse`, `ApiException`, `FaqDto`, `FaqUpsertRequest`, `ProductDto`, `ProductUpsertRequest`, `StaffAuthSession`<br>`../services/staffApiClient`: `StaffApiClient`, `staffApiClient` |
| `frontend/src/components/admin/AdminLogin.tsx` | **Named exports:** `AdminLoginProps`, `AdminLogin` | `'react'`: `React`, `{ useState }`<br>`'lucide-react'`: `{ Lock, LogIn, ShieldAlert }`<br>`../../types/contracts`: `ApiErrorResponse`<br>`../../services/chatApiClient`: `ApiMode`<br>`../../services/staffApiClient`: `getDemoStaffAccounts` |
| `frontend/src/components/admin/ProductManager.tsx` | **Named exports:** `ProductManagerProps`, `ProductManager` | `'react'`: `React`, `{ useState }`<br>`'lucide-react'`: `{ Edit3, Lock, Plus, Power }`<br>`../../types/contracts`: `ProductCategory`, `ProductDto`, `ProductUpsertRequest` |
| `frontend/src/components/admin/FaqManager.tsx` | **Named exports:** `FaqManagerProps`, `FaqManager` | `'react'`: `React`, `{ useState }`<br>`'lucide-react'`: `{ Edit3, Lock, Plus, Power }`<br>`../../types/contracts`: `FaqDto`, `FaqSubtopic`, `FaqUpsertRequest` |
| `frontend/src/components/admin/AdminDashboard.tsx` | **Named exports:** `AdminDashboardProps`, `AdminDashboard` | `'react'`: `React`, `{ useState }`<br>`'lucide-react'`: `{ Check, HelpCircle, Lock, LogOut, Package, RefreshCw, RotateCcw, Send, ShieldAlert, Users, Wifi, WifiOff, XCircle }`<br>`../../types/contracts`: `ApiErrorResponse`, `ApiException`, `ConversationState`, `IntentLabel`, `IntentPredictionDto`, `StaffAuthSession`<br>`../../services/staffApiClient`: `StaffApiClient`, `clearStoredStaffSession`, `readStoredStaffSession`, `staffApiClient`, `writeStoredStaffSession`<br>`../../services/stompClient`: `StompConnectionHandle`, `StompSubscribeOptions`<br>`../../hooks/useStaffQueue`: `useStaffQueue`<br>`../../hooks/useAdminCatalog`: `useAdminCatalog`<br>`./AdminLogin`, `./ProductManager`, `./FaqManager` |
| `frontend/src/components/ChatWidget.tsx` | Giữ nguyên export W3 (`PendingChatPrompt`, `ChatWidgetProps` + `stompConnect?`, `mergeWidgetMessages`, `ChatWidget`) | Thêm `../services/stompClient`: `StompConnectionHandle`, `StompSubscribeOptions`, `connectChatStomp` |

---

## PHẦN B: HỢP ĐỒNG DỮ LIỆU & KHUNG XƯƠNG HÀM (CONTRACTS & SKELETONS)

### B.1. Hợp đồng Dữ liệu & Khóa `data-testid` (Tuần 4)

1. **Kiểu dữ liệu mới (`frontend/src/types/contracts.ts`):**
   - `WsConnectionState = 'CONNECTING' | 'CONNECTED' | 'RECONNECTING' | 'DISCONNECTED'`
   - `StaffLoginRequest = { email: string; password: string }`
   - `StaffAuthSession = { token: string; user: StaffUserDto; expiresAt?: string }`
2. **Bảo mật Auth & STOMP (Mục 8.3 & 8.5):**
   - Khách (Guest): `Authorization: Guest <token>` (REST + STOMP `CONNECT` header), lưu riêng tại `sessionStorage['ai_chat_guest_session_v1']`.
   - Nhân viên/Quản trị (Staff/Admin): `Authorization: Bearer <token>` (REST + STOMP `CONNECT` header), lưu riêng tại `sessionStorage['ai_chat_staff_session_v1']`. Tuyệt đối không gắn token vào URL query string.
3. **Danh sách `data-testid` giữ nguyên từ W1–W3 và bổ sung cho W4:**
   - Giữ nguyên toàn bộ W2/W3: `chat-message`, `input-validation-error`, `char-counter`, `catalog-grid`, `product-card-{sku}`, `ask-bot-{sku}`, `bot-suggested-products`, `suggested-product-{sku}`, `bot-faq-answer`, `bot-quick-replies`, `bot-clarify-hint`, `quick-reply-btn`, `bot-safe-fallback`, `ml-unavailable-fallback`, `btn-fallback-handoff`.
   - Bổ sung W4 (STOMP & Admin/RBAC): `ws-status-badge`, `ws-disconnected-banner`, `admin-login-form`, `admin-login-email`, `admin-login-password`, `admin-login-submit`, `admin-login-error`, `quick-login-staff`, `quick-login-admin`, `staff-role-badge`, `staff-ws-badge`, `staff-logout-btn`, `admin-tab-queue`, `admin-tab-products`, `admin-tab-faqs`, `staff-rbac-notice`, `admin-error-banner`, `admin-success-banner`, `staff-queue-list`, `queue-item-{id}`, `btn-claim-conversation`, `btn-return-to-bot`, `btn-close-conversation`, `staff-reply-input`, `staff-reply-submit`, `product-manager`, `product-manager-forbidden`, `faq-manager`, `faq-manager-forbidden`.

### B.2. Đặc tả chi tiết từng hàm (Function Contracts & Inline Pseudocode)

#### 1. `frontend/src/services/stompClient.ts`
- `computeReconnectBackoffMs(attempt: number, baseMs = 1000, maxMs = 15000): number`
  - Tính `Math.min(maxMs, baseMs * 2^attempt)` để chống bão reconnect khi server khởi động lại.
- `resolveWsBrokerUrl(raw?: string): string` & `resolveStompDestination(role, conversationId?, override?): string`
  - Đọc `VITE_WS_ENDPOINT` (mặc định `/ws/chat`), tự chuyển `/ws/chat` sang `ws(s)://<host>/ws/chat` theo `window.location`.
  - Đọc `VITE_WS_GUEST_DESTINATION` (`/user/queue/chat`) và `VITE_WS_STAFF_DESTINATION` (`/user/queue/staff`), hỗ trợ thay `{conversationId}` nếu có.
- `parseStompPayload(rawBody: string): StompChatEvent | null`
  - Parse JSON an toàn (lỗi trả `null`), hỗ trợ cả dạng phẳng Mục 8.3 (`{ type, conversationId, messageId, sequenceNo, senderType, content, createdAt }`) lẫn dạng bọc `{ type, conversationId, status, message }`.
- `connectChatStomp(options: StompSubscribeOptions): StompConnectionHandle`
  - **Nhánh `mock`:** đăng ký `subscribeRealtime`; khi `setSimulatedDisconnected(true)` → chuyển `'DISCONNECTED'` (`WS_DISCONNECTED`) và bỏ qua event phát lúc mất kết nối; khi `setSimulatedDisconnected(false)` → chuyển `'RECONNECTING'` → `'CONNECTED'` và kích `onReconnected()`.
  - **Nhánh `real`:** tạo `@stomp/stompjs` `Client` (`reconnectDelay: 0`), truyền `Authorization` qua `connectHeaders`, lắng nghe `onConnect` / `onWebSocketClose` / `onStompError`; khi rớt kết nối → báo `'DISCONNECTED'` và đặt hẹn giờ `setTimeout` với `computeReconnectBackoffMs`; khi `onConnect` lại sau mất kết nối → reset `attempt = 0`, báo `'CONNECTED'` và kích `onReconnected()`.

#### 2. `frontend/src/services/staffApiClient.ts`
- `createStaffApiClient(modeOverride?: ApiMode): StaffApiClient`
  - **Nhánh `mock`:**
    - `login`: đối chiếu email với `getStaffUsers()`, kiểm tra mật khẩu không rỗng, trả `{ token: 'mock_staff_tok_' + user.id, user }`.
    - `getQueue`, `getConversationDetail`, `claimConversation`, `sendStaffMessage`, `returnToBot`, `closeConversation`: ủy quyền `mockBackendService`.
    - `listProducts`, `listFaqs`, `saveProduct`, `saveFaq`: kiểm tra quyền `session.user.role === 'ADMIN'` cho thao tác quản trị (nếu là `STAFF` ném `403 FORBIDDEN`).
  - **Nhánh `real`:**
    - `login`: `POST ${getStaffLoginPath()}` (mặc định `/api/v1/auth/login`).
    - `getQueue`: `GET /api/v1/staff/queue` (chuẩn hóa `status` ↔ `state`).
    - `getConversationDetail`: `GET /api/v1/conversations/{id}/messages?afterSeq=0&limit=100`.
    - `claimConversation`: `POST /api/v1/staff/conversations/{id}/claim` (`200` hoặc ném `409 CONFLICT`).
    - `sendStaffMessage`: `POST /api/v1/staff/conversations/{id}/messages`.
    - `returnToBot`: `POST /api/v1/staff/conversations/{id}/return-to-bot`.
    - `closeConversation`: `POST /api/v1/staff/conversations/{id}/close`.
    - `listProducts`: `GET /api/v1/products`; `saveProduct`: `POST /api/v1/admin/products` hoặc `PATCH /api/v1/admin/products/{id}`.
    - `listFaqs`: `GET /api/v1/admin/faqs`; `saveFaq`: `POST /api/v1/admin/faqs` hoặc `PATCH /api/v1/admin/faqs/{id}`.

#### 3. `frontend/src/hooks/useStaffQueue.ts` & `frontend/src/hooks/useAdminCatalog.ts`
- `useStaffQueue`: tải hàng đợi, mở STOMP channel cho `STAFF`, đồng bộ live khi có tin mới/reconnect; khi `claimSelected()` nhận `409 CONFLICT` → lưu lỗi vào `error` và gọi `reloadQueue({ preserveFeedback: true })` để hàng đợi lập tức cập nhật chủ mới mà không làm mất banner cảnh báo `409`.
- `useAdminCatalog`: chỉ tải & cho phép thao tác CRUD khi `session.user.role === 'ADMIN'`; nếu bị gọi khi trái quyền hoặc server trả `403 FORBIDDEN`, lưu nguyên `ApiErrorResponse` để UI hiển thị rõ.

---

## PHẦN C: CODE ĐẦY ĐỦ 100% CHO CÁC FILE MỚI (`[NEW]`)

### C.1. Tầng WebSocket STOMP Client (`frontend/src/services/stompClient.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/services/stompClient.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { Client, type IMessage } from '@stomp/stompjs';
import type {
  ConversationState,
  RestMessageDto,
  WsConnectionState
} from '../types/contracts';
import { type ApiMode, getApiMode, toRestMessage } from './chatApiClient';
import { subscribeRealtime } from './mockBackendService';

export interface StompChatEvent {
  type: 'MESSAGE_CREATED' | 'CONVERSATION_UPDATED' | 'STORE_RESET';
  conversationId?: string;
  status?: ConversationState;
  message?: RestMessageDto;
}

export interface StompSubscribeOptions {
  mode?: ApiMode;
  role: 'GUEST' | 'STAFF';
  token: string;
  conversationId?: string;
  brokerUrl?: string;
  destination?: string;
  onEvent: (event: StompChatEvent) => void;
  onStateChange: (state: WsConnectionState, reason?: string) => void;
  onReconnected?: () => void;
  isMockDisconnected?: () => boolean;
  baseBackoffMs?: number;
  maxBackoffMs?: number;
}

export interface StompConnectionHandle {
  disconnect(): void;
  getState(): WsConnectionState;
  setSimulatedDisconnected?(disconnected: boolean): void;
}

const VALID_STATES: readonly ConversationState[] = [
  'BOT_ACTIVE',
  'WAITING_AGENT',
  'AGENT_ACTIVE',
  'CLOSED'
];

function isConversationState(value: unknown): value is ConversationState {
  return (
    typeof value === 'string' &&
    VALID_STATES.includes(value as ConversationState)
  );
}

export function computeReconnectBackoffMs(
  attempt: number,
  baseMs = 1000,
  maxMs = 15000
): number {
  const safeAttempt = Math.max(0, Math.floor(attempt));
  const raw = baseMs * Math.pow(2, safeAttempt);
  return Math.min(maxMs, raw);
}

export function resolveWsBrokerUrl(override?: string): string {
  const raw = (
    override ||
    import.meta.env.VITE_WS_ENDPOINT ||
    '/ws/chat'
  ).trim();
  if (/^wss?:\/\//i.test(raw)) {
    return raw;
  }
  if (/^https?:\/\//i.test(raw)) {
    return raw.replace(/^http/i, 'ws');
  }
  const normalizedPath = raw.startsWith('/') ? raw : `/${raw}`;
  if (typeof window !== 'undefined' && window.location && window.location.host) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${protocol}//${window.location.host}${normalizedPath}`;
  }
  return `ws://127.0.0.1:5173${normalizedPath}`;
}

export function resolveStompDestination(
  role: 'GUEST' | 'STAFF',
  conversationId?: string,
  override?: string
): string {
  const envDefault =
    role === 'GUEST'
      ? import.meta.env.VITE_WS_GUEST_DESTINATION || '/user/queue/chat'
      : import.meta.env.VITE_WS_STAFF_DESTINATION || '/user/queue/staff';
  const template = (override || envDefault).trim();
  if (conversationId && template.includes('{conversationId}')) {
    return template.replace('{conversationId}', encodeURIComponent(conversationId));
  }
  return template;
}

function parseRestMessageFromObj(
  obj: Record<string, unknown>,
  fallbackConversationId?: string
): RestMessageDto | undefined {
  const messageId =
    typeof obj.messageId === 'string'
      ? obj.messageId
      : typeof obj.id === 'string'
        ? obj.id
        : '';
  const seq =
    typeof obj.sequenceNo === 'number'
      ? obj.sequenceNo
      : typeof obj.seq === 'number'
        ? obj.seq
        : NaN;
  const senderType = obj.senderType;

  if (
    messageId.length === 0 ||
    !Number.isFinite(seq) ||
    (senderType !== 'CUSTOMER' &&
      senderType !== 'BOT' &&
      senderType !== 'STAFF' &&
      senderType !== 'SYSTEM')
  ) {
    return undefined;
  }

  return {
    messageId,
    conversationId:
      typeof obj.conversationId === 'string' && obj.conversationId.length > 0
        ? obj.conversationId
        : fallbackConversationId || '',
    sequenceNo: seq,
    clientMessageId:
      typeof obj.clientMessageId === 'string' ? obj.clientMessageId : null,
    senderType,
    senderName: typeof obj.senderName === 'string' ? obj.senderName : undefined,
    content: typeof obj.content === 'string' ? obj.content : '',
    createdAt:
      typeof obj.createdAt === 'string' && obj.createdAt.length > 0
        ? obj.createdAt
        : new Date().toISOString(),
    suggestedProducts: Array.isArray(obj.suggestedProducts)
      ? (obj.suggestedProducts as RestMessageDto['suggestedProducts'])
      : undefined,
    quickReplies: Array.isArray(obj.quickReplies)
      ? obj.quickReplies.filter((x): x is string => typeof x === 'string')
      : undefined
  };
}

export function parseStompPayload(rawBody: string): StompChatEvent | null {
  if (!rawBody || rawBody.trim().length === 0) {
    return null;
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawBody) as unknown;
  } catch (_err) {
    return null;
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return null;
  }
  const obj = parsed as Record<string, unknown>;
  const rawType = typeof obj.type === 'string' ? obj.type.toUpperCase() : '';
  const conversationId =
    typeof obj.conversationId === 'string' ? obj.conversationId : undefined;
  const status = isConversationState(obj.status)
    ? obj.status
    : isConversationState(obj.state)
      ? obj.state
      : undefined;

  const nestedMsgObj =
    obj.message && typeof obj.message === 'object' && !Array.isArray(obj.message)
      ? (obj.message as Record<string, unknown>)
      : null;
  const message = nestedMsgObj
    ? parseRestMessageFromObj(nestedMsgObj, conversationId)
    : parseRestMessageFromObj(obj, conversationId);

  if (rawType === 'STORE_RESET') {
    return { type: 'STORE_RESET' };
  }
  if (rawType === 'CONVERSATION_UPDATED') {
    return {
      type: 'CONVERSATION_UPDATED',
      conversationId,
      status,
      message
    };
  }
  if (rawType === 'MESSAGE_CREATED' || message) {
    return {
      type: 'MESSAGE_CREATED',
      conversationId: conversationId || message?.conversationId,
      status,
      message
    };
  }
  if (status) {
    return {
      type: 'CONVERSATION_UPDATED',
      conversationId,
      status
    };
  }
  return null;
}

export function createNoopStompHandle(
  initialState: WsConnectionState = 'CONNECTED'
): StompConnectionHandle {
  let state: WsConnectionState = initialState;
  return {
    disconnect(): void {
      state = 'DISCONNECTED';
    },
    getState(): WsConnectionState {
      return state;
    }
  };
}

function createMockStompConnection(
  options: StompSubscribeOptions
): StompConnectionHandle {
  let disposed = false;
  let simulatedDisconnected = Boolean(options.isMockDisconnected?.());
  let state: WsConnectionState = simulatedDisconnected ? 'DISCONNECTED' : 'CONNECTED';

  options.onStateChange(
    state,
    simulatedDisconnected ? 'WS_DISCONNECTED' : undefined
  );

  const unsubscribe = subscribeRealtime((event) => {
    if (disposed) {
      return;
    }
    if (event.type === 'STORE_RESET') {
      options.onEvent({ type: 'STORE_RESET' });
      return;
    }
    if (simulatedDisconnected) {
      return;
    }
    if (
      options.role === 'GUEST' &&
      options.conversationId &&
      event.conversationId !== options.conversationId
    ) {
      return;
    }
    if (event.type === 'MESSAGE_CREATED' || event.type === 'CONVERSATION_UPDATED') {
      options.onEvent({
        type: event.type,
        conversationId: event.conversationId,
        status: event.conversation ? event.conversation.state : undefined,
        message: event.message ? toRestMessage(event.message) : undefined
      });
    }
  });

  return {
    disconnect(): void {
      disposed = true;
      state = 'DISCONNECTED';
      unsubscribe();
    },
    getState(): WsConnectionState {
      return state;
    },
    setSimulatedDisconnected(disconnected: boolean): void {
      if (disposed || disconnected === simulatedDisconnected) {
        return;
      }
      simulatedDisconnected = disconnected;
      if (disconnected) {
        state = 'DISCONNECTED';
        options.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
      } else {
        state = 'RECONNECTING';
        options.onStateChange('RECONNECTING');
        state = 'CONNECTED';
        options.onStateChange('CONNECTED');
        if (options.onReconnected) {
          options.onReconnected();
        }
      }
    }
  };
}

function createRealStompConnection(
  options: StompSubscribeOptions
): StompConnectionHandle {
  let disposed = false;
  let state: WsConnectionState = 'CONNECTING';
  let reconnectAttempt = 0;
  let hadDisconnect = false;
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null;

  const baseBackoffMs = options.baseBackoffMs ?? 1000;
  const maxBackoffMs = options.maxBackoffMs ?? 15000;
  const brokerURL = resolveWsBrokerUrl(options.brokerUrl);
  const destination = resolveStompDestination(
    options.role,
    options.conversationId,
    options.destination
  );
  const authHeader =
    options.role === 'GUEST'
      ? `Guest ${options.token.trim()}`
      : `Bearer ${options.token.trim()}`;

  const clearReconnectTimer = (): void => {
    if (reconnectTimer !== null) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
  };

  const client = new Client({
    brokerURL,
    connectHeaders: {
      Authorization: authHeader
    },
    reconnectDelay: 0,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000
  });

  const scheduleReconnect = (): void => {
    if (disposed || reconnectTimer !== null) {
      return;
    }
    hadDisconnect = true;
    const waitMs = computeReconnectBackoffMs(
      reconnectAttempt,
      baseBackoffMs,
      maxBackoffMs
    );
    reconnectAttempt += 1;
    state = 'DISCONNECTED';
    options.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');

    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      if (disposed) {
        return;
      }
      state = 'RECONNECTING';
      options.onStateChange('RECONNECTING');
      try {
        client.activate();
      } catch (_err) {
        scheduleReconnect();
      }
    }, waitMs);
  };

  client.onConnect = () => {
    if (disposed) {
      void client.deactivate();
      return;
    }
    clearReconnectTimer();
    const shouldTriggerBackfill = hadDisconnect;
    hadDisconnect = false;
    reconnectAttempt = 0;
    state = 'CONNECTED';
    options.onStateChange('CONNECTED');

    client.subscribe(destination, (frame: IMessage) => {
      if (disposed) {
        return;
      }
      const evt = parseStompPayload(frame.body);
      if (evt) {
        options.onEvent(evt);
      }
    });

    if (shouldTriggerBackfill && options.onReconnected) {
      options.onReconnected();
    }
  };

  client.onStompError = () => {
    if (!disposed) {
      void client.deactivate();
      scheduleReconnect();
    }
  };

  client.onWebSocketClose = () => {
    if (!disposed) {
      scheduleReconnect();
    }
  };

  client.onWebSocketError = () => {
    if (!disposed) {
      scheduleReconnect();
    }
  };

  options.onStateChange('CONNECTING');
  try {
    client.activate();
  } catch (_err) {
    scheduleReconnect();
  }

  return {
    disconnect(): void {
      disposed = true;
      clearReconnectTimer();
      state = 'DISCONNECTED';
      void client.deactivate();
    },
    getState(): WsConnectionState {
      return state;
    }
  };
}

export function connectChatStomp(
  options: StompSubscribeOptions
): StompConnectionHandle {
  const mode = options.mode || getApiMode();
  return mode === 'real'
    ? createRealStompConnection(options)
    : createMockStompConnection(options);
}
```

---

### C.2. Tầng API Nhân viên & Quản trị (`frontend/src/services/staffApiClient.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/services/staffApiClient.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import type {
  ConversationState,
  ConversationSummaryDto,
  FaqDto,
  FaqSubtopic,
  FaqUpsertRequest,
  HandoffEventDto,
  MessageDto,
  ProductCategory,
  ProductDto,
  ProductUpsertRequest,
  RestMessageDto,
  RestMessagesPageResponse,
  StaffAuthSession,
  StaffLoginRequest,
  StaffUserDto
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { type ApiMode, getApiMode } from './chatApiClient';
import { apiFetch } from './httpClient';
import {
  claimConversation,
  closeConversation,
  getConversationMessagesForStaff,
  getStaffConversations,
  getStaffUsers,
  listFaqs,
  listProducts,
  returnConversationToBot,
  sendStaffMessage,
  upsertFaq,
  upsertProduct
} from './mockBackendService';

export const STAFF_SESSION_STORAGE_KEY = 'ai_chat_staff_session_v1';

export interface StaffConversationDetailResponse {
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
  handoffEvents: HandoffEventDto[];
}

export interface StaffApiClient {
  readonly mode: ApiMode;
  login(payload: StaffLoginRequest): Promise<StaffAuthSession>;
  getQueue(
    session: StaffAuthSession,
    stateFilter?: ConversationState | 'ALL'
  ): Promise<ConversationSummaryDto[]>;
  getConversationDetail(
    session: StaffAuthSession,
    conversationId: string,
    fallbackSummary?: ConversationSummaryDto
  ): Promise<StaffConversationDetailResponse>;
  claimConversation(
    session: StaffAuthSession,
    conversationId: string
  ): Promise<ConversationSummaryDto>;
  sendStaffMessage(
    session: StaffAuthSession,
    conversationId: string,
    payload: { clientMessageId: string; content: string }
  ): Promise<MessageDto>;
  returnToBot(
    session: StaffAuthSession,
    conversationId: string,
    reason: string
  ): Promise<ConversationSummaryDto>;
  closeConversation(
    session: StaffAuthSession,
    conversationId: string,
    reason: string
  ): Promise<ConversationSummaryDto>;
  listProducts(session: StaffAuthSession): Promise<ProductDto[]>;
  saveProduct(
    session: StaffAuthSession,
    payload: ProductUpsertRequest
  ): Promise<ProductDto>;
  listFaqs(session: StaffAuthSession): Promise<FaqDto[]>;
  saveFaq(
    session: StaffAuthSession,
    payload: FaqUpsertRequest
  ): Promise<FaqDto>;
}

export function getStaffLoginPath(): string {
  const raw = (import.meta.env.VITE_STAFF_LOGIN_PATH || '/api/v1/auth/login').trim();
  return raw.startsWith('/') ? raw : `/${raw}`;
}

export function getDemoStaffAccounts(): StaffUserDto[] {
  return getStaffUsers();
}

export function readStoredStaffSession(): StaffAuthSession | null {
  try {
    const raw = window.sessionStorage.getItem(STAFF_SESSION_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StaffAuthSession>;
    if (
      parsed &&
      typeof parsed.token === 'string' &&
      parsed.token.length > 0 &&
      parsed.user &&
      typeof parsed.user.id === 'string' &&
      typeof parsed.user.email === 'string' &&
      (parsed.user.role === 'STAFF' || parsed.user.role === 'ADMIN')
    ) {
      return {
        token: parsed.token,
        user: parsed.user,
        expiresAt: parsed.expiresAt
      };
    }
    return null;
  } catch (_err) {
    return null;
  }
}

export function writeStoredStaffSession(session: StaffAuthSession): void {
  try {
    window.sessionStorage.setItem(STAFF_SESSION_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

export function clearStoredStaffSession(): void {
  try {
    window.sessionStorage.removeItem(STAFF_SESSION_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

function unwrapArray(raw: unknown): unknown[] {
  if (Array.isArray(raw)) {
    return raw;
  }
  if (raw && typeof raw === 'object') {
    const obj = raw as Record<string, unknown>;
    const candidates = [
      obj.conversations,
      obj.items,
      obj.content,
      obj.products,
      obj.faqs,
      obj.data
    ];
    for (const c of candidates) {
      if (Array.isArray(c)) {
        return c;
      }
    }
  }
  return [];
}

function normalizeConversationSummary(raw: unknown): ConversationSummaryDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const id =
    typeof obj.id === 'string'
      ? obj.id
      : typeof obj.conversationId === 'string'
        ? obj.conversationId
        : '';
  if (id.length === 0) {
    return null;
  }
  const rawState = (obj.state ?? obj.status ?? 'BOT_ACTIVE') as ConversationState;
  return {
    id,
    customerSessionId:
      typeof obj.customerSessionId === 'string' ? obj.customerSessionId : '',
    guestDisplayName:
      typeof obj.guestDisplayName === 'string'
        ? obj.guestDisplayName
        : `Khách ${id.slice(0, 8)}`,
    state: rawState,
    assignedStaffId:
      typeof obj.assignedStaffId === 'string' ? obj.assignedStaffId : null,
    assignedStaffName:
      typeof obj.assignedStaffName === 'string' ? obj.assignedStaffName : null,
    lastSeq:
      typeof obj.lastSeq === 'number'
        ? obj.lastSeq
        : typeof obj.lastMessageSeq === 'number'
          ? obj.lastMessageSeq
          : 0,
    lastMessagePreview:
      typeof obj.lastMessagePreview === 'string' ? obj.lastMessagePreview : '',
    lastIntent: (obj.lastIntent as ConversationSummaryDto['lastIntent']) ?? null,
    lastDecision: (obj.lastDecision as ConversationSummaryDto['lastDecision']) ?? null,
    unreadForStaff: typeof obj.unreadForStaff === 'number' ? obj.unreadForStaff : 0,
    updatedAt:
      typeof obj.updatedAt === 'string' ? obj.updatedAt : new Date().toISOString()
  };
}

function restMessageToStaffMessage(msg: RestMessageDto): MessageDto {
  return {
    id: msg.messageId,
    conversationId: msg.conversationId,
    seq: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || msg.senderType,
    content: msg.content,
    createdAt: msg.createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: msg.quickReplies || []
  };
}

function normalizeAdminProduct(raw: unknown): ProductDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const sku =
    typeof obj.sku === 'string'
      ? obj.sku
      : typeof obj.code === 'string'
        ? obj.code
        : '';
  const name = typeof obj.name === 'string' ? obj.name : '';
  if (sku.length === 0 && name.length === 0) {
    return null;
  }
  const attrs =
    obj.attributes && typeof obj.attributes === 'object' && !Array.isArray(obj.attributes)
      ? (obj.attributes as Record<string, unknown>)
      : {};
  const sizes = Array.isArray(attrs.sizes)
    ? attrs.sizes.map(String)
    : Array.isArray(obj.sizes)
      ? obj.sizes.map(String)
      : [];
  const colors = Array.isArray(attrs.colors)
    ? attrs.colors.map(String)
    : Array.isArray(obj.colors)
      ? obj.colors.map(String)
      : [];
  const priceNum = Number(obj.price ?? obj.priceVnd ?? 0);
  const stockNum = Number(obj.stockQty ?? obj.stock_qty ?? 0);
  const validCategories: readonly ProductCategory[] = [
    'ao_thun',
    'so_mi',
    'quan_jeans',
    'ao_khoac',
    'phu_kien'
  ];
  const category = validCategories.includes(obj.category as ProductCategory)
    ? (obj.category as ProductCategory)
    : 'ao_thun';

  return {
    id: typeof obj.id === 'string' ? obj.id : `prod_${sku}`,
    code: sku,
    sku,
    name,
    category,
    priceVnd: Number.isFinite(priceNum) ? priceNum : 0,
    price: Number.isFinite(priceNum) ? priceNum : 0,
    sizes,
    colors,
    material:
      typeof attrs.material === 'string'
        ? attrs.material
        : typeof obj.material === 'string'
          ? obj.material
          : '',
    attributes: {
      sizes,
      colors,
      material:
        typeof attrs.material === 'string'
          ? attrs.material
          : typeof obj.material === 'string'
            ? obj.material
            : '',
      description:
        typeof attrs.description === 'string'
          ? attrs.description
          : typeof obj.description === 'string'
            ? obj.description
            : ''
    },
    stockQty: Number.isFinite(stockNum) ? Math.floor(stockNum) : 0,
    isActive:
      typeof obj.isActive === 'boolean'
        ? obj.isActive
        : typeof obj.is_active === 'boolean'
          ? obj.is_active
          : true,
    description:
      typeof attrs.description === 'string'
        ? attrs.description
        : typeof obj.description === 'string'
          ? obj.description
          : ''
  };
}

function normalizeAdminFaq(raw: unknown): FaqDto | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const obj = raw as Record<string, unknown>;
  const id = typeof obj.id === 'string' ? obj.id : '';
  const title =
    typeof obj.title === 'string'
      ? obj.title
      : typeof obj.question === 'string'
        ? obj.question
        : '';
  const answerTemplate =
    typeof obj.answerTemplate === 'string'
      ? obj.answerTemplate
      : typeof obj.answer_template === 'string'
        ? obj.answer_template
        : '';
  if (id.length === 0 && title.length === 0) {
    return null;
  }
  const rawIntent = obj.intent ?? obj.intentCode ?? obj.intent_code;
  const intent: FaqDto['intent'] =
    rawIntent === 'RETURN_POLICY' ? 'RETURN_POLICY' : 'SHIPPING_POLICY';
  const subtopic = (obj.subtopic as FaqSubtopic) || 'GENERAL';
  return {
    id: id || `faq_${Date.now()}`,
    intent,
    subtopic,
    title,
    answerTemplate,
    keywords: Array.isArray(obj.keywords) ? obj.keywords.map(String) : [],
    isActive:
      typeof obj.isActive === 'boolean'
        ? obj.isActive
        : typeof obj.is_active === 'boolean'
          ? obj.is_active
          : true,
    updatedAt:
      typeof obj.updatedAt === 'string'
        ? obj.updatedAt
        : typeof obj.updated_at === 'string'
          ? obj.updated_at
          : new Date().toISOString()
  };
}

function assertAdminRole(session: StaffAuthSession, resourceName: string): void {
  if (session.user.role !== 'ADMIN') {
    throw new ApiException(403, {
      code: 'FORBIDDEN',
      message: `Tài khoản ${session.user.fullName} (vai trò ${session.user.role}) không có quyền quản trị ${resourceName} (403 FORBIDDEN).`,
      requestId: `req_rbac_${Date.now()}`
    });
  }
}

function createMockStaffApiClient(): StaffApiClient {
  return {
    mode: 'mock',

    async login(payload: StaffLoginRequest): Promise<StaffAuthSession> {
      const email = payload.email.trim().toLowerCase();
      const password = payload.password.trim();
      if (email.length === 0 || password.length === 0) {
        throw new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Vui lòng nhập đầy đủ Email và Mật khẩu đăng nhập.',
          requestId: `req_login_${Date.now()}`
        });
      }
      const matched = getStaffUsers().find(
        (u) => u.email.toLowerCase() === email || u.id.toLowerCase() === email
      );
      if (!matched) {
        throw new ApiException(401, {
          code: 'SESSION_EXPIRED',
          message:
            'Sai thông tin đăng nhập. Tài khoản demo: khoa.staff@team4shop.vn (STAFF) hoặc trianh.admin@team4shop.vn (ADMIN).',
          requestId: `req_login_${Date.now()}`
        });
      }
      return {
        token: `mock_staff_tok_${matched.id}`,
        user: matched
      };
    },

    async getQueue(
      session: StaffAuthSession,
      stateFilter: ConversationState | 'ALL' = 'ALL'
    ): Promise<ConversationSummaryDto[]> {
      return getStaffConversations(session.user.id, stateFilter);
    },

    async getConversationDetail(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<StaffConversationDetailResponse> {
      return getConversationMessagesForStaff(conversationId, session.user.id);
    },

    async claimConversation(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<ConversationSummaryDto> {
      return claimConversation(conversationId, { staffUserId: session.user.id });
    },

    async sendStaffMessage(
      session: StaffAuthSession,
      conversationId: string,
      payload: { clientMessageId: string; content: string }
    ): Promise<MessageDto> {
      return sendStaffMessage(conversationId, {
        staffUserId: session.user.id,
        clientMessageId: payload.clientMessageId,
        content: payload.content
      });
    },

    async returnToBot(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      return returnConversationToBot(conversationId, {
        staffUserId: session.user.id,
        reason
      });
    },

    async closeConversation(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      return closeConversation(conversationId, {
        staffUserId: session.user.id,
        reason
      });
    },

    async listProducts(session: StaffAuthSession): Promise<ProductDto[]> {
      assertAdminRole(session, 'Sản phẩm');
      return listProducts(false);
    },

    async saveProduct(
      session: StaffAuthSession,
      payload: ProductUpsertRequest
    ): Promise<ProductDto> {
      assertAdminRole(session, 'Sản phẩm');
      return upsertProduct(session.user.id, payload);
    },

    async listFaqs(session: StaffAuthSession): Promise<FaqDto[]> {
      assertAdminRole(session, 'FAQ');
      return listFaqs(false);
    },

    async saveFaq(
      session: StaffAuthSession,
      payload: FaqUpsertRequest
    ): Promise<FaqDto> {
      assertAdminRole(session, 'FAQ');
      return upsertFaq(session.user.id, payload);
    }
  };
}

function createRealStaffApiClient(): StaffApiClient {
  return {
    mode: 'real',

    async login(payload: StaffLoginRequest): Promise<StaffAuthSession> {
      const email = payload.email.trim();
      const password = payload.password;
      if (email.length === 0 || password.trim().length === 0) {
        throw new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Vui lòng nhập đầy đủ Email và Mật khẩu.',
          requestId: `req_login_${Date.now()}`
        });
      }
      const raw = await apiFetch<Record<string, unknown>>(getStaffLoginPath(), {
        method: 'POST',
        body: { email, password }
      });
      const token =
        typeof raw?.token === 'string'
          ? raw.token
          : typeof raw?.accessToken === 'string'
            ? raw.accessToken
            : '';
      const rawUser =
        raw?.user && typeof raw.user === 'object'
          ? (raw.user as Record<string, unknown>)
          : raw;
      const role = rawUser?.role === 'ADMIN' ? 'ADMIN' : 'STAFF';
      if (token.length === 0) {
        throw new ApiException(401, {
          code: 'SESSION_EXPIRED',
          message: 'Phản hồi đăng nhập từ máy chủ không chứa token hợp lệ.',
          requestId: `req_login_${Date.now()}`
        });
      }
      return {
        token,
        expiresAt: typeof raw?.expiresAt === 'string' ? raw.expiresAt : undefined,
        user: {
          id:
            typeof rawUser?.id === 'string'
              ? rawUser.id
              : typeof rawUser?.staffUserId === 'string'
                ? rawUser.staffUserId
                : email,
          fullName:
            typeof rawUser?.fullName === 'string'
              ? rawUser.fullName
              : typeof rawUser?.name === 'string'
                ? rawUser.name
                : email,
          email: typeof rawUser?.email === 'string' ? rawUser.email : email,
          role
        }
      };
    },

    async getQueue(
      session: StaffAuthSession,
      stateFilter: ConversationState | 'ALL' = 'ALL'
    ): Promise<ConversationSummaryDto[]> {
      const query =
        stateFilter !== 'ALL' ? `?status=${encodeURIComponent(stateFilter)}` : '';
      const raw = await apiFetch<unknown>(`/api/v1/staff/queue${query}`, {
        method: 'GET',
        staffToken: session.token
      });
      const list: ConversationSummaryDto[] = [];
      for (const item of unwrapArray(raw)) {
        const normalized = normalizeConversationSummary(item);
        if (normalized) {
          list.push(normalized);
        }
      }
      return list;
    },

    async getConversationDetail(
      session: StaffAuthSession,
      conversationId: string,
      fallbackSummary?: ConversationSummaryDto
    ): Promise<StaffConversationDetailResponse> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<Partial<RestMessagesPageResponse>>(
        `/api/v1/conversations/${encoded}/messages?afterSeq=0&limit=100`,
        {
          method: 'GET',
          staffToken: session.token
        }
      );
      const messages = Array.isArray(raw?.messages)
        ? raw.messages.map(restMessageToStaffMessage)
        : [];
      const summary: ConversationSummaryDto = fallbackSummary
        ? Object.assign({}, fallbackSummary, {
            state: raw?.status || fallbackSummary.state
          })
        : {
            id: conversationId,
            customerSessionId: '',
            guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
            state: raw?.status || 'WAITING_AGENT',
            assignedStaffId: null,
            assignedStaffName: null,
            lastSeq: raw?.nextSeq || 0,
            lastMessagePreview:
              messages.length > 0 ? messages[messages.length - 1].content : '',
            lastIntent: null,
            lastDecision: null,
            unreadForStaff: 0,
            updatedAt: new Date().toISOString()
          };
      return {
        conversation: summary,
        messages,
        handoffEvents: []
      };
    },

    async claimConversation(
      session: StaffAuthSession,
      conversationId: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<unknown>(
        `/api/v1/staff/conversations/${encoded}/claim`,
        {
          method: 'POST',
          staffToken: session.token
        }
      );
      return (
        normalizeConversationSummary(raw) || {
          id: conversationId,
          customerSessionId: '',
          guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
          state: 'AGENT_ACTIVE',
          assignedStaffId: session.user.id,
          assignedStaffName: session.user.fullName,
          lastSeq: 0,
          lastMessagePreview: '',
          lastIntent: null,
          lastDecision: null,
          unreadForStaff: 0,
          updatedAt: new Date().toISOString()
        }
      );
    },

    async sendStaffMessage(
      session: StaffAuthSession,
      conversationId: string,
      payload: { clientMessageId: string; content: string }
    ): Promise<MessageDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<RestMessageDto>(
        `/api/v1/staff/conversations/${encoded}/messages`,
        {
          method: 'POST',
          staffToken: session.token,
          body: payload
        }
      );
      return restMessageToStaffMessage(raw);
    },

    async returnToBot(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<unknown>(
        `/api/v1/staff/conversations/${encoded}/return-to-bot`,
        {
          method: 'POST',
          staffToken: session.token,
          body: { reason }
        }
      );
      return (
        normalizeConversationSummary(raw) || {
          id: conversationId,
          customerSessionId: '',
          guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
          state: 'BOT_ACTIVE',
          assignedStaffId: null,
          assignedStaffName: null,
          lastSeq: 0,
          lastMessagePreview: '',
          lastIntent: null,
          lastDecision: null,
          unreadForStaff: 0,
          updatedAt: new Date().toISOString()
        }
      );
    },

    async closeConversation(
      session: StaffAuthSession,
      conversationId: string,
      reason: string
    ): Promise<ConversationSummaryDto> {
      const encoded = encodeURIComponent(conversationId);
      const raw = await apiFetch<unknown>(
        `/api/v1/staff/conversations/${encoded}/close`,
        {
          method: 'POST',
          staffToken: session.token,
          body: { reason }
        }
      );
      return (
        normalizeConversationSummary(raw) || {
          id: conversationId,
          customerSessionId: '',
          guestDisplayName: `Khách ${conversationId.slice(0, 8)}`,
          state: 'CLOSED',
          assignedStaffId: session.user.id,
          assignedStaffName: session.user.fullName,
          lastSeq: 0,
          lastMessagePreview: '',
          lastIntent: null,
          lastDecision: null,
          unreadForStaff: 0,
          updatedAt: new Date().toISOString()
        }
      );
    },

    async listProducts(session: StaffAuthSession): Promise<ProductDto[]> {
      const raw = await apiFetch<unknown>('/api/v1/products', {
        method: 'GET',
        staffToken: session.token
      });
      const result: ProductDto[] = [];
      for (const item of unwrapArray(raw)) {
        const normalized = normalizeAdminProduct(item);
        if (normalized) {
          result.push(normalized);
        }
      }
      return result;
    },

    async saveProduct(
      session: StaffAuthSession,
      payload: ProductUpsertRequest
    ): Promise<ProductDto> {
      const isEdit = Boolean(payload.id && payload.id.trim().length > 0);
      const path = isEdit
        ? `/api/v1/admin/products/${encodeURIComponent(payload.id as string)}`
        : '/api/v1/admin/products';
      const body = {
        sku: payload.code.trim().toUpperCase(),
        code: payload.code.trim().toUpperCase(),
        name: payload.name.trim(),
        category: payload.category,
        price: payload.priceVnd,
        priceVnd: payload.priceVnd,
        stockQty: payload.stockQty,
        isActive: payload.isActive,
        attributes: {
          sizes: payload.sizes,
          colors: payload.colors,
          material: payload.material,
          description: payload.description
        }
      };
      const raw = await apiFetch<unknown>(path, {
        method: isEdit ? 'PATCH' : 'POST',
        staffToken: session.token,
        body
      });
      return (
        normalizeAdminProduct(raw) || {
          id: payload.id || `prod_${payload.code}`,
          code: payload.code,
          sku: payload.code,
          name: payload.name,
          category: payload.category,
          priceVnd: payload.priceVnd,
          price: payload.priceVnd,
          sizes: payload.sizes,
          colors: payload.colors,
          material: payload.material,
          stockQty: payload.stockQty,
          isActive: payload.isActive,
          description: payload.description
        }
      );
    },

    async listFaqs(session: StaffAuthSession): Promise<FaqDto[]> {
      const raw = await apiFetch<unknown>('/api/v1/admin/faqs', {
        method: 'GET',
        staffToken: session.token
      });
      const result: FaqDto[] = [];
      for (const item of unwrapArray(raw)) {
        const normalized = normalizeAdminFaq(item);
        if (normalized) {
          result.push(normalized);
        }
      }
      return result;
    },

    async saveFaq(
      session: StaffAuthSession,
      payload: FaqUpsertRequest
    ): Promise<FaqDto> {
      const isEdit = Boolean(payload.id && payload.id.trim().length > 0);
      const path = isEdit
        ? `/api/v1/admin/faqs/${encodeURIComponent(payload.id as string)}`
        : '/api/v1/admin/faqs';
      const body = {
        intentCode: payload.intent,
        intent: payload.intent,
        subtopic: payload.subtopic,
        question: payload.title.trim(),
        title: payload.title.trim(),
        answerTemplate: payload.answerTemplate.trim(),
        keywords: payload.keywords,
        isActive: payload.isActive
      };
      const raw = await apiFetch<unknown>(path, {
        method: isEdit ? 'PATCH' : 'POST',
        staffToken: session.token,
        body
      });
      return (
        normalizeAdminFaq(raw) || {
          id: payload.id || `faq_${Date.now()}`,
          intent: payload.intent,
          subtopic: payload.subtopic,
          title: payload.title,
          answerTemplate: payload.answerTemplate,
          keywords: payload.keywords,
          isActive: payload.isActive,
          updatedAt: new Date().toISOString()
        }
      );
    }
  };
}

export function createStaffApiClient(modeOverride?: ApiMode): StaffApiClient {
  const mode = modeOverride || getApiMode();
  return mode === 'real' ? createRealStaffApiClient() : createMockStaffApiClient();
}

export const staffApiClient: StaffApiClient = createStaffApiClient();
```

---

### C.3. Headless Hook Hàng đợi & Tiếp quản Nhân viên (`frontend/src/hooks/useStaffQueue.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/hooks/useStaffQueue.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { useCallback, useEffect, useRef, useState } from 'react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  HandoffEventDto,
  MessageDto,
  StaffAuthSession,
  WsConnectionState
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';
import { generateClientMessageId } from '../services/mockBackendService';

export interface UseStaffQueueOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  syncRevision?: number;
}

export interface UseStaffQueueResult {
  stateFilter: ConversationState | 'ALL';
  setStateFilter: (filter: ConversationState | 'ALL') => void;
  conversations: ConversationSummaryDto[];
  selectedConvId: string;
  convDetail: ConversationSummaryDto | null;
  convMessages: MessageDto[];
  handoffEvents: HandoffEventDto[];
  wsState: WsConnectionState;
  isLoading: boolean;
  error: ApiErrorResponse | null;
  notice: string | null;
  clearFeedback: () => void;
  reloadQueue: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  selectConversation: (convId: string) => Promise<void>;
  claimSelected: () => Promise<void>;
  sendReply: (content: string) => Promise<boolean>;
  returnToBot: (reason?: string) => Promise<void>;
  closeSelected: (reason?: string) => Promise<void>;
}

export function useStaffQueue(
  options: UseStaffQueueOptions
): UseStaffQueueResult {
  const {
    session,
    staffClient = staffApiClient,
    stompConnect = connectChatStomp,
    syncRevision = 0
  } = options;

  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>('ALL');
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [wsState, setWsState] = useState<WsConnectionState>('DISCONNECTED');
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const selectedConvIdRef = useRef<string>('');
  selectedConvIdRef.current = selectedConvId;

  const clearFeedback = useCallback((): void => {
    setError(null);
    setNotice(null);
  }, []);

  const reloadQueue = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session) {
        setConversations([]);
        setSelectedConvId('');
        setConvDetail(null);
        setConvMessages([]);
        setHandoffEvents([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      setIsLoading(true);
      try {
        const list = await staffClient.getQueue(session, stateFilter);
        setConversations(list);

        if (list.length === 0) {
          setSelectedConvId('');
          setConvDetail(null);
          setConvMessages([]);
          setHandoffEvents([]);
          return;
        }

        const currentId = selectedConvIdRef.current;
        const matched = list.find((c) => c.id === currentId) || list[0];
        setSelectedConvId(matched.id);

        const detail = await staffClient.getConversationDetail(
          session,
          matched.id,
          matched
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
      } finally {
        setIsLoading(false);
      }
    },
    [session, staffClient, stateFilter]
  );

  useEffect(() => {
    void reloadQueue();
  }, [reloadQueue, syncRevision]);

  useEffect(() => {
    if (!session) {
      setWsState('DISCONNECTED');
      return;
    }
    const handle = stompConnect({
      mode: staffClient.mode,
      role: 'STAFF',
      token: session.token,
      onEvent: () => {
        void reloadQueue({ preserveFeedback: true });
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void reloadQueue({ preserveFeedback: true });
      }
    });
    return () => {
      handle.disconnect();
    };
  }, [reloadQueue, session, staffClient.mode, stompConnect]);

  const selectConversation = useCallback(
    async (convId: string): Promise<void> => {
      if (!session) {
        return;
      }
      setSelectedConvId(convId);
      setError(null);
      setNotice(null);
      try {
        const summary = conversations.find((c) => c.id === convId);
        const detail = await staffClient.getConversationDetail(
          session,
          convId,
          summary
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
      }
    },
    [conversations, session, staffClient]
  );

  const claimSelected = useCallback(async (): Promise<void> => {
    if (!session || !convDetail) {
      return;
    }
    setError(null);
    setNotice(null);
    try {
      await staffClient.claimConversation(session, convDetail.id);
      setNotice(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${session.user.fullName}.`
      );
      await reloadQueue({ preserveFeedback: true });
    } catch (err) {
      if (err instanceof ApiException) {
        setError(err.payload);
        if (err.payload.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
      }
    }
  }, [convDetail, reloadQueue, session, staffClient]);

  const sendReply = useCallback(
    async (content: string): Promise<boolean> => {
      if (!session || !convDetail) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.sendStaffMessage(session, convDetail.id, {
          clientMessageId: generateClientMessageId(),
          content
        });
        await reloadQueue({ preserveFeedback: true });
        return true;
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
        return false;
      }
    },
    [convDetail, reloadQueue, session, staffClient]
  );

  const returnToBot = useCallback(
    async (reason = 'Nhân viên trả phiên về Bot hỗ trợ tiếp'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.returnToBot(session, convDetail.id, reason);
        setNotice(`Đã chuyển ${convDetail.id} về trạng thái BOT_ACTIVE.`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
          if (err.payload.code === 'CONFLICT') {
            await reloadQueue({ preserveFeedback: true });
          }
        }
      }
    },
    [convDetail, reloadQueue, session, staffClient]
  );

  const closeSelected = useCallback(
    async (reason = 'Nhân viên xác nhận đã giải quyết xong'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.closeConversation(session, convDetail.id, reason);
        setNotice(`Đã đóng hội thoại ${convDetail.id} (CLOSED).`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
          if (err.payload.code === 'CONFLICT') {
            await reloadQueue({ preserveFeedback: true });
          }
        }
      }
    },
    [convDetail, reloadQueue, session, staffClient]
  );

  return {
    stateFilter,
    setStateFilter,
    conversations,
    selectedConvId,
    convDetail,
    convMessages,
    handoffEvents,
    wsState,
    isLoading,
    error,
    notice,
    clearFeedback,
    reloadQueue,
    selectConversation,
    claimSelected,
    sendReply,
    returnToBot,
    closeSelected
  };
}
```

---

### C.4. Headless Hook Quản trị Sản phẩm & FAQ (`frontend/src/hooks/useAdminCatalog.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/hooks/useAdminCatalog.ts` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { useCallback, useEffect, useState } from 'react';
import type {
  ApiErrorResponse,
  FaqDto,
  FaqUpsertRequest,
  ProductDto,
  ProductUpsertRequest,
  StaffAuthSession
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';

export interface UseAdminCatalogOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  syncRevision?: number;
}

export interface UseAdminCatalogResult {
  isAdmin: boolean;
  products: ProductDto[];
  faqs: FaqDto[];
  isLoading: boolean;
  error: ApiErrorResponse | null;
  notice: string | null;
  clearFeedback: () => void;
  reloadCatalog: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  saveProduct: (payload: ProductUpsertRequest) => Promise<boolean>;
  toggleProductActive: (product: ProductDto) => Promise<void>;
  saveFaq: (payload: FaqUpsertRequest) => Promise<boolean>;
  toggleFaqActive: (faq: FaqDto) => Promise<void>;
}

export function useAdminCatalog(
  options: UseAdminCatalogOptions
): UseAdminCatalogResult {
  const { session, staffClient = staffApiClient, syncRevision = 0 } = options;
  const isAdmin = session?.user.role === 'ADMIN';

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [faqs, setFaqs] = useState<FaqDto[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const clearFeedback = useCallback((): void => {
    setError(null);
    setNotice(null);
  }, []);

  const reloadCatalog = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session || session.user.role !== 'ADMIN') {
        setProducts([]);
        setFaqs([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      setIsLoading(true);
      try {
        const [prodList, faqList] = await Promise.all([
          staffClient.listProducts(session),
          staffClient.listFaqs(session)
        ]);
        setProducts(prodList);
        setFaqs(faqList);
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
      } finally {
        setIsLoading(false);
      }
    },
    [session, staffClient]
  );

  useEffect(() => {
    void reloadCatalog();
  }, [reloadCatalog, syncRevision]);

  const saveProduct = useCallback(
    async (payload: ProductUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveProduct(session, payload);
        setNotice(
          `Đã lưu sản phẩm [${saved.code}] ${saved.name} (isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
        return false;
      }
    },
    [reloadCatalog, session, staffClient]
  );

  const toggleProductActive = useCallback(
    async (product: ProductDto): Promise<void> => {
      await saveProduct({
        id: product.id,
        code: product.code,
        name: product.name,
        category: product.category,
        priceVnd: product.priceVnd,
        sizes: product.sizes,
        colors: product.colors,
        material: product.material,
        stockQty: product.stockQty,
        isActive: !product.isActive,
        description: product.description
      });
    },
    [saveProduct]
  );

  const saveFaq = useCallback(
    async (payload: FaqUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveFaq(session, payload);
        setNotice(
          `Đã lưu FAQ "${saved.title}" (${saved.subtopic}, isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        if (err instanceof ApiException) {
          setError(err.payload);
        }
        return false;
      }
    },
    [reloadCatalog, session, staffClient]
  );

  const toggleFaqActive = useCallback(
    async (faq: FaqDto): Promise<void> => {
      await saveFaq({
        id: faq.id,
        intent: faq.intent,
        subtopic: faq.subtopic,
        title: faq.title,
        answerTemplate: faq.answerTemplate,
        keywords: faq.keywords,
        isActive: !faq.isActive
      });
    },
    [saveFaq]
  );

  return {
    isAdmin,
    products,
    faqs,
    isLoading,
    error,
    notice,
    clearFeedback,
    reloadCatalog,
    saveProduct,
    toggleProductActive,
    saveFaq,
    toggleFaqActive
  };
}
```

---

### C.5. Component Đăng nhập Nhân viên / Quản trị (`frontend/src/components/admin/AdminLogin.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/admin/AdminLogin.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React, { useState } from 'react';
import { Lock, LogIn, ShieldAlert } from 'lucide-react';
import type { ApiErrorResponse } from '../../types/contracts';
import type { ApiMode } from '../../services/chatApiClient';
import { getDemoStaffAccounts } from '../../services/staffApiClient';

export interface AdminLoginProps {
  mode: ApiMode;
  onLogin: (email: string, password: string) => Promise<void>;
  isSubmitting: boolean;
  error: ApiErrorResponse | null;
}

export const AdminLogin: React.FC<AdminLoginProps> = ({
  mode,
  onLogin,
  isSubmitting,
  error
}) => {
  const [email, setEmail] = useState<string>('');
  const [password, setPassword] = useState<string>('');
  const demoAccounts = mode === 'mock' ? getDemoStaffAccounts() : [];

  const handleSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void onLogin(email, password);
  };

  return (
    <section className="panel admin-panel admin-login-panel">
      <header className="panel-header admin-header">
        <div className="header-icon-title">
          <Lock size={18} />
          <div>
            <h2>Đăng nhập Staff / Admin Console</h2>
            <div className="sub-meta">
              Xác thực tách biệt với Guest session (<code>Authorization: Bearer</code>) |
              Mode: <code>{mode.toUpperCase()}</code>
            </div>
          </div>
        </div>
      </header>

      <div className="admin-login-body">
        {error && (
          <div
            className="alert-banner alert-error"
            role="alert"
            data-testid="admin-login-error"
          >
            <ShieldAlert size={16} />
            <div>
              <strong>[{error.code}]</strong> {error.message}
            </div>
          </div>
        )}

        <form
          className="admin-login-form"
          data-testid="admin-login-form"
          onSubmit={handleSubmit}
        >
          <label>
            Email nhân viên / quản trị:
            <input
              type="text"
              data-testid="admin-login-email"
              placeholder="VD: khoa.staff@team4shop.vn"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <label>
            Mật khẩu:
            <input
              type="password"
              data-testid="admin-login-password"
              placeholder="Nhập mật khẩu..."
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <button
            type="submit"
            className="btn-primary"
            data-testid="admin-login-submit"
            disabled={isSubmitting}
          >
            <LogIn size={15} /> {isSubmitting ? 'Đang đăng nhập...' : 'Đăng nhập'}
          </button>
        </form>

        {mode === 'mock' && demoAccounts.length > 0 && (
          <div className="demo-accounts-box">
            <div className="demo-accounts-title">
              Đăng nhập nhanh tài khoản Demo (chỉ bật khi <code>VITE_API_MODE=mock</code>):
            </div>
            <div className="demo-accounts-actions">
              {demoAccounts.map((acc) => (
                <button
                  key={acc.id}
                  type="button"
                  className="btn-secondary-xs"
                  data-testid={
                    acc.role === 'ADMIN' ? 'quick-login-admin' : 'quick-login-staff'
                  }
                  disabled={isSubmitting}
                  onClick={() => {
                    void onLogin(acc.email, 'demo123');
                  }}
                >
                  {acc.id} — {acc.fullName} ({acc.role})
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </section>
  );
};
```

---

### C.6. Component Quản trị Sản phẩm (`frontend/src/components/admin/ProductManager.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/admin/ProductManager.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React, { useState } from 'react';
import { Edit3, Lock, Plus, Power } from 'lucide-react';
import type {
  ProductCategory,
  ProductDto,
  ProductUpsertRequest
} from '../../types/contracts';

const PRODUCT_CATEGORIES: readonly ProductCategory[] = [
  'ao_thun',
  'so_mi',
  'quan_jeans',
  'ao_khoac',
  'phu_kien'
];

export interface ProductManagerProps {
  products: ProductDto[];
  isAdmin: boolean;
  onSave: (payload: ProductUpsertRequest) => Promise<boolean>;
  onToggleActive: (product: ProductDto) => Promise<void>;
}

export const ProductManager: React.FC<ProductManagerProps> = ({
  products,
  isAdmin,
  onSave,
  onToggleActive
}) => {
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [code, setCode] = useState<string>('');
  const [name, setName] = useState<string>('');
  const [category, setCategory] = useState<ProductCategory>('ao_thun');
  const [price, setPrice] = useState<string>('249000');
  const [sizes, setSizes] = useState<string>('S, M, L, XL');
  const [colors, setColors] = useState<string>('đen, trắng');
  const [material, setMaterial] = useState<string>('100% Cotton');
  const [stock, setStock] = useState<string>('15');
  const [isActive, setIsActive] = useState<boolean>(true);
  const [description, setDescription] = useState<string>('');

  if (!isAdmin) {
    return (
      <div
        className="rbac-forbidden-box"
        role="alert"
        data-testid="product-manager-forbidden"
      >
        <Lock size={18} />
        <div>
          <strong>[403 FORBIDDEN]</strong> Chỉ tài khoản vai trò <code>ADMIN</code> mới
          được phép thêm, sửa hoặc ngừng kinh doanh sản phẩm.
        </div>
      </div>
    );
  }

  const resetForm = (): void => {
    setEditingId(undefined);
    setCode('');
    setName('');
    setCategory('ao_thun');
    setPrice('249000');
    setSizes('S, M, L, XL');
    setColors('đen, trắng');
    setMaterial('100% Cotton');
    setStock('15');
    setIsActive(true);
    setDescription('');
  };

  const handleSelectEdit = (p: ProductDto): void => {
    setEditingId(p.id);
    setCode(p.code);
    setName(p.name);
    setCategory(p.category);
    setPrice(String(p.priceVnd));
    setSizes(p.sizes.join(', '));
    setColors(p.colors.join(', '));
    setMaterial(p.material);
    setStock(String(p.stockQty));
    setIsActive(p.isActive);
    setDescription(p.description);
  };

  const handleSubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await onSave({
      id: editingId,
      code,
      name,
      category,
      priceVnd: Number(price),
      sizes: sizes.split(','),
      colors: colors.split(','),
      material,
      stockQty: Number(stock),
      isActive,
      description
    });
    if (ok) {
      resetForm();
    }
  };

  return (
    <div className="catalog-layout" data-testid="product-manager">
      <div className="catalog-table-wrap">
        <div className="catalog-head">
          <h3>Danh mục Sản phẩm (Tắt isActive sẽ ẩn khỏi Bot ngay)</h3>
          <button
            type="button"
            className="btn-secondary-xs"
            onClick={resetForm}
          >
            <Plus size={13} /> Tạo SP mới
          </button>
        </div>
        <table className="data-table">
          <thead>
            <tr>
              <th>SKU</th>
              <th>Tên sản phẩm</th>
              <th>Danh mục</th>
              <th>Giá</th>
              <th>Tồn</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {products.map((p) => (
              <tr key={p.id} data-testid={`product-row-${p.code}`}>
                <td>
                  <code>{p.code}</code>
                </td>
                <td>{p.name}</td>
                <td>{p.category}</td>
                <td>{p.priceVnd.toLocaleString('vi-VN')}đ</td>
                <td>{p.stockQty}</td>
                <td>
                  <span
                    className={`pill ${p.isActive ? 'pill-active' : 'pill-inactive'}`}
                  >
                    {p.isActive ? 'ACTIVE' : 'HIDDEN'}
                  </span>
                </td>
                <td className="table-actions">
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => handleSelectEdit(p)}
                  >
                    <Edit3 size={12} /> Sửa
                  </button>
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => {
                      void onToggleActive(p);
                    }}
                  >
                    <Power size={12} /> {p.isActive ? 'Ẩn' : 'Bật'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <form
        className="catalog-form"
        data-testid="product-form"
        onSubmit={(e) => {
          void handleSubmit(e);
        }}
      >
        <h3>
          {editingId ? `Cập nhật SP (${code})` : 'Thêm Sản phẩm mới (ADMIN)'}
        </h3>
        <label>
          Mã SKU:
          <input
            type="text"
            aria-label="Mã SKU"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="VD: SP025"
          />
        </label>
        <label>
          Tên sản phẩm:
          <input
            type="text"
            aria-label="Tên sản phẩm"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </label>
        <label>
          Danh mục:
          <select
            aria-label="Danh mục"
            value={category}
            onChange={(e) => setCategory(e.target.value as ProductCategory)}
          >
            {PRODUCT_CATEGORIES.map((cat) => (
              <option key={cat} value={cat}>
                {cat}
              </option>
            ))}
          </select>
        </label>
        <label>
          Giá (VNĐ):
          <input
            type="number"
            aria-label="Giá VNĐ"
            value={price}
            onChange={(e) => setPrice(e.target.value)}
          />
        </label>
        <label>
          Size (cách nhau dấu phẩy):
          <input
            type="text"
            value={sizes}
            onChange={(e) => setSizes(e.target.value)}
          />
        </label>
        <label>
          Màu (cách nhau dấu phẩy):
          <input
            type="text"
            value={colors}
            onChange={(e) => setColors(e.target.value)}
          />
        </label>
        <label>
          Chất liệu:
          <input
            type="text"
            value={material}
            onChange={(e) => setMaterial(e.target.value)}
          />
        </label>
        <label>
          Tồn kho:
          <input
            type="number"
            aria-label="Tồn kho"
            value={stock}
            onChange={(e) => setStock(e.target.value)}
          />
        </label>
        <label>
          Mô tả:
          <textarea
            rows={2}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </label>
        <label className="checkbox-row">
          <input
            type="checkbox"
            checked={isActive}
            onChange={(e) => setIsActive(e.target.checked)}
          />
          Đang mở bán (isActive)
        </label>
        <button type="submit" className="btn-primary">
          Lưu Sản phẩm
        </button>
      </form>
    </div>
  );
};
```

---

### C.7. Component Quản trị FAQ (`frontend/src/components/admin/FaqManager.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/admin/FaqManager.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React, { useState } from 'react';
import { Edit3, Lock, Plus, Power } from 'lucide-react';
import type { FaqDto, FaqSubtopic, FaqUpsertRequest } from '../../types/contracts';

const FAQ_SUBTOPICS: readonly FaqSubtopic[] = [
  'SHIPPING_FEE',
  'DELIVERY_TIME',
  'COD_POLICY',
  'RETURN_TIMEFRAME',
  'RETURN_CONDITION',
  'REFUND_METHOD',
  'GENERAL'
];

export interface FaqManagerProps {
  faqs: FaqDto[];
  isAdmin: boolean;
  onSave: (payload: FaqUpsertRequest) => Promise<boolean>;
  onToggleActive: (faq: FaqDto) => Promise<void>;
}

export const FaqManager: React.FC<FaqManagerProps> = ({
  faqs,
  isAdmin,
  onSave,
  onToggleActive
}) => {
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [intent, setIntent] = useState<'SHIPPING_POLICY' | 'RETURN_POLICY'>(
    'SHIPPING_POLICY'
  );
  const [subtopic, setSubtopic] = useState<FaqSubtopic>('SHIPPING_FEE');
  const [title, setTitle] = useState<string>('');
  const [answerTemplate, setAnswerTemplate] = useState<string>('');
  const [keywords, setKeywords] = useState<string>('');
  const [isActive, setIsActive] = useState<boolean>(true);

  if (!isAdmin) {
    return (
      <div
        className="rbac-forbidden-box"
        role="alert"
        data-testid="faq-manager-forbidden"
      >
        <Lock size={18} />
        <div>
          <strong>[403 FORBIDDEN]</strong> Chỉ tài khoản vai trò <code>ADMIN</code> mới
          được phép quản trị câu hỏi FAQ và mẫu trả lời Bot.
        </div>
      </div>
    );
  }

  const resetForm = (): void => {
    setEditingId(undefined);
    setIntent('SHIPPING_POLICY');
    setSubtopic('SHIPPING_FEE');
    setTitle('');
    setAnswerTemplate('');
    setKeywords('');
    setIsActive(true);
  };

  const handleSelectEdit = (f: FaqDto): void => {
    setEditingId(f.id);
    setIntent(f.intent);
    setSubtopic(f.subtopic);
    setTitle(f.title);
    setAnswerTemplate(f.answerTemplate);
    setKeywords(f.keywords.join(', '));
    setIsActive(f.isActive);
  };

  const handleSubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await onSave({
      id: editingId,
      intent,
      subtopic,
      title,
      answerTemplate,
      keywords: keywords.split(','),
      isActive
    });
    if (ok) {
      resetForm();
    }
  };

  return (
    <div className="catalog-layout" data-testid="faq-manager">
      <div className="catalog-table-wrap">
        <div className="catalog-head">
          <h3>Quản lý FAQ theo Intent &amp; Subtopic</h3>
          <button type="button" className="btn-secondary-xs" onClick={resetForm}>
            <Plus size={13} /> Tạo FAQ mới
          </button>
        </div>
        <table className="data-table">
          <thead>
            <tr>
              <th>Intent</th>
              <th>Subtopic</th>
              <th>Tiêu đề</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {faqs.map((f) => (
              <tr key={f.id} data-testid={`faq-row-${f.id}`}>
                <td>
                  <code>{f.intent}</code>
                </td>
                <td>
                  <code>{f.subtopic}</code>
                </td>
                <td>{f.title}</td>
                <td>
                  <span
                    className={`pill ${f.isActive ? 'pill-active' : 'pill-inactive'}`}
                  >
                    {f.isActive ? 'ACTIVE' : 'DISABLED'}
                  </span>
                </td>
                <td className="table-actions">
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => handleSelectEdit(f)}
                  >
                    <Edit3 size={12} /> Sửa
                  </button>
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => {
                      void onToggleActive(f);
                    }}
                  >
                    <Power size={12} /> {f.isActive ? 'Tắt' : 'Bật'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <form
        className="catalog-form"
        data-testid="faq-form"
        onSubmit={(e) => {
          void handleSubmit(e);
        }}
      >
        <h3>
          {editingId ? `Cập nhật FAQ (${subtopic})` : 'Thêm / Cập nhật FAQ (ADMIN)'}
        </h3>
        <label>
          Intent:
          <select
            aria-label="Intent FAQ"
            value={intent}
            onChange={(e) =>
              setIntent(e.target.value as 'SHIPPING_POLICY' | 'RETURN_POLICY')
            }
          >
            <option value="SHIPPING_POLICY">SHIPPING_POLICY</option>
            <option value="RETURN_POLICY">RETURN_POLICY</option>
          </select>
        </label>
        <label>
          Subtopic:
          <select
            aria-label="Subtopic FAQ"
            value={subtopic}
            onChange={(e) => setSubtopic(e.target.value as FaqSubtopic)}
          >
            {FAQ_SUBTOPICS.map((sub) => (
              <option key={sub} value={sub}>
                {sub}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tiêu đề FAQ:
          <input
            type="text"
            aria-label="Tiêu đề FAQ"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>
        <label>
          Nội dung trả lời chuẩn:
          <textarea
            rows={4}
            aria-label="Nội dung trả lời chuẩn"
            value={answerTemplate}
            onChange={(e) => setAnswerTemplate(e.target.value)}
          />
        </label>
        <label>
          Từ khóa (cách nhau dấu phẩy):
          <input
            type="text"
            value={keywords}
            onChange={(e) => setKeywords(e.target.value)}
          />
        </label>
        <label className="checkbox-row">
          <input
            type="checkbox"
            checked={isActive}
            onChange={(e) => setIsActive(e.target.checked)}
          />
          Kích hoạt (isActive)
        </label>
        <button type="submit" className="btn-primary">
          Lưu FAQ
        </button>
      </form>
    </div>
  );
};
```

---

### C.8. Component Điều phối Staff / Admin Dashboard (`frontend/src/components/admin/AdminDashboard.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/admin/AdminDashboard.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React, { useState } from 'react';
import {
  Check,
  HelpCircle,
  Lock,
  LogOut,
  Package,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldAlert,
  Users,
  Wifi,
  WifiOff,
  XCircle
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  IntentLabel,
  IntentPredictionDto,
  StaffAuthSession
} from '../../types/contracts';
import { ApiException } from '../../types/contracts';
import {
  type StaffApiClient,
  clearStoredStaffSession,
  readStoredStaffSession,
  staffApiClient,
  writeStoredStaffSession
} from '../../services/staffApiClient';
import type {
  StompConnectionHandle,
  StompSubscribeOptions
} from '../../services/stompClient';
import { useStaffQueue } from '../../hooks/useStaffQueue';
import { useAdminCatalog } from '../../hooks/useAdminCatalog';
import { AdminLogin } from './AdminLogin';
import { ProductManager } from './ProductManager';
import { FaqManager } from './FaqManager';

export interface AdminDashboardProps {
  syncRevision: number;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  initialSession?: StaffAuthSession | null;
}

type AdminTab = 'QUEUE' | 'PRODUCTS' | 'FAQS';

function formatIntentLabel(intent: IntentLabel | null): string {
  if (!intent) {
    return 'CHƯA PHÂN LOẠI';
  }
  const map: Record<IntentLabel, string> = {
    PRODUCT_SEARCH: 'PRODUCT_SEARCH (Tìm sản phẩm)',
    PRODUCT_INFO: 'PRODUCT_INFO (Chi tiết SP)',
    SHIPPING_POLICY: 'SHIPPING_POLICY (Giao hàng)',
    RETURN_POLICY: 'RETURN_POLICY (Đổi trả)',
    HUMAN_SUPPORT: 'HUMAN_SUPPORT (Gặp nhân viên)',
    OTHER: 'OTHER (Khác)'
  };
  return map[intent];
}

export const AdminDashboard: React.FC<AdminDashboardProps> = ({
  syncRevision,
  staffClient = staffApiClient,
  stompConnect,
  initialSession
}) => {
  const [session, setSession] = useState<StaffAuthSession | null>(() =>
    initialSession !== undefined ? initialSession : readStoredStaffSession()
  );
  const [loginError, setLoginError] = useState<ApiErrorResponse | null>(null);
  const [isLoggingIn, setIsLoggingIn] = useState<boolean>(false);
  const [activeTab, setActiveTab] = useState<AdminTab>('QUEUE');
  const [staffReplyText, setStaffReplyText] = useState<string>('');

  const queue = useStaffQueue({
    session,
    staffClient,
    stompConnect,
    syncRevision
  });

  const catalog = useAdminCatalog({
    session,
    staffClient,
    syncRevision
  });

  const handleLogin = async (email: string, password: string): Promise<void> => {
    setLoginError(null);
    setIsLoggingIn(true);
    try {
      const created = await staffClient.login({ email, password });
      writeStoredStaffSession(created);
      setSession(created);
      setActiveTab('QUEUE');
    } catch (err) {
      if (err instanceof ApiException) {
        setLoginError(err.payload);
      } else {
        setLoginError({
          code: 'ML_UNAVAILABLE',
          message: 'Không thể kết nối máy chủ đăng nhập.',
          requestId: `req_login_${Date.now()}`
        });
      }
    } finally {
      setIsLoggingIn(false);
    }
  };

  const handleLogout = (): void => {
    clearStoredStaffSession();
    setSession(null);
    setActiveTab('QUEUE');
    setLoginError(null);
    queue.clearFeedback();
    catalog.clearFeedback();
  };

  if (!session) {
    return (
      <AdminLogin
        mode={staffClient.mode}
        onLogin={handleLogin}
        isSubmitting={isLoggingIn}
        error={loginError}
      />
    );
  }

  const isAdmin = session.user.role === 'ADMIN';
  const activeError = activeTab === 'QUEUE' ? queue.error : catalog.error;
  const activeNotice = activeTab === 'QUEUE' ? queue.notice : catalog.notice;

  const latestPrediction: IntentPredictionDto | null = (() => {
    for (let idx = queue.convMessages.length - 1; idx >= 0; idx -= 1) {
      if (queue.convMessages[idx].prediction !== null) {
        return queue.convMessages[idx].prediction;
      }
    }
    return null;
  })();

  const handleSendReplySubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await queue.sendReply(staffReplyText);
    if (ok) {
      setStaffReplyText('');
    }
  };

  return (
    <section className="panel admin-panel">
      <header className="panel-header admin-header">
        <div className="header-title-row">
          <div>
            <h2>Staff / Admin Console (admin-web)</h2>
            <div className="sub-meta">
              Tài khoản: <strong>{session.user.fullName}</strong> (
              <code>{session.user.email}</code>) | Quyền:{' '}
              <span
                className={`pill ${isAdmin ? 'pill-active' : 'pill-warning'}`}
                data-testid="staff-role-badge"
              >
                {session.user.role}
              </span>
            </div>
          </div>

          <div className="btn-group">
            <span
              data-testid="staff-ws-badge"
              className={`ws-badge ${
                queue.wsState === 'CONNECTED'
                  ? 'ws-online'
                  : queue.wsState === 'RECONNECTING' || queue.wsState === 'CONNECTING'
                    ? 'ws-reconnecting'
                    : 'ws-offline'
              }`}
            >
              {queue.wsState === 'CONNECTED' ? (
                <>
                  <Wifi size={12} /> STOMP CONNECTED
                </>
              ) : (
                <>
                  <WifiOff size={12} /> STOMP {queue.wsState}
                </>
              )}
            </span>

            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void queue.reloadQueue();
                if (isAdmin) {
                  void catalog.reloadCatalog();
                }
              }}
            >
              <RefreshCw size={12} /> Làm mới
            </button>

            <button
              type="button"
              className="btn-danger-xs"
              data-testid="staff-logout-btn"
              onClick={handleLogout}
            >
              <LogOut size={12} /> Đăng xuất
            </button>
          </div>
        </div>

        <nav className="admin-tabs">
          <button
            type="button"
            data-testid="admin-tab-queue"
            className={`tab-btn ${activeTab === 'QUEUE' ? 'active' : ''}`}
            onClick={() => {
              setActiveTab('QUEUE');
              catalog.clearFeedback();
            }}
          >
            <Users size={15} /> Hàng đợi &amp; Chat ({queue.conversations.length})
          </button>

          {isAdmin ? (
            <>
              <button
                type="button"
                data-testid="admin-tab-products"
                className={`tab-btn ${activeTab === 'PRODUCTS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('PRODUCTS');
                  queue.clearFeedback();
                }}
              >
                <Package size={15} /> Sản phẩm ({catalog.products.length})
              </button>
              <button
                type="button"
                data-testid="admin-tab-faqs"
                className={`tab-btn ${activeTab === 'FAQS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('FAQS');
                  queue.clearFeedback();
                }}
              >
                <HelpCircle size={15} /> FAQ ({catalog.faqs.length})
              </button>
            </>
          ) : (
            <span className="rbac-staff-note" data-testid="staff-rbac-notice">
              <Lock size={13} /> Vai trò STAFF chỉ truy cập Hàng đợi &amp; Chat (CRUD
              Sản phẩm/FAQ yêu cầu ADMIN — 403 FORBIDDEN).
            </span>
          )}
        </nav>
      </header>

      {activeError && (
        <div
          className="alert-banner alert-error"
          role="alert"
          data-testid="admin-error-banner"
        >
          <ShieldAlert size={16} />
          <div>
            <strong>[{activeError.code}]</strong> {activeError.message}{' '}
            <span className="req-id">(reqId: {activeError.requestId})</span>
          </div>
        </div>
      )}

      {activeNotice && (
        <div
          className="alert-banner alert-success"
          data-testid="admin-success-banner"
        >
          <Check size={15} />
          <span>{activeNotice}</span>
        </div>
      )}

      {activeTab === 'QUEUE' && (
        <div className="queue-layout">
          <aside className="queue-sidebar">
            <div className="filter-pills">
              {(
                ['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const
              ).map((st: ConversationState | 'ALL') => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${queue.stateFilter === st ? 'active' : ''}`}
                  onClick={() => queue.setStateFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
            <div className="queue-list" data-testid="staff-queue-list">
              {queue.conversations.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  data-testid={`queue-item-${c.id}`}
                  className={`queue-item ${queue.selectedConvId === c.id ? 'selected' : ''}`}
                  onClick={() => {
                    void queue.selectConversation(c.id);
                  }}
                >
                  <div className="queue-item-top">
                    <strong>{c.guestDisplayName}</strong>
                    <span className={`state-badge state-${c.state.toLowerCase()}`}>
                      {c.state}
                    </span>
                  </div>
                  <div className="queue-item-preview">{c.lastMessagePreview}</div>
                  <div className="queue-item-bottom">
                    <span>
                      seq #{c.lastSeq}
                      {c.assignedStaffName ? ` • ${c.assignedStaffName}` : ''}
                    </span>
                    {c.unreadForStaff > 0 && (
                      <span className="unread-pill">{c.unreadForStaff} mới</span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          </aside>

          <div className="queue-detail">
            {queue.convDetail ? (
              <>
                <div className="detail-toolbar">
                  <div>
                    <strong>{queue.convDetail.id}</strong> — Phụ trách:{' '}
                    <code data-testid="assigned-staff-name">
                      {queue.convDetail.assignedStaffName || 'Chưa gán'}
                    </code>
                  </div>
                  <div className="btn-group">
                    <button
                      type="button"
                      className="btn-claim"
                      data-testid="btn-claim-conversation"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.claimSelected();
                      }}
                    >
                      <Check size={14} /> Nhận xử lý (Claim)
                    </button>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      data-testid="btn-return-to-bot"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.returnToBot();
                      }}
                    >
                      <RotateCcw size={14} /> Trả về Bot
                    </button>
                    <button
                      type="button"
                      className="btn-danger-xs"
                      data-testid="btn-close-conversation"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.closeSelected();
                      }}
                    >
                      <XCircle size={14} /> Đóng hội thoại
                    </button>
                  </div>
                </div>

                <div className="detail-body-split">
                  <div className="staff-chat-column">
                    <div className="staff-messages-box">
                      {queue.convMessages.map((m) => (
                        <div
                          key={m.id}
                          className={`msg-row msg-${m.senderType.toLowerCase()}`}
                        >
                          <div className="msg-bubble">
                            <div className="msg-meta">
                              <span className="msg-sender">{m.senderName}</span>
                              <span className="msg-seq">seq #{m.seq}</span>
                            </div>
                            <div className="msg-content">{m.content}</div>
                          </div>
                        </div>
                      ))}
                    </div>

                    <form
                      className="staff-reply-form"
                      onSubmit={(e) => {
                        void handleSendReplySubmit(e);
                      }}
                    >
                      <input
                        type="text"
                        data-testid="staff-reply-input"
                        placeholder={
                          queue.convDetail.state === 'AGENT_ACTIVE'
                            ? 'Nhập tin nhắn Staff gửi khách hàng...'
                            : 'Bấm "Nhận xử lý (Claim)" trước khi nhắn cho khách'
                        }
                        value={staffReplyText}
                        onChange={(e) => setStaffReplyText(e.target.value)}
                        disabled={queue.convDetail.state === 'CLOSED'}
                      />
                      <button
                        type="submit"
                        className="btn-primary"
                        data-testid="staff-reply-submit"
                        disabled={queue.convDetail.state === 'CLOSED'}
                      >
                        <Send size={14} /> Gửi Staff
                      </button>
                    </form>
                  </div>

                  <aside className="inspector-column">
                    <h4>AI Prediction &amp; Extracted Slots</h4>
                    {latestPrediction ? (
                      <div className="inspector-card">
                        <div>
                          <strong>Intent:</strong>{' '}
                          <code>{formatIntentLabel(latestPrediction.intent)}</code>
                        </div>
                        <div>
                          <strong>Subtopic:</strong>{' '}
                          <code>{latestPrediction.subtopic || 'null'}</code>
                        </div>
                        <div>
                          <strong>Decision:</strong>{' '}
                          <code>{latestPrediction.decision}</code> (
                          {(latestPrediction.confidence * 100).toFixed(0)}%)
                        </div>
                        <div>
                          <strong>Safety Override:</strong>{' '}
                          <code>
                            {latestPrediction.safetyOverrideApplied
                              ? latestPrediction.safetyReason
                              : 'false'}
                          </code>
                        </div>
                        <div className="slots-box">
                          <strong>Slots:</strong>
                          <pre>
                            {JSON.stringify(latestPrediction.extractedSlots, null, 2)}
                          </pre>
                        </div>
                      </div>
                    ) : (
                      <div className="empty-mini">
                        Chưa có tin nhắn khách được phân loại.
                      </div>
                    )}

                    <h4>Handoff Events Audit ({queue.handoffEvents.length})</h4>
                    <div className="audit-list">
                      {queue.handoffEvents.length === 0 ? (
                        <div className="empty-mini">Chưa có sự kiện chuyển tiếp.</div>
                      ) : (
                        queue.handoffEvents.map((ev) => (
                          <div key={ev.id} className="audit-item">
                            <div>
                              <strong>{ev.eventType}</strong> — {ev.actorName}
                            </div>
                            <div>{ev.reason}</div>
                          </div>
                        ))
                      )}
                    </div>
                  </aside>
                </div>
              </>
            ) : (
              <div className="empty-state">Không có hội thoại nào khớp bộ lọc.</div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'PRODUCTS' && (
        <ProductManager
          products={catalog.products}
          isAdmin={isAdmin}
          onSave={catalog.saveProduct}
          onToggleActive={catalog.toggleProductActive}
        />
      )}

      {activeTab === 'FAQS' && (
        <FaqManager
          faqs={catalog.faqs}
          isAdmin={isAdmin}
          onSave={catalog.saveFaq}
          onToggleActive={catalog.toggleFaqActive}
        />
      )}
    </section>
  );
};
```

---

### C.9. Stylesheet Tách riêng cho Admin Login, RBAC & STOMP (`frontend/src/styles/admin.css`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/styles/admin.css` và copy nguyên trạng 100% khối code dưới đây.**

```css
.admin-login-body {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-width: 480px;
  width: 100%;
  margin: 12px auto;
}

.admin-login-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #f8fafc;
}

.admin-login-form label {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
}

.admin-login-form input {
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 6px;
  font-size: 13px;
}

.demo-accounts-box {
  padding: 12px;
  border-radius: 8px;
  border: 1px dashed var(--border);
  background: #eff6ff;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.demo-accounts-title {
  font-size: 12px;
  color: var(--muted);
}

.demo-accounts-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.rbac-staff-note {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: #92400e;
  background: #fffbeb;
  border: 1px solid #fcd34d;
  border-radius: 6px;
  padding: 5px 10px;
}

.rbac-forbidden-box {
  margin: 20px;
  padding: 16px;
  border-radius: 8px;
  border: 1px solid #fca5a5;
  background: #fef2f2;
  color: #991b1b;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.ws-reconnecting {
  background: #fef3c7;
  color: #92400e;
}
```

---

### C.10. Bộ Test Vitest cho STOMP Reconnect & Backfill `afterSeq` (`frontend/src/__tests__/reconnectBackfill.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/__tests__/reconnectBackfill.test.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import {
  computeReconnectBackoffMs,
  parseStompPayload,
  resolveStompDestination,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import type { ChatApiClient } from '../services/chatApiClient';
import type { MockNetworkFaultConfig } from '../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function createFakeChatClient(
  overrides: Partial<ChatApiClient> = {}
): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_ws_1',
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'm_1',
          conversationId: 'conv_ws_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content: 'Xin chào từ Bot',
          createdAt: '2026-11-14T10:00:00.000Z'
        }
      ],
      nextSeq: 1,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'm_2',
      conversationId: 'conv_ws_1',
      sequenceNo: 2,
      senderType: 'CUSTOMER',
      content: 'Tin gửi qua REST lúc mất WS',
      createdAt: '2026-11-14T10:00:05.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('STOMP Client & Reconnect Backfill afterSeq (Tuần 4)', () => {
  it('computeReconnectBackoffMs tăng theo cấp số nhân và chặn trần maxMs', () => {
    expect(computeReconnectBackoffMs(0, 1000, 15000)).toBe(1000);
    expect(computeReconnectBackoffMs(1, 1000, 15000)).toBe(2000);
    expect(computeReconnectBackoffMs(2, 1000, 15000)).toBe(4000);
    expect(computeReconnectBackoffMs(3, 1000, 15000)).toBe(8000);
    expect(computeReconnectBackoffMs(4, 1000, 15000)).toBe(15000);
    expect(computeReconnectBackoffMs(10, 1000, 15000)).toBe(15000);
  });

  it('resolveStompDestination thay {conversationId} và parseStompPayload chịu lỗi JSON an toàn', () => {
    expect(
      resolveStompDestination(
        'GUEST',
        'conv-99',
        '/user/queue/conversations/{conversationId}'
      )
    ).toBe('/user/queue/conversations/conv-99');

    const parsed = parseStompPayload(
      JSON.stringify({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv-99',
        messageId: 'msg-16',
        sequenceNo: 16,
        senderType: 'BOT',
        content: 'Phản hồi realtime'
      })
    );
    expect(parsed).not.toBeNull();
    expect(parsed?.type).toBe('MESSAGE_CREATED');
    expect(parsed?.message?.messageId).toBe('msg-16');
    expect(parsed?.message?.sequenceNo).toBe(16);

    expect(parseStompPayload('{not-json')).toBeNull();
    expect(parseStompPayload('')).toBeNull();
  });

  it('hiển thị WS_DISCONNECTED khi rớt kết nối, nối lại tự chạy vòng lặp GET /messages?afterSeq=lastSeenSeq (hết hasMore), khử trùng messageId và sort tăng dần', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'CONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Tin khởi tạo #1',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin bị lỡ #2',
            createdAt: '2026-11-14T10:00:10.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: true
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'AGENT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_4',
            conversationId: 'conv_ws_1',
            sequenceNo: 4,
            senderType: 'STAFF',
            content: 'Nhân viên trả lời #4',
            createdAt: '2026-11-14T10:00:30.000Z'
          }
        ],
        nextSeq: 4,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    expect(await screen.findByText('Tin khởi tạo #1')).toBeInTheDocument();
    expect(capturedOpts).not.toBeNull();

    act(() => {
      capturedOpts?.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
    });

    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();
    expect(screen.getByTestId('ws-status-badge')).toHaveTextContent('WS DISCONNECTED');

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    await waitFor(() => {
      expect(screen.getAllByTestId('chat-message')).toHaveLength(4);
    });

    expect(getMessages).toHaveBeenNthCalledWith(2, 'conv_ws_1', 'tok_ws_1', 1);
    expect(getMessages).toHaveBeenNthCalledWith(3, 'conv_ws_1', 'tok_ws_1', 3);

    const seqs = screen
      .getAllByTestId('chat-message')
      .map((el) => el.getAttribute('data-seq'));
    expect(seqs).toEqual(['1', '2', '3', '4']);
    expect(screen.queryByTestId('ws-disconnected-banner')).not.toBeInTheDocument();
  });

  it('gửi tin qua REST trong lúc WS_DISCONNECTED vẫn thành công và không bị nhân đôi khi reconnect backfill', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'DISCONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Chào bạn',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin gửi qua REST lúc mất WS',
            createdAt: '2026-11-14T10:00:05.000Z'
          },
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Bot đã phản hồi trong lúc mất socket',
            createdAt: '2026-11-14T10:00:08.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });
    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();

    fireEvent.change(input, { target: { value: 'Tin gửi qua REST lúc mất WS' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    expect(
      await screen.findByText('Bot đã phản hồi trong lúc mất socket')
    ).toBeInTheDocument();
    expect(screen.getAllByTestId('chat-message')).toHaveLength(3);
  });
});
```

---

### C.11. Bộ Test Vitest cho Staff Queue, Claim `409 CONFLICT` & RBAC `403 FORBIDDEN` (`frontend/src/__tests__/staffQueueAndRbac.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/__tests__/staffQueueAndRbac.test.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AdminDashboard } from '../components/admin/AdminDashboard';
import {
  createStaffApiClient,
  type StaffApiClient
} from '../services/staffApiClient';
import { createNoopStompHandle } from '../services/stompClient';
import {
  resetAllMockData,
  updateFaultConfig
} from '../services/mockBackendService';
import {
  ApiException,
  type ConversationSummaryDto,
  type StaffAuthSession
} from '../types/contracts';

const STAFF_SESSION: StaffAuthSession = {
  token: 'tok_staff_01',
  user: {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  }
};

const WAITING_CONV: ConversationSummaryDto = {
  id: 'conv_race_1',
  customerSessionId: 'sess_race_1',
  guestDisplayName: 'Khách hàng #201',
  state: 'WAITING_AGENT',
  assignedStaffId: null,
  assignedStaffName: null,
  lastSeq: 1,
  lastMessagePreview: 'Cần nhân viên hỗ trợ đơn #DH900',
  lastIntent: 'HUMAN_SUPPORT',
  lastDecision: 'HANDOFF',
  unreadForStaff: 1,
  updatedAt: '2026-11-15T09:00:00.000Z'
};

const CLAIMED_BY_OTHER_CONV: ConversationSummaryDto = Object.assign({}, WAITING_CONV, {
  state: 'AGENT_ACTIVE' as const,
  assignedStaffId: 'ADMIN_01',
  assignedStaffName: 'Lê Trí Anh',
  unreadForStaff: 0
});

describe('AdminDashboard W4 — Staff Login, RBAC 403 & Claim 409 CONFLICT', () => {
  beforeEach(() => {
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('STAFF đăng nhập chỉ thấy Hàng đợi & Chat, ẩn tab CRUD và bị chặn 403 FORBIDDEN ở tầng API', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={() => createNoopStompHandle('CONNECTED')}
      />
    );

    const staffLoginBtn = await screen.findByTestId('quick-login-staff');
    fireEvent.click(staffLoginBtn);

    expect(await screen.findByTestId('staff-role-badge')).toHaveTextContent('STAFF');
    expect(screen.getByTestId('admin-tab-queue')).toBeInTheDocument();
    expect(screen.getByTestId('staff-rbac-notice')).toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-products')).not.toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-faqs')).not.toBeInTheDocument();

    await expect(
      mockStaffClient.saveProduct(STAFF_SESSION, {
        code: 'SP999',
        name: 'SP trái quyền',
        category: 'ao_thun',
        priceVnd: 199000,
        sizes: ['M'],
        colors: ['đen'],
        material: 'Cotton',
        stockQty: 5,
        isActive: true,
        description: 'Test 403'
      })
    ).rejects.toMatchObject({
      httpStatus: 403,
      payload: { code: 'FORBIDDEN' }
    });

    await expect(
      mockStaffClient.saveFaq(STAFF_SESSION, {
        intent: 'SHIPPING_POLICY',
        subtopic: 'SHIPPING_FEE',
        title: 'FAQ trái quyền',
        answerTemplate: 'Không được phép',
        keywords: ['test'],
        isActive: true
      })
    ).rejects.toMatchObject({
      httpStatus: 403,
      payload: { code: 'FORBIDDEN' }
    });
  });

  it('ADMIN đăng nhập mở đủ tab CRUD Sản phẩm và FAQ', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={() => createNoopStompHandle('CONNECTED')}
      />
    );

    fireEvent.click(await screen.findByTestId('quick-login-admin'));

    expect(await screen.findByTestId('staff-role-badge')).toHaveTextContent('ADMIN');
    const productsTab = screen.getByTestId('admin-tab-products');
    const faqsTab = screen.getByTestId('admin-tab-faqs');
    expect(productsTab).toBeInTheDocument();
    expect(faqsTab).toBeInTheDocument();

    fireEvent.click(productsTab);
    expect(await screen.findByTestId('product-manager')).toBeInTheDocument();
    expect(screen.getByTestId('product-row-SP001')).toBeInTheDocument();

    fireEvent.click(faqsTab);
    expect(await screen.findByTestId('faq-manager')).toBeInTheDocument();
    expect(screen.getByTestId('faq-row-faq_01')).toBeInTheDocument();
  });

  it('Claim bị 409 CONFLICT hiển thị thông báo rõ và tự động reload hàng đợi cập nhật nhân viên đã nhận', async () => {
    const getQueue = vi
      .fn()
      .mockResolvedValueOnce([WAITING_CONV])
      .mockResolvedValueOnce([CLAIMED_BY_OTHER_CONV]);

    const getConversationDetail = vi
      .fn()
      .mockResolvedValueOnce({
        conversation: WAITING_CONV,
        messages: [],
        handoffEvents: []
      })
      .mockResolvedValueOnce({
        conversation: CLAIMED_BY_OTHER_CONV,
        messages: [],
        handoffEvents: []
      });

    const claimConversation = vi.fn().mockRejectedValueOnce(
      new ApiException(409, {
        code: 'CONFLICT',
        message: 'Hội thoại đã được Lê Trí Anh nhận xử lý trước (409 CONFLICT).',
        requestId: 'req_claim_409'
      })
    );

    const fakeStaffClient: StaffApiClient = {
      mode: 'real',
      login: vi.fn(),
      getQueue,
      getConversationDetail,
      claimConversation,
      sendStaffMessage: vi.fn(),
      returnToBot: vi.fn(),
      closeConversation: vi.fn(),
      listProducts: vi.fn().mockResolvedValue([]),
      saveProduct: vi.fn(),
      listFaqs: vi.fn().mockResolvedValue([]),
      saveFaq: vi.fn()
    };

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={fakeStaffClient}
        stompConnect={() => createNoopStompHandle('CONNECTED')}
        initialSession={STAFF_SESSION}
      />
    );

    const claimBtn = await screen.findByTestId('btn-claim-conversation');
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Chưa gán');

    fireEvent.click(claimBtn);

    const errorBanner = await screen.findByTestId('admin-error-banner');
    expect(errorBanner).toHaveTextContent('[CONFLICT]');
    expect(errorBanner).toHaveTextContent('Lê Trí Anh');

    await waitFor(() => {
      expect(getQueue).toHaveBeenCalledTimes(2);
    });
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Lê Trí Anh');
  });

  it('STAFF Claim thành công, gửi tin trả lời và trả hội thoại về Bot (UC-05)', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={() => createNoopStompHandle('CONNECTED')}
        initialSession={STAFF_SESSION}
      />
    );

    const waitItem = await screen.findByTestId('queue-item-conv_seed_wait_01');
    fireEvent.click(waitItem);

    fireEvent.click(await screen.findByTestId('btn-claim-conversation'));
    await waitFor(() => {
      expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent(
        'Nguyễn Minh Khoa'
      );
    });

    const replyInput = screen.getByTestId('staff-reply-input');
    fireEvent.change(replyInput, {
      target: { value: 'Chào bạn, mình đang kiểm tra đơn #DH102 cho bạn.' }
    });
    fireEvent.click(screen.getByTestId('staff-reply-submit'));

    expect(
      await screen.findByText('Chào bạn, mình đang kiểm tra đơn #DH102 cho bạn.')
    ).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('btn-return-to-bot'));
    expect(await screen.findByTestId('admin-success-banner')).toHaveTextContent(
      'BOT_ACTIVE'
    );
  });
});
```

---

### C.12. File Nhật ký Sử dụng AI Tuần 4 (`AI_Usage_Log/W4_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `AI_Usage_Log/W4_TV3_LeTriAnh_Log.md` từ mẫu dưới đây. Sau khi hoàn tất Bước 17, điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của `tsc --noEmit`, `npm test`, `npm run build` vào dòng `AI-W4-TV3-002` (TUYỆT ĐỐI giữ nguyên mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`).**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 4 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 4 (12/11–18/11/2026) — WebSocket STOMP Client (`/ws/chat` + reconnect backoff + backfill `afterSeq`), `staffApiClient`, Headless Hooks (`useStaffQueue`, `useAdminCatalog`), Staff Login & RBAC (`STAFF` vs `ADMIN` 403), Claim `409 CONFLICT` & Bộ test Vitest
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian quan sát, prompt gốc, file sinh ra, lệnh chạy) được ghi nhận trực tiếp; các cột đánh giá và kiểm chứng cá nhân giữ nhãn `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` theo Mục II `AI_Midterm_Project.pdf`.

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W4-TV3-001` | `2026-11-29 16:27–16:42 (+07:00)` | Antigravity AI Assistant | Lập Hồ sơ Thi công Kỹ thuật Tuần 4 `HuongDan 4.1.1.md` bám sát `HuongDan 3.1.1.md`, `docs/HuongDan_MASTER_Plan.md` và `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 5.4, 5.5, 6.8, 8.1, 8.3, W4 TV3) | `"/planning-and-task-breakdown /ponytail Tiếp nối chính xác trạng thái sau HuongDan 3.1.1.md, đối chiếu docs/HuongDan_MASTER_Plan.md và TaiLieu/Đặc tả Bài Toán.pdf (Mục 5.4, 5.5, 6.8, 8.1, 8.3, W4 của TV3). Hãy xuất trọn vẹn file HuongDan 4.1.1.md ở thư mục gốc theo đúng bố cục 5 phần (A–E) kèm bước ghi AI_Usage_Log/W4_TV3_LeTriAnh_Log.md: 1. Cài @stomp/stompjs (cố định version trong package.json) và tạo frontend/src/services/stompClient.ts (mock|real, /ws/chat, CONNECT header token, cấu hình destination qua .env.example, WS_DISCONNECTED + reconnect backoff + backfill GET /messages?afterSeq=<lastSeenSeq> hết hasMore, dedupe messageId, sort sequenceNo). 2. Tạo frontend/src/services/staffApiClient.ts (mock|real) cho Staff Login (/api/v1/auth/login), queue, claim, messages, return-to-bot, close, admin products & faqs. 3. Tạo 2 headless hook useStaffQueue.ts và useAdminCatalog.ts. 4. Tạo AdminLogin.tsx, ProductManager.tsx, FaqManager.tsx và cập nhật AdminDashboard.tsx (RBAC STAFF vs ADMIN 403, Claim 409 tự reload hàng đợi, Vitest cho STOMP reconnect/backfill, Claim 409, RBAC 403)."` | AI đọc và đối chiếu đầy đủ `HuongDan 3.1.1.md`, Master Plan và `Đặc tả Bài Toán.pdf`, cố định `@stomp/stompjs@7.0.0`, thiết kế trọn bộ 25 file (12 `[NEW]` + 13 `[MODIFY]` ghi đè nguyên file 100%) và 18 bước checklist PowerShell trong `HuongDan 4.1.1.md`. | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Rà soát HuongDan 4.1.1.md với Mục 5.4, 5.5, 6.8, 8.1, 8.3 Đặc tả Bài Toán.pdf]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu STOMP CONNECT header, backfill afterSeq, RBAC 403 và Claim 409]` | Đã tạo `HuongDan 4.1.1.md` sẵn sàng giao Worker Model thi công nối tiếp sau Tuần 3. |
| `AI-W4-TV3-002` | `[Worker Model điền thời điểm thực thi]` | `[Worker Model điền tên công cụ/model]` | Thực thi 18 bước trong `HuongDan 4.1.1.md` để tích hợp STOMP `/ws/chat`, Staff Login, Headless Hooks, RBAC Admin và chạy toàn bộ 23 test cases Vitest | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 4.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 18), chạy npx tsc --noEmit, npm test và npm run build, báo cáo kết quả thực tế."` | `[Worker Model điền tóm tắt file đã tạo/cập nhật và output thực tế của tsc, vitest, vite build]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự kiểm chứng luồng mất WS -> nối lại backfill afterSeq, Claim 409 và RBAC STAFF 403 vs ADMIN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy npx tsc --noEmit, npm test, npm run build và test tay trên trình duyệt]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

## PHẦN D: FILE CẬP NHẬT — NGUYÊN NỘI DUNG FILE MỚI 100% (`[MODIFY]` — CLEAN OVERWRITE)

> **Lưu ý cho Worker Model:** Toàn bộ 13 file dưới đây đều là **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** bám sát trạng thái sau `HuongDan 3.1.1.md`. Ghi đè sạch từng file, tuyệt đối không tự ý cắt bớt.

### D.1. File `frontend/package.json` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/package.json` bằng khối JSON dưới đây (hoặc chạy `npm install --save-exact @stomp/stompjs@7.0.0` và đối chiếu khớp 100%).**

```json
{
  "name": "ai-team4-chat-frontend",
  "private": true,
  "version": "0.1.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "tsc --noEmit && vite build",
    "preview": "vite preview",
    "typecheck": "tsc --noEmit",
    "test": "vitest run"
  },
  "dependencies": {
    "@stomp/stompjs": "7.0.0",
    "lucide-react": "0.454.0",
    "react": "18.3.1",
    "react-dom": "18.3.1"
  },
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

### D.2. File `frontend/.env.example` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/.env.example` bằng khối cấu hình dưới đây.**

```dotenv
# Chế độ gọi API cho Storefront, Chat Widget & Admin Console: mock (mặc định) hoặc real (nối Spring Boot)
VITE_API_MODE=mock

# Để trống khi chạy dev local để Vite tự proxy /api và /ws sang VITE_PROXY_TARGET
VITE_API_BASE_URL=

# Địa chỉ Spring Boot Backend của TV2 (Dũng)
VITE_PROXY_TARGET=http://127.0.0.1:8080

# Đường dẫn WebSocket STOMP (có thể đặt /ws/chat để đi qua Vite proxy hoặc ws://127.0.0.1:8080/ws/chat)
VITE_WS_ENDPOINT=/ws/chat

# Destination STOMP cho Guest & Staff (hỗ trợ placeholder {conversationId} nếu Backend tách theo hội thoại)
VITE_WS_GUEST_DESTINATION=/user/queue/chat
VITE_WS_STAFF_DESTINATION=/user/queue/staff

# Endpoint đăng nhập riêng cho Nhân viên / Quản trị
VITE_STAFF_LOGIN_PATH=/api/v1/auth/login
```

---

### D.3. File `frontend/src/vite-env.d.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/vite-env.d.ts` bằng khối code dưới đây.**

```typescript
/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_MODE?: string;
  readonly VITE_API_BASE_URL?: string;
  readonly VITE_WS_ENDPOINT?: string;
  readonly VITE_WS_GUEST_DESTINATION?: string;
  readonly VITE_WS_STAFF_DESTINATION?: string;
  readonly VITE_STAFF_LOGIN_PATH?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
```

---

### D.4. File `frontend/vite.config.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/vite.config.ts` bằng khối code dưới đây (thêm proxy `/ws` với `ws: true`).**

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
        },
        '/ws': {
          target: proxyTarget,
          changeOrigin: true,
          ws: true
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

### D.5. File `frontend/src/types/contracts.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/types/contracts.ts` bằng khối code dưới đây.**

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

export type WsConnectionState =
  | 'CONNECTING'
  | 'CONNECTED'
  | 'RECONNECTING'
  | 'DISCONNECTED';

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

export interface StaffLoginRequest {
  email: string;
  password: string;
}

export interface StaffAuthSession {
  token: string;
  user: StaffUserDto;
  expiresAt?: string;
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

### D.6. File `frontend/src/services/httpClient.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/services/httpClient.ts` bằng khối code dưới đây (thêm `staffToken` gắn `Authorization: Bearer`).**

```typescript
import type { ApiErrorCode, ApiErrorResponse } from '../types/contracts';
import { ApiException } from '../types/contracts';

export interface ApiFetchOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  guestToken?: string;
  staffToken?: string;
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
        message: 'Phiên làm việc đã hết hạn. Vui lòng đăng nhập hoặc bắt đầu phiên mới.'
      };
    case 403:
      return {
        code: 'FORBIDDEN',
        message: 'Bạn không có quyền thực hiện thao tác này.'
      };
    case 404:
      return {
        code: 'NOT_FOUND',
        message: 'Không tìm thấy dữ liệu hoặc bạn không có quyền xem.'
      };
    case 409:
      return {
        code: 'CONFLICT',
        message: 'Trạng thái hội thoại đã thay đổi hoặc yêu cầu bị xung đột.'
      };
    case 429:
      return {
        code: 'RATE_LIMITED',
        message: 'Bạn gửi yêu cầu quá nhanh. Vui lòng chờ giây lát trước khi thử lại.'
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
    if (
      isValidErrorCode(obj.code) &&
      typeof obj.message === 'string' &&
      obj.message.trim().length > 0
    ) {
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
  } else if (options.staffToken && options.staffToken.trim().length > 0) {
    headers.Authorization = `Bearer ${options.staffToken.trim()}`;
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

### D.7. File `frontend/src/components/ChatWidget.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/ChatWidget.tsx` bằng khối code dưới đây (tích hợp `stompClient.ts` + reconnect backfill `afterSeq`, giữ nguyên 100% `data-testid` W2/W3).**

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
  WidgetMessageItem,
  WsConnectionState
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';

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
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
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
  onPendingPromptConsumed,
  stompConnect = connectChatStomp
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
  const [wsState, setWsState] = useState<WsConnectionState>(() =>
    faultConfig.simulateWsDisconnected ? 'DISCONNECTED' : 'CONNECTING'
  );

  const conversationIdRef = useRef<string>('');
  const sessionTokenRef = useRef<string>('');
  const draftTextRef = useRef<string>(draftText);
  const lastSeenSeqRef = useRef<number>(0);
  const lastConsumedPromptIdRef = useRef<number | null>(null);
  const stompHandleRef = useRef<StompConnectionHandle | null>(null);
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
    if (!conversationId || !sessionToken || sessionExpired) {
      setWsState('DISCONNECTED');
      return;
    }

    const handle = stompConnect({
      mode: apiClient.mode,
      role: 'GUEST',
      token: sessionToken,
      conversationId,
      isMockDisconnected: () => faultRef.current.simulateWsDisconnected,
      onEvent: (event) => {
        if (event.type === 'STORE_RESET') {
          void bootstrapSession();
          return;
        }
        if (event.status) {
          setConversationStatus(event.status);
          if (sessionTokenRef.current && conversationIdRef.current) {
            writeStoredGuestSession({
              sessionToken: sessionTokenRef.current,
              conversationId: conversationIdRef.current,
              status: event.status
            });
          }
        }
        if (event.message) {
          const acked = toAckedWidgetItem(event.message);
          setMessages((prev) => mergeWidgetMessages(prev, [acked]));
          if (acked.sequenceNo > lastSeenSeqRef.current) {
            lastSeenSeqRef.current = acked.sequenceNo;
          }
        }
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void syncIncrementalBackfill('WS tự động kết nối lại');
      }
    });

    stompHandleRef.current = handle;
    return () => {
      handle.disconnect();
      stompHandleRef.current = null;
    };
  }, [
    apiClient.mode,
    bootstrapSession,
    conversationId,
    sessionExpired,
    sessionToken,
    stompConnect,
    syncIncrementalBackfill
  ]);

  useEffect(() => {
    if (stompHandleRef.current?.setSimulatedDisconnected) {
      stompHandleRef.current.setSimulatedDisconnected(
        faultConfig.simulateWsDisconnected
      );
    }
  }, [faultConfig.simulateWsDisconnected]);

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
  const isWsDisconnected =
    wsState === 'DISCONNECTED' ||
    wsState === 'RECONNECTING' ||
    faultConfig.simulateWsDisconnected;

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
              data-testid="ws-status-badge"
              className={`ws-badge ${
                wsState === 'RECONNECTING'
                  ? 'ws-reconnecting'
                  : isWsDisconnected
                    ? 'ws-offline'
                    : 'ws-online'
              }`}
            >
              {wsState === 'RECONNECTING' ? (
                <>
                  <WifiOff size={13} /> WS RECONNECTING
                </>
              ) : isWsDisconnected ? (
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

      {isWsDisconnected && (
        <div
          className="alert-banner alert-warning"
          data-testid="ws-disconnected-banner"
        >
          <WifiOff size={15} />
          <span>
            <strong>[WS_DISCONNECTED]</strong> Mất kết nối STOMP (<code>/ws/chat</code>).
            Hệ thống đang tự kết nối lại theo backoff; tin nhắn vẫn gửi qua REST và sẽ tự
            bù bằng <code>afterSeq</code> khi nối lại.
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

### D.8. File `frontend/src/components/AdminDashboard.tsx` (`[MODIFY]` — Ghi đè 1 dòng re-export)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/AdminDashboard.tsx` bằng đúng 1 dòng re-export dưới đây để mọi đường dẫn import cũ đều trỏ về `./admin/AdminDashboard`.**

```typescript
export { AdminDashboard, type AdminDashboardProps } from './admin/AdminDashboard';
```

---

### D.9. File `frontend/src/App.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/App.tsx` bằng khối code dưới đây.**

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
import { AdminDashboard } from './components/admin/AdminDashboard';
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
            AI Team 4 — Tuần 4 STOMP Real-time, Staff Queue &amp; RBAC (TV3: Lê Trí Anh){' '}
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </h1>
          <p>
            {isRealMode
              ? 'Kết nối REST (/api/v1/...) + WebSocket STOMP (/ws/chat) thật tới Spring Boot Backend qua Vite proxy.'
              : 'Chế độ Mock cục bộ (VITE_API_MODE=mock) với STOMP giả lập, Staff Login, Claim 409 và RBAC STAFF/ADMIN.'}
          </p>
        </div>

        <div className="view-mode-switch">
          <button
            type="button"
            className={`mode-btn ${viewMode === 'STOREFRONT' ? 'active' : ''}`}
            onClick={() => setViewMode('STOREFRONT')}
          >
            <Store size={14} /> Cửa hàng + Chat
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
            disabled={isRealMode}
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

### D.10. File `frontend/src/main.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/main.tsx` bằng khối code dưới đây.**

```typescript
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './styles.css';
import './styles/storefront.css';
import './styles/admin.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
```

---

### D.11. File `frontend/src/components/ChatWidget.test.tsx` (`[MODIFY]` — Ghi đè toàn bộ file, 10 test cases)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/ChatWidget.test.tsx` bằng khối code dưới đây (truyền `noopStompConnect` để tránh mở socket thật trong jsdom).**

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
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';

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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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
        stompConnect={noopStompConnect}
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

### D.12. File `frontend/src/components/storefront/ProductCatalog.test.tsx` (`[MODIFY]` — Ghi đè toàn bộ file, 5 test cases)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/storefront/ProductCatalog.test.tsx` bằng khối code dưới đây.**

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
```

---

### D.13. File `README.md` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `README.md` ở thư mục gốc bằng khối nội dung dưới đây.**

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

## Cấu trúc Mã nguồn & Tài liệu (Tuần 1 – Tuần 4 / TV3)

- `TaiLieu/`: Đặc tả bài toán (`Đặc tả Bài Toán.pdf` v2.0) và hướng dẫn đồ án (`AI_Midterm_Project.pdf`).
- `docs/HuongDan_MASTER_Plan.md`: Kiến trúc đích Frontend theo mô hình Headless Hooks & `data-testid`.
- `frontend/`: Ứng dụng React + TypeScript + Vite gồm:
  - **Storefront Catalog (W3):** 24 sản phẩm demo (`SP001`–`SP024`) tải qua `GET /api/v1/products`, lọc theo danh mục & tìm kiếm, nút **"Hỏi Bot về sản phẩm này"** bắn thẳng câu hỏi kèm SKU sang `ChatWidget`.
  - **Chat Widget & STOMP Real-time (W2–W4):** REST chuẩn Mục 8, Optimistic UI (`pending`/`acked`/`failed` + retry giữ nguyên `clientMessageId`), kết nối STOMP `/ws/chat` (`@stomp/stompjs@7.0.0`, truyền token qua STOMP `CONNECT` header), tự reconnect theo exponential backoff và backfill vòng lặp `GET /messages?afterSeq=<lastSeenSeq>` (hết `hasMore`) + khử trùng `messageId` + sort `sequenceNo` tăng dần.
  - **Staff / Admin Console & RBAC (W4):** Đăng nhập tách biệt (`POST /api/v1/auth/login`), `STAFF` chỉ vào Hàng đợi & Chat (nhận `403 FORBIDDEN` nếu đụng CRUD), `ADMIN` mở thêm CRUD Sản phẩm & FAQ; xử lý Claim `409 CONFLICT` (cảnh báo rõ + tự reload hàng đợi).
- `AI_Usage_Log/`: Mẫu chuẩn 11 cột (`TEMPLATE.md`) và nhật ký thực tế từng tuần của thành viên.

## Hướng dẫn Chạy Frontend (Tuần 1 – Tuần 4 — Mock / Real REST + STOMP)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`.

### Cấu hình biến môi trường (`.env.local`)
- Copy `frontend/.env.example` thành `frontend/.env.local`.
- `VITE_API_MODE=mock` (mặc định): chạy hoàn chỉnh không cần Backend (24 SP demo, STOMP giả lập, tài khoản demo `khoa.staff@team4shop.vn` / `trianh.admin@team4shop.vn`).
- `VITE_API_MODE=real`: nối REST (`/api/v1/...`) và WebSocket STOMP (`/ws/chat`) sang Spring Boot Backend qua Vite proxy (`VITE_PROXY_TARGET=http://127.0.0.1:8080`).
- Có thể tùy chỉnh `VITE_WS_ENDPOINT`, `VITE_WS_GUEST_DESTINATION`, `VITE_WS_STAFF_DESTINATION`, `VITE_STAFF_LOGIN_PATH` ngay trong `.env.local` mà không cần sửa code.

### Lệnh kiểm tra chất lượng Frontend (Tuần 4 — 4 test files / 23 tests)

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

Worker Model thực hiện tuần tự từ **Bước 1** đến **Bước 18** tại thư mục gốc `D:\A_Code\ai-team4-project`. Không bỏ bước; chỉ sang giai đoạn tiếp theo khi Checkpoint đạt 100%.

### Giai đoạn 1: Xác minh nền Tuần 3, Cài `@stomp/stompjs@7.0.0` & Cấu hình Môi trường (Bước 1–5)

- **Bước 1 — Xác minh trạng thái sạch sau `HuongDan 3.1.1.md`**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    Get-Item src\services\realChatApiClient.ts, src\hooks\useCatalog.ts, src\components\storefront\ProductCatalog.tsx | Select-Object Name, Length
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Đủ 3 file nền W3 và `npx tsc --noEmit` trả exit code `0`.

- **Bước 2 — Cài đặt cố định `@stomp/stompjs@7.0.0` và đối chiếu `frontend/package.json`**
  - `[Thao tác]`: Chạy lệnh cài đặt tại **PHẦN A — Mục A.2** và đảm bảo `frontend/package.json` khớp nguyên trạng **PHẦN D — Mục D.1**:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm install --save-exact @stomp/stompjs@7.0.0
    ```
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Content -Raw D:\A_Code\ai-team4-project\frontend\package.json | ConvertFrom-Json | Select-Object -ExpandProperty dependencies
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, `dependencies` có `"@stomp/stompjs": "7.0.0"`.

- **Bước 3 — Cập nhật `.env.example`, `src/vite-env.d.ts` và `vite.config.ts` (Proxy `/ws`)**
  - `[Thao tác]`: Ghi đè toàn bộ 3 file theo **PHẦN D — Mục D.2, D.3, D.4**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\.env.example, D:\A_Code\ai-team4-project\frontend\vite.config.ts -Pattern "VITE_WS_ENDPOINT|VITE_STAFF_LOGIN_PATH|'/ws'|ws: true"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ 4 dấu mốc cấu hình WS & Login.

- **Bước 4 — Cập nhật `frontend/src/types/contracts.ts` và `frontend/src/services/httpClient.ts`**
  - `[Thao tác]`: Ghi đè toàn bộ 2 file theo **PHẦN D — Mục D.5, D.6**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\types\contracts.ts, D:\A_Code\ai-team4-project\frontend\src\services\httpClient.ts -Pattern "WsConnectionState|StaffAuthSession|Bearer"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ `WsConnectionState`, `StaffAuthSession` và header `Bearer`.

- **Bước 5 — Checkpoint Giai đoạn 1 (Typecheck nền)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi TypeScript.

---

### Giai đoạn 2: Tầng Service (`stompClient.ts`, `staffApiClient.ts`) & Headless Hooks (Bước 6–10)

- **Bước 6 — Tạo `frontend/src/services/stompClient.ts`**
  - `[Thao tác]`: Tạo file mới theo nguyên trạng **PHẦN C — Mục C.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\stompClient.ts -Pattern "computeReconnectBackoffMs|connectHeaders|WS_DISCONNECTED|onReconnected"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 4 cơ chế STOMP (`backoff`, `connectHeaders`, `WS_DISCONNECTED`, `onReconnected`).

- **Bước 7 — Tạo `frontend/src/services/staffApiClient.ts`**
  - `[Thao tác]`: Tạo file mới theo nguyên trạng **PHẦN C — Mục C.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\staffApiClient.ts -Pattern "/api/v1/staff/queue|/claim|/return-to-bot|/close|/api/v1/admin/products|/api/v1/admin/faqs|assertAdminRole"
    ```
  - `[Tiêu chí Pass]`: Đủ toàn bộ endpoint REST Staff/Admin và chốt kiểm quyền `ADMIN`.

- **Bước 8 — Tạo 2 Headless Hooks `useStaffQueue.ts` và `useAdminCatalog.ts`**
  - `[Thao tác]`: Tạo 2 file mới theo nguyên trạng **PHẦN C — Mục C.3 và C.4**:
    - `frontend/src/hooks/useStaffQueue.ts`
    - `frontend/src/hooks/useAdminCatalog.ts`
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\hooks\useStaffQueue.ts, D:\A_Code\ai-team4-project\frontend\src\hooks\useAdminCatalog.ts -Pattern "export function useStaffQueue|export function useAdminCatalog|preserveFeedback"
    ```
  - `[Tiêu chí Pass]`: Cả 2 hook tồn tại, không chứa JSX, có xử lý `preserveFeedback` khi reload sau `409 CONFLICT`.

- **Bước 9 — Tạo `frontend/src/styles/admin.css` và 4 component Admin (`AdminLogin`, `ProductManager`, `FaqManager`, `admin/AdminDashboard`)**
  - `[Thao tác]`: Tạo 5 file mới theo nguyên trạng **PHẦN C — Mục C.5, C.6, C.7, C.8, C.9**:
    - `frontend/src/components/admin/AdminLogin.tsx`
    - `frontend/src/components/admin/ProductManager.tsx`
    - `frontend/src/components/admin/FaqManager.tsx`
    - `frontend/src/components/admin/AdminDashboard.tsx`
    - `frontend/src/styles/admin.css`
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\src\components\admin\AdminLogin.tsx, D:\A_Code\ai-team4-project\frontend\src\components\admin\ProductManager.tsx, D:\A_Code\ai-team4-project\frontend\src\components\admin\FaqManager.tsx, D:\A_Code\ai-team4-project\frontend\src\components\admin\AdminDashboard.tsx, D:\A_Code\ai-team4-project\frontend\src\styles\admin.css | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Đủ 5 file tồn tại, dung lượng > 0 byte.

- **Bước 10 — Checkpoint Giai đoạn 2 (Typecheck services + hooks + admin UI)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi biên dịch TypeScript.

---

### Giai đoạn 3: Kết nối `ChatWidget.tsx`, `AdminDashboard.tsx`, `App.tsx`, `main.tsx` (Bước 11–13)

- **Bước 11 — Cập nhật `frontend/src/components/ChatWidget.tsx` (tích hợp `stompClient.ts`)**
  - `[Thao tác]`: Ghi đè toàn bộ file theo **PHẦN D — Mục D.7**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.tsx -Pattern "connectChatStomp|ws-status-badge|ws-disconnected-banner|WS tự động kết nối lại"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 4 điểm đánh dấu STOMP & tự động backfill.

- **Bước 12 — Cập nhật `AdminDashboard.tsx` (re-export), `App.tsx`, `main.tsx`**
  - `[Thao tác]`: Ghi đè toàn bộ 3 file theo **PHẦN D — Mục D.8, D.9, D.10**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, không còn lỗi import/type ở bất kỳ màn hình nào.

- **Bước 13 — Cập nhật 2 bộ test cũ (`ChatWidget.test.tsx`, `ProductCatalog.test.tsx`), tạo 2 bộ test mới W4 & cập nhật `README.md`**
  - `[Thao tác]`:
    1. Ghi đè `frontend/src/components/ChatWidget.test.tsx` (**PHẦN D — Mục D.11**).
    2. Ghi đè `frontend/src/components/storefront/ProductCatalog.test.tsx` (**PHẦN D — Mục D.12**).
    3. Tạo mới `frontend/src/__tests__/reconnectBackfill.test.tsx` (**PHẦN C — Mục C.10**).
    4. Tạo mới `frontend/src/__tests__/staffQueueAndRbac.test.tsx` (**PHẦN C — Mục C.11**).
    5. Ghi đè `README.md` (**PHẦN D — Mục D.13**).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\src\__tests__\reconnectBackfill.test.tsx, D:\A_Code\ai-team4-project\frontend\src\__tests__\staffQueueAndRbac.test.tsx | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Cả 2 file test W4 tồn tại và dung lượng > 0 byte.

---

### Giai đoạn 4: Nghiệm thu Toàn phần & Ghi Nhật ký AI Tuần 4 (Bước 14–18)

- **Bước 14 — Kiểm tra không phá vỡ nền W1–W3 (`seedData.ts`, `mockBackendService.ts`, `ProductCatalog.tsx`)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    (Select-String -Path D:\A_Code\ai-team4-project\frontend\src\mocks\seedData.ts -Pattern "sku: 'SP\d{3}'").Count
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\storefront\ProductCatalog.tsx, D:\A_Code\ai-team4-project\frontend\src\components\storefront\ProductCard.tsx -Pattern "catalog-grid|product-card-"
    ```
  - `[Tiêu chí Pass]`: Còn đủ `24` SKU và giữ nguyên khóa `catalog-grid`, `product-card-`.

- **Bước 15 — Chạy kiểm thử riêng 2 bộ test mới Tuần 4**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx vitest run src/__tests__/reconnectBackfill.test.tsx src/__tests__/staffQueueAndRbac.test.tsx
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, `2 passed` test files / **`8 passed` tests** (STOMP backoff, payload parser, reconnect backfill `afterSeq` + dedupe/sort, offline REST send, RBAC `STAFF` `403` vs `ADMIN`, Claim `409` tự reload, luồng UC-05).

- **Bước 16 — Chạy toàn bộ bộ test Vitest dự án (W2 + W3 + W4)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm test
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, **`4 passed` test files**, **`23 passed` tests** (`ChatWidget.test.tsx`: 10, `ProductCatalog.test.tsx`: 5, `reconnectBackfill.test.tsx`: 4, `staffQueueAndRbac.test.tsx`: 4).

- **Bước 17 — Checkpoint Cuối: Chạy đồng thời Typecheck + Vitest + Production Build**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`:
    1. `npx tsc --noEmit` → exit code `0`, 0 lỗi TypeScript strict (`noUnusedLocals`, `noUnusedParameters`).
    2. `npm test` → exit code `0`, `4 passed` files / `23 passed` tests.
    3. `npm run build` → exit code `0`, đóng gói bundle `@stomp/stompjs` + React vào `frontend/dist/` không lỗi.

- **Bước 18 — Tạo & Cập nhật Nhật ký AI Tuần 4 (`AI_Usage_Log/W4_TV3_LeTriAnh_Log.md`)**
  - `[Thao tác]`:
    1. Tạo file `AI_Usage_Log/W4_TV3_LeTriAnh_Log.md` từ mẫu nguyên trạng tại **PHẦN C — Mục C.12**.
    2. Điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của **Bước 17** (`npx tsc --noEmit`, `npm test`, `npm run build`) vào dòng `AI-W4-TV3-002`.
    3. **Tuyệt đối giữ nguyên** mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` (không tự bịa đặt nhận xét hoặc xác nhận cá nhân).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W4_TV3_LeTriAnh_Log.md
    Select-String -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W4_TV3_LeTriAnh_Log.md -Pattern "AI-W4-TV3-001|AI-W4-TV3-002"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, đủ 11 cột chuẩn và cả 2 mã tương tác `AI-W4-TV3-001`, `AI-W4-TV3-002`.
