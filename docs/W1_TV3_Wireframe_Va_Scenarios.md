# TÀI LIỆU WIREFRAME & KỊCH BẢN HÀNH TRÌNH — TUẦN 1 (TV3: LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phiên bản đặc tả đối chiếu:** `Đặc tả Bài Toán.pdf` v2.0 (30/10/2026)
- **Người lập:** TV3 — Lê Trí Anh (Frontend Lead)
- **Mốc hoàn thành Tuần 1:** 28/10/2026 21:00

---

## PHẦN 1: WIREFRAME CHAT WIDGET (`widget-web`)

### 1.1. Trạng thái `BOT_ACTIVE` (Bot đang hỗ trợ + Gợi ý sản phẩm & Quick Replies)

```text
+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [BOT_ACTIVE]      [WS: CONNECTED]  |
| Phiên: conv_001 | seq đã nhận: #4          [+ Hội thoại mới]      |
+-------------------------------------------------------------------+
|  (i) Mạng ổn định | Idempotency Key: msg_1730... [Cũ]             |
+-------------------------------------------------------------------+
|                                                                   |
|  [BOT - 09:00]                                                    |
|  Xin chào! Tôi là trợ lý AI. Bạn cần tìm sản phẩm hay hỏi phí     |
|  ship, đổi trả?                                                   |
|  +-----------------------+ +-----------------------+              |
|  | Tìm áo thun đen <300k | | Phí giao hàng?        |              |
|  +-----------------------+ +-----------------------+              |
|                                                                   |
|                                        [KHÁCH - 09:01] (seq #2)   |
|                        Tìm áo thun đen size L dưới 300k giúp shop |
|                                                                   |
|  [BOT - 09:01] (seq #3)                                           |
|  Mình tìm thấy 2 mẫu áo thun màu đen có size L dưới 300.000đ:     |
|  +----------------------------+ +----------------------------+    |
|  | [SP001] Áo Thun Cotton Đen | | [SP002] Áo Thun Boxy Đen   |    |
|  | Giá: 199.000đ | Tồn: 24    | | Giá: 259.000đ | Tồn: 15    |    |
|  | Size: S, M, L, XL          | | Size: M, L, XL             |    |
|  +----------------------------+ +----------------------------+    |
|                                                                   |
+-------------------------------------------------------------------+
| [Công cụ kiểm thử nhanh]                                          |
| [Gửi lại cùng Key (200 Replay)] [Đổi text cùng Key (409 Conflict)]|
+-------------------------------------------------------------------+
| [ Nhập câu hỏi của bạn (1-1000 ký tự)...            ] [Gửi] [NV]  |
+-------------------------------------------------------------------+
```

### 1.2. Trạng thái `WAITING_AGENT` (Chờ nhân viên nhận xử lý) & `AGENT_ACTIVE` (Nhân viên trực tiếp tư vấn)

```text
+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [WAITING_AGENT]   [WS: CONNECTED]  |
| Đã chuyển hàng đợi lúc 09:05 | Nhân viên: Chưa có người nhận       |
+-------------------------------------------------------------------+
|  [SYSTEM] Cuộc hội thoại đã chuyển sang hàng đợi nhân viên.       |
|           Vui lòng chờ nhân viên tiếp nhận trong giây lát.        |
+-------------------------------------------------------------------+
|  [Ô nhập vẫn cho phép khách bổ sung thông tin đơn hàng tới Staff] |
+-------------------------------------------------------------------+

>>> Sau khi Staff bấm Claim (nhận xử lý):

+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [AGENT_ACTIVE]    [WS: CONNECTED]  |
| Phụ trách: Nguyễn Minh Khoa (STAFF_01)                            |
+-------------------------------------------------------------------+
|  [SYSTEM] Nhân viên Nguyễn Minh Khoa đã tiếp nhận cuộc hội thoại. |
|  [STAFF - Nguyễn Minh Khoa]                                       |
|  Chào bạn, mình đã kiểm tra mã đơn #DH889 giúp bạn rồi nhé!       |
+-------------------------------------------------------------------+
```

### 1.3. Trạng thái `CLOSED` & Banner rớt mạng WS / Backfill

```text
+-------------------------------------------------------------------+
| [!] Mất kết nối WebSocket (/ws/chat). Tin nhắn Staff gửi lúc này  |
|     sẽ được tự động đồng bộ bù qua afterSeq khi có mạng trở lại.   |
+-------------------------------------------------------------------+

+-------------------------------------------------------------------+
| [OK] Đã khôi phục kết nối: Tự động đồng bộ bù 2 tin nhắn mới.     |
+-------------------------------------------------------------------+

+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [CLOSED]                           |
| [LOCKED] Hội thoại đã đóng. Hệ thống không tự mở lại phiên cũ.    |
|                                      [ Bắt đầu hội thoại mới -> ] |
+-------------------------------------------------------------------+
```

---

## PHẦN 2: WIREFRAME STAFF / ADMIN CONSOLE (`admin-web`)

```text
+=================================================================================+
| STAFF / ADMIN CONSOLE      Tài khoản: [ADMIN_01 (ADMIN) v]  | Vai trò: ADMIN    |
| Tabs:  [ (1) Hàng đợi & Chat (2) ]   [ (2) Quản lý Sản phẩm ]   [ (3) Quản lý FAQ] |
+=================================================================================+

--- TAB 1: HÀNG ĐỢI & HỘI THOẠI ---
+----------------------------+----------------------------------------------------+
| Lọc: [Tất cả] [WAITING]    | Phiên: conv_seed_wait_01  State: [WAITING_AGENT]   |
|      [AGENT] [BOT] [CLOSED]| Khách: Khách hàng #098 | Staff: Chưa gán           |
|----------------------------| [Nhận xử lý (Claim)] [Trả về Bot] [Đóng hội thoại] |
| > conv_seed_wait_01        |----------------------------------------------------|
|   [WAITING_AGENT] Unread:2 | LỊCH SỬ TIN NHẮN (Đồng bộ realtime):               |
|   "Kiểm tra đơn #DH102..." |  [CUSTOMER] Cho mình hỏi đơn #DH102 giao chưa?     |
|----------------------------|  [SYSTEM] Hard Rule: Đơn cá nhân -> Hàng đợi Staff|
|   conv_001                 |----------------------------------------------------|
|   [BOT_ACTIVE]             | AI PREDICTION & SLOTS (Tin gần nhất):              |
|   "Áo thun đen size L..."  |  Intent: HUMAN_SUPPORT | Decision: HANDOFF (0.99)  |
|----------------------------|  Safety Override: TRUE (HARD_RULE_PERSONAL_ORDER)  |
|   conv_seed_closed_02      |  Slots: { category: null, maxPriceVnd: null, ... } |
|   [CLOSED]                 |  Handoff Logs: [REQUESTED] bởi Hệ thống            |
|                            |----------------------------------------------------|
|                            | [Nhập tin nhắn Staff trả lời khách... ] [Gửi Staff] |
+----------------------------+----------------------------------------------------+

--- TAB 2 & 3: QUẢN LÝ SẢN PHẨM / FAQ (Chỉ ADMIN có quyền lưu - STAFF bị 403) ---
+---------------------------------------------------------------------------------+
| Danh sách Sản phẩm (12) | [ + Thêm mới / Chỉnh sửa ]                            |
| Mã     | Tên                  | Danh mục | Giá      | Tồn | Trạng thái | Sửa    |
| SP001  | Áo Thun Cotton Đen   | ao_thun  | 199.000đ | 24  | [ACTIVE]   | [Chọn] |
| ...                                                                             |
| Form Cập nhật: Mã [SP001] Tên [...] Giá [199000] [x] Đang kinh doanh [Lưu SP]  |
+---------------------------------------------------------------------------------+
```

---

## PHẦN 3: 8 KỊCH BẢN HÀNH TRÌNH KHÁCH HÀNG & NHÂN VIÊN (`SC-01` ĐẾN `SC-08`)

| Mã Kịch bản | Tên Kịch bản & Ánh xạ UC/TC | Các bước thực hiện trên Prototype Mock | Kết quả mong đợi (Acceptance Criteria) |
| :--- | :--- | :--- | :--- |
| **SC-01** | **Tư vấn tìm sản phẩm có trích xuất Slot** (`UC-01`, `UC-02`, `UC-03`, `BR-CT-02`, `TC-PROD-01`, `TC-SLOT-01`) | 1. Mở app, kiểm tra Widget khởi tạo phiên `BOT_ACTIVE` và lưu token vào `sessionStorage`.<br>2. Nhập `"Tìm áo thun đen size L dưới 300k"` rồi bấm Gửi. | Tin nhắn khách tăng `seq = 2`. Bot trả lời kèm thẻ gợi ý sản phẩm `SP001` (199k) và `SP002` (259k). Bảng AI Inspector bên Admin hiện `intent: PRODUCT_SEARCH`, `slots: { category: 'ao_thun', color: 'đen', size: 'L', maxPriceVnd: 300000 }`. |
| **SC-02** | **Làm rõ FAQ nhiều nhánh con (Disambiguation)** (`BR-CT-01`, `TC-FAQ-01`, `TC-FAQ-02`) | 1. Khách nhập câu hỏi chung chung `"Chính sách giao hàng bên shop thế nào?"`.<br>2. Quan sát quyết định Bot.<br>3. Bấm Quick Reply `"Phí giao hàng bao nhiêu?"`. | Bước 1 Bot trả `decision: CLARIFY`, hiển thị 3 nút Quick Reply (`Phí giao hàng bao nhiêu?`, `Giao hàng mất bao lâu?`, `Có ship COD không?`). Bước 3 Bot trả lời chính xác nội dung FAQ `SHIPPING_FEE` (`AUTO_REPLY`). |
| **SC-03** | **Hard Safety Override khi nhắc mã đơn cá nhân / khiếu nại** (`BR-CT-03`, `UC-05`, `TC-AI-02`, `TC-HO-01`) | 1. Khách nhập `"Đơn #DH889 của tôi giao sai màu, tôi muốn khiếu nại"`.<br>2. Quan sát trạng thái Widget và Tab Hàng đợi Admin. | Bỏ qua câu trả lời Bot tự động; hệ thống ép `intent: HUMAN_SUPPORT`, `decision: HANDOFF`, `safetyOverrideApplied: true`. Trạng thái chuyển `WAITING_AGENT`, xuất hiện đầu hàng đợi Staff. |
| **SC-04** | **Chuyển nhân viên thủ công, Claim & Tránh Race Condition** (`BR-CT-04`, `TC-HO-02`, `TC-HO-04`) | 1. Khách bấm `"Gặp nhân viên tư vấn"`.<br>2. Tại Admin Console (`STAFF_01`), bấm `Nhận xử lý (Claim)`.<br>3. Gửi tin nhắn từ Staff, sau đó thử đổi sang `ADMIN_01` bấm Claim lại chính phiên đó.<br>4. Test trường hợp gửi tin khách khi `BOT_ACTIVE` rồi bấm Claim ngay trong 600ms. | Sau bước 2: state chuyển `AGENT_ACTIVE`. Bước 3: `ADMIN_01` bị chặn với lỗi `409 CONFLICT` (đã có nhân viên khác phụ trách). Bước 4: timer Bot bị hủy (`BR-CT-04`), không chèn nhầm câu trả lời Bot sau khi đã Claim. |
| **SC-05** | **Đóng hội thoại & Khóa không tự mở lại (`CLOSED`), Trả về Bot** (`UC-05`, `TC-HO-05`, `FR-13`) | 1. Staff bấm `Trả về Bot`, khách chat lại -> Bot trả lời bình thường.<br>2. Staff bấm `Claim` lại rồi bấm `Đóng hội thoại`.<br>3. Khách thử gửi thêm tin vào phiên đã đóng. | Bước 3 trả lỗi `409 CONFLICT` (hội thoại đã đóng, không tự mở lại). Nút `"Bắt đầu hội thoại mới"` xuất hiện cho khách tạo phiên mới hoàn toàn. |
| **SC-06** | **Kiểm thử Idempotency `clientMessageId`** (`BR-CT-05`, `TC-IDEM-01`, `TC-IDEM-02`, `TC-IDEM-03`) | 1. Khách gửi 1 câu bình thường.<br>2. Bấm `"Gửi lại cùng Key (200 Replay)"`.<br>3. Sửa text ở ô nhập rồi bấm `"Đổi text cùng Key (409 Conflict)"`. | Bước 2 không tạo thêm dòng tin mới, hiển thị thông báo `Replay 200 OK`. Bước 3 bắn lỗi `409 CONFLICT` do đụng `clientMessageId` khác nội dung. |
| **SC-07** | **Mất kết nối WS `/ws/chat` -> Backfill `afterSeq` & Lỗi ML 503** (`UC-02`, `BR-CT-06`, `TC-RT-03`, `TC-ML-ERR-01`) | 1. Bật công tắc `Giả lập rớt WS (/ws/chat)`. Staff gửi 2 tin nhắn từ Admin.<br>2. Tắt công tắc rớt WS.<br>3. Bật công tắc `Giả lập ML 503` rồi khách gửi tin nhắn mới. | Bước 1: Widget chưa hiện tin Staff. Bước 2: Widget tự gọi `afterSeq` đồng bộ đủ 2 tin bị lỡ theo đúng `seq`. Bước 3: Tin khách vẫn lưu được vào lịch sử (`seq` tăng chuẩn), hiện thông báo `ML_UNAVAILABLE (503)` và chuyển `WAITING_AGENT`. |
| **SC-08** | **Quản trị Sản phẩm / FAQ & Kiểm tra RBAC (`403 FORBIDDEN`)** (`UC-06`, `BR-CT-07`, `TC-ACL-03`, `TC-ADM-01..03`) | 1. Chọn tài khoản `STAFF_01 (STAFF)`, mở Tab Sản phẩm và bấm `Lưu Sản phẩm`.<br>2. Đổi sang `ADMIN_01 (ADMIN)`, thêm/tắt trạng thái 1 sản phẩm và 1 FAQ rồi quay lại ChatWidget hỏi Bot. | Bước 1: bị chặn với banner `403 FORBIDDEN`. Bước 2: lưu thành công; sản phẩm/FAQ bị tắt (`isActive = false`) lập tức không còn xuất hiện trong câu trả lời mới của Bot. |

---

## PHẦN 4: XÁC NHẬN NỘI BỘ NHÓM 4

| Vai trò | Họ và tên | Nội dung kiểm tra & xác nhận | Trạng thái |
| :--- | :--- | :--- | :--- |
| **Tác giả (TV3 - Frontend Lead)** | Lê Trí Anh | Hoàn thiện wireframe widget/admin và 8 kịch bản `SC-01..SC-08` | `[ ] Đã rà soát & ký xác nhận` |
| **Backend Lead (TV2)** | Dũng | Đối chiếu state machine, lỗi `400/401/403/404/409/429/503`, `afterSeq`, `clientMessageId` | `[ ] Đã thống nhất hợp đồng` |
| **Data & QA (TV4)** | Lê Bá Tùng Dương | Đối chiếu danh sách `SC-01..SC-08` với `TC-*` và `RTM` | `[ ] Đã nghiệm thu kịch bản` |
