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
