# Customer Authentication — bàn giao Giai đoạn 6

Branch triển khai: `feature/customer-auth`; baseline `149aa24`. Không push hoặc merge.

## Phạm vi đã thực hiện

- Customer đăng ký/lưu PostgreSQL, đăng nhập bằng username/email, `/me`, logout có thu hồi phiên thật.
- Username chuẩn hóa lowercase, email lowercase; unique constraint giải quyết cả đăng ký đồng thời.
- BCrypt cost 12, mật khẩu tối thiểu 8 ký tự và tối đa 72 byte UTF-8; giữ nguyên khoảng trắng trong mật khẩu. Không lưu confirmPassword.
- Cookie `atelier_customer`: HttpOnly, SameSite=Strict, Path=/, TTL 2 giờ, Secure khi dùng HTTPS. Chỉ SHA-256 của token được lưu DB.
- API mutation yêu cầu `X-Customer-Request: 1`, kiểm tra Origin khi có và từ chối `Sec-Fetch-Site: cross-site`. Login/register có giới hạn tần suất và số tác vụ BCrypt đồng thời.
- Customer nằm ở bảng riêng, không có quyền tự chọn role hay thay đổi staff_users; quyền ADMIN/STAFF hiện hành giữ nguyên.
- Giao diện `/login`, `/register` chung layout Dark & Gold, ảnh editorial, serif, toàn bộ nội dung tiếng Việt. Google disabled/Sắp ra mắt, không OAuth giả.
- Chỉ HTTP 201 với Account DTO hợp lệ mới hiện đăng ký thành công; thông báo 10 giây có thanh tiến trình, chuyển ngay/đóng/Escape, dọn timer, không tự login hoặc chuyển mật khẩu qua route.
- Header Home hiển thị tài khoản thật và logout. Cart và Mock Order vẫn sử dụng cơ chế cũ. Không đổi giao diện Home ngoài mục tài khoản.
- Queue, hội thoại đang xử lý, tiêu đề và nhãn người gửi CUSTOMER hiển thị họ tên + username thật. Guest dùng mã rút gọn.

## Contract và ownership

| API | Body/credential | Thành công |
|---|---|---|
| POST `/api/v1/customer/auth/register` | fullName, username, email, password, confirmPassword; không nhận role | 201, Account công khai, không Set-Cookie |
| POST `/api/v1/customer/auth/login` | identifier, password | 200, customer/expiresAt + cookie HttpOnly |
| GET `/api/v1/customer/auth/me` | Cookie, không nhận customerId/query | 200, customer/expiresAt |
| POST `/api/v1/customer/auth/logout` | Cookie, body rỗng hoặc `{}` | 200 loggedOut=true, thu hồi DB session + xóa cookie |
| POST `/api/v1/customer/auth/attach-guest` | Cookie + Authorization: Guest token, body rỗng hoặc `{}` | 200 attached=true, customerId từ server |

Lỗi: 400 validation, 401 credential/phiên không hợp lệ, 403 ownership/CSRF, 409 trùng username/email, 415 media type, 429 rate limit, 503 DB unavailable.

V3 thêm `customers`, `customer_login_sessions` và hai FK nullable trong `customer_sessions`. Conversation tiếp tục dùng FK Guest Session hiện hữu: conversation → customer_sessions → customer. Không thêm cột customerId trùng lặp trong conversations.

Frontend chỉ có thể liên kết khi giữ đúng Guest credential; server khóa Guest row, xác thực cookie và không cho đổi chủ sang Customer khác. Attach không đổi conversation ID, history, trạng thái hoặc assignedStaffId. Guest mới tạo khi đang login được gắn Customer từ cookie server.

Guest chưa liên kết vẫn hoạt động độc lập. Guest đã liên kết yêu cầu cả Guest token và đúng account session cookie. REST chặn truy cập chéo; WebSocket kiểm tra binding tại CONNECT/SUBSCRIBE và trước delivery. Logout/expiry thu hồi quyền của token Guest đã liên kết và socket cũ. Không thay STOMP destination/protocol/lifecycle.

Frontend xóa cache Guest khi logout/đổi sang Customer khác; cart được giữ. Chức năng này không triển khai danh sách hội thoại theo tài khoản hoặc phục hồi hội thoại cũ sau khi đã logout và mất Guest credential.

## Kiểm chứng ngày 03/12/2026

| Nhóm | Kết quả và giới hạn |
|---|---|
| SOURCE_CONFIRMED | Migration mới V3; không sửa V1/V2, schema staff hoặc dữ liệu FAQ/catalog/chat cũ |
| TEST_PASS | Maven: **936/936**, không failure/error/skip; có auth validation, inactive account, rate limit, bound Guest revocation, WebSocket ownership và regression cũ |
| TEST_PASS | Vitest: **124/124**; form, timer 10s, double-submit, restore/logout/account switch, API contract, Staff identity, sender refresh, Guest loop, catalog/cart/Mock Order/Staff RBAC |
| TEST_PASS | TypeScript và Vite production build; `git diff --check` |
| RUNTIME_PASS | Backend 8081 + PostgreSQL thật: AUTH-01..08, OWN-01..04, GUEST-01, WS-01..02, DB-01 (**16 ca**) |
| RUNTIME_PASS | Chủ workspace chạy với credential riêng: STAFF-01..03, cùng AUTH/OWN/GUEST (**15/15** trong file Staff). Đã đọc lại file evidence |
| RUNTIME_PASS | Tổng **19 ca khác nhau** giữa hai lượt: register/login/me/logout, BCrypt thực, expiry thực, concurrent duplicate, trùng tên/khác username, hai hội thoại, cross-account/anonymous denied, Guest attach và chat đang được hỗ trợ giữ lịch sử/trạng thái |
| RUNTIME_PASS | Queue identity A/B đúng; ADMIN Claim 403, STAFF Claim 200, history đúng quyền, hai chiều qua API, duplicate count=1, không BOT sau Claim |
| RUNTIME_PASS | STOMP thực: cookie đúng CONNECTED 1.2; thiếu cookie ERROR FORBIDDEN; socket đã mở bị ERROR SESSION_EXPIRED khi SUBSCRIBE sau logout |
| RUNTIME_PASS | Vite 5174 `/login`, `/register`, `/client4`: HTTP 200 đúng Customer entry; `/api/v1/customer/auth/me` chưa login: 401 UNAUTHENTICATED qua proxy |
| NOT_RUN | Đánh giá hình ảnh/keyboard thực trên Chrome Desktop 1920×1080, 1366×768. WebView không attach được tab sau hai lần thử; không dùng test mock để tuyên bố UI runtime PASS |
| NOT_RUN | Inactive account trên DB thật (app không có quyền đổi is_active); logic BCrypt + inactive đã được kiểm thử unit. Không thay ACL để dựng fixture |

Evidence local (không commit log/build artifact): `backend/target/customer-auth-runtime.json`, `backend/target/customer-auth-staff-runtime.json`, `backend/target/customer-regression.log`, `frontend/test-customer-regression.log`, `frontend/build-customer.log`.

AUTH-08 dùng một session fixture TTL 2 giây được INSERT bằng quyền app hiện có; `/me` 200 trước và 401 sau expiry. Không thay TTL 2 giờ của phiên cấp qua API. Script chỉ tạo dữ liệu QA có tên duy nhất, không xóa/reset dữ liệu.

## Khởi động và chạy kiểm thử

Migration V3 đã được chủ workspace chạy thành công; không cần seed lại, không chạy lại thủ công SQL đã áp dụng.

Giữ biến môi trường DB local đang có; không ghi mật khẩu vào Git/command line. Dừng Backend 8080 cũ bằng Ctrl+C trong terminal của nó rồi chạy:

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend
$env:SERVER_PORT='8080'
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
```

AI giữ cấu hình đang hoạt động. Frontend ở terminal riêng:

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\frontend
npm run dev
```

Nếu dùng Backend kiểm thử 8081/Frontend 5174, cấu hình `VITE_PROXY_TARGET=http://127.0.0.1:8081` và thêm `http://127.0.0.1:5174` vào `chatbot.customer.allowed-origins` cùng allowed origins WebSocket; không commit `.env.local`.

```powershell
# tại backend, credential chỉ được hỏi trong terminal của bạn
..\ai\.venv\Scripts\python.exe scripts/customer_auth_qa.py --with-staff --base-url http://127.0.0.1:8080 --output target/customer-auth-staff-runtime.json
# tùy chọn kiểm chứng hash/expiry với DB_PASSWORD đã có sẵn trong environment
..\ai\.venv\Scripts\python.exe scripts/customer_auth_qa.py --database-checks --base-url http://127.0.0.1:8080
.\mvnw.cmd -o -B -ntp test
```

```powershell
# tại frontend; biến mock chỉ dành cho fixture regression trong terminal test
$env:VITE_API_MODE='mock'
npm test -- --reporter=dot
Remove-Item Env:VITE_API_MODE
npm run typecheck
npm run build
```

## Checklist Chrome Desktop

- [ ] 1920×1080 và 1366×768: `/login`, `/register` có hai cột, ảnh/typography/màu sắc đúng reference; không che input hoặc nút; Register có thể cuộn nếu cần.
- [ ] Tab/Shift+Tab, Enter, hiện/ẩn mật khẩu, inline validation, trạng thái đang xử lý; Google disabled có “Sắp ra mắt”.
- [ ] Đăng ký thật → thông báo đủ 10 giây, thanh tiến trình; thử chờ/chuyển ngay/đóng. Không tự login và không mang password sang trang Login.
- [ ] Đăng nhập username/email → Header tên thật; F5 khôi phục từ `/me`; logout và Back không khôi phục quyền của cookie cũ.
- [ ] Khách Guest có lịch sử → login cùng tab → giữ conversation/messages; login khi Staff đang hỗ trợ → giữ AGENT_ACTIVE, assignment và trao đổi được.
- [ ] Hai Customer cùng họ tên/khác username → hai conversation; Staff Queue/header/active chat/sender phân biệt đúng @username.
- [ ] Logout A → login B: không hiển thị lại history A; Guest mới và Guest Handoff vẫn dùng được.
- [ ] Staff Claim và chat hai chiều không F5; ADMIN không Claim; BOT không chen vào sau Claim.
- [ ] Home, tìm/lọc/xem sản phẩm, chọn biến thể/thêm giỏ/Mock Order/tra cứu còn dùng được.

Không nghiệm thu hoặc tối ưu Mobile chuyên sâu theo phạm vi mới. Responsive cơ bản được giữ nguyên.

## Tài sản hình ảnh

Asset mới: `frontend/src/assets/auth-editorial.png` (PNG 1,910,940 byte), tạo bằng imagegen cho riêng layout authentication. Không sửa ảnh tham chiếu hoặc ảnh Home. Công cụ hoàn tất thành công, ảnh đã được xem trước khi dùng; không có logo/text/UI trong asset.

Prompt sử dụng:

> Generate a production website photographic asset, photorealistic-natural luxury fashion editorial, portrait 2:3 framing. One adult female fashion model, full length, poised walking motion with a flowing long black silk dress and an oversized structured black blazer draped open, luxurious restrained styling, dark slicked-back hair, black heels. Warm cinematic champagne-gold spotlight and dramatic soft shadow against a textured warm bronze studio background, darker brown on left and softly luminous amber at right, charcoal black clothing, natural skin, refined magazine fashion photography. Entire figure visible with tasteful breathing room around head and feet; premium realistic fabric texture and natural anatomy. Intended as the right-hand photograph on ATELIER 4 dark-and-gold authentication pages, so ONLY the fashion photograph, NO text, NO typography, NO logos, NO interface, NO border, NO watermark. Match the sophisticated black-and-gold mood of the provided design reference without copying its UI.
