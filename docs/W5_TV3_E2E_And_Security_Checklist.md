# CHECKLIST KIỂM THỬ E2E (2 KHÁCH + 2 NHÂN VIÊN) & BẢO MẬT FRONTEND — TUẦN 5 (TV3)

- **Phạm vi:** Phối hợp kiểm thử tích hợp giữa **TV3 (Lê Trí Anh — Frontend)**, **TV2 (Dũng — Backend)** và **TV4 (Lê Bá Tùng Dương — QA/RTM)** theo `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 8.4, 10, 11.4, 11.5).
- **Nguyên tắc ghi nhận (Mục 11.4):** Chỉ đánh dấu `PASS` sau khi thực thi thật và lưu bằng chứng (screenshot / terminal output); chưa chạy bắt buộc giữ `NOT RUN`.

---

## 1. Chuẩn bị Môi trường Kiểm thử E2E (4 Cửa sổ Trình duyệt Đồng thời)

1. **Khởi động dịch vụ nền** (khi test `VITE_API_MODE=real`):
   - PostgreSQL + Flyway migration + seed 24 sản phẩm & FAQ.
   - Python FastAPI ML Service (`http://127.0.0.1:8000/health`).
   - Spring Boot Backend (`http://127.0.0.1:8080`).
   - Frontend (`frontend/.env.local` đặt `VITE_API_MODE=real`, chạy `npm run dev` tại `http://127.0.0.1:5173`).
   - *(Có thể chạy diễn tập trước bằng `VITE_API_MODE=mock` với QA Drawer bật lên).*
2. **Mở 4 phiên độc lập** (dùng 2 cửa sổ ẩn danh khác profile/tab để tách hoàn toàn `sessionStorage`):
   - **Cửa sổ G1 (Khách A):** chế độ `Cửa hàng + Chat` → tạo `sessionToken A`, `conversationId A`.
   - **Cửa sổ G2 (Khách B):** chế độ `Cửa hàng + Chat` → tạo `sessionToken B`, `conversationId B`.
   - **Cửa sổ S1 (Nhân viên `STAFF_01`):** chế độ `Chỉ Admin Console` → đăng nhập `khoa.staff@team4shop.vn` (role `STAFF`).
   - **Cửa sổ S2 (Quản trị `ADMIN_01`):** chế độ `Chỉ Admin Console` → đăng nhập `trianh.admin@team4shop.vn` (role `ADMIN`).

---

## 2. Kịch bản E2E Bắt buộc (Đối chiếu Mục 11.1 & 11.5)

| Mã TC | Kịch bản thao tác (4 cửa sổ G1, G2, S1, S2) | Kết quả kỳ vọng | Trạng thái |
| :--- | :--- | :--- | :--- |
| `TC-VAL-01` | Tại **G1**, gửi tin rỗng (`0` ký tự) và `1001` ký tự; sau đó gửi `1` ký tự và `1000` ký tự. | `0` và `1001` báo lỗi inline `input-validation-error`, không gọi POST; `1` và `1000` gửi thành công `201`. | `NOT RUN` |
| `TC-IDEM-01..02` | Mở **QA Drawer** tại **G1** → bấm `Replay cùng Key (200)` rồi `Conflict cùng Key (409)`. | Replay trả cùng `messageId`/`sequenceNo`, không nhân đôi; Conflict trả `409 CONFLICT`, giữ nguyên tin gốc. | `NOT RUN` |
| `TC-RT-01..05` | Tại **G1**, gửi 2 tin liên tiếp; ngắt WS (QA Drawer hoặc tắt mạng) → gửi 1 tin REST → bật lại WS + F5 reload. | `sequenceNo` tăng dần; lúc mất WS hiện `[WS_DISCONNECTED]`; nối lại tự chạy `GET /messages?afterSeq=...` đủ tin, không trùng `messageId`; **G2** không nhận tin của **G1**. | `NOT RUN` |
| `TC-HO-01` | Tại **G1**, gửi `"Đơn #DH102 của tôi ở đâu?"` hoặc bấm **"Gặp nhân viên"**. | Chuyển `WAITING_AGENT`, xuất hiện ở hàng đợi **S1** & **S2**, Bot dừng auto-reply. | `NOT RUN` |
| `TC-HO-02 / 04` | **S1** và **S2** bấm **"Nhận xử lý (Claim)"** gần như đồng thời trên hội thoại của **G1**. | Đúng 1 người thành công (`AGENT_ACTIVE`), người còn lại nhận `[CONFLICT]` (`409`) và hàng đợi tự reload hiển thị đúng chủ sở hữu. | `NOT RUN` |
| `TC-HO-03` | Người đã Claim gửi phản hồi sang **G1**, sau đó bấm **"Trả về Bot"** hoặc **"Đóng hội thoại"**. | **G1** nhận tin Staff realtime; sau `CLOSED`, mọi thao tác gửi/claim/return bị chặn `409`. | `NOT RUN` |
| `TC-HO-05` | Tại **G1**, gửi câu hỏi sản phẩm trong khi độ trễ ML cao, ngay lập tức **S1** bấm Claim. | Sau khi chuyển `AGENT_ACTIVE`, tuyệt đối không chèn thêm tin `BOT` muộn. | `NOT RUN` |
| `TC-ACL-01..02` | Dùng token của **G1** gọi `GET /api/v1/conversations/<convId của G2>/messages` (qua DevTools/curl). | Trả `403`/`404`, giao diện không hiển thị tin của **G2** và **không lộ ID** trong thông báo lỗi. | `NOT RUN` |
| `TC-ACL-03` | Khi **S1** đang phụ trách **G1**, **S2** (chưa được gán) thử gửi tin vào hội thoại của **G1**. | Trả `403 FORBIDDEN`, không lưu tin nhắn. | `NOT RUN` |
| `TC-ADM-01` | Tại **S1 (`STAFF`)**: xác nhận ẩn tab Sản phẩm/FAQ và gọi API CRUD bị `403`. Tại **S2 (`ADMIN`)**: nhập giá `-10000` (chặn `400`), sau đó tạo SP hợp lệ. | `STAFF` bị chặn `403`; `ADMIN` bị chặn giá âm và tạo SP hợp lệ hiện lên Storefront. | `NOT RUN` |
| `TC-ADM-02` | Tại **S2 (`ADMIN`)**: tắt `isActive` của FAQ phí giao hàng → tại **G2** hỏi `"Phí giao hàng bao nhiêu?"`. | Bot không trả nội dung FAQ đã tắt; trả fallback/chuyển nhân viên an toàn. | `NOT RUN` |
| `TC-ML-ERR-01` | Tắt FastAPI ML (hoặc bật `ML Service: 503 LỖI` trong QA Drawer) → **G1** gửi câu hỏi. | Tin nhắn khách vẫn còn (không mất, không treo chat), hiện `[ML_UNAVAILABLE]` + nút chuyển nhân viên. | `NOT RUN` |

---

## 3. Checklist Kiểm tra Bảo mật Frontend (Mục 8.3, 8.5, 10)

Chạy trực tiếp các lệnh PowerShell dưới đây tại `D:\A_Code\ai-team4-project` trước khi ký bàn giao với TV4:

```powershell
# 1. Xác nhận KHÔNG có dangerouslySetInnerHTML, innerHTML, eval trong frontend/src (chống XSS)
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "dangerouslySetInnerHTML|innerHTML|eval\("

# 2. Xác nhận KHÔNG gắn token lên URL query string (?token=, &token=)
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "\?.*token=|&token="

# 3. Xác nhận KHÔNG in raw token ra console.log
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "console\.log"
```

| Hạng mục Bảo mật | Tiêu chí đạt | Trạng thái |
| :--- | :--- | :--- |
| **Chống XSS** | 0 kết quả `dangerouslySetInnerHTML`, `innerHTML`, `eval(`; toàn bộ dữ liệu sản phẩm/FAQ/tin nhắn render qua React text node. | `NOT RUN` |
| **Bảo vệ Token** | Guest token chỉ gửi qua `Authorization: Guest <token>` (REST & STOMP `CONNECT` header); Staff token chỉ gửi qua `Authorization: Bearer <token>`; 0 xuất hiện trên URL/log. | `NOT RUN` |
| **Chống lộ thông tin lỗi** | `httpClient.ts` lọc sạch khóa `stack|trace|token|secret|password|authorization`; `sanitizeSafeErrorForDisplay` ẩn ID với `404 NOT_FOUND`. | `NOT RUN` |
| **Cách ly IDOR & Session** | `sessionStorage` tách riêng `ai_chat_guest_session_v1` và `ai_chat_staff_session_v1`; `ChatWidget` bỏ qua sự kiện STOMP khác `conversationId`; `401` tự xóa session và không tự ghép lịch sử cũ. | `NOT RUN` |
