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
