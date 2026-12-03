# GĐ7.1 — Đăng nhập chung ATELIER 4

## API và quyền truy cập

`POST /api/v1/auth/unified-login` nhận JSON `{ "identifier": "...", "password": "..." }`. Header `X-Customer-Request: 1` và quy tắc Origin giống Customer Auth. Frontend gửi cookie hiện tại tự động và có thể gửi thêm `Authorization: Bearer …` của phiên nội bộ cũ để Backend thu hồi khi chuyển tài khoản. Form gửi một yêu cầu đăng nhập và dùng role trong phản hồi để chọn route cố định.

| Role sau xác thực | HTTP 200 | Route |
| --- | --- | --- |
| `CUSTOMER` | `{ role, customer, expiresAt }` và cookie `atelier_customer` HttpOnly/SameSite=Strict | `/client4` |
| `STAFF` | `{ role, staffId, email, accessToken, tokenType: "Bearer", expiresAt }` | `/staff4` |
| `ADMIN` | Cùng contract Bearer | `/admin4` |

Sai mật khẩu, không có tài khoản, inactive hoặc identifier nhập nhằng đều trả `401 AUTHENTICATION_FAILED` với cùng thông báo. Input sai contract trả 400/415, nguồn yêu cầu không hợp lệ trả 403, giới hạn xác thực trả 429 kèm `Retry-After`, lỗi dịch vụ trả 503. Mọi phản hồi auth có `Cache-Control: no-store`. Không ghi identifier trong log collision, chỉ ghi request ID.

`GET /api/v1/auth/me` dùng Bearer để đọc `{ staffId, email, role }` từ principal hiện hành. Cả hai route nội bộ đều kiểm tra endpoint này trước khi mount dashboard. Route sai role chuyển về route đúng theo role Backend vừa trả. Thiếu Bearer hoặc Bearer hết hiệu lực chuyển `/login`. Refresh xác minh lại cùng phiên, Back từ bfcache cũng xác minh trước khi hiện lại workspace. Dashboard dùng chung và chạy Real Mode tại entry nội bộ.

Các endpoint Customer và Staff cũ vẫn dùng được theo namespace riêng. Việc quyết định role cho UI chỉ đi qua endpoint chung. Quyền Backend tiếp tục thực thi trên từng REST request và WebSocket subscription/delivery. ADMIN vẫn gọi Queue và Product/FAQ nhưng bị từ chối Claim, Staff History và Reply. STAFF vẫn có Queue, Claim và hội thoại được gán.

## Identifier và cách ly phiên

- Chuẩn hóa identifier bằng trim và lowercase theo `Locale.ROOT`. Customer dùng username hoặc email. Username vẫn chỉ nhận `[a-z0-9][a-z0-9_.-]{2,29}`, vì vậy không thể lẫn với email nội bộ hợp lệ. Staff/Admin dùng email và được xác thực bằng verifier hiện có.
- Hai câu `EXISTS` trong cùng truy vấn phân giải namespace trước khi kiểm tra mật khẩu. Chỉ xác thực theo một nhóm. Collision bị từ chối trước hai verifier; một email thuộc Staff/Admin, kể cả inactive, bị chặn khi đăng ký Customer. Truy vấn PostgreSQL local cho **0 collision** lúc kiểm tra. Không thêm migration hoặc sửa tài khoản đang có.
- Customer tiếp tục dùng BCrypt và login session trong PostgreSQL. Staff/Admin tiếp tục dùng Argon2id và StaffSessions. Unified login dùng giới hạn Customer chung trước phân giải, sau đó nhánh nội bộ dùng thêm cùng `StaffLoginThrottle` với endpoint Staff cũ.
- Login thành công xoay/thu hồi cookie Customer cũ và thu hồi Bearer trước đó nếu browser gửi nó. Khi chuyển sang Staff/Admin, Backend thu hồi Customer session và trả cookie hết hạn nếu có; khi chuyển sang Customer, Backend cấp cookie và không trả Bearer. Mật khẩu sai không thu hồi phiên đang dùng. Nếu DB không thu hồi được Customer session, Backend hủy Bearer mới trước phản hồi lỗi.
- Logout gọi endpoint tương ứng trước khi xóa state và về `/login`. Dashboard/ChatWidget cũ unmount, dừng polling và đóng WebSocket. Backend từ chối credential đã thu hồi. SessionStorage giữ Bearer theo tab như trước. Việc chuyển vai trò thu hồi Bearer của tab gửi nó, không đăng xuất toàn bộ thiết bị.
- Chuyển khỏi Customer dọn cache Guest đã gắn danh tính. Guest chưa gắn khách vẫn dùng được và có thể attach khi Customer đăng nhập. Giỏ hàng dùng cơ chế hiện có. Các endpoint ownership giữ nguyên kiểm tra cả Guest credential và phiên Customer đã liên kết.

## Kết quả kiểm thử

| Kiểm tra | Kết quả |
| --- | --- |
| Backend | **TEST_PASS 946/946**, gồm 112 ca focused. Maven đóng gói thành công |
| Frontend | **TEST_PASS 135/135**, gồm 24 ca focused. Typecheck, Vite build và `git diff --check` đạt |
| PhoBERT | **TEST_PASS 6/6** contract Python, **RUNTIME_PASS 10/10** ca HTTP thật gồm tư vấn, FAQ và Guest Handoff |
| HTTP/STOMP và PostgreSQL thật | **RUNTIME_PASS 9/9** với Customer, STAFF và ADMIN. Kiểm tra email dành riêng, lỗi credential chung, xoay/thu hồi phiên, STOMP bị thu hồi, ADMIN bị chặn Claim/History/Reply/SUBSCRIBE, Staff identity và Live Chat hai chiều không BOT sau Claim |
| Desktop với Backend thật | **RUNTIME_PASS** đăng ký và chuyển trang sau đếm ngược, Customer/Staff/Admin đi đúng route, F5 dùng lại phiên, URL nội bộ trực tiếp áp dụng role guard, logout và Back. Login/Register đã kiểm tra ở 1366×768 và 1920×1080 |
| Dữ liệu inactive/collision | Logic inactive và collision kiểm tra bằng test. Truy vấn runtime cho 0 collision và cả ba tài khoản demo active, nên không dựng fixture bằng cách đổi dữ liệu thật |

Minh chứng local: `backend/target/unified-login-staff-runtime.json`, `backend/target/unified-ai-regression.json` và `backend/target/unified-regression.log`. Browser chạy trên Vite 5176, proxy tới Backend 8082. Dữ liệu QA có định danh riêng.

Thay đổi chính nằm ở `CustomerAuthController`, `CustomerAuthService`, `UnifiedStaffLogin`, `StaffLoginController` và `StaffSecurityConfiguration` phía Backend. Frontend dùng `customerAuthApi`, `CustomerAuth`, `CustomerAuthPage`, `CustomerPortal` và bảng `authRoutes` cho login. `InternalPortal`, `admin4-main`, `AdminApp`, `AdminDashboard`, `staffApiClient` và Vite đảm nhiệm entry nội bộ, xác minh role và logout. Các test cùng script QA nằm trong commit.

## Restart và nghiệm thu Desktop

Mở terminal Backend, dùng cấu hình PostgreSQL/PhoBERT đã có, dừng bản cũ và chạy:

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend
$env:SERVER_PORT='8080'
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
```

Ở terminal Frontend:

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\frontend
$env:VITE_API_MODE='real'
$env:VITE_PROXY_TARGET='http://127.0.0.1:8080'
npm run dev -- --port 5173 --strictPort
```

Với port tùy chọn, thêm origin Frontend tương ứng vào `chatbot.customer.allowed-origins` và `CHAT_WS_ALLOWED_ORIGINS` trước khi chạy Backend. Vite dùng `/staff4` và `/admin4` cho cùng `admin4.html`. Lệnh `npm run preview` cũng dùng cùng route rewrite.

1. Vào [Login](http://127.0.0.1:5173/login) bằng Chrome Desktop. Đăng nhập lần lượt Customer, Staff và Admin, đối chiếu `/client4`, `/staff4`, `/admin4` và kiểm tra không có form thứ hai.
2. Với Staff đang đăng nhập, mở `/admin4`, kiểm tra chuyển `/staff4`. Làm ngược lại với Admin. Thử F5, URL trực tiếp, logout và Back.
3. Mở Guest chat và thêm hàng vào giỏ, đăng nhập Customer rồi đổi role. Kiểm tra giỏ còn và lịch sử riêng không xuất hiện dưới phiên khác. Kiểm tra Customer login giữa chat đang được Staff hỗ trợ.
4. Staff xem Queue/Claim/History/Reply và danh tính Customer. Admin quản lý Product/FAQ và không Claim. Kiểm tra Live Chat hai chiều và BOT không tự trả lời sau Claim.
5. Xem Login/Register tại 1920×1080 và 1366×768. Typography, ảnh editorial, Google disabled và thông báo đăng ký 10 giây dùng UI GĐ6.

Script HTTP tạo tài khoản/hội thoại QA và hỏi mật khẩu trong terminal. Đăng nhập nội bộ có thể xoay phiên hiện tại theo chính sách cũ. Evidence chỉ ghi mã ca, trạng thái và mô tả.

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend
..\ai\.venv\Scripts\python.exe scripts/unified_login_qa.py --with-staff --base-url http://127.0.0.1:8080 --output target/unified-login-staff-runtime.json
```
