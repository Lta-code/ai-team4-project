# BE-02 — Authentication, Authorization và Conversation State Machine

**Trạng thái:** Thiết kế BE-02 có các quyết định Guest REST demo đã được phê duyệt trong BE-12 và BE-14. Phần Staff/Admin, WebSocket và các quyết định ghi `Proposed` hoặc `Pending` tiếp tục theo phạm vi thiết kế.

## 1. Purpose and Scope

Xác định danh tính Guest/STAFF/ADMIN, quyền trên từng conversation và quy tắc chuyển trạng thái, làm đầu vào cho các task contract/implementation sau. Deliverable duy nhất là tài liệu này; không viết Spring Security, Controller, Service, Entity, API, migration hoặc BE-03.

### 1.1. Quy ước trạng thái quyết định

| Nhãn | Ý nghĩa |
| --- | --- |
| Confirmed | Có cơ sở trực tiếp từ đặc tả hoặc yêu cầu người dùng; ghi rõ nguồn. Với SRS thiết kế dự kiến, nhãn này chỉ xác nhận nội dung baseline, không chứng minh sản phẩm hoạt động hoặc mọi lựa chọn đã được nhóm duyệt |
| Proposed | Phương án kỹ thuật đề xuất trong BE-02, cần review; không được dùng như quyết định đã duyệt |
| Pending | Chưa có bằng chứng nhóm phê duyệt hoặc còn mâu thuẫn; ghi owner và ảnh hưởng ở mục 10 |

### 1.2. Nguồn và hiện trạng

- **R1:** [BE-01-requirements-review.md](BE-01-requirements-review.md), commit `ba27c15`; tập trung FR-01–FR-04, FR-06/09–FR-19, BR-02/03/05–BR-08, BR-CT-04–BR-CT-07 và OQ-04/05/08/09/10/12/13/14.
- **R2:** `../Đặc tả Bài Toán.docx`, tính từ repository root: SRS/SDD v2.0 ngày 30/10/2026; §2.2, §3.3–3.4, §4.1, §5.2–5.4, §6.4/6.8, §7, §8 và §11. Đây là file ở thư mục cha, khác DOCX cùng tên trong repository.
- **R3:** `Đặc tả Bài Toán.docx` tại repository root, nội dung “KẾ HOẠCH CÔNG VIỆC BACKEND”; BE-02 yêu cầu ma trận Guest/Staff/Admin và các transition hợp lệ.
- **R4:** `../AI_Chatbot_PostgreSQL_Package.zip`, đã đọc DDL V1, thiết kế và seed; chỉ đối chiếu, không thực thi SQL.
- **R5:** `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx`; BE-02 phụ thuộc BE-01, yêu cầu bảng ACL/state được nhóm xem và chốt.
- **R6:** [README.md](../../README.md) và yêu cầu BE-02 hiện tại của Dũng.

Đã đọc lại các phần liên quan, xác nhận hash R2/R3/R4/R5 khớp các nguồn đã ghi trong BE-01. Chưa có bản PDF để đối chiếu. `feature/backend` đồng bộ `origin/feature/backend` tại `ba27c15` khi bắt đầu; chỉ hai DOCX người dùng thêm đang untracked. Không sửa hoặc đưa các DOCX vào commit này; không thay đổi `main`.

### 1.3. Tài liệu kỹ thuật tham khảo

Các nguồn chính thức dưới đây hỗ trợ phương án Proposed, không thay quyền/phạm vi của dự án và không xác lập phiên bản dependency:

| Nguồn | Nội dung tham khảo |
| --- | --- |
| [OWASP Session Management](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html) | Session identifier, cookie, expiry và session fixation |
| [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) | Adaptive password hashing và Argon2id |
| [OWASP Authentication](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html) | Login error không tiết lộ tài khoản và login throttling |
| [Spring STOMP Token Authentication](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/authentication-token-based.html) | Browser handshake và xác thực tại STOMP CONNECT |
| [Spring WebSocket Security](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html) | CONNECT CSRF, SUBSCRIBE authorization và giới hạn bảo vệ outbound |
| [PostgreSQL Explicit Locking](https://www.postgresql.org/docs/current/explicit-locking.html) | Row lock/transaction; không có nghĩa đã chọn PostgreSQL phiên bản trong trang tham khảo |

## 2. Actors and Roles

**Confirmed — R2 §2.2/§6, R3:** Guest không cần tài khoản nhưng phải có credential phiên; STAFF/ADMIN là tài khoản trong `staff_users`, role do server đọc từ DB. Bot/worker là thành phần nội bộ; ML service không có quyền tự gửi tin hoặc sửa trạng thái hội thoại.

| Actor/Role | Danh tính do Backend xác định | Quyền nghiệp vụ có căn cứ | Giới hạn |
| --- | --- | --- | --- |
| Anonymous | Chưa xác thực | Bắt đầu Guest Session | Chưa có quyền trên conversation cũ |
| Guest | `customer_sessions.id` từ token đã xác thực | Gửi/đọc tin của phiên mình, yêu cầu nhân viên | Không Staff/Admin API; không tự đặt owner, role hoặc sender_type |
| STAFF | `staff_users.id`, role STAFF, is_active=true | Queue/claim, đọc và trả lời conversation được giao | Claim là ngoại lệ được phép tiếp cận hội thoại chưa được giao; không cho quyền đọc toàn bộ history trước claim |
| ADMIN | `staff_users.id`, role ADMIN, is_active=true | Quản lý product/FAQ, xem history theo ma trận R2 §2.2; tiếp quản/return theo nguồn và policy | Không mặc định mọi quyền STAFF; quyền Admin reply/override còn Pending, return là P1; không tự cấp quyền close |
| Internal Bot/Worker | Luồng server tin cậy, gắn CUSTOMER message đã commit | Phân loại/decision và ghi BOT khi đủ guard; yêu cầu handoff theo rule | Không nhận role BOT/STAFF hoặc callback đáng tin chỉ từ JSON client |

Một `staff_users` row có một role STAFF hoặc ADMIN theo CHECK hiện tại. Backend không tự thêm role Guest vào bảng này, không tạo role hierarchy hoặc API quản lý tài khoản mới trong BE-02.

## 3. Authentication Design

### 3.1. Authentication và authorization

**Confirmed:** Authentication xác minh credential và dựng principal; authorization kiểm principal có được thực hiện action trên resource cụ thể hay không. Token hợp lệ của Guest A không cấp quyền trên conversation B. STAFF đăng nhập thành công không thay điều kiện assignment. UUID khó đoán, FK hoặc role do Frontend gửi không thay các bước kiểm quyền (R2 BR-07/BR-CT-07).

**Proposed:** Dựng principal từ nguồn server: Guest có sessionId; Staff/Admin có staffId và role hiện hành. Các trường `role`, `userId`, `assignedStaffId`, `customerSessionId`, `senderType` trong payload không được dùng để xác thực hoặc cấp quyền.

Guest REST demo xác thực request Guest bằng credential đã duyệt ở §3.2. Đề xuất chọn đúng một identity cho các route có cả Guest và Staff/Admin, với nhánh Staff, cookie và cách áp dụng cho STOMP CONNECT tiếp tục theo D02-04/06.

### 3.2. Guest Token

**Confirmed — R2 §4.1/§7/§8.5; R4:** Token khó đoán, có expires_at; DB chỉ lưu public_token_hash. DDL kiểm hash là 64 ký tự hex thường và expires_at > created_at. Token không được xuất hiện trong URL hoặc log; token mới không tự nhận history của phiên cũ.

**Confirmed — Guest REST demo theo BE-12 và BE-14:**

1. Dùng 32 byte CSPRNG, mã hóa Base64URL không padding thành opaque token và lưu digest SHA-256.
2. Lưu SHA-256 của token dưới dạng 64 hex thường vào public_token_hash; không lưu raw token trong DB. Tạo session và conversation BOT_ACTIVE, assigned_staff_id=NULL trong cùng transaction. Raw token chỉ trả trong response tạo phiên, không có API đọc lại raw token.
3. Với REST demo, nhận đúng một header `Authorization: Guest <opaque-token>`. Scheme `Guest` không phân biệt hoa thường. Token giữ nguyên hoa thường theo giá trị đã phát hành. `401` trả `WWW-Authenticate: Guest`. Client gửi token qua header đã duyệt.
4. Backend validate format/giới hạn header, hash và tìm session tương ứng; kiểm thời gian UTC, `now < expires_at`. Không chấp nhận token client tự tạo chưa có trong DB. `now >= expires_at` là hết hạn.
5. Guest token sai/không có/hết hạn/thu hồi: từ chối request bảo vệ, không tạo message/đổi state. Không âm thầm tạo phiên mới trong action đang thất bại. Frontend có thể chủ động tạo phiên mới nhưng không tự gán lại history.

**Proposed — lưu trữ phía Frontend:** Ưu tiên giữ token trong memory. Việc dùng sessionStorage theo tab cần review rủi ro XSS.

**Proposed — thu hồi tương thích schema:** Có thể vô hiệu token Guest bằng transaction thay public_token_hash bằng hash của verifier ngẫu nhiên mới không phát ra ngoài, giữ sessionId/FK và lịch sử. Token cũ không còn lookup được; logout/rotate credential không đồng nghĩa đóng conversation. Socket gắn credential cũ phải bị ngắt và ngừng nhận dữ liệu. Đây là đề xuất cơ chế nội bộ, chưa tạo API revoke/renew và chưa có cột revoked_at. Không cần sửa DDL để mô tả phương án này; việc có áp dụng ở MVP vẫn Pending D02-03.

**TTL demo đã duyệt trong BE-12:** `PT2H`, với `expires_at` tuyệt đối kể từ lúc phát hành. Nơi giữ token phía client, renew/rotate, cơ chế thu hồi và thời điểm hiệu lực với request đang chạy tiếp tục Pending. Staff authentication thuộc quyết định riêng.

### 3.3. STAFF/ADMIN login và phiên làm việc

**Confirmed — R2 §7/§8, R4:** Tài khoản dùng email/password_hash, role STAFF/ADMIN và is_active. DDL có unique index LOWER(email), không có bảng staff_sessions/refresh_tokens. Cơ chế đăng nhập chưa được nhóm chốt.

**Proposed — D02-04:** Dùng server-side HTTP session cho ứng dụng Spring Boot đơn instance; sessionId opaque ở cookie, không tự chọn JWT/refresh token. Session store do runtime quản lý, không tự thêm bảng hoặc Redis. Nếu dùng memory thì restart làm mất phiên Staff/Admin, cần đăng nhập lại; không tuyên bố session tồn tại qua restart hoặc hỗ trợ nhiều instance.

Luồng đề xuất: chuẩn hóa email trim/lowercase → tìm tài khoản → kiểm mật khẩu bằng password-hashing library → kiểm is_active và role hợp lệ → tạo/đổi sessionId sau login để tránh fixation. Không gắn sessionId cũ do client chọn vào principal mới. Thất bại trả lỗi chung, không phân biệt email không tồn tại/sai password/tài khoản inactive; áp throttling nhưng thông số còn Pending.

Cookie đề xuất: host-only, HttpOnly, Secure khi HTTPS, SameSite=Lax và phạm vi path được review. Môi trường local HTTP phải có cấu hình rõ, không bỏ Secure ở cấu hình public. Với cookie auth, các action thay đổi dữ liệu và login/logout cần CSRF protection cùng Origin/CORS allowlist; SameSite không thay CSRF. Đề xuất chạy FE/BE qua cùng origin/proxy demo, cấu hình cụ thể chờ nhóm duyệt. Các nguyên tắc này tham khảo [OWASP Session Management](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html).

Mỗi request bảo vệ phải kiểm session còn hiệu lực và account hiện tại còn active/đúng role; không chỉ tin snapshot role cũ trong session. Logout vô hiệu session trên server và cookie; đổi mật khẩu, deactivate hoặc đổi role cần policy thu hồi các phiên/socket liên quan. Idle timeout, absolute timeout, concurrent sessions và xử lý tài khoản bị deactivate khi đang giữ chat đều Pending. Không tự chuyển assignment hoặc trả Bot khi logout.

### 3.4. Lưu và kiểm tra password

**Confirmed:** Chỉ lưu password_hash, không plaintext hoặc password trong seed/log (R4). Không dùng hash token Guest để thay phương pháp password hashing.

**Proposed — D02-05:** Ưu tiên Argon2id với salt riêng do thư viện hỗ trợ, lưu encoded hash có algorithm/parameters/salt trong password_hash; kiểm bằng hàm verify/matches của thư viện, không tự so password/hàm crypto. Xác minh format vừa VARCHAR(255), thư viện tương thích phiên bản Java/Spring và benchmark cost trước implementation. Chưa thêm dependency hoặc ấn định cost. Đây là đề xuất theo [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html), chưa là quyết định nhóm.

Password policy, account provisioning và lựa chọn thay thế nếu runtime không hỗ trợ Argon2id là Pending; không tự fallback hoặc tạo public registration/reset-password API. Login failure nên có thông báo chung và throttling, tham khảo [OWASP Authentication](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html).

### 3.5. WebSocket authentication

**Confirmed — R2 §8.3/§8.5, R5 BE-05:** CONNECT phải gắn identity thật; SUBSCRIBE phải có ACL. Path `/ws/chat` là thiết kế sơ bộ, không phải endpoint đã triển khai.

**Proposed — D02-06:** Với browser Guest, truyền credential bằng native STOMP header ở CONNECT; transport handshake có thể chưa có Guest identity nhưng không được SUBSCRIBE/nhận dữ liệu trước CONNECT xác thực. Backend phải chủ động verify và gắn principal trước message authorization; không giả định `connectHeaders` là HTTP handshake headers hoặc Spring tự hiểu chúng. Staff/Admin dùng HTTP session cookie hợp lệ; policy CSRF áp dụng ở CONNECT cho cookie auth. Các giới hạn browser/custom header và thứ tự authentication được mô tả trong [Spring Token Authentication](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/authentication-token-based.html).

Đề xuất lựa chọn identity nhất quán: nếu CONNECT có Guest header thì verify và chỉ gắn principal Guest, không cộng quyền Staff cookie; header Guest sai phải fail, không fallback sang Staff. Nếu không có Guest header thì chỉ nhận Staff/Admin session hợp lệ. Không tin native headers login/passcode/user/role do client khai báo. Chi tiết phối hợp Guest token, CSRF bootstrap và Spring version cần được chốt ở BE-05; không tắt CSRF toàn ứng dụng để làm CONNECT chạy.

Khi token/session hết hạn, logout/thu hồi hoặc account mất quyền, phải dừng delivery/ngắt socket tương ứng; heartbeat không tự gia hạn Guest expires_at. CONNECT thành công không cấp quyền nhận dữ liệu vô thời hạn. Reconnect phải xác thực và authorize lại.

### 3.6. Đối chiếu PostgreSQL

| Thiết kế | Schema R4 đang có | Trách nhiệm còn ở Backend / giới hạn |
| --- | --- | --- |
| Guest credential | customer_sessions.public_token_hash unique, CHECK 64 hex; expires_at > created_at | CSPRNG, hash/lookup/expiry và ownership; chưa có revoked_at/renew policy |
| Staff identity | staff_users.email, password_hash, role, is_active; unique LOWER(email) | Verify password, account active, session lifecycle; không có bảng session/refresh token |
| Conversation owner | customer_session_id NOT NULL FK | So sessionId từ principal với owner, không lấy owner từ payload |
| State/assignment | BOT_ACTIVE/WAITING_AGENT yêu cầu assignee NULL; AGENT_ACTIVE yêu cầu assignee khác NULL; CLOSED có thể giữ former assignee | CHECK không bảo đảm actor có quyền hoặc transition hợp lệ; phải kiểm trong transaction |
| Staff message | sender_staff_user_id NOT NULL khi sender_type=STAFF; sender khác không có staff attribution | Staff ID phải từ principal và khớp assignment; FK không kiểm is_active/role |
| State audit | handoff_events: REQUESTED/CLAIMED/RETURNED/CLOSED; CLAIMED/RETURNED yêu cầu staff_user_id | State + assignment + event atomic; chưa có event CANCELLED hoặc lý do callback skipped riêng |
| Sequence/idempotency | Unique conversation+sequence và conversation+client_message_id; payload hash | Cấp seq/replay/conflict và worker dedup cần service/transaction; không tự sửa DDL |

## 4. Authorization Matrix

### 4.1. Quy tắc kiểm quyền tài nguyên

**Confirmed — BR-07/BR-CT-07:** Backend xác thực trước; lấy conversation từ DB và kiểm resource ownership trên mọi REST action và WS subscription. Guest: `conversation.customer_session_id == principal.sessionId`. STAFF history/reply: kiểm assigned_staff_id tương ứng; gửi còn cần AGENT_ACTIVE. ADMIN history có cơ sở ở R2 §2.2 nhưng quyền sửa/override không tự suy ra từ quyền đọc. Claim dùng queue permission và guard WAITING_AGENT, là ngoại lệ rõ ràng với yêu cầu “đã được giao”.

**Confirmed — Guest REST demo, BE-14 ngày 29/11/2026.** `401 UNAUTHENTICATED` khi thiếu hoặc sai token, `401 SESSION_EXPIRED` khi hết hạn, cùng `404 NOT_FOUND` cho sai owner hoặc conversation không tồn tại, `400 VALIDATION_ERROR` khi UUID conversation sai sau xác thực, và `503 SERVICE_UNAVAILABLE` khi database lookup không khả dụng. `401` có `WWW-Authenticate: Guest`. BE-17 xác nhận Guest owner có token hợp lệ được đọc history trên CLOSED.

Các endpoint bên dưới lấy từ contract sơ bộ R2 §8 hoặc nhóm action; không thiết kế request/response/OpenAPI của BE-03. Nhãn C/P là Confirmed quyền nghiệp vụ/Proposed mapping kỹ thuật; Pending không cấp thêm quyền. Feature P1 chưa được bật chỉ vì có một dòng trong ma trận.

| ID | Actor hoặc Role | REST endpoint / nhóm endpoint | Method / action | Điều kiện được phép | Điều kiện từ chối / mã lỗi dự kiến | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| A-01 | Anonymous/Guest | /api/v1/guest-sessions | POST | Khởi tạo phiên mới độc lập và kiểm input | Invalid input 400. Rate limit chưa triển khai. Không gán history cũ từ ID client. | BE-13 triển khai tạo phiên |
| A-02 | Guest | /api/v1/conversations/{id}/messages | POST | Token hợp lệ, đúng owner; BOT_ACTIVE/WAITING_AGENT/AGENT_ACTIVE; payload hợp lệ | Credential 401; khác owner 404; CLOSED 409; validation 400; key khác payload 409 | C/P |
| A-03 | Guest | /api/v1/conversations/{id}/messages | GET/history | Đúng owner và token còn hiệu lực; đề xuất đọc được cả history CLOSED theo retention | Credential 401; khác owner/not found 404; không lấy token mới gắn history cũ | C quyền; P closed-read |
| A-04 | STAFF | /api/v1/conversations/{id}/messages | GET/history | Assigned cho chính Staff; account/session hợp lệ; CLOSED chỉ theo chính sách giữ former assignee | 401/403 role; ngoài assignment 404; quyền history sau release còn Pending | C/P |
| A-05 | ADMIN | /api/v1/conversations/{id}/messages | GET/history | Account/session Admin hợp lệ, đúng phạm vi một cửa hàng | 401/403; not found 404; chỉ quyền đọc, không tự cho quyền đóng/gửi | C/P |
| A-06 | Guest | /api/v1/conversations/{id}/handoff | POST | Token hợp lệ và đúng owner. BOT_ACTIVE chuyển trạng thái. WAITING_AGENT replay theo T-06. | 401 khi auth lỗi. Thiếu hoặc sai owner 404. AGENT_ACTIVE 409 INVALID_TRANSITION, CLOSED 409 CONVERSATION_CLOSED. | Confirmed BE-28 |
| A-07 | STAFF, ADMIN | /api/v1/staff/queue | GET | Staff Bearer, account active và role hiện tại. Chỉ metadata `conversationId`, `status`, `createdAt` của WAITING_AGENT chưa gán. | 401 cho credential lỗi, 403 nếu thiếu authority, 503 khi DB không khả dụng. | Confirmed BE-29 |
| A-08 | STAFF | /api/v1/staff/conversations/{id}/claim | POST | Staff Bearer, account active và hiện giữ role STAFF. Kiểm lại trong transaction trước khi khóa hội thoại. | 401 cho credential hoặc account không còn hợp lệ, 403 cho ADMIN, 404 nếu thiếu hội thoại, 409 nếu không đủ điều kiện claim. | Confirmed BE-30 |
| A-09 | STAFF | /api/v1/staff/conversations/{id}/messages | POST | Staff Bearer, active, đúng assignment và AGENT_ACTIVE. Server gắn sender từ principal. Kiểm quyền và state trước replay. | 401 cho auth lỗi. Sai role/assignee 403. Thiếu hội thoại 404. CLOSED còn assignment trả 409. | Confirmed BE-31 |
| A-10 | ADMIN | Nhóm Staff reply/override | SEND_STAFF_MESSAGE | Chưa có policy Admin reply rõ; không mặc định role hierarchy | Pending; không bật quyền bổ sung, nếu thử action chưa được cấp → 403 | Pending |
| A-11 | Guest | Nhóm /api/v1/staff/** | GET/POST/action | Staff routes yêu cầu Staff Bearer | Guest credential hoặc thiếu Staff Bearer trả `401 UNAUTHENTICATED` kèm `WWW-Authenticate: Bearer realm="staff"`. | Confirmed BE-27 |
| A-12 | ADMIN | /api/v1/admin/products, /api/v1/admin/products/{productId} | GET list, POST, PATCH | Staff Bearer BE-27 và ADMIN active. POST/PATCH tái kiểm role và active dưới khóa account trong transaction. GET list gồm cả inactive theo mặc định. | 401 cho phiên thiếu/sai/hết hạn/thu hồi hoặc account inactive. 403 cho STAFF hợp lệ. POST trả 409 khi trùng SKU. | Confirmed F-01–F-03 trong BE-33 |
| A-13 | ADMIN | /api/v1/admin/faqs, /api/v1/admin/faqs/{faqId} | GET list, POST, PATCH | Staff Bearer BE-27 và ADMIN active. POST/PATCH tái kiểm role và active dưới khóa account. GET list mặc định gồm cả inactive. | 401 cho phiên thiếu/sai/hết hạn/thu hồi hoặc account inactive. 403 cho STAFF hợp lệ. 409 cho cặp active trùng. | Confirmed G-01–G-03 trong BE-34 |
| A-14 | Guest, STAFF | Nhóm /api/v1/admin/** | GET/POST/PATCH/action | Không được phép dùng các role này | Credential thiếu/sai 401; credential hợp lệ sai role 403 | C/P |
| A-15 | Anonymous/Guest/STAFF/ADMIN | /api/v1/products | GET/public catalog | Public theo E-01. Mọi caller nhận cùng projection bảy trường của sản phẩm active. Header Authorization không tham gia xử lý. | `400 VALIDATION_ERROR`, `503 SERVICE_UNAVAILABLE`, `500 INTERNAL_ERROR`. | Confirmed trong BE-32 |
| A-16 | Người dùng đăng nhập STAFF/ADMIN | /api/v1/auth/login, /api/v1/auth/logout | POST | Login bằng credential tài khoản. Logout thu hồi đúng Staff Bearer. | Login fail `401 AUTHENTICATION_FAILED`. Throttle login `429 RATE_LIMITED` với `Retry-After` tính bằng giây. | Confirmed BE-27 cho login/logout. CSRF bootstrap vẫn Proposed. |
| A-17 | ADMIN | Nhóm metrics/dashboard | READ_METRICS | FR-16 P1; chỉ sau scope/API được duyệt, read-only | Chưa tạo/bật route; sai role 403 khi feature được hỗ trợ | C role; Pending P1 |
| A-18 | Assigned STAFF/ADMIN | Nhóm return-to-bot | RETURN_TO_BOT | FR-13 P1; policy duyệt, AGENT_ACTIVE; theo T-11 | Chưa bật P1; khi hỗ trợ: 401/403/404, invalid state 409 | C guard; Pending P1 |
| A-19 | Actor chưa chốt | Nhóm close/cancel | CLOSE/CANCEL | Không cấp quyền close/cancel cho Guest/Staff/Admin khi chưa có policy | Chưa có action/route được bật; không tự thêm quyền | Pending |
| A-20 | Guest/STAFF/ADMIN | /ws/chat transport + STOMP | CONNECT | Xác thực theo §3.5; origin/CSRF theo auth mode đã duyệt | HTTP trước upgrade: 401/403 khi áp dụng; sau upgrade: STOMP ERROR rồi disconnect | C yêu cầu; P cơ chế |
| A-21 | Guest | Private conversation channel, destination TBD | SUBSCRIBE | Principal Guest đúng owner; token còn hiệu lực | Ngoài quyền/hết hạn: STOMP ERROR + disconnect, không nhận payload | C/P |
| A-22 | STAFF | Assigned conversation channel, destination TBD | SUBSCRIBE | Principal đúng Staff active/assignment, session hợp lệ | Chưa claim/khác assignment/thu hồi: ERROR + disconnect hoặc hủy subscription, không payload | C/P |
| A-23 | ADMIN | Private admin/history channel, destination TBD | SUBSCRIBE | Chỉ destination được allowlist và scope Admin được duyệt | Không mặc định wildcard subscribe mọi broker topic; ngoài scope ERROR | C quyền đọc; P destination |
| A-24 | STAFF, ADMIN | Queue metadata channel, destination TBD | SUBSCRIBE | Queue permission, payload tối thiểu như A-07 | Role khác ERROR; không phát raw history/token trong queue event | Proposed |
| A-25 | Mọi client | Broker/private destinations hoặc SEND chưa định nghĩa | STOMP SEND/MESSAGE | Không cho gửi chat qua STOMP trong baseline REST-send | ERROR/FORBIDDEN; không cho giả BOT/STAFF hoặc publish trực tiếp broker | C baseline; P deny policy |
| A-26 | Anonymous/Guest/STAFF/ADMIN từ browser | Nhóm internal ML | CALL_PREDICT/CALLBACK | Không role browser nào được quyền worker/ML nội bộ | Không public route; 401/403 nếu có internal boundary; internal auth để BE-04 chốt | C boundary; Pending internal auth |
| A-27 | Mọi role | Action Admin/Staff khác chưa khai báo | DEFAULT_DENY | Chưa được cấp quyền nếu không có requirement/policy | Không tự thêm export training data, quản lý account hoặc close API; 403 khi role không được cấp action | Proposed |

R2 đề cập quyền ADMIN tiếp quản. Contract demo BE-30 xác nhận chỉ STAFF được claim bằng D-02. ADMIN xem queue theo BE-29. Quy trình tiếp quản hoặc trả lời của ADMIN ngoài contract demo này vẫn chờ quyết định riêng.

### 4.2. Kiểm quyền WS sau khi đã SUBSCRIBE

**Proposed:** Dùng destination riêng/allowlist theo principal; không dùng conversationId do client chọn làm bằng chứng quyền. Tách queue metadata với message stream. Ngoài CONNECT/SUBSCRIBE guard, khi credential/assignment thay đổi phải hủy quyền delivery cũ; kiểm phạm vi nhận trước khi gửi và đóng/hủy các subscription mất quyền. Thông báo chỉ chứa dữ liệu đã commit.

Spring Security bảo vệ inbound channel, không tự kiểm lại mọi outbound event; cần thiết kế vòng đời subscription/recipient để tránh socket cũ tiếp tục nhận dữ liệu sau thu hồi. CONNECT cookie auth cũng cần CSRF/Origin policy. Các điểm này dựa trên [Spring WebSocket Security](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html); destination/error frame cụ thể thuộc BE-05, chưa triển khai ở đây.

## 5. Conversation State Machine

**Confirmed — R2 §6.4/§6.8, BR-05/BR-08, R4:** Chỉ có bốn trạng thái; token expiry, socket disconnect và Staff logout không phải trạng thái conversation mới.

| State | Assignment theo R4 | Guest gửi mới | Bot auto-reply | Staff reply |
| --- | --- | --- | --- | --- |
| BOT_ACTIVE | NULL | Có nếu đúng owner/token hợp lệ | Chỉ khi BR-02/03 và các guard dữ liệu đạt | Không; phải qua handoff/claim |
| WAITING_AGENT | NULL | Có nếu đúng owner/token hợp lệ | Không; chỉ notice chờ theo policy riêng | Không, cần claim |
| AGENT_ACTIVE | Khác NULL, một người hiện tại | Có nếu đúng owner/token hợp lệ | Không | Assigned Staff active, theo ACL |
| CLOSED | Có thể giữ former assignee | Không | Không | Không |

History read là permission khác với gửi tin. **Proposed:** owner còn credential hợp lệ và actor được quyền vẫn đọc history CLOSED theo retention; CLOSED không đồng nghĩa xóa lịch sử. Hết hạn credential không tự đóng conversation hoặc cấp quyền phiên mới. Job xử lý CUSTOMER đã commit có thể hoàn tất theo state guard, không mang raw token hoặc cấp lại quyền Guest; policy khi Guest đã hết hạn còn cần nhóm duyệt.

```mermaid
stateDiagram-v2
    [*] --> BOT_ACTIVE: Create conversation
    BOT_ACTIVE --> WAITING_AGENT: Handoff request / safety rule
    WAITING_AGENT --> AGENT_ACTIVE: Authorized atomic claim
    AGENT_ACTIVE --> BOT_ACTIVE: Return-to-Bot P1 / policy Pending
    BOT_ACTIVE --> CLOSED: Close P1 / actor Pending
    WAITING_AGENT --> CLOSED: Close P1 / actor Pending
    AGENT_ACTIVE --> CLOSED: Close P1 / actor Pending
    CLOSED --> [*]
```

Sơ đồ không bật P1. Không có cạnh đi từ CLOSED về trạng thái hoạt động. E2 (hủy yêu cầu chờ) xuất hiện ở hình R2 §6.4 nhưng chưa có guard/actor/audit mapping rõ trong §6.8; không kích hoạt E2 bằng suy đoán.

## 6. State Transition Table

Error 409 bên dưới chỉ áp dụng sau khi qua authentication và quyền trên action/resource; nếu chưa qua thì 401/403/404 theo §4.1. Internal worker không nhận HTTP 409 giả: dùng kết quả xử lý SKIPPED/NO_OP và không phát BOT message. C/P/Pending theo §1.1.

| ID | Current State | Event | Actor | Guard Condition | Next State | Side Effect | Error khi không hợp lệ / trạng thái |
| --- | --- | --- | --- | --- | --- | --- | --- |
| T-01 | Chưa có conversation | CREATE | Anonymous mở Guest Session | Input hợp lệ | BOT_ACTIVE | Session + conversation atomic, assignee NULL, seq=0 | 400 cho input sai. Lỗi lưu không để bản ghi dở. Rate limit chưa triển khai. |
| T-02 | BOT_ACTIVE | CUSTOMER_MESSAGE | Guest owner | Token hợp lệ, ACL/payload/idempotency đạt | BOT_ACTIVE | Lưu CUSTOMER/seq; commit ACK; dispatch ML sau commit | 401/404/400/409 theo lỗi; C/P |
| T-03 | WAITING_AGENT hoặc AGENT_ACTIVE | CUSTOMER_MESSAGE | Guest owner | Token hợp lệ, đúng owner/payload | Giữ state hiện tại | Lưu CUSTOMER/seq, không auto-dispatch Bot cho luồng Agent/waiting | 401/404/400/409 idempotency; C/P |
| T-04 | BOT_ACTIVE | BOT_REPLY_READY | Internal Bot/Worker | Message nguồn hợp lệ; BR-02/03/facts đạt; không duplicate; khóa/recheck BOT_ACTIVE ngay trước insert | BOT_ACTIVE | Ghi BOT + replyTo/seq trong transaction; event sau commit | Internal SKIPPED nếu guard đổi, không insert/event/seq increment; C/P |
| T-05 | BOT_ACTIVE | REQUEST_HANDOFF | Guest owner hoặc internal safety rule | Recheck dưới cùng khóa hội thoại. Luồng nội bộ cần CUSTOMER message đã commit. | WAITING_AGENT | Commit status, updated_at và một REQUESTED cùng giao dịch. Lý do Guest là GUEST_REQUEST, staff_user_id NULL. | Guest HTTP 202 sau commit. Worker giữ kết quả theo BE-26. Confirmed BE-28 |
| T-06 | WAITING_AGENT | REQUEST_HANDOFF lặp | Guest owner hoặc cùng luồng nội bộ | Kiểm quyền và trạng thái dưới khóa. | WAITING_AGENT | Guest nhận lại 202. Giữ nguyên updated_at, audit, assignment, messages và counter. | Guest auth/404 như T-05. Confirmed BE-28 |
| T-07 | WAITING_AGENT | CLAIM | STAFF active | Khóa account FOR SHARE rồi hội thoại FOR NO KEY UPDATE. Hội thoại chưa gán. | AGENT_ACTIVE | Gán caller, cập nhật timestamp và ghi CLAIMED cùng transaction. | 200 sau commit. Bên thua 409 CLAIM_CONFLICT. Confirmed BE-30. |
| T-08 | BOT_ACTIVE, AGENT_ACTIVE hoặc CLOSED | CLAIM | STAFF active | Guard WAITING_AGENT không đạt. | Không đổi | Giữ assignee, timestamp, audit và sequence. | 409 CLAIM_CONFLICT, kể cả retry của người thắng. Confirmed BE-30. |
| T-09 | AGENT_ACTIVE | STAFF_MESSAGE | STAFF active được gán | Khóa account FOR SHARE rồi hội thoại FOR NO KEY UPDATE. Kiểm assignment/state, sau đó mới kiểm key. | AGENT_ACTIVE | Tin mới commit cùng counter, phát event STAFF sau commit. Replay giữ dữ liệu và không phát event. | 201 tin mới, 200 replay, 409 key xung đột. Confirmed BE-31. |
| T-10 | WAITING_AGENT, AGENT_ACTIVE hoặc CLOSED | LATE_BOT_RESULT / LATE_ML_FAILURE | Internal worker | State không còn BOT_ACTIVE khi khóa/recheck | Không đổi | Bỏ auto-reply/fallback mutation; không đẩy AGENT_ACTIVE về WAITING_AGENT hoặc mở CLOSED; ghi metadata tối thiểu nếu cần | SKIPPED/NO_OP nội bộ, không HTTP cho callback; C/P |
| T-11 | AGENT_ACTIVE | RETURN_TO_BOT | Assigned Staff hoặc Admin theo R2 §6.8 và policy duyệt | P1 được duyệt/bật; đúng quyền; khóa/recheck | BOT_ACTIVE | assigned_staff_id=NULL theo CHECK; ghi RETURNED + staff actor atomic | Chưa bật ở P0; khi hỗ trợ invalid state 409, sai quyền 403/404; C guard, Pending P1 |
| T-12 | BOT_ACTIVE, WAITING_AGENT hoặc AGENT_ACTIVE | CLOSE | Pending — chưa cấp actor | Chỉ sau policy actor/điều kiện/P1 được nhóm duyệt; khóa/recheck | CLOSED | Ghi CLOSED, chốt chính sách giữ former assignee; event sau commit | Không tạo/bật action khi chưa có policy; guard/state lỗi 409 khi được hỗ trợ; Pending |
| T-13 | CLOSED | NEW_MESSAGE / CLAIM / RETURN / REOPEN | Bất kỳ actor đã qua auth/scope | Terminal, không có guard cho phép reopen | CLOSED | Không message/state/audit mới cho action bị từ chối; chat tiếp phải tạo conversation mới | 409; ngoài quyền vẫn 401/403/404; Confirmed |
| T-14 | WAITING_AGENT | CANCEL_WAITING (E2) | Pending | Actor/guard/audit chưa xác định; feature không được bật | Giữ WAITING_AGENT; BOT_ACTIVE chỉ là cạnh dự kiến của hình nguồn | Không side effect khi chưa có policy | Không tự triển khai; chưa có HTTP action; Pending |
| T-15 | Mọi state, gồm CLOSED | READ_HISTORY | Guest owner đã xác thực | Token hợp lệ và đúng owner trong mỗi request | Không đổi | Chỉ đọc, giữ nguyên TTL và sequence | 200, 401 hoặc 404 cho các trường hợp tương ứng. Staff ACL thuộc tích hợp sau. |
| T-16 | Mọi state | TOKEN_EXPIRED / LOGOUT / WS_DISCONNECT | Credential/transport lifecycle | Chỉ thay hiệu lực truy cập; không có rule tự close/reassign đã duyệt | Không đổi | Dừng access/delivery theo auth policy; history và assignment không tự đổi | Protected action sau expiry 401; side effects Proposed |
| T-17 | Mọi state | STAFF_MESSAGE không đủ guard | STAFF hoặc ADMIN thử reply | Role/assignment/state không đạt | Không đổi | Không lưu tin hoặc sửa assignee | Sai role/assignee 403; CLOSED trong scope hợp lệ 409; Admin reply Pending |
| T-18 | Mọi state, gồm CLOSED | CUSTOMER_MESSAGE_RETRY | Guest owner với token còn hiệu lực | Row lock theo owner, key đã lưu, CUSTOMER và cùng payload | Không đổi | Trả lại ACK gốc, giữ nguyên counter và số message | 200 cho cùng payload, 409 IDEMPOTENCY_CONFLICT nếu khác payload/sender. Backend Owner duyệt trong BE-16. |

Close và Return-to-Bot đều thuộc FR-13 P1 theo R2/BE-01; task này chỉ mô tả guard/boundary, không triển khai. Close actor chưa rõ dù nguồn có các mũi tên E5/E6/E7; không suy ra Guest được đóng từ một nhãn hình khi chưa có policy thống nhất. Cancel E2 cũng không được ánh xạ tùy tiện sang RETURNED: R4 yêu cầu staff actor với event này.

## 7. System Invariants

| ID | Điều kiện luôn cần giữ | Cơ sở / trách nhiệm |
| --- | --- | --- |
| I-01 | Mỗi conversation có đúng một state thuộc bốn giá trị cho phép | Confirmed: R4 CHECK status; service không nhận state tự do từ client |
| I-02 | Tối đa một assignee hiện tại; AGENT_ACTIVE có assignee, BOT_ACTIVE/WAITING_AGENT không có | Confirmed: R4 CHECK + atomic claim; FK chưa chứng minh Staff active/đúng quyền |
| I-03 | Chỉ ghi BOT auto-reply nếu còn BOT_ACTIVE ở critical section cuối | Confirmed: BR-05/BR-CT-04; check trước ML không đủ |
| I-04 | CLOSED không nhận tin mới/claim/return/reopen; chat mới dùng ID mới | Confirmed: BR-08, R2 §5.2/§6.8; không đồng nhất closed với xóa history |
| I-05 | Mọi REST/WS resource access phải xác minh principal → conversation | Confirmed: BR-07/BR-CT-07; không tin role/owner/userId client |
| I-06 | Assignment/state/audit quan trọng cùng commit hoặc cùng rollback | Confirmed: R2 §5.4 và R4/Design; không claim state thành công nhưng thiếu audit |
| I-07 | CUSTOMER/BOT/STAFF message và counter sequence thay đổi nguyên tử, không trùng seq | Confirmed: FR-03, R4 unique; message bị chặn không tiêu thụ sequence bằng side effect riêng |
| I-08 | ACK/event phản ánh dữ liệu đã commit; lỗi ML không rollback CUSTOMER đã nhận | Confirmed: FR-02/09/19, BR-CT-06; không gửi event trước commit |
| I-09 | Same conversation/key/payload replay cùng ID/seq; khác payload conflict, không ghi đè | Confirmed: BR-06/BR-CT-05 và BE-16. Guest owner có token hợp lệ có thể replay trên CLOSED theo T-18. Expiry vẫn trả 401. |
| I-10 | Credential expiry/revoke không cấp quyền phiên mới hoặc tự đổi state/assignment | Confirmed ownership; Proposed lifecycle; policy cuối Pending D02-02/03/10 |
| I-11 | Sender và staff attribution được suy ra từ server principal; ML không tự gửi chat | Confirmed: R2 §6/§8.3, R4 CHECK attribution |
| I-12 | Raw token/password không vào DB nghiệp vụ/log; password dùng hash phù hợp, log tối thiểu | Confirmed secrecy theo R2/R4; thuật toán/session cụ thể Proposed |
| I-13 | Quyền delivery của subscription cũ không tồn tại sau mất credential/scope | Confirmed ACL mục tiêu; Proposed recipient/lifecycle enforcement, cần test khi implementation |

Các thao tác state/message phải dùng cùng quy tắc serialization trên một conversation. Row CHECK/FK/UNIQUE là lớp bảo vệ dữ liệu, không tự thực hiện state machine, idempotency semantic hoặc authorization.

## 8. Race Conditions and Mitigation

**Confirmed guard; Proposed cách thực thi:** Khóa row conversation trong transaction ngắn hoặc conditional update nguyên tử tương đương; recheck state/assignee ngay khi ghi. ML/network call chạy ngoài transaction giữ khóa. Đây phù hợp thiết kế R4/Design §5 và cơ chế [PostgreSQL row locks](https://www.postgresql.org/docs/current/explicit-locking.html); isolation, lock order, deadlock/timeout retry cần chốt khi triển khai, chưa có benchmark.

| ID | Tình huống đồng thời | Hướng kiểm soát thiết kế | Kết quả quan sát cần đúng |
| --- | --- | --- | --- |
| RC-01 | Hai Staff claim WAITING_AGENT | Conditional state update hoặc row lock; assignment + CLAIMED một transaction | Đúng một 200 và một 409; không hai assignee/CLAIMED thành công |
| RC-02 | ML trả lời trong lúc handoff/claim | Sau inference, khóa/recheck BOT_ACTIVE trước BOT insert | Handoff/claim commit trước → không BOT mới; nếu BOT commit trước handoff thì là message hợp lệ trước mốc chuyển |
| RC-03 | ML timeout/fallback đến sau claim | Fallback cũng dùng final state guard, không overwrite state mới | Không đẩy AGENT_ACTIVE về WAITING_AGENT; không BOT chen Agent |
| RC-04 | Staff reply cạnh tranh return/close P1 | Serialize trên cùng row; recheck assignment/state | Reply commit trước là hợp lệ; return/close trước thì reply bị chặn, không gán lại Staff |
| RC-05 | Guest gửi đồng thời handoff/close | ACL + state guard và lưu message trong critical section | Guest vẫn gửi được khi waiting/agent; close trước thì 409, không insert; không làm mất tin đã commit |
| RC-06 | Retry CUSTOMER message/concurrent worker | Unique key + payload semantic; xử lý replay; separate worker effect guard | Một CUSTOMER/seq cho key; không nhiều BOT replies vì duplicate worker; cơ chế worker thuộc BE-20 |
| RC-07 | Token hết hạn/revoke trong request hoặc socket đang mở | Kiểm hiệu lực tại bước quyết định cuối trước ghi/delivery; invalidate socket theo credential | Tác vụ chưa được chấp nhận bị chặn; không hồi tố commit trước mốc thu hồi; semantics thời điểm còn cần duyệt |
| RC-08 | Staff inactive/đổi role/assignment sau login/SUBSCRIBE | Kiểm account/scope hiện hành; hủy delivery/subscription cũ | Session snapshot không giữ quyền cũ; logout không tự reassign chat |
| RC-09 | Nhiều Guest messages, ML kết thúc lệch thứ tự | Sequence theo thứ tự commit; replyTo đúng message; worker state guard | Không coi sequence là thứ tự inference; policy stale context/đa lượt còn Pending |
| RC-10 | DB commit xong nhưng dispatch/publish lỗi | Durable history, event sau commit, backfill/dedup; recovery policy BE-20/37 | Không rollback tin đã ACK; không khẳng định after-commit listener tự bảo đảm crash recovery |
| RC-11 | Handoff request retry khi đã waiting hoặc Agent đã nhận | Chỉ transition BOT_ACTIVE → WAITING_AGENT một lần; waiting replay T-06; Agent state không bị lùi | Không lặp REQUESTED/notice hoặc làm mất assignment |

“Không BOT sau claim” được đánh giá theo thời điểm ghi/commit trong DB, không theo thời điểm gói WS đến màn hình: một BOT message đã commit trước claim có thể được mạng chuyển đến sau. Frontend sort/dedup theo messageId/sequence; ordering của state event và message event cần BE-05 xác định. Không hứa exactly-once hoặc total order của WS.

Revocation ở DB, session store và network không phải một transaction phân tán có sẵn. Cần chốt điểm hiệu lực và recipient invalidation; không tuyên bố logout hủy được transaction đã commit hoặc tự ngắt mọi socket khi chưa hiện thực/test.

## 9. Error Cases and Test Scenarios

### 9.1. Quy ước lỗi dự kiến

**Confirmed — R2 §8.4/§8.5:** Error shape định hướng `{code, message, requestId, details?}`, không lộ stack trace/token. Guest REST demo dùng các mã đã duyệt tại §4.1 và error shape `{code, message, requestId, details}` của BE-03. Chính sách Staff, CSRF, rate limit, state conflict và idempotency vẫn theo các quyết định tương ứng.

STOMP ERROR sau upgrade không phải HTTP response 401/403 mới. Dùng code logic như UNAUTHENTICATED/FORBIDDEN/SESSION_EXPIRED trong frame an toàn rồi disconnect/hủy subscription; không có private MESSAGE trước khi từ chối. Policy frame/close code cụ thể thuộc BE-05. Bot callback bị skip là kết quả nội bộ, không giả lập HTTP lỗi gửi cho khách đã ACK.

### 9.2. Kịch bản cần kiểm thử

Tất cả **NOT RUN**: chưa có ứng dụng, không yêu cầu test tự động cho BE-02. Kịch bản kiểm phương án Proposed phải được cập nhật nếu nhóm chọn phương án khác.

| ID | Setup / action | Expected result | Mã lỗi / kết quả dự kiến | Liên quan |
| --- | --- | --- | --- | --- |
| AS-01 | Guest thiếu token, token tự tạo/sai format hoặc không lookup được | Không đọc/ghi/state change; không tự tạo phiên trong action thất bại | `401 UNAUTHENTICATED`, `WWW-Authenticate: Guest` | A-02/03, I-05 |
| AS-02 | Guest token có now >= expires_at | Request bảo vệ bị chặn; history không chuyển cho phiên mới | 401 SESSION_EXPIRED | D02-02, I-10 |
| AS-03 | Revoke Guest theo hash replacement đã duyệt, thử token/socket cũ | Token cũ không lookup; socket ngừng delivery; history/assignment giữ nguyên | REST 401; STOMP ERROR/disconnect | D02-03, RC-07 |
| AS-04 | Guest A GET/POST messages hoặc handoff của B | Không payload/insert/ML dispatch/state change | 404 giống not found | BR-07/BR-CT-07 |
| AS-05 | Guest hợp lệ gọi staff queue/claim/reply | Không cấp Staff principal từ Guest token | `401 UNAUTHENTICATED` kèm `WWW-Authenticate: Bearer realm="staff"` | A-11, BE-27 |
| AS-06 | STAFF gọi admin product/FAQ GET hoặc mutation | Không lộ dữ liệu quản trị hoặc thay đổi DB | 403 | A-14 |
| AS-07 | Hai active Staff A/B claim đồng thời một WAITING_AGENT | Một winner/assignee/CLAIMED; loser không ghi | Một 200, một 409 | T-07, RC-01 |
| AS-08 | Staff B gửi vào AGENT_ACTIVE assigned A | Không message/seq increment/event | 403 | A-09, T-09 |
| AS-09 | Guest/Staff khai role=ADMIN hoặc senderType=BOT/STAFF giả | Không cấp quyền từ payload; sender server kiểm soát | 403 nếu sai quyền, 400 field không cho phép; không có insert giả | I-05/11 |
| AS-10 | Giữ ML response, handoff/claim commit rồi release response | Không lưu BOT mới hoặc event/seq mới | Internal SKIPPED, không HTTP lỗi callback | T-04/10, RC-02 |
| AS-11 | ML timeout sau khi Staff đã claim | CUSTOMER còn; không lùi state hoặc fallback BOT chen Agent | Internal NO_OP/stale result | BR-CT-06, RC-03 |
| AS-12 | Guest owner yêu cầu handoff khi AGENT_ACTIVE | Không mất assignment hoặc thêm REQUESTED | 409 | A-06, RC-11 |
| AS-13 | Chủ phiên còn token hợp lệ gửi vào CLOSED | Không message/dispatch/reopen | 409 | BR-08, T-13 |
| AS-14 | Actor đúng scope thử claim/return/reopen CLOSED | Không state/assignment/audit change | 409 cho action được hỗ trợ; return P1 chưa bật không tự có API | T-13 |
| AS-15 | Guest owner còn token hợp lệ GET history CLOSED | Trả dữ liệu đã commit, giữ nguyên state, counter và expiry | 200 với token hợp lệ, 401 khi hết hạn | B-02, T-15 |
| AS-16 | Guest A SUBSCRIBE private channel B | Không nhận private message; không tin destination ID | STOMP ERROR/FORBIDDEN + disconnect | A-21 |
| AS-17 | Staff chưa claim SUBSCRIBE full history/message stream của waiting chat | Chỉ được queue metadata, không raw conversation stream | STOMP ERROR/FORBIDDEN | A-07/22/24 |
| AS-18 | CONNECT không credential/sai token hoặc cố auth bằng query URL | Không principal đáng tin/không SUBSCRIBE; query không được nhận làm token | STOMP ERROR/UNAUTHENTICATED sau upgrade; HTTP lỗi khi phù hợp boundary | §3.5 |
| AS-19 | Socket đang mở thì Guest expires/revoke hoặc Staff logout/inactive | Dừng delivery và reconnect phải auth lại; không tự close conversation | ERROR/disconnect; REST sau đó 401 hoặc 403 theo principal/account policy | RC-07/08 |
| AS-20 | Login email không có, password sai, account inactive | Thông báo/code chung, không account enumeration | 401 chung; quá rate 429 | §3.3/3.4 |
| AS-21 | Login thành công với pre-login sessionId do client biết | SessionId đổi, principal lấy từ server; session cũ không dùng quyền mới | Login success theo contract sau; cookie/flags đúng policy | D02-04 |
| AS-22 | Staff session hết hạn/bị invalidate gọi protected endpoint | Không mutation hoặc giữ quyền bằng role cache | 401 | D02-04, I-10 |
| AS-23 | Staff cookie auth thiếu/sai CSRF hoặc Origin ngoài allowlist | Không mutation/không cookie-auth CONNECT trái policy | HTTP 403 hoặc STOMP ERROR theo tầng xử lý | D02-06/07 |
| AS-24 | Guest SEND vào broker/private destination để giả Bot | Không publish/message insert | STOMP ERROR/FORBIDDEN | A-25 |
| AS-25 | Rollback claim/message transaction giữa các bước | State/assignment/event hoặc counter/message cùng rollback; không WS event | Lỗi an toàn theo contract, không side effect dở | I-06/07/08 |
| AS-26 | Handoff cùng request lặp khi WAITING_AGENT | Chỉ một transition/REQUESTED, giữ nguyên timestamp khi replay | 202 replay đã duyệt | T-06, RC-11 |
| AS-27 | Guest cùng key/payload retry, đổi payload hoặc retry sau expiry/CLOSED | Auth và owner được xác minh trước lookup. Retry giữ nguyên message, counter và state. | 200 replay, 409 conflict, expired 401. Key mới trên CLOSED trả 409 CONVERSATION_CLOSED. | I-09, T-13, T-18 |
| AS-28 | ADMIN thử staff reply hoặc Guest/Staff thử CLOSE chưa có policy | Không nhận quyền mới từ tên role/sơ đồ | Reply chưa cấp quyền 403; close action chưa được bật/tạo | D02-08/09 |
| AS-29 | Staff reply cạnh tranh return/close sau khi P1 được duyệt | Theo thứ tự commit: reply hợp lệ trước, hoặc transition trước thì chặn reply; không reopen/reassign | 403/409 theo scope/guard | RC-04 |
| AS-30 | Guest gọi public tạo phiên mới trong khi biết conversationId cũ | Session/conversation mới độc lập, không chuyển ownership/history | 201 phiên mới; truy cập history cũ 404 | A-01, I-10 |

## 10. Open Questions and Decisions

### 10.1. Decision Log của BE-02

Mã D02-* là riêng cho BE-02. Trạng thái Confirmed ghi theo bằng chứng phê duyệt và phạm vi của từng quyết định.

| ID | Quyết định | Nội dung | Trạng thái / người phối hợp | Liên quan BE-01 |
| --- | --- | --- | --- | --- |
| D02-01 | Guest REST token và transport | Opaque CSPRNG 32 byte, Base64URL không padding, SHA-256. Một `Authorization: Guest <opaque-token>`, scheme không phân biệt hoa thường. `401` có `WWW-Authenticate: Guest`. | Confirmed cho Guest REST Backend demo, user phê duyệt BE-14 ngày 29/11/2026. Staff authentication và WebSocket thuộc D02-04/06. | OQ-04, C-05 |
| D02-02 | Guest TTL/storage/renew | Absolute `expires_at`, demo `PT2H`. Client storage và renew theo quyết định riêng. | TTL demo Confirmed trong BE-12. Client storage và renew còn Pending. | OQ-04/12 |
| D02-03 | Guest revoke/rotate | Hash replacement không phát verifier mới, invalidate socket; không đổi conversation state | Pending — Dũng; schema không có revoked_at, audit cách nào cần chốt | OQ-04/12 |
| D02-04 | Staff/Admin session policy | Stateful cookie/server session, memory cho single-instance demo; rotate ID sau login, logout invalidate | Pending — Dũng/Trí Anh; idle/absolute TTL, multi-login, restart và account-change policy chưa chốt | OQ-05 |
| D02-05 | Password/account provisioning | Argon2id encoded hash, salt thư viện, cost benchmark sau; không public registration | Pending — Dũng/nhóm; chốt library/version/cost/password policy, cách cấp account | OQ-05/17 |
| D02-06 | WS auth/CSRF/recipient lifecycle | Guest native CONNECT header; Staff cookie; validate trước authorization, hủy delivery mất quyền | Pending — Dũng/Trí Anh; tên destination, CSRF bootstrap/error frame ở BE-05 | OQ-09 |
| D02-07 | HTTP cookie/CSRF/CORS/deployment | Same-origin demo/proxy, secure cookie khi public, allowlist Origin; không tắt global CSRF | Pending — Dũng/Trí Anh; không chọn hạ tầng/version trong BE-02 | OQ-05/09/18 |
| D02-08 | ADMIN claim/reply/override và queue visibility | STAFF và ADMIN active được xem D-01. D-02 chỉ cho STAFF active trong phạm vi demo. | D-01 Confirmed BE-29. D-02 Confirmed BE-30. ADMIN reply/override còn Pending. | OQ-05, C-08 |
| D02-09 | Close/cancel/return và actor | Giữ CLOSED terminal, return P1; close actor/cancel E2 chưa cấp; reset assignment về NULL khi return | Pending — nhóm; không triển khai FR-13/BE-46 trong BE-02 | OQ-08, C-07 |
| D02-10 | Expiry/logout vs conversation/job/assignment | Không tự close/reassign; job đã nhận dùng final state guard; auth/delivery bị thu hồi | Pending — Dũng/nhóm; cần policy chat bị giữ bởi Staff inactive và guest đã hết hạn | OQ-04/05/10 |
| D02-11 | Object errors/history CLOSED | Guest REST demo dùng cùng `404 NOT_FOUND` cho sai owner hoặc conversation không tồn tại. Owner có token hợp lệ được đọc GET history trên CLOSED. | BE-14 xác nhận lỗi Guest. Backend Owner xác nhận CLOSED history Guest B-02 trong BE-17 ngày 29/11/2026. Staff assignment và history tiếp tục theo scope riêng. | OQ-05/08/12 |
| D02-12 | Replay sau CLOSED/expiry, handoff retry và worker dedup | Guest B-01 theo T-18. Guest B-04 theo T-05/T-06. D-03 chỉ replay khi vẫn active, đúng assignee và AGENT_ACTIVE. | B-01 xác nhận trong BE-16, B-04 trong BE-28, D-03 trong BE-31. Worker dedup còn Pending. | OQ-10/13/14 |
| D02-13 | Locking/isolation, callback order và audit | D-02 chạy READ_COMMITTED, khóa account trước conversation, cập nhật state và audit atomic. | Confirmed cho D-02 trong BE-30. Policy callback và recovery ngoài D-02 tiếp tục theo scope riêng. | OQ-10/14 |

### 10.2. Mâu thuẫn và giới hạn phải giữ rõ

- **Confirmed constraint, Proposed mechanism:** R4 đã enforce assignee NULL ở BOT_ACTIVE/WAITING_AGENT, trong khi dictionary SRS tối thiểu chưa enforce. Không đề xuất giữ assignee ở BOT_ACTIVE hoặc tự đổi CHECK để return chạy.
- **Pending actor policy:** R2 §2.2 cho Admin tiếp quản/đọc history nhưng Admin reply chưa rõ; quyền close/cancel không được suy ra từ sơ đồ. Không cấp quyền mới trong matrix như đã duyệt.
- **Pending lifecycle:** R4 không có staff session table, revoked_at hay event CANCELLED. Server session/hash replacement là phương án không sửa schema; persistent/shared-session hoặc audit mới cần quyết định riêng, không âm thầm thêm bảng/cột.
- **Confirmed P0/P1:** FR-14/15 và baseline WebSocket vẫn P0; FR-13/16 P1. Không dùng BE-02 để hạ scope hoặc thay Admin CRUD bằng seed.
- **Guest message BE-15 đến BE-17.** D03-03 giữ giới hạn 4.000 Unicode scalar values. D02-12 xác nhận replay B-01 trên CLOSED. D02-11 xác nhận GET history B-02 trên CLOSED với token còn hiệu lực.
- **Pending khác ngoài BE-02.** FAQ matching/subtopic, slots, ML threshold/timeout, taxonomy, metrics và tech versions tiếp tục theo BE-01.

BE-02 có thể hoàn thiện deliverable với Proposed/Pending minh bạch; việc **nhóm xem và chốt policy** theo R5 vẫn cần bằng chứng review. Commit/push không đồng nghĩa policy đã được phê duyệt hoặc ứng dụng đã đạt acceptance test.

## 11. Acceptance Checklist

### 11.1. Nội dung thiết kế

- [x] Đọc BE-01/README, SRS, WBS/lộ trình và package PostgreSQL; ghi rõ nguồn thực tế và không khẳng định đã đọc PDF còn thiếu.
- [x] Phân biệt Confirmed/Proposed/Pending, authentication/authorization và server principal với dữ liệu client tự khai.
- [x] Có thiết kế Guest token/hash/expiry/revoke và Staff/Admin login/session/password, ghi trạng thái từng quyết định ở §10.1.
- [x] Có matrix Guest/STAFF/ADMIN bao phủ session, messages/history, handoff, queue/claim/reply, product/FAQ/Admin và WS CONNECT/SUBSCRIBE.
- [x] Có ownership ACL tại Backend, deny role/ID spoofing và kiểm credential/delivery sau khi socket đã mở.
- [x] Có đủ BOT_ACTIVE, WAITING_AGENT, AGENT_ACTIVE, CLOSED; transition table có event/actor/guard/next state/side effect/error.
- [x] Có terminal guard, double-claim protection, late Bot callback guard; không tự cấp close/cancel, không triển khai Return-to-Bot P1.
- [x] Có system invariants, race controls, error cases và test scenarios với expected result; tất cả test ứng dụng NOT RUN.
- [x] Đối chiếu schema, giữ nguyên yêu cầu BE-01; chênh lệch/điểm cần quyết định được ghi tại mục 10.
- [ ] Nhóm review và phê duyệt các policy Pending theo WBS/lộ trình; chưa có bằng chứng nên không đánh dấu đã chốt.

### 11.2. Validation tài liệu và Git

Trước commit kiểm tra đủ 11 mục, các cột matrix/transition, bốn state, đầy đủ trường hợp tối thiểu của BE-02, Markdown/link/code fence và git diff --check. Kiểm tra riêng file mới hoặc staged diff để không bỏ sót untracked. Không chạy test tự động/SQL/build vì task chỉ thiết kế và chưa có ứng dụng.

Kết quả validation tài liệu đã thực hiện:

| Kiểm tra | Kết quả |
| --- | --- |
| Cấu trúc và coverage bằng script Python | Đạt: 11 mục, 27 dòng ACL, 17 dòng transition, 13 invariants, 11 race conditions, 30 scenarios, 13 quyết định Pending; ID không trùng, cột không trống |
| State diagram/table | Đạt kiểm tra hình thức: đủ bốn trạng thái, không có cạnh reopen từ CLOSED; đối chiếu guards với R2/R4 |
| Markdown cơ bản | Đạt: heading/bảng/code fence, UTF-8/final newline và liên kết README/BE-01 nội bộ |
| Whitespace | git diff --check không lỗi; kiểm tra no-index cho file mới không có chẩn đoán whitespace |
| Nguồn và phạm vi | Hash R2/R3/R4/R5 không đổi; chỉ tài liệu BE-02 được đưa vào commit, không sửa source/schema/BE-01/README |
| Nghiệp vụ và policy | Đã review với WBS/BE-01/SRS/DDL; các quyết định chưa xác nhận vẫn Pending, không coi validation Markdown là phê duyệt policy |
| Test auth/state/WS thực thi, SQL và build | NOT RUN; đây là kịch bản dự kiến cho implementation sau, chưa có ứng dụng để chạy |

Chỉ stage `docs/backend/auth-state-contract.md`; giữ nguyên hai DOCX người dùng, README, BE-01, source và schema. Tạo đúng một commit `docs(backend): define authentication and conversation state contract`, push `feature/backend` sau validation; không merge `main` và dừng sau BE-02.
