# UI REDESIGN SPECIFICATION — `ai-team4-project` (Frontend)

> **Mục tiêu:** Tài liệu đặc tả kỹ thuật và thiết kế giao diện dành cho AI Coding Agent (Antigravity `Main Agent`) để nâng cấp giao diện Frontend (`frontend/src/`) theo phong cách **Editorial AI-First** lấy cảm hứng từ `fin.ai`, làm nổi bật AI là trọng tâm của hệ thống nhưng **tuyệt đối không làm vỡ logic lõi, API contract, STOMP real-time và bộ kiểm thử hiện có**.

---

## 1. Bối cảnh & Mục tiêu (Overview & Goals)

* **Dự án:** AI Chatbot hỗ trợ tư vấn và chăm sóc khách hàng trên website (`ai-team4-project`, React 18 + TypeScript + Vite + `lucide-react` + `@stomp/stompjs` + Vitest).
* **Yêu cầu cốt lõi:**
  1. **Mặt tiền khách hàng (`widget-web`):** Khoác giao diện sáng sạch, sang trọng kiểu `fin.ai` (tiêu đề serif sắc nét, nền sáng thoáng, nút đen tương phản cao, danh mục sản phẩm gọn gàng và **thanh chat AI nổi ở đáy màn hình**).
  2. **Tương tác kép (Dual Flow):** Hỗ trợ đồng thời:
     * **Luồng gắn sản phẩm:** Khách xem thông tin sản phẩm trong danh mục và bấm nút *"Hỏi AI về sản phẩm này"* để mở khung chat và gửi trực tiếp câu hỏi tra cứu giá/tồn kho/thông số qua AI.
     * **Luồng hỏi tự do:** Khách gõ trực tiếp hoặc bấm gợi ý nhanh ở thanh chat AI nổi bên dưới để bật `ChatWidget` và trò chuyện với bot.
  3. **Màn hình quản trị (`admin-web`):** Không đại tu bố cục hay thêm chức năng mới; chỉ chuẩn hóa màu sắc, khoảng cách, badge trạng thái và độ tương phản để **dễ theo dõi hàng đợi (Queue), luồng chat real-time và `AI Inspector`**.

---

## 2. Phạm vi & Ràng buộc cứng (Scope & Hard Constraints)

### 2.1. Trong phạm vi (In-Scope)
* Hệ thống Design Tokens & CSS toàn cục (`index.css` / CSS variables / Tailwind classes nếu đang dùng).
* Giao diện khách hàng: `App.tsx`, phần trưng bày Catalog (`useCatalog`), thanh chat nổi ở đáy màn hình và `ChatWidget.tsx`.
* Tinh chỉnh thẩm mỹ & khả năng đọc cho `AdminLogin`, `AdminDashboard` (Queue, Chat, `AI Inspector`), `FaqManager`, quản lý sản phẩm (`useAdminCatalog`) và `QaSimulatorDrawer`.

### 2.2. Ngoài phạm vi & Ràng buộc bất biến (Out-of-Scope & Invariants)
* **KHÔNG** chỉnh sửa Backend, Database, mô hình fastText hay thêm endpoint mới.
* **KHÔNG** thay đổi chữ ký hàm, kiểu dữ liệu, payload hoặc luồng xử lý trong:
  * `contracts.ts`
  * `httpClient.ts`
  * `stompClient.ts`
  * `staffApiClient.ts`
* **KHÔNG** thay đổi logic nghiệp vụ:
  * Idempotency (`clientMessageId`), thứ tự `sequence_no`, REST backfill `afterSeq` và `mergeWidgetMessages()`.
  * State machine 4 trạng thái: `BOT_ACTIVE`, `WAITING_AGENT`, `AGENT_ACTIVE`, `CLOSED`.
  * Hard Safety Override (`#DH` / khiếu nại → `WAITING_AGENT`), Atomic Claim `409 CONFLICT`, Bot Race Guard (`BR-CT-04`).
  * Ma trận xử lý 8 mã lỗi Mục 8.4 (`400`, `401`, `403`, `404`, `409`, `429`, `503`, `WS_DISCONNECTED`).
* **KHÔNG** xóa hoặc đổi các `data-testid`, `aria-label`, text/role quan trọng đang được sử dụng bởi bộ test Vitest + `@testing-library/react`.

---

## 3. Hệ thống Thiết kế (Design System & Tokens)

Định nghĩa tập trung các biến CSS tại file stylesheet gốc để dùng thống nhất cho toàn bộ ứng dụng:

### 3.1. Bảng màu (Color Palette)
```css
:root {
  /* Surfaces */
  --bg-canvas: #FFFFFF;
  --bg-subtle: #FAF9F6;        /* Nền phụ ấm nhẹ kiểu editorial */
  --bg-surface: #FFFFFF;       /* Nền thẻ sản phẩm / panel */
  --bg-muted: #F3F4F6;         /* Nền input / hover nhẹ */

  /* Borders */
  --border-subtle: #E5E7EB;    /* Viền mảnh 1px sắc nét */
  --border-strong: #D1D5DB;

  /* Typography */
  --text-primary: #0A0A0A;     /* Đen sâu cho tiêu đề & nội dung chính */
  --text-secondary: #52525B;   /* Chữ mô tả phụ */
  --text-muted: #71717A;       /* Nhãn nhỏ, timestamp */

  /* Brand & Actions */
  --action-primary-bg: #0A0A0A;
  --action-primary-text: #FFFFFF;
  --action-primary-hover: #27272A;

  /* AI & Semantic Accents */
  --ai-accent: #EA580C;        /* Cam san hô ấm (điểm nhấn kiểu fin.ai) */
  --ai-accent-soft: #FFF7ED;
  --ai-badge-bg: #EEF2FF;      /* Tím indigo nhạt cho nhãn kỹ thuật AI */
  --ai-badge-text: #4338CA;

  /* Status Colors (dùng cho State Machine & Admin Queue) */
  --status-bot-bg: #EEF2FF;
  --status-bot-text: #3730A3;
  --status-waiting-bg: #FEF3C7;
  --status-waiting-text: #B45309;
  --status-agent-bg: #ECFDF5;
  --status-agent-text: #047857;
  --status-closed-bg: #F3F4F6;
  --status-closed-text: #4B5563;
  --status-error-bg: #FEF2F2;
  --status-error-text: #B91C1C;
}
```

### 3.2. Typography
* **Display / Hero Heading:** `'Playfair Display'` hoặc `'Instrument Serif'`, Georgia, serif (hỗ trợ tiếng Việt mượt, letter-spacing `-0.02em`, line-height `1.08`).
* **UI / Body:** `'Inter'` hoặc `'Plus Jakarta Sans'`, system-ui, sans-serif.
* **Monospace (SKU, `#DH`, Confidence %, Error Codes, Sequence):** `'JetBrains Mono'`, monospace.

### 3.3. Radii & Elevation
* **Nút bấm chính/phụ:** `border-radius: 6px` (gọn, sắc nét kiểu `fin.ai`).
* **Thẻ sản phẩm & Panel Admin:** `border-radius: 12px`, `border: 1px solid var(--border-subtle)`, shadow cực nhẹ khi hover.
* **Thanh chat AI nổi ở đáy (Floating Pill):** `border-radius: 9999px`, `box-shadow: 0 12px 32px rgba(10, 10, 10, 0.12)`, `border: 1px solid var(--border-subtle)`.
* **Khung `ChatWidget` khi mở rộng:** `border-radius: 16px`, `box-shadow: 0 20px 50px rgba(10, 10, 10, 0.16)`.

---

## 4. Đặc tả Chi tiết Theo Thành phần (Component Specification)

### 4.1. Mặt tiền Khách hàng (`App.tsx` — ViewMode: Customer)

#### A. Top Navigation Bar
* Chiều cao `64px`, nền `rgba(255, 255, 255, 0.9)` kèm `backdrop-filter: blur(8px)`, dính trên cùng (`sticky top-0`), viền đáy `1px solid var(--border-subtle)`.
* **Bên trái:** Logo + tên hệ thống AI (ví dụ: icon lưới/tia sáng + tên trợ lý).
* **Ở giữa:** Các liên kết neo gọn gàng (`Trợ lý AI`, `Danh mục sản phẩm`, `Chính sách & FAQ`).
* **Bên phải:** Nút mở `QaSimulatorDrawer` (nhỏ gọn, dạng ghost button cho demo) và nút `Đăng nhập Nhân viên / Quản trị` (viền mảnh `1px` giống nút `Intercom ->` trên `fin.ai`).

#### B. Editorial Hero Section (Phong cách `fin.ai`)
* Bố cục 2 cột (Desktop) / 1 cột (Mobile), khoảng thở rộng (`padding: 72px 0 56px`).
* **Cột trái:**
  * Tiêu đề lớn font Serif (`clamp(2.5rem, 5vw, 4.25rem)`): Nhấn mạnh trải nghiệm tư vấn sản phẩm & chăm sóc khách hàng bằng AI.
  * Mô tả ngắn (1–2 dòng) nêu rõ: tra cứu giá, tồn kho, chính sách chuẩn xác từ dữ liệu cửa hàng và kết nối nhân viên tức thì khi cần.
  * Cụm 2 nút CTA:
    * Nút chính (nền đen `#0A0A0A`, chữ trắng): **Trải nghiệm AI ngay** (bấm vào sẽ mở/focus ngay vào thanh chat AI bên dưới).
    * Nút phụ (nền trắng, viền mảnh `#D1D5DB`): **Xem danh mục sản phẩm** (cuộn mượt xuống phần Catalog).
* **Cột phải:**
  * Khối đồ họa trừu tượng tông ấm hoặc thẻ minh họa trực quan **AI Live Preview** (hiển thị ngắn gọn 3 năng lực thật của hệ thống: *Phân loại Intent bằng fastText*, *Trích xuất Slot sản phẩm*, *An toàn & Handoff nhân viên*).

#### C. Khu vực Trưng bày Danh mục Sản phẩm (Catalog Section)
* Đọc dữ liệu trực tiếp từ `useCatalog()` (hiển thị 20–30 sản phẩm demo đang `active`).
* Có thanh lọc nhanh gọn gàng theo danh mục (`category`) và ô tìm kiếm cơ bản phía trên lưới sản phẩm.
* **Lưới sản phẩm:** Responsive grid (`3–4 cột` trên desktop, `2 cột` tablet, `1 cột` mobile), `gap: 20px`.
* **Cấu trúc mỗi Thẻ sản phẩm (Product Card):**
  * Nền trắng, viền mảnh `1px solid var(--border-subtle)`, bo góc `12px`, padding `16px`.
  * Header thẻ: Badge danh mục (`category`) bên trái + Mã `SKU` (font monospace) bên phải.
  * Nội dung: Tên sản phẩm (`font-weight: 600`), các thuộc tính nổi bật từ `parseAttributes()` dạng chip nhỏ.
  * Giá & Tồn kho: Giá định dạng VND nổi bật; badge trạng thái tồn kho (Xanh: *Còn hàng* / Đỏ nhạt: *Hết hàng* hoặc *Thiếu dữ liệu* theo đúng `toNonNegativeNumberOrNull()`).
  * **Nút tương tác AI (Bắt buộc cho Luồng 1):** Nút full-width ở đáy thẻ: `Sparkles icon + "Hỏi AI về sản phẩm này"`.
    * **Hành vi khi bấm:** Mở rộng `ChatWidget` từ thanh đáy màn hình và gửi ngay câu hỏi mẫu có chứa tên/SKU sản phẩm (ví dụ: `"Cho mình hỏi giá và tình trạng còn hàng của [Tên sản phẩm] ([SKU])?"`) thông qua đúng luồng `sendCustomerMessage()` hiện có.

---

### 4.2. Thanh Chat AI Nổi & `ChatWidget.tsx`

#### A. Trạng thái thu gọn — Floating AI Bar (Kiểu `fin.ai`)
* Cố định ở đáy màn hình (`fixed bottom-5 right-6` hoặc căn giữa đáy màn hình, `z-index: 40`), chiều rộng `360px–440px` trên desktop.
* Hình dạng viên thuốc (`border-radius: 9999px`), nền trắng, viền mảnh, đổ bóng mềm.
* Gồm:
  * Ô nhập liệu trực tiếp (`placeholder="Hỏi AI về sản phẩm, giá, tồn kho, giao hàng..."`).
  * Nút gửi hình tròn nền đen/xám đậm có mũi tên lên (`ArrowUp`).
  * Khi người dùng focus vào ô nhập, gõ và nhấn Enter, hoặc bấm vào nút mở rộng → chuyển mượt sang trạng thái mở rộng `ChatWidget` và thực thi gửi tin nhắn (nếu có nội dung).
* Phía trên thanh pill (tùy chọn gọn gàng khi chưa mở): 2–3 chip gợi ý bấm nhanh cho demo (`"Tai nghe dưới 300k"`, `"Phí giao hàng"`, `"Kiểm tra đơn #DH123"`).

#### B. Trạng thái mở rộng — `ChatWidget` Panel
* Kích thước: `width: 420px` (max `calc(100vw - 32px)`), `height: 600px` (max `calc(100vh - 96px)`), bo góc `16px`, neo ở góc dưới phải.
* **Header:**
  * Hiển thị tên Trợ lý AI + **Status Pill** đổi màu rõ ràng theo trạng thái hội thoại:
    * `BOT_ACTIVE`: *"AI đang hỗ trợ"* (tông Indigo).
    * `WAITING_AGENT`: *"Đang chờ nhân viên"* (tông Amber).
    * `AGENT_ACTIVE`: *"Nhân viên đang hỗ trợ"* (tông Emerald).
    * `CLOSED`: *"Phiên đã kết thúc"* (tông Slate).
  * Nút hành động nhanh: `Gặp nhân viên` (khi đang `BOT_ACTIVE`) và nút thu gọn (`Minimize2` / `X`).
* **Banner trạng thái kết nối & lỗi:**
  * Hiển thị gọn ngay dưới header khi `WS_DISCONNECTED` (kèm trạng thái đang reconnect & REST backfill) hoặc khi phát sinh mã lỗi Mục 8.4 (dùng `sanitizeSafeErrorForDisplay()`).
* **Luồng tin nhắn (Message List):**
  * Phân biệt rõ 4 loại người gửi (`CUSTOMER` căn phải nền đen chữ trắng; `BOT` căn trái nền `#FAF9F6` viền mảnh có badge AI; `STAFF` căn trái nền xanh ngọc nhạt có nhãn Nhân viên; `SYSTEM` căn giữa chữ nhỏ).
  * Khi tin nhắn bot chứa gợi ý làm rõ (`CLARIFY` — `SC-02`): hiển thị các nút **Quick Replies** dạng pill viền mảnh để khách bấm chọn 1 chạm.
  * Hiển thị trạng thái gửi tin (`Đang gửi...`, `Đã gửi`, nút `Thử lại` giữ nguyên `clientMessageId` khi lỗi mạng).
* **Footer Input:**
  * Ô nhập liệu + nút gửi; tự động khóa và hiện nút *"Bắt đầu hội thoại mới"* khi trạng thái là `CLOSED` (`BR-08`).

---

### 4.3. Giao diện Quản trị (`admin-web` — Tối ưu Khả năng Theo dõi)

Không thay đổi cấu trúc chức năng hay tab hiện có (`AdminTab`), chỉ áp dụng lại bộ Design Tokens sáng sạch để nhân viên/giảng viên dễ quan sát:

* **`AdminLogin`:** Thẻ đăng nhập căn giữa trên nền `#FAF9F6`, viền mảnh `1px`, nút đăng nhập đen `#0A0A0A`, thông báo lỗi rõ ràng.
* **`AdminDashboard` (Bố cục 3 cột dễ quét mắt):**
  * **Cột 1 — Hàng đợi hội thoại (`Queue`):** Mỗi dòng hiển thị mã phiên rút gọn, badge trạng thái nổi bật (`WAITING_AGENT` màu vàng hổ phách dễ nhận diện ngay), thời gian cập nhật và cảnh báo rõ cho ca Hard Safety Override. Nút **Claim** nền đen nổi bật; khi dính `409 CONFLICT` hiện toast/banner cảnh báo đỏ rõ ràng và tự reload trạng thái.
  * **Cột 2 — Khung Chat Real-time:** Dùng chung style bong bóng tin nhắn với `ChatWidget`, có thanh công cụ trên cùng để Nhân viên bấm `Trả lại Bot` hoặc `Đóng phiên` (`CLOSED`) theo đúng quyền.
  * **Cột 3 — `AI Inspector`:** Trình bày dạng các thẻ thông số rõ ràng:
    * **Intent:** Badge màu Indigo dùng `formatIntentLabel()`.
    * **Confidence:** Số phần trăm (font monospace) + thanh tiến trình (progress bar) đổi màu theo ngưỡng.
    * **Decision:** Badge `AUTO_REPLY` / `CLARIFY` / `HANDOFF`.
    * **Model Version & Slots:** Hiển thị gọn dạng thẻ key-value dễ đọc khi thuyết trình.
* **Quản lý Sản phẩm & `FaqManager`:** Bảng dữ liệu nền trắng, hàng xen kẽ hover nhẹ, cột `is_active` dùng badge xanh/xám rõ ràng, form thêm/sửa có viền focus sắc nét và hiển thị lỗi validation cạnh từng field (`400 VALIDATION_ERROR`).
* **`QaSimulatorDrawer`:** Giữ nguyên toàn bộ nút mô phỏng kiểm thử, chỉ đồng bộ màu nền trắng/xám nhạt và viền mảnh để nhìn chuyên nghiệp khi mở trong video demo.

---

## 5. Kế hoạch Triển khai cho Antigravity (Execution Plan)

Yêu cầu `Main Agent` thực hiện tuần tự theo **4 bước**, kiểm tra build/test sau mỗi bước để tránh lỗi dây chuyền:

1. **Bước 1 — Design Tokens & Typography:**
   * Nạp Google Fonts (`Playfair Display` / `Instrument Serif`, `Inter`, `JetBrains Mono`) trong `index.html`.
   * Cập nhật biến CSS và style cơ bản trong file CSS gốc của `frontend/src/`.
2. **Bước 2 — Mặt tiền Khách hàng & Catalog (`App.tsx`):**
   * Dựng Topbar, Hero section phong cách `fin.ai` và lưới sản phẩm từ `useCatalog()`.
   * Nối sự kiện bấm nút *"Hỏi AI về sản phẩm này"* trên thẻ sản phẩm sang callback mở `ChatWidget` và gửi tin nhắn.
3. **Bước 3 — Thanh Chat AI Nổi & `ChatWidget.tsx`:**
   * Thiết kế lại trạng thái thu gọn thành Floating AI Pill Bar ở đáy màn hình.
   * Tinh chỉnh giao diện khung chat mở rộng, status pills, quick replies và banner lỗi mà không đổi logic `stompClient.ts` / `mergeWidgetMessages()`.
4. **Bước 4 — Tinh chỉnh `admin-web` & Kiểm thử hồi quy:**
   * Đồng bộ bảng màu, badge trạng thái và `AI Inspector` trên `AdminDashboard`, `AdminLogin`, `FaqManager`, Product CRUD và `QaSimulatorDrawer`.
   * Chạy `npm run build` và `npm test` (Vitest) để đảm bảo toàn bộ test pass 100%.

---

## 6. Tiêu chí Nghiệm thu (Acceptance Criteria)

* [ ] Mở trang khách hàng thấy ngay bố cục sáng sạch kiểu `fin.ai`: Topbar gọn, Hero serif nổi bật, lưới sản phẩm rõ ràng và thanh chat AI nổi ở đáy màn hình.
* [ ] **Luồng 1 hoạt động:** Bấm *"Hỏi AI về sản phẩm này"* trên bất kỳ thẻ sản phẩm nào → `ChatWidget` mở lên và gửi câu hỏi đúng SKU/tên sản phẩm, bot trả lời đúng theo DB.
* [ ] **Luồng 2 hoạt động:** Gõ trực tiếp vào thanh chat nổi bên dưới hoặc bấm chip gợi ý → `ChatWidget` mở lên và xử lý tin nhắn bình thường.
* [ ] **Màn hình quản trị dễ theo dõi:** Phân biệt tức thì 4 trạng thái (`BOT_ACTIVE`, `WAITING_AGENT`, `AGENT_ACTIVE`, `CLOSED`), đọc rõ Intent/Confidence/Decision trong `AI Inspector`, hiển thị rõ `409 CONFLICT` khi 2 nhân viên claim cùng lúc.
* [ ] **Không vỡ hệ thống:** `npm run build` thành công, toàn bộ test Vitest pass, các kịch bản demo B1–B6 và 8 mã lỗi Mục 8.4 hoạt động nguyên vẹn.