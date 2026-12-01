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
