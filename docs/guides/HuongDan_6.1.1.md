# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 6 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 6 (26/11–02/12/2026) — CHỈ NGHIỆM THU, ĐÓNG GÓI, BÁO CÁO, DEMO** của **TV3 (Lê Trí Anh — Frontend Lead)** theo `TaiLieu/Đặc tả Bài Toán.pdf` v2.0 (Mục 13/W6, Mục 13.3, Mục 15, Mục 15.1 trình tự B1–B6, Mục 17, Phụ lục A), `TaiLieu/AI_Midterm_Project.pdf` (Mục I.1.2 & Mục II) và toàn bộ tiến độ W1–W5 (`HuongDan 1.1.1.md` → `HuongDan 5.1.1.md`).
- **Triết lý thiết kế (Ponytail + Gate W6 — Đóng băng Mã nguồn 100%):**
  1. **TUYỆT ĐỐI KHÔNG thêm tính năng code mới, KHÔNG sửa bất kỳ file nào trong `frontend/`.** Mọi thay đổi ở Tuần 6 chỉ nằm ở tài liệu báo cáo (`reports/`), kịch bản demo (`demo/`), hướng dẫn chạy sạch (`README.md`) và hồ sơ nhật ký AI (`AI_Usage_Log/`).
  2. **Không bịa số liệu, không gán `PASS` ảo:** Mọi chỗ cần ảnh chụp màn hình thật, thời gian chạy test thật, kết quả E2E/NFR thật đều đánh dấu rõ **`[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]`** (hoặc giữ trạng thái `NOT RUN` cho đến khi TV3 chạy và lưu minh chứng).
  3. **Trung thực 100% với mã nguồn W1–W5:** Mọi tên file, Hook, Service, Component, `data-testid`, biến `.env`, 6 test files / 39 test cases và 24 SKU (`SP001`–`SP024`) đều đối chiếu chính xác trạng thái sau `HuongDan 5.1.1.md` (không viện dẫn file hoặc tính năng không có trong repo).
  4. **Đóng gói sẵn sàng bàn giao:** Xuất đủ 4 tài liệu bàn giao + Nhật ký AI Tuần 6 + bộ lệnh PowerShell nghiệm thu cuối kỳ (xác minh `frontend/` bất biến, chạy lại `tsc`/`vitest`/`vite build`, quét bảo mật XSS/token, kiểm tra 11 cột `AI_Usage_Log` W1–W6).

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. **Điều kiện tiên quyết:** Repo đã chạy hoàn tất tuần tự `HuongDan 1.1.1.md` → `HuongDan 5.1.1.md` (`npx tsc --noEmit` = 0 lỗi, `npm test` = 6 files / 39 tests pass, `npm run build` pass, rà soát bảo mật tĩnh = `XSS=0 | UrlToken=0 | ConsoleLog=0`).
2. **Quy tắc đóng băng mã nguồn Tuần 6 (Mục 13.3):** **CẤM sửa đổi, thêm mới hoặc xóa bất kỳ file nào bên trong thư mục `frontend/`.** Nếu phát hiện lỗi P0 làm gãy `tsc` / `npm test` / `npm run build` ở Bước 1, dừng lại và báo cáo blocker thay vì tự thêm tính năng.
3. Thực hiện tuần tự từ **Bước 1** đến **Bước 12** tại **PHẦN E**.
4. **Chế độ xuất nguyên trạng 100%:** Toàn bộ 4 file `[NEW]` ở **PHẦN C** và 1 file `[MODIFY]` ở **PHẦN D** được viết đầy đủ 100%. Ghi đúng nội dung, giữ nguyên mọi thẻ `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]` và `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & SCOPE)

### A.1. Cây thư mục tác động (Tổng cộng 5 files: 4 `[NEW]`, 1 `[MODIFY]` — `frontend/` = 0 file)

```text
ai-team4-project/
├── README.md                                            [MODIFY] Hoàn thiện hướng dẫn chạy sạch máy mới (NFR-10), .env mock vs real, npm test/build, danh mục W1–W6
├── reports/
│   └── W6_TV3_GiaoDien_Va_UseCase.md                    [NEW]    Dàn ý & bản thảo kỹ thuật phần báo cáo cuối kỳ của TV3 (Kiến trúc, Luồng, UC-01/02/05/06, 8 lỗi, 39 tests)
├── demo/
│   └── DEMO_SCRIPT_TV3.md                               [NEW]    Kịch bản quay video demo & danh sách 12 ảnh chụp màn hình bám sát trình tự B1–B6 (Mục 15.1)
└── AI_Usage_Log/
    ├── W6_TV3_Checklist_Nop.md                          [NEW]    Checklist rà soát đủ 11 cột AI_Usage_Log W1–W6 + Delivery Gate Mục 17 trước khi gửi TV4 (Lê Bá Tùng Dương)
    └── W6_TV3_LeTriAnh_Log.md                           [NEW]    Nhật ký sử dụng AI Tuần 6 chuẩn 11 cột (để đủ chuỗi W1–W6 liên tục)
```

**Thư mục & file ĐÓNG BĂNG TUYỆT ĐỐI (READ-ONLY trong Tuần 6):**
- Toàn bộ `frontend/` (`package.json`, `tsconfig.json`, `vite.config.ts`, `.env.example`, `index.html`, toàn bộ `frontend/src/**`).
- Toàn bộ tài liệu gốc và tuần trước: `TaiLieu/**`, `docs/HuongDan_MASTER_Plan.md`, `docs/W1_TV3_Wireframe_Va_Scenarios.md`, `docs/W5_TV3_E2E_And_Security_Checklist.md`, `AI_Usage_Log/TEMPLATE.md`, `AI_Usage_Log/W1..W5_TV3_LeTriAnh_Log.md`.

### A.2. Điều kiện môi trường & Xác minh bản Release Candidate từ Tuần 5

Không cài đặt thêm bất kỳ thư viện nào ở Tuần 6. Chỉ xác minh lại bản Release Candidate đang ở trạng thái xanh sạch:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npx tsc --noEmit
npm test
npm run build
```

### A.3. Bảng truy vết Bàn giao Tuần 6 của TV3 (Đối chiếu Mục 13/W6, Mục 15 & Mục 17)

| Hạng mục Mục 13 (W6) / Mục 15 | File bàn giao của TV3 | Phối hợp với thành viên khác | Tiêu chí nghiệm thu |
| :--- | :--- | :--- | :--- |
| **Phần giao diện / Use Case của Báo cáo cuối kỳ** (`reports/`) | `reports/W6_TV3_GiaoDien_Va_UseCase.md` | TV1 (Thuật toán/ML), TV2 (Kiến trúc/DB/API), TV4 (QA/RTM) ghép thành Sản phẩm 2 | Đủ kiến trúc tách Hooks/Services, sơ đồ luồng `widget-web` & `admin-web`, ánh xạ UC-01/02/05/06, 8 mã lỗi Mục 8.4, 39 UI tests; không bịa số |
| **Kịch bản video demo & ảnh chụp màn hình** (`demo/`) | `demo/DEMO_SCRIPT_TV3.md` + `demo/screenshots/` *(TV3 chụp thật)* | TV2 (Backend/DB local), TV1 (ML FastAPI & metrics B6) | Bám sát 100% trình tự B1–B6 Mục 15.1, có danh mục 12 ảnh chụp gắn 1-1 với báo cáo |
| **Hướng dẫn cài đặt & chạy sạch trên máy mới** (`NFR-10`, Mục 17 `DELIVERY`) | `README.md` | TV2/TV1 bổ sung lệnh khởi chạy Backend/ML nếu cần ghép chung | Người chưa từng mở repo chạy được `mock` hoặc `real`, `npm test`, `npm run build` từ con số 0 |
| **Nhật ký sử dụng AI W1–W6 & Checklist nộp** (`AI_Usage_Log/`, Phụ lục A) | `AI_Usage_Log/W6_TV3_Checklist_Nop.md` & `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md` | Gửi **TV4 (Lê Bá Tùng Dương)** tổng hợp toàn nhóm | Đủ 6 file `W1..W6`, đủ 11 cột, 0 placeholder chưa điền khi chốt nộp, không bịa nhật ký |

---

## PHẦN B: MA TRẬN PHỦ YÊU CẦU & QUY TẮC KIỂM CHỨNG TUẦN 6

### B.1. Kiểm tra chéo 4 Đầu việc Cốt lõi của `HuongDan 6.1.1.md`

| Đầu việc | Yêu cầu bắt buộc | Cơ chế bảo đảm trung thực |
| :--- | :--- | :--- |
| **1. `reports/W6_TV3_GiaoDien_Va_UseCase.md`** | Kiến trúc Frontend tách Hooks/Services, sơ đồ luồng `widget-web` & `admin-web`, bảng ánh xạ `UC-01/02/05/06`, ma trận 8 mã lỗi Mục 8.4, bảng 6 file / 39 UI tests | Chỉ mô tả đúng các file/hook/service thật tồn tại sau W5 (`useCatalog`, `useStaffQueue`, `useAdminCatalog`, `httpClient`, `chatApiClient`, `realChatApiClient`, `mockBackendService`, `staffApiClient`, `stompClient`, `ChatWidget`, `AdminDashboard`, `ProductCatalog`, `QaSimulatorDrawer`). Chỗ cần ảnh/số chạy thật đều ghi `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]`. |
| **2. `demo/DEMO_SCRIPT_TV3.md`** | Bám sát trình tự **B1 → B6** của Mục 15.1 (`Đặc tả Bài Toán.pdf` trang 48–49) | B1 (Clone & đọc `README.md`) → B2 (DB/Flyway/seed 24 SP & FAQ) → B3 (FastAPI `/health`, `/predict`) → B4 (Spring Boot `:8080` + Frontend `:5173`) → B5 (Hỏi SP, thiếu dữ liệu/hết hàng, Handoff, 2 nhân viên Claim `409`, rớt WS + backfill `afterSeq`) → B6 (Báo cáo metrics test set độc lập đối chiếu baseline). |
| **3. `README.md`** | Chạy sạch máy mới (`NFR-10`), cấu hình `.env` (`mock` vs `real`), lệnh `npm test` & `npm run build` | Ghi đủ yêu cầu phiên bản, lệnh cài sạch (`npm ci` / `npm install`), giải thích từng biến trong `frontend/.env.example`, bảng so sánh `mock` vs `real`, tài khoản demo `mock`, lệnh `tsc`/`test`/`build`/`preview` và lệnh quét bảo mật tĩnh. |
| **4. `AI_Usage_Log/W6_TV3_Checklist_Nop.md`** | Tự rà đủ **11 cột** của W1–W6 trước khi gửi TV4 (Lê Bá Tùng Dương) | Đối chiếu đúng 11 cột của `AI_Midterm_Project.pdf` (Mục II.2) + Phụ lục A `Đặc tả Bài Toán.pdf` + `AI_Usage_Log/TEMPLATE.md`; có script PowerShell kiểm tra file, cột và phát hiện ô `[CẦN TV3 ...]` còn trống. |

### B.2. Bản đồ Phụ thuộc Thực thi (Dependency Graph)

```text
[Bước 1: Xác minh nền W5 & khóa băng frontend/]
        │
        ├──► [Bước 2: Tạo reports/W6_TV3_GiaoDien_Va_UseCase.md]
        ├──► [Bước 3: Tạo demo/DEMO_SCRIPT_TV3.md]
        ├──► [Bước 4: Cập nhật README.md (NFR-10)]
        └──► [Bước 5: Tạo AI_Usage_Log/W6_TV3_Checklist_Nop.md]
                      │
                      ▼
        [Bước 6–7: Checkpoint 1 — Kiểm tra tồn tại file, cấu trúc mục & ảnh/placeholder]
                      │
                      ▼
        [Bước 8–10: Checkpoint 2 — Xác minh frontend/ bất biến + Re-run tsc/test/build + Quét XSS/token]
                      │
                      ▼
        [Bước 11–12: Tạo AI_Usage_Log/W6_TV3_LeTriAnh_Log.md & Rà soát tự động W1–W6]
```

---

## PHẦN C: NỘI DUNG ĐẦY ĐỦ 100% CHO CÁC FILE MỚI (`[NEW]`)

### C.1. Dàn ý & Bản thảo Kỹ thuật Báo cáo Cuối kỳ TV3 (`reports/W6_TV3_GiaoDien_Va_UseCase.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo thư mục `reports/` (nếu chưa có) và tạo file `reports/W6_TV3_GiaoDien_Va_UseCase.md` bằng nguyên trạng 100% khối nội dung dưới đây. Tuyệt đối không xóa hoặc tự điền các thẻ `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]`.**

````markdown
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
````

---

### C.2. Kịch bản Quay Video Demo & Danh sách Ảnh chụp Màn hình (`demo/DEMO_SCRIPT_TV3.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo thư mục `demo/` (nếu chưa có) và tạo file `demo/DEMO_SCRIPT_TV3.md` bằng nguyên trạng 100% khối nội dung dưới đây.**

````markdown
# KỊCH BẢN QUAY VIDEO DEMO & DANH SÁCH ẢNH CHỤP MÀN HÌNH — TV3 (LÊ TRÍ ANH)

- **Căn cứ bắt buộc:** Trình tự **B1–B6** tại **Mục 15.1 (`TaiLieu/Đặc tả Bài Toán.pdf` trang 48–49)** và danh mục bàn giao **Mục 15 (`demo/`)**.
- **Thời lượng video mục tiêu:** **6 – 8 phút** (độ phân giải tối thiểu 1080p, 30fps, chữ terminal & trình duyệt phóng to dễ đọc).
- **Thành phần phối hợp:**
  - **TV3 (Lê Trí Anh):** Trực tiếp thao tác Frontend, dựng kịch bản trình diễn B4–B5, thu hình toàn bộ phiên demo và cắt 12 ảnh chụp minh chứng.
  - **TV2 (Dũng):** Chuẩn bị DB PostgreSQL, Flyway migration, seed dữ liệu (B2) và chạy Spring Boot Backend `:8080` (B4).
  - **TV1 (Bảo) & TV4 (Dương):** Chuẩn bị FastAPI ML Service `:8000` (B3) và báo cáo metrics thực nghiệm AI trên test set độc lập (B6).

---

## 1. Chuẩn bị Trước khi Bấm Quay (Pre-Flight Checklist)

1. **Chế độ chạy demo chính thức:** Chạy hệ thống đầy đủ với `VITE_API_MODE=real` (kết nối PostgreSQL + FastAPI `:8000` + Spring Boot `:8080` + Frontend `:5173`).
   - *Phương án diễn tập độc lập trước khi ghép nhóm:* TV3 có thể diễn tập toàn bộ luồng giao diện B5 trước bằng `VITE_API_MODE=mock` (chú thích rõ trong video nếu dùng mock; bản nộp cuối ưu tiên quay ở `real` khi đủ 3 service của nhóm).
2. **Đóng sạch QA Tools mặc định:** Đảm bảo `QaSimulatorDrawer` đang **đóng** khi bắt đầu B5 để giao diện gọn đẹp; chỉ mở nút **QA Tools** ở phân cảnh cần giả lập lỗi (nếu demo bằng `mock`).
3. **Chuẩn bị sẵn 3 cửa sổ trình duyệt độc lập** (dùng hồ sơ/cửa sổ Ẩn danh tách riêng để **tách hoàn toàn `sessionStorage`**):
   - **Cửa sổ 1 — Khách hàng (`G1`):** `http://127.0.0.1:5173` → chế độ **`Cửa hàng + Chat`**.
   - **Cửa sổ 2 — Nhân viên 1 (`S1`):** `http://127.0.0.1:5173` → chế độ **`Chỉ Admin Console`** → sẵn sàng đăng nhập `STAFF_01` (`khoa.staff@team4shop.vn`, vai trò `STAFF`).
   - **Cửa sổ 3 — Nhân viên 2 / Quản trị (`S2`):** `http://127.0.0.1:5173` → chế độ **`Chỉ Admin Console`** → sẵn sàng đăng nhập `ADMIN_01` (`trianh.admin@team4shop.vn`, vai trò `ADMIN`).
4. **Quy tắc an toàn & liêm chính khi quay:**
   - Không mở tab chứa mật khẩu thật, API key cá nhân hay dữ liệu người dùng thật.
   - Không cắt ghép che lỗi; nếu có bước nào chưa chạy trên `real`, nêu rõ trạng thái thực tế.

---

## 2. Kịch bản Quay Chi tiết Bám sát Trình tự B1–B6 (Mục 15.1)

### Phân cảnh B1 — Khởi chạy sạch từ Repository & Đọc `README.md` (~45 giây)

- **Mục tiêu Mục 15.1:** Chứng minh tính tái lập trên máy mới (`NFR-10`).
- **Thao tác trên màn hình:**
  1. Mở cửa sổ PowerShell sạch, kiểm tra công cụ môi trường (`git --version`, `java -version`, `node -v`, `npm -v`, `python --version`).
  2. Mở nhanh file `README.md` ở thư mục gốc, chỉ rõ mục cấu trúc dự án, hướng dẫn cấu hình `.env` (`mock` vs `real`) và các lệnh khởi chạy.
  3. Hiển thị lệnh `git clone <repo-url>` (hoặc thư mục vừa clone sạch) và cấu hình `frontend/.env.local` từ `frontend/.env.example`.
- **Lời thoại gợi ý:** *"Bước B1: Nhóm khởi chạy từ bản mã nguồn sạch theo đúng hướng dẫn trong README.md, xác nhận đủ JDK, Node.js, Python, PostgreSQL và cấu hình biến môi trường."*

### Phân cảnh B2 — Cơ sở dữ liệu, Migration & Seed 20–30 Sản phẩm / FAQ (~30 giây)

- **Mục tiêu Mục 15.1:** Tạo database, chạy Flyway migration, seed dữ liệu giả lập (24 sản phẩm `SP001`–`SP024` & FAQ).
- **Thao tác trên màn hình (phối hợp TV2):**
  1. Hiển thị terminal/log chạy Flyway migration tạo 10 bảng (hoặc `docker compose up -d postgres`).
  2. Chạy truy vấn kiểm tra nhanh số lượng bản ghi seed trong bảng `products` (24 sản phẩm, có sản phẩm hết hàng `SP020` và ngừng bán `SP012`) và bảng `faqs`.
- **Lời thoại gợi ý:** *"Bước B2: CSDL PostgreSQL được khởi tạo bằng Flyway migration và nạp sẵn 24 sản phẩm cùng bộ FAQ giả lập của cửa hàng demo."*

### Phân cảnh B3 — Khởi động Python ML Service (`/health` & `/predict`) (~40 giây)

- **Mục tiêu Mục 15.1:** Chứng minh dịch vụ fastText hoạt động thực chất, không gắn hình thức.
- **Thao tác trên màn hình (phối hợp TV1):**
  1. Khởi động FastAPI ML Service (`http://127.0.0.1:8000`) với model fastText đã đóng gói.
  2. Gọi thử `GET http://127.0.0.1:8000/health` và `POST http://127.0.0.1:8000/predict` bằng `curl`/PowerShell `Invoke-RestMethod` cho thấy output thật `{ intent, confidence, modelVersion, processingMs }`.
- **Lời thoại gợi ý:** *"Bước B3: Dịch vụ AI fastText chạy độc lập tại cổng 8000, chỉ làm nhiệm vụ dự đoán ý định và trả kèm độ tin cậy cùng phiên bản mô hình, không tự truy cập CSDL hay tự gửi tin nhắn."*

### Phân cảnh B4 — Khởi động Spring Boot Backend & Frontend (~45 giây)

- **Mục tiêu Mục 15.1:** Khởi động Backend (`:8080`) rồi Frontend (`:5173`), kiểm tra bộ test tự động.
- **Thao tác trên màn hình:**
  1. Khởi động Spring Boot Backend (`:8080`) đến khi hiện log sẵn sàng nhận REST + WebSocket STOMP `/ws/chat`.
  2. Mở terminal tại `frontend/`, chạy nhanh `npm test` (hiển thị 6 test files / 39 tests pass) và chạy `npm run dev` tại `http://127.0.0.1:5173`.
  3. Mở trình duyệt vào `http://127.0.0.1:5173`: xác nhận badge trên header hiển thị `API: REAL` (hoặc `API: MOCK` nếu đang diễn tập cục bộ) và Storefront tải đủ danh mục sản phẩm.
- **Ảnh chụp cần lấy:** `SC_DEMO_01.png` (Màn hình Storefront + Chat Widget khởi tạo `BOT_ACTIVE`), `SC_DEMO_12.png` (Terminal `npm test` 6/39 pass & `npm run build`).

---

### Phân cảnh B5 — Trình diễn Hệ thống End-to-End (Trọng tâm TV3 — ~3 phút 30 giây)

#### B5.1. Khởi tạo phiên & Hỏi sản phẩm (`UC-01`, `UC-02`, `PRODUCT_SEARCH` / `PRODUCT_INFO`) (~45 giây)

- **Thao tác tại Cửa sổ `G1` (Khách hàng — `Cửa hàng + Chat`):**
  1. Chỉ vào trạng thái phiên `BOT_ACTIVE` và xác nhận trên thanh địa chỉ **không có token trên URL** (có thể mở nhanh DevTools Application → Session Storage chỉ `ai_chat_guest_session_v1`).
  2. Lọc danh mục trên `ProductCatalog` (ví dụ chọn danh mục hoặc gõ `SP001`), bấm nút **"Hỏi Bot về sản phẩm này"** trên thẻ `SP001` (*Áo Thun Cotton Basic Cổ Tròn*).
  3. Gõ thêm một câu hỏi tìm kiếm có điều kiện giá, ví dụ: `"Áo thun dưới 300k có mẫu nào?"` và nhấn phím `Enter`.
- **Kết quả bắt buộc nhìn thấy trên video:**
  - Tin nhắn khách chuyển từ `pending` → `acked` kèm số thứ tự `sequenceNo`.
  - Bot trả lời đúng dữ liệu từ DB (thẻ sản phẩm gợi ý có giá, tồn kho, SKU khớp Storefront).
- **Ảnh chụp cần lấy:** `SC_DEMO_02.png` (Storefront bấm hỏi SKU → Bot trả thẻ sản phẩm đúng DB).

#### B5.2. Thiếu dữ liệu / Hết hàng / Câu hỏi mơ hồ (`BR-04`, `BR-CT-01`, `BR-CT-02`, `TC-PROD-01`, `TC-FAQ-02`) (~40 giây)

- **Thao tác tại Cửa sổ `G1`:**
  1. Hỏi câu thiếu ngữ cảnh/SKU: `"Mẫu này còn hàng không?"` → quan sát Bot **không suy đoán SKU**, yêu cầu khách làm rõ (`CLARIFY`) hoặc chuyển nhân viên.
  2. Hỏi sản phẩm hết hàng (`SP020`, `stockQty: 0`) hoặc sản phẩm ngừng bán (`SP012`, `isActive: false`): `"Mẫu SP020 còn hàng không?"` → quan sát Bot trả lời trung thực hết hàng / không có dữ liệu bán, tuyệt đối không bịa tồn kho.
  3. Hỏi câu chính sách giao hàng chung: `"Chính sách giao hàng thế nào?"` → quan sát thẻ FAQ hoặc nút **quick-reply** nhánh phụ (`Phí ship`, `Thời gian giao hàng`, `Thanh toán COD`) và bấm 1 nút quick-reply để nhận đúng câu trả lời tương ứng.
- **Ảnh chụp cần lấy:** `SC_DEMO_03.png` (Bot hỏi làm rõ / báo hết hàng trung thực & quick-reply nhánh phụ FAQ).

#### B5.3. Yêu cầu Chuyển nhân viên — Handoff (`UC-05`, `BR-01`, `BR-03`, `TC-HO-01`) (~30 giây)

- **Thao tác tại Cửa sổ `G1`:**
  1. Gửi câu hỏi ngoài phạm vi an toàn của Bot (liên quan đơn hàng cá nhân): `"Đơn #DH102 của tôi giao tới đâu rồi, cho gặp nhân viên hỗ trợ"` (hoặc bấm nút **"Gặp nhân viên"**).
  2. Quan sát banner trạng thái trên `ChatWidget` chuyển sang **`WAITING_AGENT`** và hiển thị thông báo chờ trung thực (không cam kết thời gian có người trả lời).
  3. Gửi thêm 1 tin nhắn trong lúc chờ → xác nhận **Bot không tự trả lời chen ngang**.
- **Ảnh chụp cần lấy:** `SC_DEMO_04.png` (Trạng thái `WAITING_AGENT` sau Hard Safety Rule / Handoff).

#### B5.4. Hai Nhân viên Claim đồng thời `409 CONFLICT`, Chat Real-time & Phân quyền RBAC (`UC-05`, `UC-06`, `TC-HO-02/04`, `TC-ACL-03`, `TC-ADM-01`) (~1 phút)

- **Thao tác đặt song song Cửa sổ `S1` (`STAFF_01`) và Cửa sổ `S2` (`ADMIN_01`):**
  1. Đăng nhập `S1` bằng tài khoản `STAFF_01` (`khoa.staff@team4shop.vn`) và `S2` bằng `ADMIN_01` (`trianh.admin@team4shop.vn`).
  2. Chỉ rõ sự khác biệt RBAC: `S1` (`STAFF`) chỉ thấy tab **Hàng đợi & Chat** cùng thông báo `staff-rbac-notice`; `S2` (`ADMIN`) thấy đủ 3 tab (**Hàng đợi & Chat**, **Sản phẩm**, **FAQ**).
  3. Cả `S1` và `S2` đều mở thấy hội thoại `WAITING_AGENT` của khách `G1`.
  4. **Demo tranh chấp Claim `409`:** `S1` bấm **"Nhận xử lý (Claim)"** trước (hoặc 2 người bấm gần như đồng thời khi chưa tải lại danh sách ở `S2`), ngay sau đó `S2` bấm **"Nhận xử lý (Claim)"** trên cùng hội thoại đó.
     - **Kết quả bắt buộc nhìn thấy:** Đúng 1 người (`S1`) nhận thành công → trạng thái chuyển **`AGENT_ACTIVE`**; người còn lại (`S2`) nhận banner **`[CONFLICT]` (`409`)** và hàng đợi tự reload hiển thị đúng nhân viên phụ trách là `STAFF_01`.
  5. Tại `S1`, gõ phản hồi gửi sang khách (ví dụ: `"Chào anh/chị, nhân viên Khoa đã tiếp nhận đơn #DH102..."`) → quay sang cửa sổ `G1` thấy tin nhắn `STAFF` hiện tức thời và Bot hoàn toàn im lặng (`BR-05`).
  6. Tại `S2` (`ADMIN`), mở nhanh tab **Sản phẩm** (thử nhập giá âm `-10000` thấy chặn lỗi inline `400` `TC-ADM-01`) và tab **FAQ** minh họa `UC-06`.
- **Ảnh chụp cần lấy:**
  - `SC_DEMO_05.png` (Màn hình `AdminLogin` & phân quyền `STAFF` vs `ADMIN`).
  - `SC_DEMO_06.png` (`S1` Claim thành công `AGENT_ACTIVE` & `S2` nhận `409 CONFLICT` tự reload hàng đợi).
  - `SC_DEMO_07.png` (Hội thoại 2 chiều thời gian thực giữa `G1` và `S1` trong `AGENT_ACTIVE`).
  - `SC_DEMO_08.png` (Tab Quản trị Sản phẩm của `ADMIN` chặn lỗi `400` giá âm & Tab FAQ).

#### B5.5. Rớt WebSocket, Gửi REST Offline & Reconnect Backfill `afterSeq` (`NFR-04`, `TC-RT-02`, `TC-RT-05`) (~45 giây)

- **Thao tác tại Cửa sổ `G1` (và `S1`):**
  1. Đưa hội thoại về trạng thái đang hoạt động (hoặc dùng chính hội thoại đang mở với `S1`).
  2. Ngắt kết nối WebSocket ở phía `G1`:
     - *Trên `real` mode:* Mở DevTools → Network → chọn chặn `/ws/chat` (hoặc tạm dừng mạng/tắt broker rồi bật lại) — hoặc bật Offline cho tab `G1` rồi dùng `S1` gửi 2 tin nhắn mới.
     - *Trên `mock` mode (diễn tập):* Bấm **QA Tools** → bật **`WS: MẤT KẾT NỐI`** → đóng drawer bằng phím `Escape`.
  3. Chỉ vào badge **`WS_DISCONNECTED`** và banner `ws-disconnected-banner` trên `ChatWidget`.
  4. Gửi 1 tin từ `G1` (xác nhận REST vẫn hoạt động khi chỉ rớt WS) và/hoặc gửi 2 tin từ `S1` trong lúc `G1` mất WS.
  5. Khôi phục kết nối WebSocket: quan sát STOMP tự kết nối lại theo backoff, tự gọi `GET /api/v1/conversations/{id}/messages?afterSeq=<lastSeenSeq>` (mở DevTools Network tab để chỉ trực tiếp request `afterSeq`), toàn bộ tin nhắn bị thiếu xuất hiện **đủ, đúng thứ tự `sequenceNo`, không trùng lặp**.
  6. Nhấn **F5 (Refresh)** trang `G1`: xác nhận lịch sử chat được khôi phục nguyên vẹn từ server.
  7. *(Tùy chọn mở rộng 15 giây nếu còn thời gian)*: Cho thấy kịch bản `503 ML_UNAVAILABLE` — tin nhắn khách không mất, không treo giao diện và hiện nút **"Chuyển nhân viên hỗ trợ"**.
- **Ảnh chụp cần lấy:**
  - `SC_DEMO_09.png` (Banner `WS_DISCONNECTED` khi rớt WebSocket, gửi REST không mất tin).
  - `SC_DEMO_10.png` (DevTools Network hiển thị `GET /messages?afterSeq=...` và lịch sử bù đủ sau Reconnect / F5).
  - `SC_DEMO_11.png` (Tình huống `503 ML_UNAVAILABLE` giữ nguyên tin khách + nút chuyển nhân viên, hoặc màn hình đóng hội thoại `CLOSED`).

---

### Phân cảnh B6 — Báo cáo Metrics AI trên Test Set Độc lập (~45 giây)

- **Mục tiêu Mục 15.1:** Mở báo cáo metrics thật từ tập test cố định, đối chiếu baseline; tuyệt đối không thay bằng số minh họa.
- **Thao tác trên màn hình (TV1 / TV4 trình bày, TV3 ghi hình):**
  1. Mở file báo cáo kết quả thực nghiệm thật của TV1 (bảng so sánh Keyword Baseline vs fastText: per-class Precision/Recall/F1, **Macro-F1**, **Recall `HUMAN_SUPPORT`**, Confusion Matrix và bảng phân tích lỗi).
  2. Chỉ rõ tệp `model_version` / `dataset_hash` / lệnh tái lập đánh giá trong `ml/`.
- **Lời thoại gợi ý:** *"Bước B6: Kết thúc phần trình diễn bằng báo cáo đo thật của mô hình fastText so với baseline trên tập test độc lập — toàn bộ chỉ số được sinh từ script đánh giá tái lập, không sử dụng số liệu minh họa."*

---

## 3. Danh sách 12 Ảnh chụp Màn hình Bắt buộc (`demo/screenshots/`)

Lưu toàn bộ ảnh vào thư mục `demo/screenshots/` theo đúng quy ước tên bên dưới để khớp 1-1 với các vị trí `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]` trong `reports/W6_TV3_GiaoDien_Va_UseCase.md`:

| STT | Tên file chuẩn (`demo/screenshots/...`) | Mốc trình tự B1–B6 | Use Case / Mã kiểm thử minh chứng | Trạng thái chụp |
| :---: | :--- | :---: | :--- | :---: |
| 1 | `SC_DEMO_01.png` | B4 / B5.1 | `UC-01` (`FR-01`): Storefront 24 SP + Chat Widget khởi tạo `BOT_ACTIVE`, URL sạch không lộ token | `CHƯA CHỤP` |
| 2 | `SC_DEMO_02.png` | B5.1 | `UC-02` (`FR-02/07`, `TC-02`): Bấm "Hỏi Bot về sản phẩm này" (`SP001`) + tìm kiếm theo giá, Bot trả thẻ SP từ DB | `CHƯA CHỤP` |
| 3 | `SC_DEMO_03.png` | B5.2 | `UC-02` (`BR-04`, `TC-PROD-01`, `TC-FAQ-02`): Thiếu SKU / Hết hàng `SP020` báo trung thực + FAQ quick-reply `CLARIFY` | `CHƯA CHỤP` |
| 4 | `SC_DEMO_04.png` | B5.3 | `UC-05` (`BR-01/03`, `TC-HO-01`): Hard rule đơn cá nhân `#DH102` → `WAITING_AGENT`, Bot ngừng trả lời | `CHƯA CHỤP` |
| 5 | `SC_DEMO_05.png` | B5.4 | `UC-05/06` (`NFR-05`): `AdminLogin` + So sánh RBAC `STAFF_01` (ẩn tab CRUD) vs `ADMIN_01` (đủ 3 tab) | `CHƯA CHỤP` |
| 6 | `SC_DEMO_06.png` | B5.4 | `UC-05` (`TC-HO-02/04`): 2 cửa sổ Nhân viên Claim cùng hội thoại → 1 thành công `AGENT_ACTIVE`, 1 nhận `409 CONFLICT` + reload | `CHƯA CHỤP` |
| 7 | `SC_DEMO_07.png` | B5.4 | `UC-05` (`FR-12`, `BR-05`): Chat 2 chiều thời gian thực giữa Khách `G1` và Nhân viên `S1` | `CHƯA CHỤP` |
| 8 | `SC_DEMO_08.png` | B5.4 | `UC-06` (`TC-ADM-01/02`): `ADMIN` bị chặn lỗi `400` khi nhập giá âm & màn hình quản lý Sản phẩm / FAQ | `CHƯA CHỤP` |
| 9 | `SC_DEMO_09.png` | B5.5 | `UC-02` (`NFR-04`, `WS_DISCONNECTED`): Rớt WebSocket hiện banner cảnh báo nhưng gửi REST vẫn nhận `acked` | `CHƯA CHỤP` |
| 10 | `SC_DEMO_10.png` | B5.5 | `UC-02` (`TC-RT-02/05`): Reconnect thành công + DevTools Network `GET /messages?afterSeq=...` + lịch sử đủ không trùng | `CHƯA CHỤP` |
| 11 | `SC_DEMO_11.png` | B5.5 | `UC-02` (`TC-ML-ERR-01`, `503 ML_UNAVAILABLE`) hoặc trạng thái `CLOSED` khóa thao tác | `CHƯA CHỤP` |
| 12 | `SC_DEMO_12.png` | B4 | Terminal chạy thực tế `npx tsc --noEmit`, `npm test` (6 files / 39 tests) và `npm run build` | `CHƯA CHỤP` |

---

## 4. Checklist Đóng gói Video & Tài nguyên Demo Trước khi Nộp

- [ ] Video đã xuất định dạng `.mp4` (H.264, 1080p) đặt tại `demo/DEMO_AI_Team4.mp4` (hoặc gắn link lưu trữ nội bộ của nhóm nếu vượt dung lượng Git).
- [ ] Đủ 12 ảnh `demo/screenshots/SC_DEMO_01.png` → `SC_DEMO_12.png` sắc nét, không dính thông tin cá nhân/mật khẩu thật.
- [ ] Toàn bộ 6 bước `B1`–`B6` xuất hiện đúng trình tự Mục 15.1, đặc biệt rõ: hỏi sản phẩm, thiếu dữ liệu, handoff, 2 nhân viên Claim `409`, rớt WS + backfill `afterSeq` và metrics thật ở B6.
- [ ] Đã chèn ảnh & số liệu thật vào `reports/W6_TV3_GiaoDien_Va_UseCase.md`.
````

---

### C.3. Checklist Tổng hợp Nhật ký AI W1–W6 & Nghiệm thu Bàn giao (`AI_Usage_Log/W6_TV3_Checklist_Nop.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file `AI_Usage_Log/W6_TV3_Checklist_Nop.md` bằng nguyên trạng 100% khối nội dung dưới đây.**

````markdown
# CHECKLIST TỔNG HỢP `AI_Usage_Log` (W1–W6) & BÀN GIAO CUỐI KỲ — TV3 (LÊ TRÍ ANH)

- **Người thực hiện rà soát:** Lê Trí Anh — TV3 (Frontend Lead)
- **Người nhận tổng hợp:** Lê Bá Tùng Dương — TV4 (Data & QA Coordinator, theo Mục 12.2 & Mục 13/W6 `Đặc tả Bài Toán.pdf`)
- **Căn cứ quy chuẩn:**
  - `TaiLieu/AI_Midterm_Project.pdf` — Mục II (11 trường bắt buộc & 7 nguyên tắc liêm chính AI)
  - `TaiLieu/Đặc tả Bài Toán.pdf` — Mục 12.2, Mục 15, Mục 17 (`DELIVERY` gate) và Phụ lục A
  - `AI_Usage_Log/TEMPLATE.md`

---

## 1. Quy chuẩn 11 Cột Bắt buộc cho Mọi File `AI_Usage_Log`

Mỗi dòng tương tác trong cả 6 file tuần (`W1` đến `W6`) bắt buộc có **đúng và đủ 11 cột** theo đúng thứ tự:

| STT | Tên cột chuẩn (`TEMPLATE.md`) | Tiêu chí kiểm tra trước khi đánh dấu đạt |
| :---: | :--- | :--- |
| 1 | `Mã tương tác` | Duy nhất theo định dạng `AI-W<tuần>-TV3-<STT>` (ví dụ `AI-W1-TV3-001`, `AI-W1-TV3-002`, ...). |
| 2 | `Thời gian` | Có ngày giờ thực tế (ISO/có múi giờ `+07:00`), không còn `[Worker Model điền...]`. |
| 3 | `Công cụ AI` | Ghi rõ tên công cụ và model thực tế đã dùng. |
| 4 | `Mục đích` | Nêu rõ mục tiêu cụ thể của phiên làm việc. |
| 5 | `Prompt đầy đủ` | Ghi nguyên văn prompt (kèm các lượt chỉnh sửa nếu hội thoại đa lượt), không chỉ tóm tắt 1 câu. |
| 6 | `Phản hồi đầy đủ` | Tóm tắt đầy đủ cấu trúc phản hồi + dẫn tên file/artifact thực tế (hoặc file transcript trong `Log_AI/`). |
| 7 | `Nhận xét, đánh giá` | **TV3 tự viết trung thực** điểm đúng, điểm cần lưu ý, giới hạn của AI — **0 còn `[CẦN TV3 ...]`**. |
| 8 | `Nội dung được sử dụng` | Chỉ rõ phần mã nguồn/tài liệu nào được giữ lại dùng thực tế. |
| 9 | `Nội dung chỉnh sửa hoặc loại bỏ` | Chỉ rõ phần nào TV3 tự sửa, bỏ hoặc ghi trung thực *"Không chỉnh sửa thêm sau khi đối chiếu..."* kèm lý do. |
| 10 | `Cách kiểm chứng` | Ghi rõ lệnh đã chạy (`npx tsc --noEmit`, `npm test`, `npm run build`, test tay trình duyệt, đối chiếu mục nào của Đặc tả). |
| 11 | `Kết quả áp dụng` | Ghi rõ kết quả thực tế (file/commit đã cập nhật, số test pass/fail thật). |

---

## 2. Bảng Tự rà Đủ 11 Cột cho Toàn bộ Các tuần W1–W6 (TV3)

> **Quy ước:** Chỉ đánh dấu `[x]` sau khi TV3 đã mở từng file, kiểm tra đủ 11 cột và **điền tay hoàn toàn** mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` cũng như xác nhận không còn `[Worker Model ...]`.

| Tuần | File Nhật ký (`AI_Usage_Log/...`) | Mã tương tác dự kiến | Đủ file & đúng định dạng 11 cột | Đã xóa sạch `[Worker Model ...]` | TV3 đã tự điền sạch `[CẦN TV3 ...]` (Cột 7–11) | Có minh chứng kiểm chứng thật (không bịa) | Trạng thái gửi TV4 |
| :---: | :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| **W1** | `AI_Usage_Log/W1_TV3_LeTriAnh_Log.md` | `AI-W1-TV3-001`, `AI-W1-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |
| **W2** | `AI_Usage_Log/W2_TV3_LeTriAnh_Log.md` | `AI-W2-TV3-001`, `AI-W2-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |
| **W3** | `AI_Usage_Log/W3_TV3_LeTriAnh_Log.md` | `AI-W3-TV3-001`, `AI-W3-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |
| **W4** | `AI_Usage_Log/W4_TV3_LeTriAnh_Log.md` | `AI-W4-TV3-001`, `AI-W4-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |
| **W5** | `AI_Usage_Log/W5_TV3_LeTriAnh_Log.md` | `AI-W5-TV3-001`, `AI-W5-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |
| **W6** | `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md` | `AI-W6-TV3-001`, `AI-W6-TV3-002` | `[ ]` | `[ ]` | `[ ]` | `[ ]` | `CHƯA CHỐT` |

*(Nếu TV3 có thêm phiên tương tác AI ngoài chuỗi `HuongDan 1..6` — ví dụ khi chỉnh CSS/UI Polish hoặc debug lỗi tích hợp với TV2 — bổ sung thêm dòng `AI-Wx-TV3-003...` vào đúng file tuần đó trước khi gửi TV4.)*

---

## 3. Lệnh PowerShell Tự động Rà soát `AI_Usage_Log` W1–W6

Chạy trực tiếp tại `D:\A_Code\ai-team4-project` trước khi đóng gói gửi TV4 (Lê Bá Tùng Dương):

```powershell
Set-Location D:\A_Code\ai-team4-project
$weeks = 1..6
foreach ($w in $weeks) {
  $path = "AI_Usage_Log\W${w}_TV3_LeTriAnh_Log.md"
  if (-not (Test-Path $path)) {
    Write-Output "[THIEU FILE] $path"
    continue
  }
  $content = Get-Content $path -Raw -Encoding UTF8
  $headerLine = (Get-Content $path -Encoding UTF8 | Where-Object { $_ -match '^\| Mã tương tác \|' } | Select-Object -First 1)
  $colCount = if ($headerLine) { ($headerLine.Trim('|').Split('|')).Count } else { 0 }
  $tv3Todo = ([regex]::Matches($content, '\[CẦN TV3')).Count
  $workerTodo = ([regex]::Matches($content, '\[Worker Model')).Count
  Write-Output ("W{0}: Cols={1}/11 | ConPlaceholderTV3={2} | ConPlaceholderWorker={3}" -f $w, $colCount, $tv3Todo, $workerTodo)
}
```

**Tiêu chí đạt trước khi gửi TV4:**
- Cả 6 tuần `W1` → `W6` đều tồn tại (0 dòng `[THIEU FILE]`).
- Tất cả đều báo **`Cols=11/11`**.
- Tất cả đều báo **`ConPlaceholderTV3=0 | ConPlaceholderWorker=0`** (sau khi TV3 tự tay điền đánh giá & kết quả kiểm chứng thật).

---

## 4. Checklist Nghiệm thu Bàn giao Cuối kỳ TV3 (Đối chiếu Mục 15 & Review Gate `DELIVERY` Mục 17)

| Nhóm kiểm tra | Hạng mục cụ thể | Xác nhận TV3 |
| :--- | :--- | :---: |
| **Mã nguồn đóng băng (`frontend/`)** | Tuần 6 không thêm tính năng code mới; `npx tsc --noEmit` = 0 lỗi; `npm test` = 6 files / 39 tests pass; `npm run build` sinh `frontend/dist/` sạch. | `[ ]` |
| **An toàn & Riêng tư (`NFR-05`, `NFR-06`)** | Quét `frontend/src/`: `XSS=0`, `UrlToken=0`, `ConsoleLog=0`; không có file `.env.local`, secret hay dữ liệu cá nhân thật trong repo nộp. | `[ ]` |
| **Tái lập máy mới (`NFR-10`)** | Đã thử clone sạch (hoặc giải nén sang thư mục mới) và làm theo đúng `README.md` (`npm install` → `npm test` → `npm run dev`) thành công. | `[ ]` |
| **Báo cáo cuối kỳ (`reports/`)** | `reports/W6_TV3_GiaoDien_Va_UseCase.md` đã được TV3 thay toàn bộ thẻ `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]` bằng ảnh chụp thật và số liệu chạy thật. | `[ ]` |
| **Demo & Ảnh chụp (`demo/`)** | `demo/DEMO_SCRIPT_TV3.md` đã thực thi theo đúng trình tự B1–B6; có đủ 12 ảnh `demo/screenshots/SC_DEMO_01..12.png` và video demo. | `[ ]` |
| **E2E & Bảo mật (`docs/`)** | `docs/W5_TV3_E2E_And_Security_Checklist.md` đã cập nhật trạng thái chạy thật (`PASS`/`FAIL`/`BLOCKED`/`NOT RUN`) và bàn giao bằng chứng cho TV4 ghép RTM. | `[ ]` |
| **Liêm chính AI (`AI_Usage_Log/`)** | Cả 6 file `W1..W6` đủ 11 cột, 0 placeholder, TV3 hiểu và giải thích được toàn bộ code/tài liệu đã nộp trong buổi bảo vệ. | `[ ]` |

---

## 5. Xác nhận Bàn giao cho TV4 (Lê Bá Tùng Dương)

- **Ngày TV3 hoàn tất tự rà:** `[CẦN TV3 ĐIỀN NGÀY/GIỜ]`
- **Ghi chú bàn giao (nếu còn mục `BLOCKED` hoặc `NOT RUN` cần cả nhóm xử lý):** `[CẦN TV3 ĐIỀN]`
- **Xác nhận TV3 (Lê Trí Anh):** `[ ] Đã rà đủ 11 cột W1–W6 và toàn bộ artifact Frontend`
- **Xác nhận tiếp nhận TV4 (Lê Bá Tùng Dương):** `[ ] Đã nhận và kiểm tra hợp lệ để tổng hợp toàn nhóm`
````

---

### C.4. File Nhật ký Sử dụng AI Tuần 6 (`AI_Usage_Log/W6_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md` từ mẫu dưới đây. Sau khi hoàn tất Bước 10, điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của các lệnh nghiệm thu (Bước 8, Bước 9, Bước 10) vào dòng `AI-W6-TV3-002` (TUYỆT ĐỐI giữ nguyên mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`).**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 6 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 6 (26/11–02/12/2026) — CHỈ nghiệm thu, đóng gói, báo cáo cuối kỳ (`reports/W6_TV3_GiaoDien_Va_UseCase.md`), kịch bản demo B1–B6 (`demo/DEMO_SCRIPT_TV3.md`), cập nhật `README.md` (`NFR-10`) và checklist tổng hợp `AI_Usage_Log` W1–W6 (`AI_Usage_Log/W6_TV3_Checklist_Nop.md`) — KHÔNG thêm tính năng code mới
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian quan sát, prompt gốc, file sinh ra, lệnh chạy) được ghi nhận trực tiếp; các cột đánh giá và kiểm chứng cá nhân giữ nhãn `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` theo Mục II `AI_Midterm_Project.pdf` và Phụ lục A `Đặc tả Bài Toán.pdf`.

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W6-TV3-001` | `2026-11-29 16:50–17:00 (+07:00)` | Antigravity AI Assistant | Lập Hồ sơ Thi công Kỹ thuật Tuần 6 `HuongDan 6.1.1.md` (chỉ nghiệm thu, đóng gói, báo cáo, demo — không thêm tính năng code mới), đối chiếu `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 13 W6, Mục 15, Mục 15.1 B1–B6, Phụ lục A) và toàn bộ tiến độ W1–W5 | `"/planning-and-task-breakdown /ponytail Đối chiếu TaiLieu/Đặc tả Bài Toán.pdf (Mục 13 W6, Mục 15, Mục 15.1 trình tự B1–B6, Phụ lục A) và toàn bộ tiến độ W1–W5 của TV3. Hãy xuất trọn vẹn file HuongDan 6.1.1.md ở thư mục gốc (CHỈ nghiệm thu, đóng gói, báo cáo, demo — TUYỆT ĐỐI không thêm tính năng code mới): 1. Tạo dàn ý & bản thảo kỹ thuật reports/W6_TV3_GiaoDien_Va_UseCase.md cho phần báo cáo cuối kỳ của TV3 (mô tả kiến trúc Frontend tách Hooks/Services, sơ đồ luồng widget-web & admin-web, bảng ánh xạ UC-01/02/05/06 sang màn hình thực tế, xử lý 8 mã lỗi, kết quả UI/Component tests — đánh dấu rõ [CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ] ở các chỗ cần minh chứng thật, không bịa số). 2. Tạo kịch bản quay video demo & danh sách ảnh chụp màn hình demo/DEMO_SCRIPT_TV3.md bám sát trình tự B1–B6 của Mục 15.1 (từ khởi chạy sạch theo README.md, hỏi sản phẩm, thiếu dữ liệu, handoff, 2 nhân viên claim 409, rớt WS + backfill afterSeq). 3. Cập nhật README.md phần Frontend: hướng dẫn chạy sạch từ đầu trên máy mới (NFR-10), cấu hình .env (mock vs real), lệnh chạy npm test và npm run build. 4. Tạo checklist tổng hợp AI_Usage_Log/W6_TV3_Checklist_Nop.md để TV3 tự rà đủ 11 cột của các tuần W1–W6 trước khi gửi TV4 (Lê Bá Tùng Dương) tổng hợp."` | AI đối chiếu đầy đủ `Đặc tả Bài Toán.pdf` v2.0, `AI_Midterm_Project.pdf` và hồ sơ W1–W5 (`HuongDan 1.1.1.md`–`HuongDan 5.1.1.md`), xuất trọn vẹn `HuongDan 6.1.1.md` gồm 5 phần A–E với 4 file `[NEW]` (`reports/W6_TV3_GiaoDien_Va_UseCase.md`, `demo/DEMO_SCRIPT_TV3.md`, `AI_Usage_Log/W6_TV3_Checklist_Nop.md`, `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md`), 1 file `[MODIFY]` (`README.md`), khóa đóng băng 100% thư mục `frontend/` và 12 bước nghiệm thu PowerShell. | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Rà soát báo cáo, kịch bản demo B1–B6, README NFR-10 và checklist W1–W6 trong HuongDan 6.1.1.md]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu tên file/hook/test thật trong repo và trình tự B1–B6 Mục 15.1]` | Đã tạo `HuongDan 6.1.1.md` sẵn sàng giao Worker Model thi công đóng gói Tuần 6 nối tiếp sau Tuần 5. |
| `AI-W6-TV3-002` | `[Worker Model điền thời điểm thực thi]` | `[Worker Model điền tên công cụ/model]` | Thực thi 12 bước trong `HuongDan 6.1.1.md`: tạo báo cáo TV3, kịch bản demo B1–B6, cập nhật `README.md` (`NFR-10`), tạo checklist nộp `AI_Usage_Log` W1–W6 và nghiệm thu đóng băng `frontend/` | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 6.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 12), xác minh frontend/ không bị sửa đổi, chạy lại npx tsc --noEmit, npm test, npm run build, quét XSS/token và script rà AI_Usage_Log W1–W6, báo cáo kết quả thực tế."` | `[Worker Model điền danh sách 5 file đã tạo/cập nhật và output thực tế của tsc, vitest, vite build, quét bảo mật XSS/token, kiểm tra đóng băng frontend/ và script kiểm tra AI_Usage_Log W1–W6]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự chạy demo B1–B6, chụp 12 ảnh thật, chèn số liệu thật vào báo cáo và tự rà sạch 11 cột W1–W6 trước khi gửi TV4]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy thử trên máy mới (NFR-10), link/tên file video demo và biên bản bàn giao TV4]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

## PHẦN D: FILE CẬP NHẬT — NGUYÊN NỘI DUNG FILE MỚI 100% (`[MODIFY]` — CLEAN OVERWRITE)

### D.1. File `README.md` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `README.md` ở thư mục gốc bằng khối nội dung dưới đây (hoàn thiện hướng dẫn chạy sạch máy mới `NFR-10`, cấu hình `.env` `mock` vs `real`, lệnh `npm test` / `npm run build` và bản đồ bàn giao W1–W6 của TV3).**

````markdown
# ai-team4-project — Hệ thống Web Chat CSKH & Tư vấn Sản phẩm Tích hợp AI (Nhóm 4)

Dự án môn **Trí tuệ Nhân tạo (Application Track)** xây dựng hệ thống Web Chat cho website bán hàng riêng của cửa hàng mẫu, tích hợp mô hình phân loại ý định **fastText** (Python FastAPI), động cơ quyết định & quản lý hội thoại thời gian thực (**Spring Boot + PostgreSQL + WebSocket STOMP**) và giao diện khách hàng / nhân viên (**React + TypeScript + Vite**).

> **Nguyên tắc an toàn cốt lõi:** Mô hình AI chỉ dự đoán ý định (`intent`, `confidence`, `modelVersion`); câu trả lời tự động chỉ được dựng từ dữ liệu đã xác thực trong CSDL (sản phẩm/FAQ đang `isActive = true`). Mọi tình huống thiếu dữ liệu, ngoài phạm vi, khiếu nại, hỏi đơn hàng cá nhân hoặc dịch vụ ML lỗi đều chuyển an toàn sang nhân viên tư vấn (**Human Handoff**).

---

## 1. Phân công Thành viên (Nhóm 4)

| Thành viên | Vai trò chính | Phụ trách kỹ thuật & Bàn giao |
| :--- | :--- | :--- |
| **TV1 — Bảo** | AI / ML Lead | Annotation guideline, pipeline fastText + baseline, thực nghiệm đánh giá độc lập, FastAPI `/predict` |
| **TV2 — Dũng** | Backend Lead | Spring Boot, PostgreSQL + Flyway migrations, REST API v1 + WebSocket STOMP `/ws/chat`, State Machine & Decision Engine |
| **TV3 — Lê Trí Anh** | Frontend Lead | Wireframe & kịch bản (`W1`), React Storefront 24 SP + `widget-web` & `admin-web`, STOMP/Backfill `afterSeq`, 8 mã lỗi Mục 8.4, A11y, 39 UI tests, báo cáo giao diện & demo (`W1–W6`) |
| **TV4 — Lê Bá Tùng Dương** | Data & QA Coordinator | Chuẩn hóa & kiểm nhãn dữ liệu, kiểm thử E2E/bảo mật/RTM, tổng hợp `AI_Usage_Log` & checklist nộp |

---

## 2. Cấu trúc Dự án & Sản phẩm Bàn giao (Phân hệ Frontend — TV3)

```text
ai-team4-project/
├── README.md                                  # Hướng dẫn chạy sạch từ đầu (NFR-10)
├── TaiLieu/                                   # Đặc tả Bài Toán.pdf (v2.0) & AI_Midterm_Project.pdf
├── docs/
│   ├── HuongDan_MASTER_Plan.md                # Kiến trúc đích Frontend (Headless Hooks & khóa data-testid)
│   ├── W1_TV3_Wireframe_Va_Scenarios.md       # Wireframe widget-web / admin-web & 8 kịch bản SC-01..SC-08
│   └── W5_TV3_E2E_And_Security_Checklist.md   # Kịch bản kiểm thử E2E 4 cửa sổ & checklist bảo mật tĩnh
├── reports/
│   └── W6_TV3_GiaoDien_Va_UseCase.md          # Phần báo cáo cuối kỳ của TV3 (Kiến trúc, Luồng, UC-01/02/05/06, 8 lỗi, UI tests)
├── demo/
│   ├── DEMO_SCRIPT_TV3.md                     # Kịch bản quay video demo bám sát B1–B6 & danh mục 12 ảnh chụp
│   └── screenshots/                           # Thư mục lưu 12 ảnh minh chứng SC_DEMO_01..12.png
├── AI_Usage_Log/
│   ├── TEMPLATE.md                            # Mẫu chuẩn 11 cột
│   ├── W1_TV3_LeTriAnh_Log.md .. W6_TV3_LeTriAnh_Log.md
│   └── W6_TV3_Checklist_Nop.md                # Checklist tự rà đủ 11 cột W1–W6 trước khi gửi TV4 tổng hợp
└── frontend/                                  # Ứng dụng React + TypeScript + Vite (đã đóng băng sau W5)
    ├── .env.example                           # Mẫu cấu hình chế độ mock / real & STOMP
    ├── package.json                           # Cố định phiên bản React 18, Vite 5, Vitest 2, @stomp/stompjs 7
    ├── vite.config.ts                         # Dev server :5173 + proxy /api và /ws (ws: true) sang :8080
    └── src/
        ├── types/contracts.ts                 # Canonical DTO chuẩn Mục 8 & Error Contract
        ├── mocks/seedData.ts                  # 24 sản phẩm mẫu (SP001–SP024), FAQ & tài khoản Staff/Admin demo
        ├── services/                          # httpClient, chatApiClient, realChatApiClient, mockBackendService, staffApiClient, stompClient
        ├── hooks/                             # Headless hooks (không JSX): useCatalog, useStaffQueue, useAdminCatalog
        ├── components/                        # Storefront, ChatWidget, AdminDashboard (Login/Product/Faq), QaSimulatorDrawer
        └── __tests__/                         # 4 bộ test chuẩn (+ 2 test thành phần) = 6 test files / 39 test cases
```

---

## 3. Hướng dẫn Chạy Sạch Frontend từ Đầu trên Máy Mới (`NFR-10`)

### 3.1. Yêu cầu môi trường

- **Frontend (bắt buộc):** `Node.js >= 18.x` (khuyến nghị LTS 20.x) và `npm >= 9.x`.
- **Chạy tích hợp đầy đủ hệ thống (`VITE_API_MODE=real`, trình tự B1–B4 Mục 15.1):** Cần bổ sung **PostgreSQL** (hoặc Docker), **Python 3.10+** (FastAPI ML Service chạy tại `http://127.0.0.1:8000`) và **JDK 17/21** (Spring Boot Backend chạy tại `http://127.0.0.1:8080`).

Kiểm tra nhanh phiên bản trên PowerShell (Windows):

```powershell
node -v
npm -v
```

### 3.2. Cài đặt sạch từ Repository mới clone

```powershell
git clone <url-repository-cua-nhom>
Set-Location ai-team4-project\frontend
npm ci
```

*(Nếu chưa có hoặc cần đồng bộ `package-lock.json`, thay `npm ci` bằng `npm install`.)*

### 3.3. Cấu hình biến môi trường `.env` (`mock` vs `real`)

Tạo file cấu hình cục bộ `frontend/.env.local` từ mẫu `frontend/.env.example` (**không commit `.env.local` lên Git**):

```powershell
Copy-Item .env.example .env.local
```

**Ý nghĩa 7 biến môi trường trong `frontend/.env.example`:**

| Biến môi trường | Giá trị mặc định | Mô tả |
| :--- | :--- | :--- |
| `VITE_API_MODE` | `mock` | Chọn `mock` (chạy độc lập bằng `mockBackendService.ts` + 24 SP seed) hoặc `real` (kết nối REST & STOMP tới Spring Boot). |
| `VITE_API_BASE_URL` | *(để trống)* | Để trống khi chạy dev local để Vite tự proxy `/api` sang `VITE_PROXY_TARGET` (tránh CORS); chỉ điền URL đầy đủ khi deploy tách domain. |
| `VITE_PROXY_TARGET` | `http://127.0.0.1:8080` | Địa chỉ Spring Boot Backend của TV2 (Dũng) dùng cho Vite dev proxy (`/api` và `/ws`). |
| `VITE_WS_ENDPOINT` | `/ws/chat` | Endpoint WebSocket STOMP (đi qua Vite proxy `/ws` khi để `/ws/chat`, hoặc nhập `ws://127.0.0.1:8080/ws/chat`). |
| `VITE_WS_GUEST_DESTINATION` | `/user/queue/chat` | Destination STOMP phía Khách hàng (hỗ trợ placeholder `{conversationId}` nếu Backend tách kênh theo hội thoại). |
| `VITE_WS_STAFF_DESTINATION` | `/user/queue/staff` | Destination STOMP phía Nhân viên / Quản trị. |
| `VITE_STAFF_LOGIN_PATH` | `/api/v1/auth/login` | Endpoint REST đăng nhập riêng cho Nhân viên / Quản trị. |

**So sánh nhanh 2 chế độ vận hành:**

| Tiêu chí | Chế độ `VITE_API_MODE=mock` | Chế độ `VITE_API_MODE=real` |
| :--- | :--- | :--- |
| **Điều kiện chạy** | Chỉ cần Node.js — không cần PostgreSQL, Python ML hay Spring Boot. | Đã khởi động PostgreSQL (B2), FastAPI `:8000` (B3) và Spring Boot `:8080` (B4). |
| **Dữ liệu & AI** | 24 SP (`SP001`–`SP024`), FAQ và State Machine mô phỏng khớp hợp đồng Mục 8. | Đọc/ghi thật từ PostgreSQL + phân loại ý định qua FastAPI fastText. |
| **Đăng nhập Admin Console** | Có nút đăng nhập nhanh tài khoản demo:<br>• `STAFF_01` (`khoa.staff@team4shop.vn`, quyền `STAFF`)<br>• `ADMIN_01` (`trianh.admin@team4shop.vn`, quyền `ADMIN`) | Đăng nhập bằng tài khoản Staff/Admin đã seed trong PostgreSQL của TV2 (`POST /api/v1/auth/login`). |
| **Công cụ QA Tools** | Bật đủ giả lập `WS_DISCONNECTED`, `503 ML`, `401`, `429`, độ trễ, Idempotency Replay/Conflict. | Tự khóa các nút giả lập mock để tránh làm nhiễu kết nối thật. |

### 3.4. Khởi chạy Giao diện Phát triển (`npm run dev`)

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npm run dev
```

Mở trình duyệt tại **`http://127.0.0.1:5173`**:
- Thanh chuyển chế độ phía trên hỗ trợ 4 góc nhìn: **`Cửa hàng + Chat`**, **`Song song (Widget + Admin)`**, **`Chỉ Chat Widget`**, **`Chỉ Admin Console`**.
- Nút **`QA Tools`** ở góc trên phải mặc định ẩn gọn khi trình diễn (bấm để mở drawer, nhấn phím `Escape` để đóng và trả focus).
- Để kiểm thử E2E 2 Khách + 2 Nhân viên (hoặc demo Claim `409`), mở các cửa sổ trình duyệt ở chế độ **Ẩn danh (Incognito) riêng biệt** để tách hoàn toàn `sessionStorage`.

---

## 4. Lệnh Kiểm thử, Đóng gói & Rà soát Bảo mật Frontend

Chạy toàn bộ các lệnh dưới đây tại thư mục `frontend/`:

```powershell
# 1. Kiểm tra kiểu TypeScript (strict, không sinh file)
npx tsc --noEmit

# 2. Chạy toàn bộ 6 test files / 39 test cases (Vitest + React Testing Library)
npm test

# 3. Đóng gói bản Production vào frontend/dist/
npm run build

# 4. (Tùy chọn) Xem trước bản build production cục bộ
npm run preview
```

**Danh mục 6 bộ kiểm thử tự động (`npm test` — tổng 39 test cases):**
1. `src/components/ChatWidget.test.tsx` (10 tests): Optimistic UI, Retry `429`, F5 backfill `hasMore`, inline `400`, `401` xóa session, thẻ SP thiếu giá/tồn kho, FAQ/CLARIFY, `503` fallback, `pendingPrompt`.
2. `src/components/storefront/ProductCatalog.test.tsx` (5 tests): 24 SP demo, lọc/tìm kiếm SKU, luồng bấm hỏi Bot từ Storefront, lỗi `getProducts`.
3. `src/__tests__/chatSendAndRetry.test.tsx` (6 tests): `TC-VAL-01` (BVA `0/1/1000/1001`), `TC-RT-01`, `TC-IDEM-01..02`, `TC-RT-04`, A11y `role="log"` & `Enter`.
4. `src/__tests__/reconnectBackfill.test.tsx` (5 tests): `TC-RT-02`, `TC-RT-03` (chặn rò rỉ STOMP khác hội thoại), `TC-RT-05`, exponential backoff.
5. `src/__tests__/errorHandling.test.tsx` (6 tests): Đủ 8 mã lỗi Mục 8.4, `TC-ACL-01..02` (`404` ẩn ID), `TC-ML-ERR-01`, `Escape` + focus management.
6. `src/__tests__/staffQueueAndRbac.test.tsx` (7 tests): `TC-HO-01..05`, `TC-ACL-03`, `TC-ADM-01..02`, RBAC `STAFF` `403` vs `ADMIN`, Admin `401` tự đăng xuất.

**Rà soát bảo mật tĩnh Frontend (chạy tại thư mục gốc `ai-team4-project/`):**

```powershell
$srcFiles = Get-ChildItem frontend\src -Recurse -Include *.ts,*.tsx
$xss = $srcFiles | Select-String -Pattern "dangerouslySetInnerHTML|innerHTML|eval\("
$urlTok = $srcFiles | Select-String -Pattern "\?.*token=|&token="
$logs = $srcFiles | Select-String -Pattern "console\.log"
Write-Output "XSS=$(@($xss).Count) | UrlToken=$(@($urlTok).Count) | ConsoleLog=$(@($logs).Count)"
```

Tiêu chí đạt: `XSS=0 | UrlToken=0 | ConsoleLog=0`.

---

## 5. Tài liệu Trình diễn & Quy trình Ghi Nhật ký AI (`AI_Usage_Log`)

- **Kịch bản demo bám sát trình tự B1–B6 (Mục 15.1):** Xem chi tiết tại `demo/DEMO_SCRIPT_TV3.md`.
- **Phần báo cáo cuối kỳ TV3:** Xem tại `reports/W6_TV3_GiaoDien_Va_UseCase.md`.
- **Nhật ký sử dụng AI (`AI_Usage_Log/`):** Mọi thành viên tự ghi đầy đủ 11 cột theo `AI_Usage_Log/TEMPLATE.md` cho từng tuần, tự kiểm chứng và không bịa đặt kết quả; TV3 tự rà theo `AI_Usage_Log/W6_TV3_Checklist_Nop.md` trước khi gửi **TV4 (Lê Bá Tùng Dương)** tổng hợp toàn nhóm.
````

---

## PHẦN E: KỊCH BẢN THỰC THI TUẦN TỰ (ATOMIC STEP-BY-STEP CHECKLIST)

Worker Model thực hiện tuần tự từ **Bước 1** đến **Bước 12** tại thư mục gốc `D:\A_Code\ai-team4-project`. **Tuyệt đối không sửa bất kỳ file nào trong `frontend/`.**

### Giai đoạn 1: Xác minh Bản Release Candidate Tuần 5 (Bước 1)

- **Bước 1 — Xác minh trạng thái xanh sạch từ `HuongDan 5.1.1.md` trước khi đóng gói**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`:
    1. `npx tsc --noEmit` → exit code `0`, 0 lỗi TypeScript.
    2. `npm test` → exit code `0`, **`6 passed` test files / `39 passed` tests**.
    3. `npm run build` → exit code `0`, sinh bản đóng gói trong `frontend/dist/`.
  - `[Xử lý nếu lỗi]`: Dừng ngay và báo cáo blocker (không thêm tính năng code mới ở Tuần 6).

---

### Giai đoạn 2: Xuất 4 Tài liệu Bàn giao Tuần 6 (Bước 2–7)

- **Bước 2 — Tạo dàn ý & bản thảo kỹ thuật báo cáo cuối kỳ TV3 (`reports/W6_TV3_GiaoDien_Va_UseCase.md`)**
  - `[Thao tác]`: Tạo thư mục `reports/` (nếu chưa có) và tạo file `reports/W6_TV3_GiaoDien_Va_UseCase.md` theo nguyên trạng **PHẦN C — Mục C.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\reports\W6_TV3_GiaoDien_Va_UseCase.md | Select-Object Name, Length
    Select-String -Encoding UTF8 -Path D:\A_Code\ai-team4-project\reports\W6_TV3_GiaoDien_Va_UseCase.md -Pattern "UC-01|UC-02|UC-05|UC-06|WS_DISCONNECTED|CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, có đủ ánh xạ `UC-01/02/05/06`, 8 mã lỗi, 6 test files và các thẻ `[CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ]`.

- **Bước 3 — Tạo kịch bản quay video demo & danh sách 12 ảnh chụp (`demo/DEMO_SCRIPT_TV3.md`)**
  - `[Thao tác]`: Tạo thư mục `demo/` (nếu chưa có) và tạo file `demo/DEMO_SCRIPT_TV3.md` theo nguyên trạng **PHẦN C — Mục C.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\demo\DEMO_SCRIPT_TV3.md | Select-Object Name, Length
    Select-String -Encoding UTF8 -Path D:\A_Code\ai-team4-project\demo\DEMO_SCRIPT_TV3.md -Pattern "Phân cảnh B1|Phân cảnh B2|Phân cảnh B3|Phân cảnh B4|Phân cảnh B5|Phân cảnh B6|409 CONFLICT|afterSeq|SC_DEMO_12\.png"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, phủ đủ B1–B6, Claim `409`, rớt WS + backfill `afterSeq` và đủ 12 ảnh `SC_DEMO_01..12.png`.

- **Bước 4 — Cập nhật `README.md` phần Frontend (`NFR-10`, `.env` `mock` vs `real`, `npm test` & `npm run build`)**
  - `[Thao tác]`: Ghi đè toàn bộ file `README.md` ở thư mục gốc theo nguyên trạng **PHẦN D — Mục D.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\README.md -Pattern "NFR-10|VITE_API_MODE=mock|VITE_API_MODE=real|npm test|npm run build|W6_TV3_GiaoDien_Va_UseCase|DEMO_SCRIPT_TV3|W6_TV3_Checklist_Nop"
    ```
  - `[Tiêu chí Pass]`: Khớp đầy đủ tất cả từ khóa hướng dẫn chạy sạch máy mới, `.env`, lệnh test/build và tài liệu W6.

- **Bước 5 — Tạo checklist tổng hợp `AI_Usage_Log` W1–W6 (`AI_Usage_Log/W6_TV3_Checklist_Nop.md`)**
  - `[Thao tác]`: Tạo file `AI_Usage_Log/W6_TV3_Checklist_Nop.md` theo nguyên trạng **PHẦN C — Mục C.3**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W6_TV3_Checklist_Nop.md | Select-Object Name, Length
    Select-String -Encoding UTF8 -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W6_TV3_Checklist_Nop.md -Pattern "W1_TV3_LeTriAnh_Log|W6_TV3_LeTriAnh_Log|Lê Bá Tùng Dương|Cols=11/11"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, phủ đủ W1–W6, 11 cột chuẩn và thông tin bàn giao TV4 (Lê Bá Tùng Dương).

- **Bước 6 — Khởi tạo thư mục ảnh chụp trống `demo/screenshots/` (sẵn sàng để TV3 lưu ảnh thật)**
  - `[Thao tác]`:
    ```powershell
    New-Item -ItemType Directory -Force -Path D:\A_Code\ai-team4-project\demo\screenshots | Out-Null
    ```
  - `[Tiêu chí Pass]`: Thư mục `demo/screenshots/` tồn tại.

- **Bước 7 — Checkpoint Giai đoạn 2 (Đối chiếu chéo 12 mã ảnh `SC_DEMO_01..12` & không bịa số liệu)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    $reportPlaceholders = (Select-String -Encoding UTF8 -Path reports\W6_TV3_GiaoDien_Va_UseCase.md -Pattern "CẦN TV3 CHÈN ẢNH & SỐ LIỆU THỰC TẾ").Count
    $demoShots = (Select-String -Encoding UTF8 -Path demo\DEMO_SCRIPT_TV3.md -Pattern "SC_DEMO_\d{2}\.png" -AllMatches).Matches.Value | Sort-Object -Unique
    Write-Output "ReportPlaceholders=$reportPlaceholders | UniqueDemoShots=$($demoShots.Count)"
    ```
  - `[Tiêu chí Pass]`: `ReportPlaceholders >= 10` (mọi số liệu/ảnh thật được đánh dấu rõ, không tự bịa) và `UniqueDemoShots=12` (`SC_DEMO_01.png` → `SC_DEMO_12.png`).

---

### Giai đoạn 3: Nghiệm thu Đóng băng `frontend/` & Bảo mật Tĩnh (Bước 8–10)

- **Bước 8 — Xác minh `frontend/` bất biến 100% trong Tuần 6 (Gate Mục 13.3)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    git status --short frontend/
    ```
  - `[Tiêu chí Pass]`: Không có bất kỳ file mới hoặc chỉnh sửa tính năng nào trong `frontend/src/`, `frontend/package.json`, `frontend/vite.config.ts`, `frontend/.env.example` phát sinh từ phiên Tuần 6.

- **Bước 9 — Chạy lại trọn bộ kiểm chứng Frontend (`tsc`, `vitest`, `vite build`)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`: Exit code `0` cả 3 lệnh; `6 passed` test files / `39 passed` tests; `frontend/dist/` build sạch.

- **Bước 10 — Chạy lại rà soát bảo mật tĩnh Frontend (`NFR-05`, `NFR-08`)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    $srcFiles = Get-ChildItem frontend\src -Recurse -Include *.ts,*.tsx
    $xss = $srcFiles | Select-String -Pattern "dangerouslySetInnerHTML|innerHTML|eval\("
    $urlTok = $srcFiles | Select-String -Pattern "\?.*token=|&token="
    $logs = $srcFiles | Select-String -Pattern "console\.log"
    Write-Output "XSS=$(@($xss).Count) | UrlToken=$(@($urlTok).Count) | ConsoleLog=$(@($logs).Count)"
    ```
  - `[Tiêu chí Pass]`: `XSS=0 | UrlToken=0 | ConsoleLog=0`.

---

### Giai đoạn 4: Ghi Nhật ký AI Tuần 6 & Rà soát Tự động W1–W6 (Bước 11–12)

- **Bước 11 — Tạo & Cập nhật `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md`**
  - `[Thao tác]`:
    1. Tạo file `AI_Usage_Log/W6_TV3_LeTriAnh_Log.md` theo nguyên trạng **PHẦN C — Mục C.4**.
    2. Điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của **Bước 8, Bước 9, Bước 10** vào dòng `AI-W6-TV3-002`.
    3. **Tuyệt đối giữ nguyên** mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W6_TV3_LeTriAnh_Log.md
    Select-String -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W6_TV3_LeTriAnh_Log.md -Pattern "AI-W6-TV3-001|AI-W6-TV3-002"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, đủ 11 cột chuẩn và có đủ 2 mã `AI-W6-TV3-001`, `AI-W6-TV3-002`.

- **Bước 12 — Checkpoint Cuối: Chạy script tự động kiểm tra đủ 6 file `AI_Usage_Log` W1–W6**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    foreach ($w in 1..6) {
      $path = "AI_Usage_Log\W${w}_TV3_LeTriAnh_Log.md"
      if (-not (Test-Path $path)) { Write-Output "[THIEU FILE] $path"; continue }
      $content = Get-Content $path -Raw -Encoding UTF8
      $headerLine = (Get-Content $path -Encoding UTF8 | Where-Object { $_ -match '^\| Mã tương tác \|' } | Select-Object -First 1)
      $colCount = if ($headerLine) { ($headerLine.Trim('|').Split('|')).Count } else { 0 }
      $tv3Todo = ([regex]::Matches($content, '\[CẦN TV3')).Count
      $workerTodo = ([regex]::Matches($content, '\[Worker Model')).Count
      Write-Output ("W{0}: Cols={1}/11 | ConPlaceholderTV3={2} | ConPlaceholderWorker={3}" -f $w, $colCount, $tv3Todo, $workerTodo)
    }
    ```
  - `[Tiêu chí Pass]`:
    1. Cả 6 file `W1` → `W6` đều tồn tại và đạt **`Cols=11/11`**.
    2. Toàn bộ **`ConPlaceholderWorker=0`** (Worker Model đã điền đủ thông tin thực thi thực tế ở mọi tuần).
    3. Các ô `ConPlaceholderTV3 > 0` được bàn giao nguyên vẹn cho **TV3 (Lê Trí Anh)** tự đọc hiểu, chụp ảnh, chạy nghiệm thu và điền trung thực trước khi gửi **TV4 (Lê Bá Tùng Dương)** tổng hợp.
