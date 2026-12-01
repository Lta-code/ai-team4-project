# HƯỚNG DẪN TẠO TASK, VIẾT BÁO CÁO & LẤY MINH CHỨNG COREACH (TV3 — LÊ TRÍ ANH)

> File này dùng chung cho **mọi model AI** khi hỗ trợ TV3 (Lê Trí Anh — Frontend Lead) trong các tuần làm việc (`W1`–`W6`). Đọc và làm đúng quy trình dưới đây mỗi khi user yêu cầu tạo task hoặc viết báo cáo nộp lên CoReach.

---

## 1. Quy chuẩn Tạo Task trên CoReach (Trước khi / Khi bắt đầu code)

Mỗi phần việc lớn (hoặc mỗi tuần chia 3–4 task theo các đầu việc chính trong `HuongDan X.1.1.md`) phải có đủ **2 trường**:

1. **Tiêu đề (Title):**
   - Định dạng: `[W<tuần>.<số> - TV3] <Tên ngắn gọn đầu việc>`
   - Ví dụ: `[W2.1 - TV3] Chuẩn hóa DTO REST camelCase & Tách tầng ChatApiClient (mock/real)`
2. **Mô tả (Description):**
   - 3 gạch đầu dòng ngắn gọn, nêu rõ:
     - Phạm vi kỹ thuật / file chính cần làm.
     - Hành vi cốt lõi hoặc hợp đồng cần đạt.
     - Lệnh/tài liệu kiểm chứng hoặc nơi lưu minh chứng (nếu có).

---

## 2. Quy chuẩn Viết Báo cáo Nộp Task (Sau khi code & chạy kiểm tra xong)

Khi user hoàn thành code/test và yêu cầu viết báo cáo nộp lên CoReach, AI xuất cho mỗi task một đoạn văn bản **ngắn gọn, copy-paste được ngay**, gồm:
1. **Đã thực hiện:** Liệt kê các tính năng/hàm/file chính đã tạo hoặc chỉnh sửa (đúng tên file, đúng hành vi đã kiểm chứng).
2. **Kiểm chứng thực tế:** Ghi rõ commit hash (nếu đã commit) và kết quả thật của lệnh đã chạy (`npx tsc --noEmit`, `npm test`, `npm run build` — tuyệt đối không bịa đặt số liệu).
3. **Minh chứng đính kèm:** Chỉ rõ tên file log và những ảnh chụp màn hình user cần đính kèm cho task đó.

---

## 3. Quy chuẩn Lấy & Lưu Minh chứng (Log + Ảnh)

### A. Log dòng lệnh (AI tự chạy và lưu)
- Lưu output thật của các lệnh kiểm tra vào thư mục:
  `docs/evidence/TV3/W<tuần>/` (ví dụ `docs/evidence/TV3/W2/verification-w2.log`).
- Nội dung log gồm timestamp chạy, `npx tsc --noEmit`, `npm test`, `npm run build`, `git log --oneline`.

### B. Ảnh minh chứng (AI hướng dẫn rõ góc chụp để TV3 tự chụp)
Mỗi task cần **1–2 ảnh chụp màn hình** chứng minh phần việc đã chạy thật:
- **Task nền tảng / DTO / API Client (`.1`):**
  - Chụp VS Code mở file service/type chính hoặc chụp giao diện web hiển thị badge chế độ (`API: MOCK` / `API: REAL`).
- **Task giao diện / luồng nghiệp vụ (`.2`):**
  - Chụp **trình duyệt web** (`http://127.0.0.1:5173`) sau khi thao tác thật các trạng thái chính (ví dụ: tin nhắn `Đã gửi`, nút `Thử lại`, lỗi inline `400`, hoặc banner `401` / `afterSeq`).
- **Task kiểm thử / tài liệu / log (`.3`):**
  - Chụp **terminal** chạy pass toàn bộ `npx tsc --noEmit`, `npm test`, `npm run build` (thấy rõ số test pass và exit code 0), kèm chụp nhanh file `AI_Usage_Log/W<tuần>_TV3_LeTriAnh_Log.md` nếu cần.

---

## 4. Nguyên tắc liêm chính bắt buộc
- Chỉ báo cáo những file, symbol, commit và kết quả lệnh **thực sự đã chạy sau lần sửa cuối cùng**.
- Không tự ý xóa hoặc điền thay các ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` trong `AI_Usage_Log/`.
- `TaskCoReach.md` là hướng dẫn nội bộ cá nhân (giữ local qua `.git/info/exclude`, không push nếu không được yêu cầu).
