# ĐẶC TẢ & KẾ HOẠCH TRIỂN KHAI GIAO DIỆN v1.1.1 (`GiaoDien 1.1.1.md`)

> **Phiên bản:** 1.1.1 (Bổ sung **3-Stage Morphing Animation**, **Dark Frosted Glass Panel**, **Typewriter Placeholder** & **Session Switcher** từ `fin.ai`)
> **Đối tượng thực thi:** AI Coding Agent (`Main Agent` trên Antigravity)
> **Nguyên tắc cốt lõi:** Thực hiện tuần tự theo **5 Phase**, kiểm tra build/test ở cuối mỗi Phase và **tuyệt đối không làm thay đổi logic API, STOMP hay cấu trúc test hiện có**.

---

## 0. QUY TẮC BẮT BUỘC TRƯỚC KHI CODE (GUARDRAILS)

1. **Đọc trước khi sửa:** Đọc toàn bộ component đích và file test tương ứng trong `frontend/src/` trước khi chỉnh sửa.
2. **Bất biến tầng Logic & API (KHÔNG ĐƯỢC SỬA):**
   * `frontend/src/**/contracts.ts`
   * `frontend/src/**/httpClient.ts`
   * `frontend/src/**/stompClient.ts`
   * `frontend/src/**/staffApiClient.ts`
3. **Bảo toàn bộ kiểm thử (Vitest / Testing Library):** Giữ nguyên toàn bộ `data-testid`, `aria-label`, `role` và text/selector đang dùng trong test.
4. **Hiệu năng chuyển động (60fps):** Chỉ animate các thuộc tính GPU-friendly (`transform`, `opacity`, `max-height`, `width` có kiểm soát) với đường cong `cubic-bezier(0.22, 1, 0.36, 1)`. Tôn trọng `@media (prefers-reduced-motion: reduce)`.

---

## 1. HỆ THỐNG DESIGN TOKENS & ANIMATION (`index.css`)

### 1.1. Bảng màu & Bề mặt (Surfaces & Glassmorphism)

```css
:root {
  /* Editorial Light Surfaces (Trang chủ & Catalog) */
  --bg-canvas: #FFFFFF;
  --bg-subtle: #FAF9F6;
  --bg-surface: #FFFFFF;
  --bg-muted: #F3F4F6;
  --border-subtle: #E5E7EB;
  --border-strong: #D1D5DB;

  /* Typography */
  --text-primary: #0A0A0A;
  --text-secondary: #52525B;
  --text-muted: #71717A;

  /* Brand & Actions */
  --action-primary-bg: #0A0A0A;
  --action-primary-text: #FFFFFF;
  --action-primary-hover: #27272A;

  /* AI Accents */
  --ai-accent: #EA580C;
  --ai-accent-soft: #FFF7ED;
  --ai-badge-bg: #EEF2FF;
  --ai-badge-text: #4338CA;

  /* fin.ai Dark Frosted Glass (Khung Chat & Gợi ý nổi) */
  --glass-dark-bg: rgba(38, 34, 31, 0.80);
  --glass-dark-elevated: rgba(48, 43, 39, 0.88);
  --glass-pill-bg: rgba(68, 56, 48, 0.82);
  --glass-pill-hover: rgba(88, 72, 62, 0.92);
  --glass-border: rgba(255, 255, 255, 0.16);
  --glass-text-primary: #FFFFFF;
  --glass-text-secondary: rgba(255, 255, 255, 0.78);
  --glass-bubble-user: rgba(255, 255, 255, 0.16);
  --glass-bubble-bot: rgba(255, 255, 255, 0.08);

  /* State Machine & Admin Queue Colors */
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

  /* Motion Curves */
  --ease-fin: cubic-bezier(0.22, 1, 0.36, 1);
  --dur-morph: 360ms;
  --dur-stagger: 60ms;
}
```

### 1.2. Typography & Radii

* **Hero / Display Serif:** `'Playfair Display'`, Georgia, serif (`letter-spacing: -0.02em`, `line-height: 1.08`).
* **UI / Body:** `'Inter'`, system-ui, sans-serif.
* **Monospace (SKU, `#DH`, Confidence %, Sequence):** `'JetBrains Mono'`, monospace.
* **Radii:** Nút bấm `6px` | Thẻ sản phẩm `12px` | Khung chat kính mờ `20px` | Thanh nhập & chip gợi ý `9999px`.

---

## 2. ĐẶC TẢ CƠ CHẾ 3-STAGE MORPHING CHAT (`fin.ai` Style)

Thanh chat AI nổi cố định ở góc dưới bên phải (`fixed bottom-5 right-6`, `z-index: 50`) chuyển đổi mượt mà giữa **3 trạng thái**:

### Stage 1: Collapsed Floating Pill (Thu gọn ban đầu)
* **Hình dáng:** Viên thuốc trắng tinh (`#FFFFFF`), `height: 52px`, `width: 340px` (tự co giãn nhẹ trên mobile), `border-radius: 9999px`, `box-shadow: 0 10px 30px rgba(0, 0, 0, 0.12)`, `border: 1px solid var(--border-subtle)`.
* **Nội dung & Typewriter Effect:**
  * Khi người dùng chưa nhập chữ, hiển thị hiệu ứng **Typewriter** tự động gõ và xóa luân phiên các câu gợi ý mẫu (kèm con trỏ nhấp nháy mảnh):
    1. `"Hỏi bất cứ điều gì về sản phẩm..."`
    2. `"Tai nghe Bluetooth dưới 300k..."`
    3. `"Phí giao hàng và đổi trả..."`
    4. `"Tiếp tục cuộc trò chuyện..."` *(nếu `messages.length > 0`)*
  * Bên phải là nút tròn nền xám nhạt/đen chứa icon mũi tên lên (`ArrowUp`).
* **Chuyển tiếp:** Khi người dùng click/focus vào thanh pill → chuyển mượt (`360ms var(--ease-fin)`) sang **Stage 2** (nếu chưa có tin nhắn) hoặc **Stage 3** (nếu đã có lịch sử hội thoại).

### Stage 2: Expanded Input + Floating Suggestion Pills (Mở nhẹ khi chưa có tin nhắn)
* **Thanh nhập đáy:** Giãn chiều ngang từ `340px` → `460px` (max `calc(100vw - 32px)`), vẫn giữ dạng viên thuốc trắng (`border-radius: 9999px`), focus thẳng vào `<input>` thật.
* **3 Chip Gợi Ý Kính Mờ Trồi Lên (Staggered Reveal):**
  * Nằm xếp dọc ngay phía trên thanh nhập (`gap: 8px`, căn lề trái theo thanh nhập).
  * Style kính mờ tối màu: `background: var(--glass-pill-bg)`, `backdrop-filter: blur(16px)`, `border: 1px solid var(--glass-border)`, `color: #FFFFFF`, `border-radius: 9999px`, `padding: 10px 18px`.
  * Hiệu ứng xuất hiện lần lượt (`opacity: 0 → 1`, `translateY(12px) → translateY(0)`, trễ `0ms`, `60ms`, `120ms`).
  * Nội dung 3 chip mẫu phục vụ demo:
    1. `"Tai nghe nào dưới 300k?"` *(Demo `PRODUCT_SEARCH`)*
    2. `"Shop giao hàng trong mấy ngày?"` *(Demo `SHIPPING_POLICY`)*
    3. `"Đơn #DH123 của tôi ở đâu?"` *(Demo Hard Safety Override -> `WAITING_AGENT`)*
* **Chuyển tiếp:** Khi người dùng bấm 1 trong 3 chip gợi ý, nhấn `Enter` gửi tin nhắn, hoặc bấm nút *"Hỏi AI về sản phẩm này"* trên thẻ sản phẩm → chuyển mượt sang **Stage 3**.

### Stage 3: Full Dark Frosted Glass Conversation Panel (Khung chat mở rộng)
* **Cấu trúc 2 khối tách biệt nhẹ (giống hệt video `fin.ai`):**
  1. **Khối Hội Thoại Kính Mờ Tối (Phía trên):**
     * Kích thước: `width: 460px` (max `calc(100vw - 32px)`), `height: 480px` (max `calc(100vh - 150px)`).
     * Nền kính mờ tối: `background: var(--glass-dark-bg)`, `backdrop-filter: blur(24px) saturate(140%)`, `-webkit-backdrop-filter: blur(24px)`, `border: 1px solid var(--glass-border)`, `border-radius: 20px`, `box-shadow: 0 24px 60px rgba(0, 0, 0, 0.28)`.
     * Hiệu ứng mở: `transform-origin: bottom right`, scale nhẹ từ `0.94 → 1` kèm fade-in `360ms var(--ease-fin)`.
  2. **Thanh Nhập Viên Thuốc Trắng (Nằm rời ngay dưới khối kính mờ, cách `10px`):**
     * Giữ nguyên thanh pill trắng `height: 52px`, `border-radius: 9999px` bên dưới, tạo cảm giác thanh nhập liệu nâng đỡ toàn bộ khung hội thoại.
* **Header bên trong Khối Kính Mờ:**
  * **Bên trái — Dropdown Hội Thoại & Trạng Thái:**
    * Hiển thị Icon lưới AI + tiêu đề hội thoại hiện tại (ví dụ: `"Trợ lý AI"` hoặc tóm tắt câu hỏi đầu tiên) + mũi tên nhỏ `⌄` + **Status Pill** (`BOT_ACTIVE` / `WAITING_AGENT` / `AGENT_ACTIVE` / `CLOSED`).
    * Khi bấm vào tiêu đề này → mở popover kính mờ (`var(--glass-dark-elevated)`) cho phép xem phiên hiện tại và bấm nút **`+ Hội thoại mới`** (gọi lại luồng tạo `guest-session` mới an toàn mà không làm mất lịch sử cũ ở DB).
  * **Bên phải:**
    * Nút nhỏ `Gặp nhân viên` (hiển thị khi `BOT_ACTIVE`).
    * Nút thu gọn `ChevronDown` (`∨`) → thu mượt toàn bộ khung kính mờ về lại **Stage 1** (`Collapsed Floating Pill`).
* **Luồng Tin Nhắn & Banner trên Nền Kính Mờ:**
  * Banner `WS_DISCONNECTED` hoặc lỗi Mục 8.4 (`sanitizeSafeErrorForDisplay()`) hiển thị gọn ngay dưới header với nền mờ cảnh báo rõ chữ.
  * **Tin nhắn `CUSTOMER`:** Căn phải, nền `var(--glass-bubble-user)`, chữ trắng `#FFFFFF`, bo góc `16px`.
  * **Tin nhắn `BOT`:** Căn trái, nền `var(--glass-bubble-bot)`, viền mảnh `1px solid var(--glass-border)`, chữ trắng `#FFFFFF`, có nhãn nhỏ AI.
  * **Tin nhắn `STAFF`:** Căn trái, viền trái nhấn màu xanh ngọc `#34D399`, có nhãn *"Nhân viên hỗ trợ"*.
  * **Tin nhắn `SYSTEM` & Dải phân cách `"Mới"`:** Căn giữa, chữ mờ `rgba(255,255,255,0.65)`.
  * **Quick Replies (`CLARIFY`):** Các nút pill viền sáng mờ để khách bấm chọn 1 chạm.
  * Khi `CLOSED`: Khóa ô nhập ở thanh pill trắng bên dưới và hiển thị nút `"Bắt đầu hội thoại mới"`.

---

## 3. KẾ HOẠCH PHÂN RÃ NHIỆM VỤ THEO PHASE

### PHASE 1: DESIGN TOKENS, GOOGLE FONTS & GLASSMORPHISM UTILITIES
* [ ] **Task 1.1:** Nạp Google Fonts (`Playfair Display`, `Inter`, `JetBrains Mono`) trong `frontend/index.html`.
* [ ] **Task 1.2:** Khai báo đầy đủ biến màu (bao gồm `--glass-dark-bg`, `--glass-pill-bg`, `--ease-fin`) và các class animation (`@keyframes finPanelIn`, `@keyframes finChipSlideUp`, `@keyframes cursorBlink`) trong file CSS gốc (`frontend/src/index.css`).
* [ ] **Task 1.3:** Đảm bảo hỗ trợ `@media (prefers-reduced-motion: reduce)` tắt chuyển động phức tạp khi hệ điều hành yêu cầu.
* **Gate Phase 1:** Chạy `npm run build` thành công.

### PHASE 2: MẶT TIỀN KHÁCH HÀNG (`App.tsx`) & DANH MỤC SẢN PHẨM
* [ ] **Task 2.1:** Dựng **Top Navigation Bar** (`64px`, `sticky top-0`, nền trắng mờ `backdrop-filter: blur(8px)`), gồm Logo AI bên trái, 3 link neo ở giữa (`Trợ lý AI`, `Danh mục sản phẩm`, `Chính sách & FAQ`), nút mở `QaSimulatorDrawer` và nút `Đăng nhập Nhân viên` viền mảnh bên phải.
* [ ] **Task 2.2:** Dựng **Editorial Hero Section** 2 cột phong cách `fin.ai`:
  * Cột trái: Tiêu đề Serif cỡ lớn (`clamp(2.5rem, 5vw, 4.25rem)`), mô tả ngắn gọn, nút đen `#0A0A0A` (**Trải nghiệm AI ngay** → chuyển thanh chat sang Stage 2/3 và focus input) và nút viền trắng (**Xem danh mục sản phẩm** → cuộn mượt tới `#catalog`).
  * Cột phải: Khối visual tông cam san hô ấm (`#EA580C`) hoặc thẻ minh họa 3 năng lực AI thực tế (*fastText Intent*, *Slot Extraction*, *Safe Handoff*).
* [ ] **Task 2.3:** Dựng **Catalog Section (`#catalog`)** lấy dữ liệu từ `useCatalog()`:
  * Bộ lọc nhanh theo `category` và ô tìm kiếm tên/SKU.
  * Lưới thẻ sản phẩm responsive (`3–4 cột` desktop, `2 cột` tablet, `1 cột` mobile).
  * Mỗi thẻ hiển thị: Badge `category`, mã `SKU` (font mono), tên sản phẩm, thuộc tính từ `parseAttributes()`, giá VND, badge tồn kho (`toNonNegativeNumberOrNull()`) và nút **`Sparkles` + "Hỏi AI về sản phẩm này"**.
* [ ] **Task 2.4:** Nối sự kiện bấm **"Hỏi AI về sản phẩm này"** trên thẻ sản phẩm → mở thẳng `ChatWidget` sang **Stage 3** và gọi `sendCustomerMessage()` với câu hỏi chứa tên + SKU sản phẩm.
* **Gate Phase 2:** Chạy `npm run build` và kiểm tra bấm nút trên sản phẩm mở đúng khung chat kính mờ và gửi tin.

### PHASE 3: TRIỂN KHAI `ChatWidget.tsx` VỚI 3-STAGE MORPHING ANIMATION
* [ ] **Task 3.1:** Quản lý state giao diện hiển thị trong `ChatWidget.tsx` (`chatStage: 'collapsed' | 'suggestions' | 'expanded'`) tách biệt hoàn toàn với state hội thoại/STOMP để không ảnh hưởng logic reconnect hay `mergeWidgetMessages()`.
* [ ] **Task 3.2:** Dựng **Stage 1 (Collapsed Pill)** với hiệu ứng **Typewriter** tự gõ chữ gợi ý khi `chatStage === 'collapsed'` và input rỗng.
* [ ] **Task 3.3:** Dựng **Stage 2 (Expanded Input + 3 Floating Dark Glass Pills)** xuất hiện tuần tự (staggered animation) khi click/focus vào thanh pill lúc chưa có tin nhắn.
* [ ] **Task 3.4:** Dựng **Stage 3 (Dark Frosted Glass Panel + Detached White Pill Input)** với hiệu ứng morph mượt mà `360ms`, nút thu gọn `∨` về Stage 1, và popover **`+ Hội thoại mới`** ở góc trên bên trái khung chat.
* [ ] **Task 3.5:** Tinh chỉnh hiển thị 4 loại tin nhắn (`CUSTOMER`, `BOT`, `STAFF`, `SYSTEM`), Quick Replies (`CLARIFY`), nút Retry (`clientMessageId`) và banner lỗi Mục 8.4 trên nền kính mờ tối đảm bảo độ tương phản chữ dễ đọc.
* **Gate Phase 3:** Kiểm tra mượt mà toàn bộ vòng đời: Stage 1 (Typewriter) → Stage 2 (3 chip nổi) → Stage 3 (Khung kính mờ) → Thu gọn `∨` → `+ Hội thoại mới` → Bấm từ thẻ sản phẩm.

### PHASE 4: TỐI ƯU KHẢ NĂNG THEO DÕI CHO `admin-web`
* [ ] **Task 4.1:** Đồng bộ style sáng sạch, viền mảnh, nút đen `#0A0A0A` cho `AdminLogin`.
* [ ] **Task 4.2:** Chuẩn hóa badge 4 trạng thái (`BOT_ACTIVE`, `WAITING_AGENT` vàng nổi bật, `AGENT_ACTIVE` xanh ngọc, `CLOSED` xám) và cảnh báo `409 CONFLICT` trong `AdminDashboard`.
* [ ] **Task 4.3:** Làm rõ thẻ thông số trong **`AI Inspector`** (Intent badge, Confidence % font monospace + thanh progress bar, Decision badge, Model Version, Slots).
* [ ] **Task 4.4:** Đồng bộ bảng dữ liệu & form validation cho `FaqManager`, quản lý sản phẩm (`useAdminCatalog`) và `QaSimulatorDrawer`.
* **Gate Phase 4:** Kiểm tra trực quan các tab `AdminDashboard`, `AI Inspector` và `QaSimulatorDrawer`.

### PHASE 5: KIỂM THỬ HỒI QUY & NGHIỆM THU CUỐI
* [ ] **Task 5.1:** Chạy `npm run build` trong `frontend/` → **0 lỗi TypeScript / Vite**.
* [ ] **Task 5.2:** Chạy `npm test` (Vitest) → **100% test pass**. Nếu test query theo role/label bị ảnh hưởng bởi animation ẩn/hiện, bổ sung `aria-label` / `data-testid` chuẩn thay vì xóa test.
* [ ] **Task 5.3:** Rà soát checklist nghiệm thu trên cả desktop (`1440×900`) và laptop (`1280×720`), xác nhận lớp `backdrop-filter: blur` hiển thị rõ nét trên nền trang sáng.

---

## 4. PROMPT MẪU ĐỂ GIAO VIỆC CHO ANTIGRAVITY (`Main Agent`)

```text
Hãy đọc kỹ file `GiaoDien 1.1.1.md` và xem video/ảnh tham khảo `fin.ai` đính kèm.
Thực hiện nâng cấp giao diện Frontend theo đúng thứ tự từ Phase 1 đến Phase 5 trong `GiaoDien 1.1.1.md`.
Đặc biệt chú trọng:
1. Cơ chế 3-Stage Morphing Animation của thanh chat ở góc dưới phải (Stage 1: Pill trắng có Typewriter -> Stage 2: Giãn ngang + 3 chip gợi ý kính mờ trồi lên -> Stage 3: Bung mượt thành khung kính mờ tối màu `backdrop-filter: blur` tách rời thanh nhập trắng bên dưới, có nút thu gọn `v` và menu `+ Hội thoại mới`).
2. Tuyệt đối KHÔNG sửa logic API/STOMP trong contracts.ts, httpClient.ts, stompClient.ts, staffApiClient.ts.
3. Giữ nguyên toàn bộ data-testid và aria-label để không làm hỏng bộ test.
4. Sau khi hoàn thành, chạy `npm run build` và `npm test` trong thư mục `frontend/` và báo cáo kết quả.
```