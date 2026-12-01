# Spec: Tách Web Thương mại Khách hàng & Cổng Quản trị Nhân viên — V1

## Objective

Tách ứng dụng frontend hiện tại (`frontend/`) từ một giao diện gộp chung (`STOREFRONT` / `SPLIT` / `WIDGET_ONLY` / `ADMIN_ONLY`) thành **2 web độc lập hoàn toàn** theo mô hình thương mại điện tử thực tế:

1. **Web Khách hàng (`/client4` — Storefront):** Một trang bán hàng thời trang thương mại thật sự, sạch 100% mọi yếu tố quản trị, nút chuyển chế độ, `QA Tools`, badge `API: MOCK` và thuật ngữ kỹ thuật AI (`fastText`, `Slot`, `ZERO HALLUCINATION`, `ATOMIC CLAIM 409`, `Engine Ready`). Khách chỉ xem bộ sưu tập, tìm kiếm/lọc sản phẩm, xem chính sách mua hàng và trò chuyện với Trợ lý Tư vấn / CSKH qua hộp thoại chat góc dưới. (Truy cập `/` tự động điều hướng sang `/client4`.)
2. **Web Quản trị Nhân viên (`/admin4` — Admin Portal):** Cổng đăng nhập và làm việc độc lập cho `AGENT` / `ADMIN` (hàng đợi hội thoại, nhận handoff, trả lời real-time, quản lý sản phẩm, quản lý FAQ). Tích hợp gọn công cụ `QA Tools` bên trong `/admin4` để phục vụ kiểm thử và demo các kịch bản lỗi/reset dữ liệu mà không ảnh hưởng tới web khách hàng.

### User Stories

- **US-01 (Khách mua hàng):** Là khách hàng truy cập `/client4`, tôi thấy một cửa hàng thời trang chuyên nghiệp (banner thời trang, danh mục sản phẩm, chính sách giao hàng/đổi trả, nút chat hỗ trợ), không thấy bất kỳ nút đăng nhập nhân viên, thanh chuyển chế độ hay thông tin kỹ thuật nội bộ nào.
- **US-02 (Nhân viên CSKH / Admin):** Là nhân viên truy cập `/admin4`, tôi thấy màn hình đăng nhập nội bộ và bảng điều khiển quản trị riêng biệt; khi mở song song 2 tab trình duyệt (`/client4` và `/admin4`), tin nhắn khách gửi, yêu cầu handoff, nhân viên claim/trả lời, và cập nhật sản phẩm/FAQ đều đồng bộ real-time ngay cả ở chế độ `MOCK`.
- **US-03 (Kiểm thử / Demo):** Là thành viên QA/Dev, tôi vẫn mở được `QA Tools` ngay trong `/admin4` để mô phỏng lỗi mạng, ML outage, hết phiên, rate-limit hoặc reset dữ liệu Mock mà không làm lộ công cụ test ra trang khách hàng.
- **US-04 (Tích hợp Backend tương lai):** Là lập trình viên nối Backend thật sau này, toàn bộ API contract (`chatApiClient`, `staffApiClient`, `stompClient`, `contracts.ts`) giữ nguyên không thay đổi, và 2 web có thể deploy tách ra 2 domain/subdomain riêng (kiểu `shop.domain.vn` và `admin.domain.vn`) mà không cần sửa kiến trúc component.

---

## Architecture Decision: Vite Multi-Page App (MPA) + Cross-Tab Mock Sync

### 1. Tách 2 Entrypoint độc lập (Same Origin)
Sử dụng **Vite Multi-Page App** (không cần cài thêm thư viện router):
- `frontend/client4.html` (và `index.html` redirect sang `/client4`) → Entry `/client4` (`src/client4-main.tsx` → `StorefrontApp`): Chỉ bundle mã nguồn và CSS của web khách hàng (`styles.css`, `styles/storefront.css`).
- `frontend/admin4.html` → Entry `/admin4` (`src/admin4-main.tsx` → `AdminApp`): Chỉ bundle mã nguồn và CSS của cổng nhân viên + QA (`styles.css`, `styles/admin.css`, `styles/qa.css`).
- Cấu hình một Vite dev/preview plugin nhỏ trong `vite.config.ts` để:
  - Redirect `/` → `/client4`
  - Rewrite `/client4` và `/client4/` → `/client4.html`
  - Rewrite `/admin4` và `/admin4/` → `/admin4.html`
  Giúp truy cập trực tiếp `http://127.0.0.1:5173/client4` và `http://127.0.0.1:5173/admin4` hoạt động mượt mà kể cả khi F5.

**Lý do chọn MPA thay vì 1 SPA gộp hoặc 2 port riêng:**
- **Tách biệt thật sự:** Bundle của `/client4` không chứa code Admin hay `QA Tools`; `<title>` tab trình duyệt tách riêng 2 web.
- **Giữ đồng bộ Mock giữa 2 tab:** Cả `/client4` và `/admin4` chạy chung origin (`127.0.0.1:5173`), cho phép chia sẻ `localStorage` và `BroadcastChannel` để đồng bộ real-time giữa khách hàng và nhân viên khi chưa có Backend thật.
- **Sẵn sàng tách subdomain kiểu Shopee:** Khi nối Backend thật, chỉ cần deploy `client4.html` và `admin4.html` lên 2 host/subdomain riêng.

### 2. Bổ sung Cross-Tab Sync cho `mockBackendService.ts`
Hiện tại `mockBackendService.ts` lưu toàn bộ state (`productsStore`, `faqsStore`, `conversationsStore`, `messagesStore`, `handoffEventsStore`, `sessionsStore`, `faultConfig`) trong biến bộ nhớ RAM của từng tab. Khi tách ra 2 tab `/client4` và `/admin4`, cần bổ sung lớp đồng bộ cùng origin:
- **Snapshot Persistence:** Lưu state Mock vào `localStorage` dưới key `ai_team4_mock_db_v1` mỗi khi có thao tác ghi (gửi tin nhắn, handoff, claim, trả lời, đóng hội thoại, CRUD sản phẩm/FAQ, đổi `faultConfig`, reset mock).
- **Realtime Broadcast:** Phát sự kiện qua `BroadcastChannel('ai_team4_mock_sync_v1')` (fallback sang sự kiện `window.addEventListener('storage', ...)` cho môi trường không có `BroadcastChannel` như jsdom) gồm `{ type: 'STATE_UPDATED' | 'REALTIME_EVENT' | 'RESET', event?: RealtimeEventEnvelope, senderTabId }`.
- **Rehydration & Listener Dispatch:** Tab nhận được thông báo sẽ đọc lại snapshot mới nhất từ `localStorage` vào bộ nhớ cục bộ và phát lại `RealtimeEventEnvelope` cho `realtimeListeners` đang subscribe (giả lập đúng hành vi STOMP server đẩy tin giữa 2 tab).

### 3. Thiết kế lại Web Khách hàng (`/client4`) theo chuẩn Thương mại
- **Header (`StorefrontApp`):**
  - Logo + tên thương hiệu thời trang sạch (không có badge `API: MOCK`).
  - Điều hướng thương mại: `Bộ sưu tập`, `Sản phẩm`, `Chính sách`.
  - Nút CTA nhẹ bên phải: `Hỗ trợ tư vấn` (mở hộp thoại chat). **Tuyệt đối không có** nút `Đăng nhập Nhân viên`, `Song song`, `QA Tools`.
- **Hero Section:**
  - Thay toàn bộ nội dung kỹ thuật AI (`AI Live Preview`, `fastText`, `Trích xuất Slot`, `maxPriceVnd`, `ZERO HALLUCINATION`, `ATOMIC CLAIM 409`, `Engine Ready`) bằng **Hero thời trang thương mại**:
    - Tiêu đề & mô tả bộ sưu tập thời trang mới (chất liệu, form dáng, giao hàng nhanh, đổi trả linh hoạt).
    - CTA chính: `Khám phá sản phẩm` (cuộn xuống `#catalog`) và `Tư vấn chọn size` (mở `ChatWidget`).
    - Khối phải: Showcase nổi bật của cửa hàng (ví dụ: cam kết chất liệu, miễn phí giao hàng theo ngưỡng, đổi trả dễ dàng, hỗ trợ tư vấn 24/7 — đọc thông tin tự nhiên như một shop thật).
- **Danh mục sản phẩm (`#catalog`):** Giữ nguyên `ProductCatalog` (tìm kiếm, lọc danh mục, thẻ sản phẩm, nút hỏi tư vấn nhanh cho từng sản phẩm). Chỉnh wording nút/nhãn nếu còn chữ kỹ thuật để tự nhiên với người mua (ví dụ: "Hỏi tư vấn sản phẩm này" nhưng vẫn giữ `data-testid="ask-bot-${sku}"` để không vỡ test).
- **Chính sách cửa hàng (`#policy-faq`):** Giữ 3 thẻ chính sách thực tế (Giao hàng & Vận chuyển, Đổi trả & Hoàn tiền, Hỗ trợ đơn hàng & CSKH), bỏ chữ kỹ thuật như "kho FAQ đang kích hoạt", "Chuyển nhân viên thử", "hàng đợi nhân viên xử lý thời gian thực".
- **ChatWidget:** Giữ nguyên cơ chế 3-Stage Morphing Dock (`collapsed` / `suggestions` / `expanded`) và toàn bộ luồng gửi tin, retry, reconnect, handoff.

### 4. Thiết kế Web Quản trị Nhân viên (`/admin4`)
- **Header (`AdminApp`):**
  - Tên hệ thống nội bộ (ví dụ: `Admin Portal — Quản trị CSKH & Cửa hàng`), giữ badge môi trường `API: MOCK` / `API: REAL` để nhân viên/dev biết đang chạy chế độ nào.
  - Nút bật/tắt `QA Tools` (`QaSimulatorDrawer`) đặt gọn bên phải header của `/admin4`.
  - **Không có** nút `Song song`, `Cửa hàng + AI`, `Chỉ Chat`.
- **Main Content:** Hiển thị trực tiếp `AdminDashboard` (màn hình đăng nhập nhân viên khi chưa login; sau khi login là full workspace gồm Queue hội thoại, AI Inspector, Quản lý Sản phẩm, Quản lý FAQ).
- **Xử lý QA Tools trong `/admin4` (Đầy đủ qua Cross-Tab Sync):** `QaSimulatorDrawer` điều khiển `faultConfig` (WS disconnect, ML outage, Session expired, Rate limit, Latency), `Reset Mock Data`, **và cả 2 nút kiểm thử Idempotency (`Replay` / `Conflict`)**. Khi bấm `Replay` hoặc `Conflict` tại `/admin4`, lệnh được phát qua `BroadcastChannel` / `storage` event sang tab `/client4` để `ChatWidget` thực thi; đồng thời trạng thái `hasLastAttempt` và `lastWidgetError` của `/client4` được đồng bộ ngược về `/admin4`.

---

## Tech Stack

- **Framework:** React `18.3.1` + React DOM `18.3.1`
- **Language:** TypeScript `5.6.3` (strict mode)
- **Bundler / Dev Server:** Vite `5.4.10`
- **Icons:** `lucide-react` `0.454.0`
- **Realtime (Real Mode):** `@stomp/stompjs` `7.0.0`
- **Testing:** Vitest `2.1.8`, `@testing-library/react` `16.0.1`, `@testing-library/jest-dom` `6.6.3`, `jsdom` `25.0.1`

---

## Commands

Tất cả lệnh chạy từ thư mục `frontend/`:

```powershell
# Chạy dev server (mở http://127.0.0.1:5173/client4 và http://127.0.0.1:5173/admin4)
cd frontend; npm run dev

# Kiểm tra kiểu TypeScript
cd frontend; npm run typecheck

# Chạy toàn bộ unit & integration tests
cd frontend; npm test

# Build production (xuất index.html, client4.html và admin4.html vào dist/)
cd frontend; npm run build

# Xem trước bản build production
cd frontend; npm run preview
```

---

## Project Structure

```text
frontend/
├── index.html                          # Tự động điều hướng / -> /client4
├── client4.html                        # Entry HTML cho Web Khách hàng (/client4)
├── admin4.html                         # Entry HTML cho Web Quản trị (/admin4)
├── vite.config.ts                      # Cấu hình MPA rollupOptions.input + rewrite /client4, /admin4
└── src/
    ├── client4-main.tsx                # Mount StorefrontApp + storefront.css
    ├── admin4-main.tsx                 # Mount AdminApp + admin.css + qa.css
    ├── App.tsx                         # Re-export StorefrontApp (giữ tương thích các test hiện có)
    ├── apps/
    │   ├── StorefrontApp.tsx           # Giao diện shop thương mại khách hàng (/client4)
    │   └── AdminApp.tsx                # Giao diện cổng nhân viên + QA Tools (/admin4)
    ├── components/
    │   ├── ChatWidget.tsx              # Widget chat khách hàng (giữ nguyên contract & 3-stage dock)
    │   ├── admin/                      # AdminDashboard, AdminLogin, ProductManager, FaqManager
    │   ├── qa/                         # QaSimulatorDrawer (chỉ import trong AdminApp)
    │   └── storefront/                 # ProductCatalog, ProductCard
    ├── services/
    │   ├── mockBackendService.ts       # Bổ sung localStorage + BroadcastChannel cross-tab sync
    │   ├── chatApiClient.ts            # Giữ nguyên contract
    │   ├── realChatApiClient.ts        # Giữ nguyên contract
    │   ├── staffApiClient.ts           # Giữ nguyên contract
    │   ├── stompClient.ts              # Giữ nguyên contract
    │   └── httpClient.ts               # Giữ nguyên contract
    ├── styles/
    │   ├── storefront.css              # Style cho web khách hàng (cập nhật hero thương mại)
    │   ├── admin.css                   # Style cho cổng admin
    │   └── qa.css                      # Style cho QA drawer
    └── __tests__/
        ├── editorialFlow.test.tsx      # Test 3-stage dock & hỏi sản phẩm trên StorefrontApp
        ├── dualWebIsolation.test.tsx   # (Mới) Test tách biệt Storefront vs Admin & cross-tab Mock sync
        ├── chatSendAndRetry.test.tsx   # Giữ nguyên & đảm bảo pass
        ├── errorHandling.test.tsx      # Giữ nguyên & đảm bảo pass
        ├── reconnectBackfill.test.tsx  # Giữ nguyên & đảm bảo pass
        └── staffQueueAndRbac.test.tsx  # Giữ nguyên & đảm bảo pass
```

---

## Code Style

Tuân thủ phong cách hiện có của `frontend/src/`:
- TypeScript strict, đặt tên component theo PascalCase (`StorefrontApp.tsx`, `AdminApp.tsx`), hàm theo camelCase.
- Dùng icon từ `lucide-react` với `aria-hidden="true"` khi đi kèm nhãn text.
- Giữ ổn định các `data-testid` và `aria-label` đang được bộ test sử dụng.

Ví dụ cấu trúc entrypoint và rewrite trong `vite.config.ts`:

```ts
import { resolve } from 'node:path';
import type { Plugin } from 'vite';

function dualWebRouteRewritePlugin(): Plugin {
  const handleReq = (req: { url?: string }, res: { statusCode: number; setHeader: (k: string, v: string) => void; end: () => void }, next: () => void) => {
    if (!req.url) return next();
    const [pathname, query] = req.url.split('?');
    if (pathname === '/') {
      res.statusCode = 302;
      res.setHeader('Location', query ? `/client4?${query}` : '/client4');
      res.end();
      return;
    }
    if (pathname === '/client4' || pathname === '/client4/') {
      req.url = query ? `/client4.html?${query}` : '/client4.html';
    } else if (pathname === '/admin4' || pathname === '/admin4/') {
      req.url = query ? `/admin4.html?${query}` : '/admin4.html';
    }
    next();
  };

  return {
    name: 'dual-web-route-rewrite',
    configureServer(server) {
      server.middlewares.use(handleReq);
    },
    configurePreviewServer(server) {
      server.middlewares.use(handleReq);
    }
  };
}
```

---

## Testing Strategy

- **Framework:** Vitest + `@testing-library/react` + `jsdom`.
- **Regression tests (bắt buộc giữ pass 100%):**
  - `src/__tests__/editorialFlow.test.tsx`
  - `src/__tests__/chatSendAndRetry.test.tsx`
  - `src/__tests__/errorHandling.test.tsx`
  - `src/__tests__/reconnectBackfill.test.tsx`
  - `src/__tests__/staffQueueAndRbac.test.tsx`
  - `src/components/ChatWidget.test.tsx`
  - `src/components/storefront/ProductCatalog.test.tsx`
- **New tests (`src/__tests__/dualWebIsolation.test.tsx`):**
  1. `StorefrontApp` không render bất kỳ nút/chữ quản trị hoặc kỹ thuật AI nào (`Đăng nhập Nhân viên`, `Song song`, `QA Tools`, `API: MOCK`, `fastText`, `ZERO HALLUCINATION`, `ATOMIC CLAIM 409`).
  2. `AdminApp` render cổng nhân viên + nút `QA Tools`, và không render chế độ `Song song` hay điều hướng quay về storefront.
  3. Cross-tab Mock sync: thao tác ghi ở `mockBackendService` được lưu xuống `localStorage` và đồng bộ khi rehydrate / nhận sự kiện storage/BroadcastChannel.
- **Manual E2E verification (2 tab trình duyệt):**
  - Tab 1 mở `http://127.0.0.1:5173/client4`, Tab 2 mở `http://127.0.0.1:5173/admin4`.
  - Khách gửi tin yêu cầu gặp nhân viên ở Tab 1 → Tab 2 tự cập nhật hàng đợi → Nhân viên claim và trả lời ở Tab 2 → Khách nhận tin real-time ở Tab 1.
  - Admin thêm/sửa sản phẩm ở Tab 2 → Khách thấy dữ liệu mới khi tải lại danh mục ở Tab 1.

---

## Boundaries

- **Always:**
  - Chạy `npm run typecheck`, `npm test`, và `npm run build` sau khi chỉnh sửa và đảm bảo pass 100%.
  - Giữ nguyên toàn bộ API/STOMP contract (`contracts.ts`, `realChatApiClient.ts`, `staffApiClient.ts`, `stompClient.ts`) để sau này nối Backend thật không bị gãy.
  - Đảm bảo `StorefrontApp` không import `AdminDashboard` hay `QaSimulatorDrawer`.
- **Ask first:**
  - Thêm bất kỳ thư viện npm mới nào vào `package.json`.
  - Thay đổi API endpoint, payload schema, hoặc tên event STOMP.
  - Xóa bỏ hoặc vô hiệu hóa bất kỳ test case nào đang tồn tại.
- **Never:**
  - Đưa nút đăng nhập nhân viên, link `/admin4`, chế độ `Song song`, badge `API: MOCK` hay `QA Tools` vào web khách hàng (`/client4`).
  - Chỉnh sửa hoặc di chuyển các file `.md` khác ngoài file spec này.
  - Hardcode secret/token hoặc phá vỡ luồng `VITE_API_MODE=real`.

---

## Success Criteria

1. Mở `http://127.0.0.1:5173/client4` (hoặc `/` tự chuyển sang `/client4`) hiển thị web thương mại thời trang hoàn chỉnh; tìm kiếm trên toàn trang không xuất hiện các chuỗi: `Đăng nhập Nhân viên`, `Song song`, `QA Tools`, `API: MOCK`, `fastText`, `ZERO HALLUCINATION`, `ATOMIC CLAIM 409`, `Engine Ready`.
2. Mở `http://127.0.0.1:5173/admin4` (kể cả khi F5 trực tiếp) hiển thị cổng đăng nhập và quản trị nhân viên độc lập, có `QA Tools`, không có nút `Song song` hay `Cửa hàng + AI`.
3. `npm run build` sinh ra các file độc lập `frontend/dist/client4.html` và `frontend/dist/admin4.html` (cùng `index.html` redirect), trong đó bundle của `client4.html` không chứa mã `AdminDashboard` hay `QaSimulatorDrawer`.
4. Mở song song 2 tab `/client4` và `/admin4` ở chế độ `MOCK`: khách chat & yêu cầu handoff ở `/client4` xuất hiện trên `/admin4`; nhân viên claim & phản hồi ở `/admin4` hiển thị ngay trên `/client4`; thay đổi `faultConfig` hoặc `Reset Mock` ở `/admin4` có hiệu lực sang `/client4`.
5. `cd frontend && npm run typecheck && npm test && npm run build` đều thoát với mã lỗi `0`.

---

## Out of Scope (Deferred — V2 Backlog)

- **Giỏ hàng, đặt hàng & thanh toán thật (Cart / Checkout / Payment):** Deferred — phạm vi hiện tại tập trung vào trưng bày sản phẩm + tư vấn AI/CSKH; chưa có backend đơn hàng.
- **Tài khoản khách hàng (Customer Login / Order History):** Deferred — hiện tại khách chat theo cơ chế Guest Session (`guestSessionId` / `sessionToken`).
- **Tách 2 repository / 2 Docker container / 2 subdomain production riêng biệt:** Deferred — chỉ cần thiết khi nối Backend thật và triển khai production; kiến trúc MPA hiện tại đã sẵn sàng cho bước này.
- **Sắp xếp lại các file `.md` khác trong repo:** Excluded — người dùng tự xử lý riêng.

---

## Open Questions

*(Đã chốt hết — không còn câu hỏi mở.)*
- Đường dẫn 2 web: `/client4` (khách hàng, `/` tự chuyển sang `/client4`) và `/admin4` (quản trị nhân viên).
- Tên thương hiệu trên `/client4`: `ATELIER 4` (tên shop thời trang thương mại sạch, không lộ tên nhóm/kỹ thuật).
- `QA Tools` tại `/admin4`: Hỗ trợ đầy đủ cả nút kiểm thử gửi trùng tin nhắn (`Replay` / `Conflict`) truyền lệnh sang tab `/client4` qua Cross-Tab Sync.
