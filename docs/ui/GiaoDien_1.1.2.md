# ĐẶC TẢ SỬA LỖI & NÂNG CẤP CỤM CHAT AI v1.1.2 (`GiaoDien_1.1.2.md`)

> **Phiên bản:** 1.1.2 (Sửa triệt để lỗi đồng bộ 3-Stage Morphing + Nâng cấp bảng màu **Warm Amber Dark Glass** riêng cho cụm `ChatWidget`)
>
> **Phạm vi tác động:** **CHỈ** chỉnh sửa trong `frontend/src/components/ChatWidget.tsx` và file CSS tương ứng (`frontend/src/index.css` hoặc stylesheet của widget).
>
> **Ngoài phạm vi:** Không đổi màu nền trang chủ, Topbar, Catalog sản phẩm hay `admin-web`; không sửa `contracts.ts`, `httpClient.ts`, `stompClient.ts`, `staffApiClient.ts`.

---

## 1. TỔNG HỢP 4 VẤN ĐỀ CẦN GIẢI QUYẾT TRIỆT ĐỂ

| Mã | Vấn đề hiện tại | Nguyên nhân gốc | Yêu cầu khắc phục chuẩn |
| :--- | :--- | :--- | :--- |
| **FIX-01** | 3 viên gợi ý bị lộ ra ngoài khi thanh con nhộng đang đóng (Stage 1) và đè lên nội dung trang | Cụm gợi ý chỉ ẩn không triệt để hoặc vẫn giữ `opacity > 0` / không tách điều kiện `chatStage === 'suggestions'` | Khi `chatStage !== 'suggestions'`, cụm gợi ý phải ẩn hoàn toàn: `opacity: 0; visibility: hidden; pointer-events: none; transform: translateY(16px) scale(0.96);` |
| **FIX-02** | Bấm vào con nhộng khi khách chưa hỏi gì lại bung thẳng khung `Trợ lý AI` thay vì hiện 3 gợi ý trồi lên | Logic đang kiểm tra `messages.length > 0`, trong khi hệ thống tự có tin chào mặc định `seq #1` của BOT | Đổi điều kiện sang **`hasCustomerMessage = messages.some(m => m.senderType === 'CUSTOMER')`**. Nếu `false` (kể cả sau khi bấm `+ Hội thoại mới`), bấm con nhộng **chỉ mở Stage 2** (3 gợi ý trồi từ dưới lên) |
| **FIX-03** | Khung `Trợ lý AI` mở ra nhanh hơn ở mép trái so với viên con nhộng bên dưới, gây lệch nhịp | Khung chat và thanh con nhộng đang animate `width` / `transform` tách rời ở 2 container khác nhau | Gộp cả khung chat, cụm gợi ý và thanh con nhộng vào **1 vỏ bọc chung `.fin-chat-dock`** neo ở `bottom right`. Chỉ animate `width` trên `.fin-chat-dock` (`340px -> 520px`), bên trong đặt `width: 100%` để mép trái giãn **đồng bộ tuyệt đối 100%** |
| **FIX-04** | Màu xám đậm hiện tại giống `fin.ai`, cần màu riêng sang trọng hơn | Đang dùng tông xám trung tính mặc định | Đổi riêng cụm `ChatWidget` sang bảng màu **Warm Amber Dark Glass** (kính mờ nâu đồng/hổ phách tối + con nhộng trắng kem ấm viền ánh cam mảnh + nút gửi cam cháy) |

---

## 2. HỆ THỐNG MÀU SẮC RIÊNG CHO CỤM CHAT AI (WARM AMBER DARK GLASS)

Cập nhật/bổ sung các CSS Variables sau vào `:root` (chỉ áp dụng cho cụm `ChatWidget`, không ảnh hưởng phần còn lại của web):

```css
:root {
  /* Khung hội thoại kính mờ nâu đồng / hổ phách tối */
  --chat-glass-bg: linear-gradient(
    160deg,
    rgba(64, 39, 24, 0.86) 0%,
    rgba(32, 22, 17, 0.90) 100%
  );
  --chat-glass-elevated: rgba(46, 30, 21, 0.94);
  --chat-glass-border: rgba(251, 191, 146, 0.22);
  --chat-glass-shadow: 0 24px 60px rgba(28, 16, 8, 0.34);

  /* 3 viên gợi ý kính mờ tông đồng ấm */
  --chat-chip-bg: rgba(66, 42, 27, 0.86);
  --chat-chip-hover: rgba(92, 56, 34, 0.94);
  --chat-chip-border: rgba(251, 146, 60, 0.30);

  /* Bong bóng tin nhắn trên nền kính tối */
  --chat-bubble-user-bg: rgba(234, 88, 12, 0.28);
  --chat-bubble-user-border: rgba(251, 146, 60, 0.38);
  --chat-bubble-bot-bg: rgba(255, 247, 237, 0.08);
  --chat-bubble-bot-border: rgba(255, 237, 213, 0.16);

  /* Viên con nhộng nhập liệu trắng kem ấm */
  --chat-pill-bg: #FFFDF9;
  --chat-pill-border: rgba(234, 88, 12, 0.24);
  --chat-pill-border-focus: rgba(234, 88, 12, 0.52);
  --chat-pill-shadow: 0 12px 36px rgba(44, 24, 12, 0.14);

  /* Nút gửi cam cháy */
  --chat-send-bg: #EA580C;
  --chat-send-hover: #C2410C;
  --chat-send-text: #FFFFFF;

  /* Đường cong & thời gian chuyển động đồng bộ */
  --ease-fin-dock: cubic-bezier(0.22, 1, 0.36, 1);
  --dur-dock-open: 520ms;
  --dur-dock-close: 400ms;
}
```

---

## 3. KIẾN TRÚC DOM & CHUYỂN ĐỘNG ĐỒNG BỘ (LOCKSTEP MORPHING)

### 3.1. Cấu trúc vỏ bọc chung (Bắt buộc để chống lệch mép trái)

```html
<div class="fin-chat-dock" data-stage="collapsed | suggestions | expanded">
  <!-- 1. Khung hội thoại kính mờ (chỉ hiện khi stage === 'expanded') -->
  <div class="fin-chat-panel" aria-hidden={stage !== 'expanded'}>
    ...Header, Banner, Message List...
  </div>

  <!-- 2. Cụm 3 viên gợi ý (chỉ hiện khi stage === 'suggestions') -->
  <div class="fin-chat-suggestions" aria-hidden={stage !== 'suggestions'}>
    <button class="fin-suggestion-chip" style="--chip-order: 2">...</button>
    <button class="fin-suggestion-chip" style="--chip-order: 1">...</button>
    <button class="fin-suggestion-chip" style="--chip-order: 0">...</button>
  </div>

  <!-- 3. Viên con nhộng nhập liệu (luôn hiện ở đáy) -->
  <form class="fin-chat-pill">
    <input class="fin-chat-input" ... />
    <button class="fin-chat-send" ... />
  </form>
</div>
```

### 3.2. Quy tắc CSS đồng bộ mép trái & tốc độ

1. **`.fin-chat-dock`:**
   * `position: fixed; right: 24px; bottom: 20px; z-index: 50;`
   * `display: flex; flex-direction: column; align-items: stretch;`
   * Khi `data-stage="collapsed"`: `width: 340px; max-width: calc(100vw - 32px);`
   * Khi `data-stage="suggestions"` hoặc `data-stage="expanded"`: `width: 520px; max-width: calc(100vw - 32px);`
   * `transition: width var(--dur-dock-open) var(--ease-fin-dock);`
   * Nhờ `align-items: stretch` và `width: 100%` cho cả `.fin-chat-panel` lẫn `.fin-chat-pill`, **mép trái của khung chat và viên con nhộng luôn thẳng hàng và trượt giãn cùng 1 nhịp duy nhất**.

2. **`.fin-chat-suggestions` (3 viên gợi ý trồi từ dưới lên):**
   * Đặt `position: absolute; bottom: calc(100% + 12px); left: 0; right: 0;` (nằm ngay trên viên con nhộng, không chiếm chiều cao khi ẩn).
   * Mặc định (`stage !== 'suggestions'`): `opacity: 0; visibility: hidden; pointer-events: none;`
   * Khi `stage === 'suggestions'`: `opacity: 1; visibility: visible; pointer-events: auto;`
   * Từng `.fin-suggestion-chip`:
     * Mặc định: `opacity: 0; transform: translateY(16px) scale(0.96);`
     * Khi `stage === 'suggestions'`: `opacity: 1; transform: translateY(0) scale(1);`
     * Trễ nhịp từ dưới lên trên: viên sát con nhộng (`--chip-order: 0`) trễ `70ms`, viên giữa (`1`) trễ `140ms`, viên trên cùng (`2`) trễ `210ms`, `transition-duration: 460ms; transition-timing-function: var(--ease-fin-dock);`.
     * Khi đóng: `transition-delay: 0ms; transition-duration: 240ms;` để thu gọn nhanh gọn, không bị rò rỉ ra màn hình.

3. **`.fin-chat-panel` (Khung hội thoại kính mờ nâu đồng):**
   * `width: 100%;` (bám tuyệt đối theo chiều rộng `.fin-chat-dock`).
   * `background: var(--chat-glass-bg); backdrop-filter: blur(24px) saturate(145%); -webkit-backdrop-filter: blur(24px);`
   * `border: 1px solid var(--chat-glass-border); border-radius: 20px; box-shadow: var(--chat-glass-shadow);`
   * `transform-origin: bottom center;`
   * Khi `stage !== 'expanded'`: `max-height: 0; opacity: 0; visibility: hidden; pointer-events: none; margin-bottom: 0; transform: translateY(16px) scaleY(0.96); overflow: hidden;`
   * Khi `stage === 'expanded'`: `max-height: min(500px, calc(100vh - 140px)); opacity: 1; visibility: visible; pointer-events: auto; margin-bottom: 10px; transform: translateY(0) scaleY(1);`
   * `transition: max-height var(--dur-dock-open) var(--ease-fin-dock), opacity 420ms var(--ease-fin-dock), transform var(--dur-dock-open) var(--ease-fin-dock), margin-bottom var(--dur-dock-open) var(--ease-fin-dock), visibility 0s;`

4. **`.fin-chat-pill` & `.fin-chat-input`:**
   * `.fin-chat-pill`: `width: 100%; height: 54px; border-radius: 9999px; background: var(--chat-pill-bg); border: 1px solid var(--chat-pill-border); box-shadow: var(--chat-pill-shadow);`
   * Khi focus trong form: `border-color: var(--chat-pill-border-focus);`
   * `.fin-chat-input`: **Bắt buộc** `border: none !important; outline: none !important; box-shadow: none !important; background: transparent !important;` (kể cả `:focus` và `:focus-visible`).
   * `.fin-chat-send`: hình tròn `38px × 38px`, nền `var(--chat-send-bg)`, hover `var(--chat-send-hover)`, icon `ArrowUp` màu trắng.

---

## 4. QUY TẮC CHUYỂN TRẠNG THÁI (`chatStage`)

Định nghĩa biến dẫn xuất:
```ts
const hasCustomerMessage = messages.some((m) => m.senderType === 'CUSTOMER');
```

| Hành động người dùng | Điều kiện | Trạng thái đích (`chatStage`) |
| :--- | :--- | :--- |
| Mới tải trang | Mặc định | `'collapsed'` |
| Click / Focus vào viên con nhộng | `hasCustomerMessage === false` | **`'suggestions'`** (giãn con nhộng + 3 gợi ý trồi lên) |
| Click / Focus vào viên con nhộng | `hasCustomerMessage === true` | **`'expanded'`** (giãn con nhộng + mở khung kính mờ đồng bộ) |
| Bấm 1 trong 3 viên gợi ý | Bất kỳ | **`'expanded'`** + gửi câu hỏi đó qua `sendCustomerMessage()` |
| Gõ câu hỏi & nhấn `Enter` / nút gửi | Nội dung hợp lệ | **`'expanded'`** + gửi tin nhắn |
| Bấm *"Hỏi AI về sản phẩm này"* trên thẻ SP | Bất kỳ | **`'expanded'`** + gửi câu hỏi chứa SKU/tên sản phẩm |
| Bấm nút thu gọn `∨` hoặc click ra ngoài khi đang ở `'suggestions'` | Bất kỳ | **`'collapsed'`** (ẩn sạch gợi ý & thu con nhộng về `340px`) |
| Bấm **`+ Hội thoại mới`** trong popover header | Sau khi tạo phiên mới | Reset lịch sử hiển thị → chuyển về **`'suggestions'`** (chờ khách chọn gợi ý hoặc gõ câu hỏi mới) |

---

## 5. KẾ HOẠCH THỰC HIỆN & KIỂM CHỨNG

* [ ] **Bước 1:** Thêm bộ biến **Warm Amber Dark Glass** và toàn bộ CSS đồng bộ `.fin-chat-dock` / `.fin-chat-panel` / `.fin-chat-suggestions` / `.fin-chat-pill` vào file CSS của `frontend/src/`.
* [ ] **Bước 2:** Tái cấu trúc JSX của `ChatWidget.tsx` theo đúng 1 vỏ bọc chung `.fin-chat-dock` và cập nhật logic `hasCustomerMessage` cho chuyển đổi `collapsed` ↔ `suggestions` ↔ `expanded`.
* [ ] **Bước 3:** Kiểm tra xử lý `click-outside` (khi đang ở `'suggestions'` mà click ra ngoài trang thì tự thu về `'collapsed'`).
* [ ] **Bước 4:** Chạy `npm run build` và `npm test` trong thư mục `frontend/` → **0 lỗi build, 100% test pass**.

---

## 6. PROMPT GIAO VIỆC CHO ANTIGRAVITY (`Main Agent`)

```text
Hãy đọc kỹ file `GiaoDien_1.1.2.md` và thực hiện sửa chữa, nâng cấp riêng cụm `ChatWidget` theo đúng đặc tả:
1. Gộp khung chat, cụm 3 viên gợi ý và thanh con nhộng vào 1 vỏ bọc chung `.fin-chat-dock` để khi mở/đóng mép trái trượt giãn đồng bộ tuyệt đối (520ms cubic-bezier(0.22, 1, 0.36, 1)).
2. Ẩn hoàn toàn 3 viên gợi ý khi `chatStage !== 'suggestions'` (không để lộ khi con nhộng đang đóng).
3. Dùng `hasCustomerMessage = messages.some(m => m.senderType === 'CUSTOMER')`: khi khách chưa gửi tin nhắn thật nào (hoặc vừa bấm `+ Hội thoại mới`), bấm con nhộng chỉ mở Stage 2 (3 gợi ý trồi từ dưới lên có stagger), chỉ mở Stage 3 khi khách gửi câu hỏi thật hoặc bấm gợi ý / hỏi sản phẩm.
4. Áp dụng bảng màu Warm Amber Dark Glass (kính mờ nâu đồng/hổ phách tối, con nhộng trắng kem ấm viền ánh cam mảnh, nút gửi cam cháy `#EA580C`, input không có viền vuông). Không đổi màu phần còn lại của web và không sửa logic API/STOMP.
5. Chạy `npm run build` và `npm test` đảm bảo pass 100%.
```