# BÁO CÁO PHẦN FRONTEND: KIẾN TRÚC GIAO DIỆN, ÁNH XẠ USE CASE & KIỂM THỬ UI

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Thành viên phụ trách:** Lê Trí Anh — TV3 (Frontend Lead)
- **Định vị trong bộ hồ sơ nộp cuối kỳ (`TaiLieu/AI_Midterm_Project.pdf` & Mục 15 `Đặc tả Bài Toán.pdf`):** Bản thảo kỹ thuật đóng góp cho **Sản phẩm 2 — Báo cáo sản phẩm** (phần Kiến trúc giao diện `widget-web` & `admin-web`, ánh xạ Use Case, xử lý lỗi, kiểm thử giao diện và hạn chế) và làm nền nội dung cho slide bảo vệ của TV3.
- **Nguyên tắc số liệu & minh chứng:** Toàn bộ tên thành phần, luồng xử lý, hợp đồng API/STOMP và danh mục test case bám sát mã nguồn đã đóng băng sau Tuần 5 (`frontend/`). Mọi ảnh chụp màn hình, số liệu chạy thực tế (thời gian chạy test, kích thước bundle, kết quả E2E/NFR) được đánh dấu rõ bằng **`[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]`** để TV3 điền từ kết quả chạy thật trên máy, tuyệt đối không dùng số minh họa.

---

## 1. Tổng quan Phạm vi & Trách nhiệm Frontend (TV3)

Theo phân chia module tại Mục 6.2 và Mục 12 `Đặc tả Bài Toán.pdf` v2.0, phân hệ Frontend (`frontend/`) được xây dựng bằng **React 18.3.1 + TypeScript 5.6.3 (strict) + Vite 5.4.10 + `@stomp/stompjs@7.0.0` + `lucide-react@0.454.0`**, đảm nhiệm 2 nhóm màn hình chính cùng trang cửa hàng minh họa:

1. **Cửa hàng mẫu (`Storefront`) & Khung chat khách hàng (`widget-web`):**
   - Hiển thị danh mục 24 sản phẩm demo (`SP001`–`SP024`) qua `GET /api/v1/products`, lọc theo danh mục/từ khóa/SKU và kích hoạt nhanh nút **"Hỏi Bot về sản phẩm này"**.
   - Khởi tạo/khôi phục phiên khách ẩn danh (`Guest Session`), gửi tin nhắn qua REST có `clientMessageId` (idempotency), hiển thị Optimistic UI (`pending` / `acked` / `failed` + nút **Thử lại** giữ nguyên khóa), nhận tin real-time qua WebSocket STOMP `/ws/chat` và tự bù tin qua `GET /messages?afterSeq=...` khi rớt mạng hoặc F5 refresh.
   - Hiển thị câu trả lời có kiểm soát của Bot (thẻ sản phẩm an toàn không bịa giá/tồn kho khi `null`, thẻ FAQ, nút quick-reply cho `CLARIFY`, banner chuyển nhân viên/fallback khi `503 ML_UNAVAILABLE`).
2. **Màn hình Nhân viên CSKH & Quản trị (`admin-web`):**
   - Đăng nhập tách biệt (`POST /api/v1/auth/login`), lưu phiên riêng tại `sessionStorage['ai_chat_staff_session_v1']`.
   - Phân quyền giao diện và xử lý lỗi RBAC rõ giữa vai trò **`STAFF`** (chỉ xem Hàng đợi `WAITING_AGENT`/`AGENT_ACTIVE`, Claim, nhắn tin, trả về Bot / đóng hội thoại; chặn `403 FORBIDDEN` với CRUD) và **`ADMIN`** (toàn quyền CRUD Sản phẩm & FAQ).
   - Xử lý cạnh tranh Claim đồng thời (`409 CONFLICT` tự reload hàng đợi giữ nguyên cảnh báo) và đồng bộ trạng thái real-time qua STOMP.
3. **Công cụ hỗ trợ kiểm thử tách biệt (`QaSimulatorDrawer`):**
   - Mặc định ẩn khỏi giao diện trình diễn, mở bằng nút **QA Tools** (đóng bằng phím `Escape` kèm trả focus) để diễn tập và kiểm thử các tình huống lỗi mạng (`WS_DISCONNECTED`, `503 ML_UNAVAILABLE`, `401 SESSION_EXPIRED`, `429 RATE_LIMITED`, độ trễ nhân tạo, Idempotency Replay `200` / Conflict `409`) khi chạy ở chế độ `VITE_API_MODE=mock`.

---

## 2. Kiến trúc Frontend Tách lớp (Presentation / Hooks / Services)

### 2.1. Nguyên tắc kiến trúc áp dụng xuyên suốt W1–W5

- **Tách rạch ròi Giao diện (JSX) khỏi Giao tiếp mạng & Nghiệp vụ client:** Mọi lời gọi HTTP, chuẩn hóa 8 mã lỗi Mục 8.4, kết nối WebSocket STOMP và đồng bộ trạng thái đều nằm ở tầng `src/services/` và `src/hooks/`. Component UI chỉ nhận state/callback để hiển thị.
- **Chuyển nóng `VITE_API_MODE=mock|real`:** Frontend luôn chạy được độc lập trên máy mới không cần Backend (`mock` qua `mockBackendService.ts` + `seedData.ts`), đồng thời chuyển sang gọi Spring Boot thật (`real` qua `realChatApiClient.ts`, `staffApiClient.ts`, `stompClient.ts` và Vite proxy `/api`, `/ws`) chỉ bằng 1 biến môi trường trong `frontend/.env.local`.
- **Không chứa rule nghiệp vụ bí mật ở Frontend:** Frontend chỉ validate đầu vào cơ bản (rỗng / `> 1000` ký tự, giá `<= 0`, tồn kho `< 0`) để phản hồi nhanh cho người dùng; quyền quyết định auto-reply/handoff, ACL và atomic Claim luôn thuộc Spring Boot Backend (TV2).
- **Khóa bộ định danh kiểm thử `data-testid`:** Toàn bộ 6 file test Vitest bám vào `data-testid` cố định (`catalog-grid`, `product-card-{sku}`, `chat-messages-log`, `ws-disconnected-banner`, `btn-claim-conversation`, `admin-error-banner`, v.v.), giúp chỉnh sửa CSS mà không làm gãy kiểm thử.

### 2.2. Sơ đồ phân tầng mã nguồn thực tế (`frontend/src/`)

```mermaid
flowchart TB
    subgraph UI["Tầng Hiển thị (Pure Presentation — src/components/)"]
        APP["App.tsx<br/>(ViewMode: STOREFRONT / SPLIT / WIDGET / ADMIN)"]
        CAT["storefront/ProductCatalog.tsx<br/>+ ProductCard.tsx"]
        WID["ChatWidget.tsx<br/>(Optimistic UI, mergeWidgetMessages, A11y)"]
        ADM["admin/AdminDashboard.tsx<br/>+ AdminLogin / ProductManager / FaqManager"]
        QA["qa/QaSimulatorDrawer.tsx<br/>(Ẩn mặc định khi demo)"]
    end

    subgraph HOOKS["Tầng Headless Hooks (Không JSX — src/hooks/)"]
        H1["useCatalog.ts<br/>(Tải & lọc 24 SP)"]
        H2["useStaffQueue.ts<br/>(Queue, Claim 409, Reply, Return/Close, STOMP)"]
        H3["useAdminCatalog.ts<br/>(CRUD Product/FAQ + RBAC 403 + 401 logout)"]
    end

    subgraph SVC["Tầng Services & Hợp đồng (src/services/ & src/types/)"]
        HTTP["httpClient.ts<br/>(fetch, Auth Header, parse 8 lỗi, ẩn ID 404)"]
        CAPI["chatApiClient.ts<br/>(Factory mock | real)"]
        RAPI["realChatApiClient.ts<br/>(REST /api/v1/... + normalizeCatalogProduct)"]
        SAPI["staffApiClient.ts<br/>(Auth Login, Queue, Claim, Admin CRUD)"]
        STOMP["stompClient.ts<br/>(@stomp/stompjs, CONNECT header, backoff)"]
        MOCK["mockBackendService.ts + seedData.ts<br/>(24 SP, FAQ, State Machine cục bộ)"]
        TYPES["types/contracts.ts<br/>(Canonical DTO Mục 8 & ApiException)"]
    end

    APP --> CAT & WID & ADM & QA
    CAT --> H1
    ADM --> H2 & H3
    H1 --> CAPI
    WID --> CAPI & STOMP & HTTP
    H2 --> SAPI & STOMP & HTTP
    H3 --> SAPI & HTTP
    CAPI --> RAPI & MOCK
    RAPI --> HTTP
    SAPI --> HTTP & MOCK
    STOMP --> MOCK
    HTTP & CAPI & SAPI & STOMP --> TYPES
```

> **Ghi chú trung thực thiết kế:** Ba luồng quản trị và danh mục (`useCatalog`, `useStaffQueue`, `useAdminCatalog`) được tách thành Headless Hooks độc lập trong `src/hooks/`. Riêng luồng phiên khách (`ChatWidget`) sử dụng trực tiếp hai tầng dịch vụ đã tách (`chatApiClient.ts` + `stompClient.ts` + `httpClient.ts`) kết hợp hàm thuần `mergeWidgetMessages` để giữ gọn theo nguyên tắc tối giản, tránh tạo thêm lớp bọc trung gian dư thừa.

### 2.3. Vai trò từng file cốt lõi

| Tầng | File thực tế trong `frontend/src/` | Trách nhiệm chính |
| :--- | :--- | :--- |
| **Types** | `types/contracts.ts` | Khai báo toàn bộ DTO chuẩn Mục 8 (`ConversationState`, `IntentLabel`, `RestMessageDto`, `CatalogProductDto`, `StaffAuthSession`, `WsConnectionState`, `ApiErrorCode`, `ApiException`, `MAX_MESSAGE_LENGTH = 1000`). |
| **Services** | `services/httpClient.ts` | Wrapper dùng native `fetch`, gắn `Authorization: Guest <token>` hoặc `Authorization: Bearer <token>`, chuẩn hóa `{ code, message, requestId, details? }`, lọc trường nhạy cảm (`stack/trace/token/secret/password`), và `sanitizeSafeErrorForDisplay` ẩn ID với `404 NOT_FOUND`. |
| **Services** | `services/chatApiClient.ts` & `realChatApiClient.ts` | Chuyển đổi nóng `mock | real` cho `createGuestSession`, `sendMessage`, `getMessagesAfterSeq`, `requestHandoff`, `getProducts` (chuẩn hóa `price/stockQty` là `number | null`, không tự điền giá trị giả). |
| **Services** | `services/staffApiClient.ts` | Quản lý phiên đăng nhập Staff (`sessionStorage` riêng), gọi API hàng đợi, Claim, gửi tin Staff, trả về Bot, đóng hội thoại, và CRUD Sản phẩm/FAQ. |
| **Services** | `services/stompClient.ts` | Kết nối `/ws/chat` bằng `@stomp/stompjs@7.0.0`, truyền token qua STOMP `CONNECT` header (không gắn URL), tính backoff lũy thừa `computeReconnectBackoffMs` (`1s → 2s → 4s → ... → trần 15s`), parse payload an toàn và kích hoạt `onReconnected()` để chạy backfill `afterSeq`. |
| **Hooks** | `hooks/useCatalog.ts`, `useStaffQueue.ts`, `useAdminCatalog.ts` | Đóng gói toàn bộ state, loading, validation inline `400`, xử lý `401` tự đăng xuất, `409` tự reload hàng đợi giữ nguyên cảnh báo, và đồng bộ STOMP mà không chứa JSX. |
| **Components** | `ChatWidget.tsx`, `storefront/*`, `admin/*`, `qa/QaSimulatorDrawer.tsx` | Pure presentation + Accessibility (`role="log"`, `aria-live="polite"`, `Enter`/`Escape`, quản lý focus), khóa `data-testid`. |

---

## 3. Sơ đồ Luồng Xử lý Chính (`widget-web` & `admin-web`)

### 3.1. Luồng Khách hàng (`widget-web`): Gửi tin Idempotent, STOMP Real-time & Reconnect Backfill

```mermaid
sequenceDiagram
    actor Guest as Khách hàng
    participant UI as ChatWidget (widget-web)
    participant API as REST API (/api/v1/...)
    participant WS as STOMP (/ws/chat)

    Guest->>UI: Mở widget / Tải lại trang (F5)
    alt Chưa có phiên trong sessionStorage
        UI->>API: POST /api/v1/guest-sessions
        API-->>UI: 201 { sessionToken, conversationId, status: BOT_ACTIVE }
        UI->>UI: Lưu sessionStorage['ai_chat_guest_session_v1']
    else Đã có phiên hợp lệ
        UI->>API: GET /conversations/{id}/messages?afterSeq=0 (lặp hết hasMore)
        API-->>UI: 200 { messages[], nextSeq, hasMore }
        UI->>UI: mergeWidgetMessages (dedupe messageId, sort sequenceNo)
    end

    UI->>WS: STOMP CONNECT (Header: Authorization: Guest <token>)
    WS-->>UI: CONNECTED -> Subscribe /user/queue/chat

    Guest->>UI: Nhập nội dung & nhấn Enter / Gửi
    UI->>UI: Kiểm tra 1..1000 ký tự, sinh UUID clientMessageId
    UI->>UI: Render bubble tạm (status: pending)
    UI->>API: POST /conversations/{id}/messages { clientMessageId, content }
    alt Thành công 201 / Replay 200
        API-->>UI: { messageId, sequenceNo, senderType: CUSTOMER }
        UI->>UI: Thay bubble tạm -> acked (cập nhật lastSeenSeq)
    else Lỗi 429 / Mạng / 503
        API-->>UI: Lỗi chuẩn Error Contract
        UI->>UI: Đánh dấu failed + nút "Thử lại" (giữ nguyên clientMessageId)<br/>Nếu 503 ML_UNAVAILABLE: giữ tin khách + nút "Chuyển nhân viên"
    end

    WS-->>UI: MESSAGE_CREATED (BOT / STAFF / SYSTEM)
    UI->>UI: Lọc đúng conversationId (TC-RT-03) + mergeWidgetMessages

    Note over UI,WS: Khi rớt WebSocket (WS_DISCONNECTED)
    WS--xUI: Mất kết nối -> Hiện banner WS_DISCONNECTED
    Note right of UI: Khách vẫn gửi REST bình thường
    UI->>WS: Tự reconnect theo exponential backoff (1s..15s)
    WS-->>UI: Reconnected -> Kích hoạt onReconnected()
    loop Cho đến khi hasMore = false
        UI->>API: GET /conversations/{id}/messages?afterSeq={lastSeenSeq}
        API-->>UI: 200 { messages[], nextSeq, hasMore }
    end
    UI->>UI: Khử trùng messageId, sắp xếp tăng dần sequenceNo
```

### 3.2. Luồng Nhân viên & Quản trị (`admin-web`): RBAC, Claim Atomic `409` & Vòng đời Hội thoại

```mermaid
flowchart TD
    START["Mở Admin Console"] --> AUTH{"Có StaffAuthSession<br/>hợp lệ?"}
    AUTH -- "Chưa / 401 SESSION_EXPIRED" --> LOGIN["AdminLogin.tsx<br/>POST /api/v1/auth/login"]
    LOGIN --> STORE["Lưu sessionStorage['ai_chat_staff_session_v1']<br/>Kết nối STOMP (Bearer token)"]
    AUTH -- "Có" --> ROLE{"Kiểm tra user.role"}
    STORE --> ROLE

    ROLE -- "STAFF" --> QUEUE_ONLY["Chỉ mở tab Hàng đợi & Chat<br/>(Ẩn tab CRUD + chặn 403 nếu gọi trực tiếp)"]
    ROLE -- "ADMIN" --> FULL_TABS["Mở đủ 3 tab:<br/>Hàng đợi & Chat | Sản phẩm | FAQ"]

    QUEUE_ONLY & FULL_TABS --> QUEUE["useStaffQueue: GET /api/v1/staff/queue"]
    QUEUE --> CLAIM["Nhân viên bấm 'Nhận xử lý (Claim)'<br/>POST /staff/conversations/{id}/claim"]

    CLAIM -- "200 OK (Thắng lock)" --> ACTIVE["Trạng thái AGENT_ACTIVE<br/>(Bot dừng auto-reply — BR-05)"]
    CLAIM -- "409 CONFLICT (Người khác đã nhận)" --> RELOAD["Hiện banner [CONFLICT]<br/>Tự reloadQueue(preserveFeedback: true)"]

    ACTIVE --> REPLY["Gửi tin nhắn Staff (validate 1..1000)<br/>POST /staff/conversations/{id}/messages"]
    ACTIVE --> RET["Trả về Bot (POST .../return-to-bot)<br/>-> BOT_ACTIVE"]
    ACTIVE --> CLOSE["Đóng hội thoại (POST .../close)<br/>-> CLOSED (khóa gửi/claim/return)"]

    FULL_TABS --> CRUD["useAdminCatalog: ProductManager / FaqManager<br/>Validate inline 400 (giá <= 0, tồn < 0, SKU rỗng)<br/>POST / PATCH /api/v1/admin/products & faqs"]
```

---

## 4. Bảng Ánh xạ Use Case (`UC-01`, `UC-02`, `UC-05`, `UC-06`) sang Màn hình Thực tế

*(Đối chiếu Mục 5 `Đặc tả Bài Toán.pdf` — Lưu ý: `UC-03` và `UC-04` là luồng nội bộ hệ thống nằm trong `UC-02`, Frontend hiển thị kết quả cuối cùng của `UC-03/04` dưới dạng thẻ sản phẩm, thẻ FAQ, nút `CLARIFY` hoặc trạng thái `WAITING_AGENT`.)*

| Use Case & Yêu cầu (FR) | Tác nhân | Màn hình / Component thực tế | API / STOMP tương ứng | Điểm neo UI (`data-testid`) & Hành vi ngoại lệ đã xử lý | Minh chứng ảnh chụp |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **UC-01. Khởi tạo phiên chat** (`FR-01`) | Khách (Guest) | `ChatWidget.tsx` (chế độ `Cửa hàng + Chat` / `Chỉ Chat Widget`) | `POST /api/v1/guest-sessions` | Tự tạo `sessionToken` + `conversationId` trạng thái `BOT_ACTIVE`, lưu tại `sessionStorage['ai_chat_guest_session_v1']` (tuyệt đối không đưa token lên URL). Khi `401 SESSION_EXPIRED`: xóa phiên, khóa composer, hiện nút **"Bắt đầu phiên mới"** không ghép lịch sử cũ (`Q-02`). | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Hình 4.1 — SC_DEMO_01.png]` |
| **UC-02. Gửi & đồng bộ tin nhắn real-time** (`FR-02`, `FR-03`, `FR-04`, `FR-07`, `FR-08`, `FR-09`, `FR-17`, `FR-19`) | Khách (Guest) | `ProductCatalog.tsx`, `ProductCard.tsx`, `ChatWidget.tsx` | `GET /api/v1/products`<br>`POST /api/v1/conversations/{id}/messages`<br>`GET /api/v1/conversations/{id}/messages?afterSeq=N`<br>STOMP `/ws/chat` (`/user/queue/chat`) | `catalog-grid`, `product-card-{sku}`, `ask-bot-{sku}`, `chat-messages-log`, `chat-message`, `char-counter`, `input-validation-error`, `bot-suggested-products`, `bot-faq-answer`, `bot-quick-replies`, `bot-safe-fallback`, `ml-unavailable-fallback`, `ws-disconnected-banner`. Xử lý đủ luồng `A1`–`A6`: chặn rỗng/`>1000` (`400`), Retry/Replay cùng `clientMessageId` (`200`), khác nội dung (`409`), mất WS vẫn gửi REST + backfill `afterSeq`, lọc STOMP sai hội thoại (`TC-RT-03`), `503` không mất tin. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Hình 4.2a/b/c — SC_DEMO_02.png, SC_DEMO_03.png, SC_DEMO_09.png, SC_DEMO_10.png]` |
| **UC-05. Nhân viên tiếp quản** (`FR-10`, `FR-11`, `FR-12`, `FR-13`) | Khách & Nhân viên CSKH (`STAFF` / `ADMIN`) | `ChatWidget.tsx` (yêu cầu nhân viên) + `admin/AdminLogin.tsx` & `admin/AdminDashboard.tsx` (Tab Hàng đợi & Chat) | `POST /api/v1/conversations/{id}/handoff`<br>`POST /api/v1/auth/login`<br>`GET /api/v1/staff/queue`<br>`POST /api/v1/staff/conversations/{id}/claim`<br>`POST /api/v1/staff/conversations/{id}/messages`<br>`POST .../return-to-bot`, `POST .../close`<br>STOMP `/user/queue/staff` | `admin-login-form`, `staff-queue-list`, `queue-item-{id}`, `btn-claim-conversation`, `staff-reply-input`, `staff-reply-submit`, `btn-return-to-bot`, `btn-close-conversation`, `admin-error-banner`. Xử lý đủ `H1`–`H5`: 2 nhân viên Claim đồng thời → 1 thành công (`AGENT_ACTIVE`), người kia nhận `409 CONFLICT` + tự reload hàng đợi; Staff B chưa được giao gửi tin → `403 FORBIDDEN`; hội thoại `CLOSED` khóa thao tác; hiển thị trung thực khi chờ ở `WAITING_AGENT`. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Hình 4.3a/b — SC_DEMO_04.png, SC_DEMO_05.png, SC_DEMO_06.png, SC_DEMO_07.png]` |
| **UC-06. Quản lý tri thức cửa hàng** (`FR-14`, `FR-15`) | Quản trị (`ADMIN`) | `admin/AdminDashboard.tsx` + `admin/ProductManager.tsx` + `admin/FaqManager.tsx` | `GET /api/v1/products`<br>`POST/PATCH /api/v1/admin/products`<br>`GET/POST/PATCH /api/v1/admin/faqs` | `admin-tab-products`, `admin-tab-faqs`, `staff-rbac-notice`, `product-manager`, `product-manager-forbidden`, `product-form-error`, `faq-manager`, `faq-manager-forbidden`. `STAFF` bị ẩn tab và chặn `403 FORBIDDEN` nếu truy cập trực tiếp; `ADMIN` có validate inline `400` (SKU/tên rỗng, giá `<= 0`, tồn kho `< 0`), bật/tắt `isActive` phản ánh ngay lên Storefront và phạm vi trả lời của Bot. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Hình 4.4a/b — SC_DEMO_08.png, SC_DEMO_11.png]` |

---

## 5. Xử lý 8 Mã lỗi Mục 8.4, Accessibility & An toàn Giao diện

### 5.1. Ma trận xử lý đầy đủ 8 Mã lỗi Mục 8.4 trên cả `widget-web` và `admin-web`

| Mã lỗi Mục 8.4 | Cơ chế xử lý trên `ChatWidget` (`widget-web`) | Cơ chế xử lý trên `AdminDashboard` (`admin-web`) |
| :--- | :--- | :--- |
| **`400 VALIDATION_ERROR`** | Chặn tin rỗng / vượt `1000` ký tự ngay tại client, hiện lỗi inline `input-validation-error` + bộ đếm `char-counter`, không gửi API; nếu BE trả `400` thì xóa bubble tạm và báo cạnh ô nhập. | Validate inline `staff-reply-error` (tin Staff rỗng/`> 1000`), `product-form-error` (SKU/tên rỗng, giá `<= 0`, tồn `< 0` — `TC-ADM-01`), và hiển thị lỗi `400` từ BE trong `admin-error-banner`. |
| **`401 SESSION_EXPIRED`** | Xóa `sessionStorage['ai_chat_guest_session_v1']`, khóa ô nhập, không chuyển lịch sử cũ sang phiên mới, hiện nút **"Bắt đầu phiên mới"**. | Kích hoạt `onSessionExpired` từ `useStaffQueue` / `useAdminCatalog`: xóa `sessionStorage['ai_chat_staff_session_v1']`, đăng xuất sạch về `<AdminLogin>` kèm cảnh báo `[SESSION_EXPIRED]`. |
| **`403 FORBIDDEN`** | Xóa bubble tạm, không hiển thị dữ liệu trái quyền, hiện `[FORBIDDEN]` trên banner `role="alert"`. | Ẩn tab Sản phẩm/FAQ với `STAFF` + hiện `staff-rbac-notice`; chặn `403` trong `ProductManager`/`FaqManager` và khi Staff B gửi vào hội thoại Staff A (`TC-ACL-03`). |
| **`404 NOT_FOUND`** | Đi qua `sanitizeSafeErrorForDisplay` trong `httpClient.ts`: **tuyệt đối không lộ ID hội thoại/tài nguyên**, xóa danh sách tin khi lỗi bootstrap, hiện nút **"Bắt đầu phiên mới"**. | Đi qua `sanitizeSafeErrorForDisplay`: hiển thị thông báo chung an toàn trong `admin-error-banner`, không tiết lộ sự tồn tại của ID. |
| **`409 CONFLICT`** | Đánh dấu bubble `failed`, hiển thị `[CONFLICT]` và tự gọi `syncIncrementalBackfill` để đồng bộ lại trạng thái (`CLOSED` hoặc idempotency khác payload `TC-IDEM-02`). | Hiển thị `[CONFLICT]` trong `admin-error-banner` và tự gọi `reloadQueue({ preserveFeedback: true })` để cập nhật nhân viên thắng cuộc (`TC-HO-04`). |
| **`429 RATE_LIMITED`** | Đánh dấu bubble `failed` + hiện nút **"Thử lại"** giữ nguyên `clientMessageId`, nhắc khách chờ giây lát. | Hiển thị `[RATE_LIMITED]` trong `admin-error-banner`, nhắc chờ trước khi thao tác lại. |
| **`503 ML_UNAVAILABLE`** | **Giữ nguyên tin nhắn khách** (không mất tin, không treo trạng thái đang tải), hiển thị `ml-unavailable-fallback` kèm nút **"Chuyển nhân viên hỗ trợ"** (`btn-fallback-handoff`) và **"Thử lại"**. | Tắt trạng thái loading (không treo màn hình), hiển thị `[ML_UNAVAILABLE]` kèm nút **"Làm mới"**. |
| **`WS_DISCONNECTED`** | Hiện `ws-status-badge` + `ws-disconnected-banner`, vẫn cho gửi REST bình thường, tự reconnect theo backoff và backfill vòng lặp `afterSeq`. | Hiện `staff-ws-badge` + `staff-ws-disconnected-banner`, tự tải lại hàng đợi khi STOMP kết nối lại. |

### 5.2. Accessibility (A11y) cơ bản & Rà soát Bảo mật Frontend

- **Accessibility (Mục 13/W5 & `NFR-09`):**
  - Vùng tin nhắn `ChatWidget` dùng `role="log" aria-live="polite" aria-relevant="additions text"`; các banner lỗi/trạng thái dùng `role="alert"` / `role="status"` kèm `aria-live="polite"`.
  - Hỗ trợ điều khiển bàn phím: `Enter` gửi tin nhắn; `Escape` đóng `QaSimulatorDrawer` hoặc thu gọn `ChatWidget` và **trả focus** về nút kích hoạt; mọi nút icon có `aria-label`, icon trang trí có `aria-hidden="true"`.
- **An toàn giao diện (`NFR-05`, `NFR-08`, Mục 8.3/8.5):**
  - Chống XSS: render 100% qua React text node, 0 lần dùng `dangerouslySetInnerHTML`, `innerHTML`, `eval(`.
  - Bảo vệ Token: truyền token hoàn toàn qua Header (`Authorization: Guest/Bearer` cho REST & STOMP `CONNECT`), 0 xuất hiện trên URL query string hay `console.log`.
  - Lọc payload lỗi: `httpClient.ts` loại bỏ các trường chứa `stack|trace|token|secret|password|authorization` trước khi đưa lên UI.
  - **Kết quả chạy lệnh quét bảo mật tĩnh thực tế:** `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Dán output thật của lệnh PowerShell quét XSS / UrlToken / ConsoleLog từ Bước 10]`

---

## 6. Kết quả Kiểm thử Giao diện (UI / Component Tests) & Phối hợp E2E

### 6.1. Bộ kiểm thử tự động Vitest + React Testing Library (6 test files / 39 test cases)

- **Môi trường chạy kiểm thử:** `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Hệ điều hành, phiên bản Node.js (node -v), npm (npm -v), CPU/RAM máy chạy]`
- **Lệnh thực thi:** `npx tsc --noEmit`, `npm test`, `npm run build` tại `frontend/`

| STT | File kiểm thử (`frontend/src/...`) | Số test cases | Mã TC đặc tả phủ (Mục 11.1 & 11.5) | Nội dung kiểm chứng chính | Kết quả thực tế |
| :---: | :--- | :---: | :--- | :--- | :--- |
| 1 | `components/ChatWidget.test.tsx` | 10 | `TC-01`, `TC-02`, `TC-VAL-01`, `TC-RT-02`, `TC-PROD-01`, `TC-FAQ-01`, `TC-ML-ERR-01` | Pending → Acked, Retry 429 giữ `clientMessageId`, F5 backfill `hasMore`, inline `400`, `401` xóa session, `mergeWidgetMessages`, thẻ SP thiếu giá/tồn kho, FAQ/CLARIFY quick-reply, `503` fallback, `pendingPrompt` từ Storefront. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| 2 | `components/storefront/ProductCatalog.test.tsx` | 5 | `FR-07`, `UC-02` | Render đủ 24 SP (`SP001`–`SP024`) với `product-card-{sku}`, lọc danh mục & tìm kiếm SKU, bấm "Hỏi Bot về sản phẩm này" bắn câu hỏi vào `ChatWidget`, xử lý lỗi `getProducts` + nút Thử lại. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| 3 | `__tests__/chatSendAndRetry.test.tsx` | 6 | `TC-VAL-01`, `TC-RT-01`, `TC-IDEM-01`, `TC-IDEM-02`, `TC-RT-04` | BVA độ dài `0/1/1000/1001`, 2 tin liên tiếp tăng `sequenceNo`, Retry/Replay cùng key không tạo trùng, khác payload báo `409` giữ bản gốc, luồng Storefront → Bot, A11y `role="log"` + phím `Enter`. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| 4 | `__tests__/reconnectBackfill.test.tsx` | 5 | `TC-RT-02`, `TC-RT-03`, `TC-RT-05` | Exponential backoff + trần `maxMs`, parse STOMP payload an toàn, mất WS → nối lại chạy `afterSeq` hết `hasMore` + dedupe/sort, gửi REST lúc offline không trùng khi backfill, lọc STOMP đúng hội thoại. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| 5 | `__tests__/errorHandling.test.tsx` | 6 | `TC-ACL-01`, `TC-ACL-02`, `TC-ML-ERR-01` + đủ 8 mã lỗi Mục 8.4 | `404`/`403` không lộ ID & không hiển thị dữ liệu trái quyền, `400` server, `503` không mất tin, `429`/`409`/`WS_DISCONNECTED`, `QaSimulatorDrawer` phím `Escape` + trả focus, thu gọn `ChatWidget` bằng `Escape`. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| 6 | `__tests__/staffQueueAndRbac.test.tsx` | 7 | `TC-HO-01..05`, `TC-ACL-03`, `TC-ADM-01..02` | RBAC `STAFF` ẩn tab & bị `403`, Staff B gửi vào hội thoại Staff A bị `403`, Claim `409` tự reload hàng đợi, Claim → Reply → Return-to-bot → `CLOSED`, Race guard `TC-HO-05`, `ADMIN` bị chặn `400` giá âm & tạo SP hợp lệ, tắt FAQ ngừng auto-reply, Admin `401` tự đăng xuất + `WS_DISCONNECTED`. | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: PASS/FAIL + thời gian ms]` |
| **Tổng** | **6 test files** | **39** | **Phủ toàn bộ nhóm TC Frontend & RBAC** | — | `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Tổng số passed/failed, tổng thời gian chạy & ảnh chụp terminal]` |

- **Minh chứng Terminal (`npx tsc --noEmit`, `npm test`, `npm run build`):**
  - `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Ảnh chụp SC_DEMO_12.png — kết quả chạy sạch tsc, vitest (6 files / 39 tests) và dung lượng bundle dist/ sau vite build]`

### 6.2. Tóm tắt Kiểm thử E2E 4 Cửa sổ & NFR-10 (Phối hợp TV2 & TV4)

Chi tiết 12 kịch bản E2E (2 cửa sổ Khách + 2 cửa sổ Nhân viên) được theo dõi tại `docs/W5_TV3_E2E_And_Security_Checklist.md`. Kết quả tổng hợp sau khi chạy tích hợp thật (`VITE_API_MODE=real`) với Backend Spring Boot (TV2) và ML FastAPI (TV1):

- **Số kịch bản E2E đạt / tổng số:** `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: VD: X/12 PASS, Y NOT RUN/BLOCKED — đối chiếu RTM của TV4]`
- **Kiểm chứng tái lập máy mới (`NFR-10`):** `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ: Ghi ngày chạy thử clone sạch theo README.md trên máy/thư mục thứ hai, kết quả boot & test]`
- **Lưu ý tích hợp với phần Báo cáo của TV1 & TV4:** Kết quả đánh giá mô hình AI (Macro-F1, Confusion Matrix, đối chiếu baseline trên test set độc lập — Bước B6) do TV1 (Bảo) & TV4 (Dương) báo cáo ở chương Thực nghiệm AI; phần Frontend không lặp lại hay tự ước lượng số liệu AI.

---

## 7. Hạn chế Hiện tại & Hướng Phát triển (Phần Frontend)

1. **Phạm vi dữ liệu & vận hành MVP:** Giao diện hiện phục vụ mô hình 1 cửa hàng demo (24 sản phẩm giả lập, 2 vai trò `STAFF` / `ADMIN`), chưa hỗ trợ đa cửa hàng, giỏ hàng/thanh toán hay tra cứu vận đơn thật (đúng giới hạn Mục 1.4 `Đặc tả Bài Toán.pdf`).
2. **Kiến trúc trạng thái client:** `ChatWidget.tsx` hiện vẫn giữ trực tiếp state phiên khách (chỉ tách tầng `services/` và hàm thuần `mergeWidgetMessages`); khi mở rộng sang đính kèm ảnh, đa cuộc hội thoại song song hoặc thông báo đẩy nền, nên tách tiếp thành headless hook `useChatSession.ts` và thêm cơ chế lưu cache bền vững (IndexedDB) có mã hóa/hết hạn rõ ràng.
3. **Kiểm thử trình duyệt thật tự động:** Bộ 39 test hiện chạy nhanh trên `jsdom` (Vitest + React Testing Library); phần E2E 4 cửa sổ đang chạy thủ công theo checklist. Hướng phát triển tiếp theo là tự động hóa 12 kịch bản E2E bằng Playwright/Cypress trong CI cùng Backend/ML chạy bằng Docker Compose.
4. **Hỗ trợ đa phương tiện & i18n:** Hiện chỉ hỗ trợ chat văn bản tiếng Việt thuần (`<= 1000` ký tự) theo phạm vi đồ án; chưa hỗ trợ gửi ảnh sản phẩm lỗi, âm thanh hoặc chuyển đổi đa ngôn ngữ.
