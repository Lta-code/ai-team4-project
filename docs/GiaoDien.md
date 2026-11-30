# KẾ HOẠCH TRIỂN KHAI GIAO DIỆN (`GiaoDien.md`)

> **Tài liệu nguồn:** `UI_REDESIGN_SPEC.md`  
> **Đối tượng thực thi:** AI Coding Agent (`Main Agent`)  
> **Nguyên tắc chung:** Thực hiện **tuần tự từng Phase**, đánh dấu hoàn thành từng task và chạy kiểm tra build/test ở cuối mỗi Phase trước khi chuyển sang Phase tiếp theo.

---

## 0. QUY TẮC BẮT BUỘC TRƯỚC KHI CODE (GUARDRAILS)

1. **Đọc trước khi sửa:** Trước khi chỉnh bất kỳ component nào, phải đọc toàn bộ file đó và file test liên quan trong `frontend/src/`.
2. **Tuyệt đối KHÔNG sửa tầng logic & API:** Không thay đổi chữ ký hàm, kiểu dữ liệu, payload hoặc luồng xử lý trong:
   - `frontend/src/**/contracts.ts`
   - `frontend/src/**/httpClient.ts`
   - `frontend/src/**/stompClient.ts`
   - `frontend/src/**/staffApiClient.ts`
3. **Bảo toàn kiểm thử (Test Safety):** Giữ nguyên toàn bộ `data-testid`, `aria-label`, `role`, và các nhãn text quan trọng đang được Vitest / `@testing-library/react` query.
4. **Không thêm thư viện nặng không cần thiết:** Tận dụng tối đa `lucide-react` và CSS/Tailwind đang có sẵn trong `package.json`.

---

## PHASE 1: NỀN TẢNG DESIGN TOKENS & TYPOGRAPHY

**Mục tiêu:** Thiết lập hệ màu sáng sạch kiểu `fin.ai`, bộ font chữ (Serif + Sans + Mono) và các class tiện ích dùng chung.

### Danh sách nhiệm vụ
- [ ] **Task 1.1 — Nạp font chữ trong `frontend/index.html`:**
  - Thêm Google Fonts cho `Playfair Display` (weight 500, 600), `Inter` (400, 500, 600, 700) và `JetBrains Mono` (400, 500).
  - Cập nhật `<title>` trang cho rõ nét là hệ thống Trợ lý AI Tư vấn & CSKH.
- [ ] **Task 1.2 — Khai báo CSS Variables trong file CSS gốc (`frontend/src/index.css` hoặc file CSS chính đang import ở `main.tsx`):**
  - Định nghĩa đầy đủ các biến màu từ Mục 3.1 của `UI_REDESIGN_SPEC.md` (`--bg-canvas`, `--bg-subtle`, `--border-subtle`, `--text-primary`, `--action-primary-bg`, `--ai-accent`, và bộ màu 4 trạng thái `BOT_ACTIVE`, `WAITING_AGENT`, `AGENT_ACTIVE`, `CLOSED`, `ERROR`).
  - Định nghĩa utility class hoặc biến cho font Serif (`.font-display`), font Mono (`.font-mono`), độ bo góc và shadow chuẩn.
- [ ] **Task 1.3 — Chuẩn hóa base styles:**
  - Đặt nền mặc định `#FFFFFF`, chữ `#0A0A0A`, smooth scrolling cho liên kết neo (`html { scroll-behavior: smooth; }`).

**Kiểm chứng Phase 1:** Chạy `npm run build` trong thư mục `frontend/` đảm bảo không lỗi cú pháp CSS/HTML.

---

## PHASE 2: MẶT TIỀN KHÁCH HÀNG & DANH MỤC SẢN PHẨM (`App.tsx`)

**Mục tiêu:** Dựng giao diện khách hàng phong cách `fin.ai` với phần trưng bày sản phẩm từ `useCatalog()` và nối luồng bấm nút *"Hỏi AI về sản phẩm này"*.

### Danh sách nhiệm vụ
- [ ] **Task 2.1 — Thiết kế Top Navigation Bar:**
  - Chiều cao `64px`, `sticky top-0`, nền trắng mờ `rgba(255,255,255,0.9)` + `backdrop-filter: blur(8px)`, viền đáy `1px solid var(--border-subtle)`.
  - Bên trái: Logo + tên Trợ lý AI.
  - Ở giữa: 3 liên kết neo gọn (`Trợ lý AI`, `Danh mục sản phẩm`, `Chính sách & FAQ`).
  - Bên phải: Nút mở `QaSimulatorDrawer` (dạng ghost button gọn) + nút chuyển sang `admin-web` / `Đăng nhập Nhân viên` (viền mảnh `1px`, bo góc `6px`).
- [ ] **Task 2.2 — Dựng Editorial Hero Section (kiểu `fin.ai`):**
  - Bố cục 2 cột trên desktop, 1 cột trên mobile, padding thoáng (`72px 0 56px`).
  - Cột trái:
    - Tiêu đề lớn font Serif (`clamp(2.5rem, 5vw, 4.25rem)`, `line-height: 1.08`).
    - Đoạn mô tả ngắn 1–2 dòng về trợ lý AI tra cứu sản phẩm, tồn kho, chính sách và kết nối nhân viên.
    - 2 nút CTA: Nút đen `#0A0A0A` (**Trải nghiệm AI ngay** → mở & focus vào khung chat AI) và nút viền mảnh (**Xem danh mục sản phẩm** → cuộn xuống `#catalog`).
  - Cột phải:
    - Khối visual tông cam san hô ấm / thẻ **AI Live Preview** giới thiệu ngắn gọn 3 năng lực cốt lõi: *Phân loại Intent (fastText)*, *Trích xuất Slot sản phẩm*, *An toàn & Chuyển nhân viên (Handoff)*.
- [ ] **Task 2.3 — Dựng Khu vực Danh mục Sản phẩm (`#catalog`):**
  - Lấy dữ liệu từ `useCatalog()` (chỉ hiển thị sản phẩm `active`).
  - Thêm thanh lọc nhanh theo `category` (dạng pill) và ô tìm kiếm cục bộ theo tên/SKU.
  - Render lưới responsive (`3–4 cột` desktop, `2 cột` tablet, `1 cột` mobile, `gap: 20px`).
  - Mỗi **Product Card** gồm:
    - Badge `category` + mã `SKU` (font mono).
    - Tên sản phẩm + các thuộc tính trích từ `parseAttributes()` dạng chip nhỏ.
    - Giá VND + badge tồn kho (phân biệt rõ *Còn hàng* / *Hết hàng* / *Thiếu dữ liệu* theo `toNonNegativeNumberOrNull()`).
    - Nút ở đáy thẻ: `Sparkles` + **"Hỏi AI về sản phẩm này"**.
- [ ] **Task 2.4 — Nối luồng tương tác từ Thẻ sản phẩm sang `ChatWidget`:**
  - Tạo state/ref hoặc prop callback từ `App.tsx` truyền xuống `ChatWidget.tsx` (ví dụ: `externalPrompt` / `openTrigger`).
  - Khi bấm **"Hỏi AI về sản phẩm này"** trên thẻ sản phẩm: tự động mở rộng `ChatWidget` và gửi câu hỏi mẫu chứa tên + SKU sản phẩm đó qua đúng luồng `sendCustomerMessage()` hiện có (không sửa API).

**Kiểm chứng Phase 2:** Chạy `npm run build` và kiểm tra bấm nút trên thẻ sản phẩm mở được `ChatWidget` và đẩy đúng tin nhắn.

---

## PHASE 3: THANH CHAT AI NỔI & `ChatWidget.tsx`

**Mục tiêu:** Biến trạng thái thu gọn thành thanh chat AI nổi ở đáy màn hình giống `fin.ai` và làm sắc nét khung chat mở rộng mà không động vào logic STOMP/backfill.

### Danh sách nhiệm vụ
- [ ] **Task 3.1 — Dựng trạng thái thu gọn (Floating AI Pill Bar):**
  - Cố định ở đáy màn hình (`fixed bottom-5 right-6`, `z-index: 40`), rộng `360px–440px`, bo tròn `9999px`, nền trắng, viền `1px solid var(--border-subtle)`, đổ bóng mềm.
  - Gồm ô nhập liệu trực tiếp (`placeholder="Hỏi AI về sản phẩm, giá, tồn kho, giao hàng..."`) + nút gửi hình tròn nền đen có icon `ArrowUp`.
  - Khi người dùng gõ và nhấn Enter (hoặc bấm nút gửi): mở rộng `ChatWidget` và gửi ngay nội dung đó.
  - Hiển thị 2–3 chip gợi ý bấm nhanh gọn phía trên thanh pill khi chưa mở: `"Tai nghe dưới 300k"`, `"Phí giao hàng"`, `"Kiểm tra đơn #DH123"`.
- [ ] **Task 3.2 — Tinh chỉnh Header & Status Pill của `ChatWidget` khi mở rộng:**
  - Kích thước `420px × 600px` (responsive theo viewport), bo góc `16px`.
  - Hiển thị Status Pill đổi màu theo 4 trạng thái (`BOT_ACTIVE` Indigo, `WAITING_AGENT` Amber, `AGENT_ACTIVE` Emerald, `CLOSED` Slate).
  - Giữ nút `Gặp nhân viên` (khi `BOT_ACTIVE`) và nút thu gọn về Floating Pill Bar.
- [ ] **Task 3.3 — Tinh chỉnh Banner lỗi, Luồng tin nhắn & Footer:**
  - Giữ nguyên hiển thị `WS_DISCONNECTED` và các lỗi từ `sanitizeSafeErrorForDisplay()` dưới dạng banner gọn ngay dưới header.
  - Style phân biệt rõ 4 loại tin nhắn: `CUSTOMER` (phải, nền đen chữ trắng), `BOT` (trái, nền `#FAF9F6` viền mảnh + badge AI), `STAFF` (trái, nền xanh ngọc nhạt + nhãn Nhân viên), `SYSTEM` (giữa, chữ nhỏ).
  - Style các nút **Quick Replies** (`CLARIFY`) dạng pill viền mảnh gọn đẹp.
  - Giữ nguyên nút `Thử lại` (retry cùng `clientMessageId`) và trạng thái khóa ô nhập khi `CLOSED` (kèm nút bắt đầu hội thoại mới).

**Kiểm chứng Phase 3:** Kiểm tra cả 2 luồng (bấm từ thẻ sản phẩm + gõ trực tiếp ở thanh đáy), kiểm tra gửi tin, nhận phản hồi và thu gọn/mở rộng mượt mà.

---

## PHASE 4: TỐI ƯU KHẢ NĂNG THEO DÕI CHO `admin-web`

**Mục tiêu:** Đồng bộ bảng màu sáng sạch, tăng độ dễ đọc cho hàng đợi, `AI Inspector` và bảng CRUD mà **không đại tu bố cục hay đổi chức năng**.

### Danh sách nhiệm vụ
- [ ] **Task 4.1 — `AdminLogin`:**
  - Căn giữa trên nền `#FAF9F6`, thẻ trắng bo góc `12px`, viền mảnh `1px`, nút đăng nhập đen `#0A0A0A`, thông báo lỗi rõ ràng.
- [ ] **Task 4.2 — `AdminDashboard` (Cột Queue & Khung Chat):**
  - Đồng bộ badge trạng thái 4 màu chuẩn từ Phase 1 để nhân viên quét mắt là thấy ngay ca `WAITING_AGENT` (vàng) và cảnh báo Hard Safety Override.
  - Nút **Claim** dùng style nút chính đen `#0A0A0A`; đảm bảo banner/toast báo lỗi `409 CONFLICT` nổi bật (tông đỏ `--status-error-bg/text`).
  - Đồng bộ style bong bóng tin nhắn với `ChatWidget`.
- [ ] **Task 4.3 — Làm nổi bật `AI Inspector`:**
  - Hiển thị **Intent** (`formatIntentLabel()`) dạng badge Indigo.
  - Hiển thị **Confidence** bằng số font monospace kèm thanh tiến trình (progress bar) đổi màu trực quan theo ngưỡng.
  - Hiển thị **Decision** (`AUTO_REPLY` / `CLARIFY` / `HANDOFF`), **Model Version** và **Slots** dạng thẻ key-value gọn gàng.
- [ ] **Task 4.4 — `FaqManager`, Quản lý sản phẩm (`useAdminCatalog`) & `QaSimulatorDrawer`:**
  - Đồng bộ bảng dữ liệu nền trắng, viền mảnh, hover hàng nhẹ, badge `is_active` xanh/xám rõ ràng.
  - Giữ nguyên form validation (`400 VALIDATION_ERROR`) hiển thị rõ cạnh từng input.
  - Đồng bộ màu sắc nhẹ cho `QaSimulatorDrawer` để khớp tổng thể khi mở trong video demo.

**Kiểm chứng Phase 4:** Kiểm tra chuyển đổi qua lại giữa các tab trong `AdminDashboard`, kiểm tra hiển thị `AI Inspector` và `QaSimulatorDrawer`.

---

## PHASE 5: KIỂM THỬ HỒI QUY & NGHIỆM THU CUỐI

**Mục tiêu:** Đảm bảo giao diện mới không làm gãy bất kỳ test hay luồng nghiệp vụ nào.

### Danh sách nhiệm vụ
- [ ] **Task 5.1 — Chạy kiểm tra tự động:**
  - Chạy `npm run build` (TypeScript + Vite build) → **0 lỗi**.
  - Chạy `npm test` (Vitest) → **100% test pass**. Nếu có test fail do thay đổi text/selector nhỏ, cập nhật lại đúng `data-testid`/`aria-label` ở component thay vì xóa test.
- [ ] **Task 5.2 — Rà soát checklist thủ công:**
  - [ ] Trang khách hàng hiển thị đúng chất `fin.ai` (Hero serif, Catalog rõ, Floating AI Bar ở đáy).
  - [ ] Luồng 1: Bấm *"Hỏi AI về sản phẩm này"* → mở chat và gửi đúng SKU/tên sản phẩm.
  - [ ] Luồng 2: Gõ trực tiếp vào thanh chat nổi hoặc bấm chip gợi ý → mở chat và gửi bình thường.
  - [ ] Trang quản trị dễ theo dõi 4 trạng thái, `AI Inspector` rõ ràng, không vỡ layout trên màn hình `1440×900` và `1280×720`.

---

## PROMPT MẪU ĐỂ GIAO VIỆC CHO ANTIGRAVITY (`Main Agent`)

```text
Hãy đọc kỹ file `UI_REDESIGN_SPEC.md` và `GiaoDien.md` (kèm ảnh tham khảo `fin.ai` nếu có).
Thực hiện nâng cấp giao diện Frontend theo đúng thứ tự từ Phase 1 đến Phase 5 trong `GiaoDien.md`.
Yêu cầu bắt buộc:
1. Tuyệt đối không sửa logic API/STOMP trong contracts.ts, httpClient.ts, stompClient.ts, staffApiClient.ts.
2. Giữ nguyên các data-testid và aria-label để không làm hỏng bộ test.
3. Sau khi hoàn thành, chạy `npm run build` và `npm test` trong thư mục `frontend/` và báo cáo kết quả từng Phase.
```