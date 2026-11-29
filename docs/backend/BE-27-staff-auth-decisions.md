# BE-27 — Đăng nhập Staff và RBAC

## Baseline và quyết định đã duyệt

Baseline local và GitHub `feature/backend` là `eb7c061463a2a9dd5445681623710713db764e9c`. Backend Owner duyệt `BE-27 — SECURITY POLICY APPROVAL & CONTINUATION`. Roadmap BE-27 và BR-07, BR-CT-07, FR-11/12, điều kiện quyền của FR-14/15, NFR-05 và TC-ACL-01 yêu cầu Staff/Admin xác thực riêng, kiểm role và assignment từ server. Phạm vi BE-40 trong task dùng error envelope hiện có.

BE-27 giữ đường dẫn BE-03/OpenAPI draft C-02 `POST /api/v1/auth/login` và C-03 `POST /api/v1/auth/logout`, chuyển profile xác thực demo của hai operation sang bearer opaque. C-01 CSRF bootstrap, C-04 identity recovery và STOMP là contract cần đối chiếu ở các task sau. Guest `Authorization: Guest <opaque-token>` giữ D02-01/11 đã duyệt. D02-08 về claim, reply và phạm vi vận hành Admin tiếp tục mở. BE-29 vẫn cần quyền STAFF/ADMIN cho queue theo roadmap.

| Phương án | Tác động |
| --- | --- |
| Bearer opaque lưu server | Khuyến nghị. Store nhỏ trong một process, revoke trực tiếp, kiểm active/role mỗi request, frontend chủ động gửi header. Demo cùng origin. Restart làm mất phiên. Khi mở nhiều instance phải chốt shared store hoặc sticky routing phù hợp. |
| Framework-managed HTTP session/cookie | Hợp draft cũ, browser tự gửi credential, cần session rotation, CSRF và xác nhận cookie/CORS trên môi trường mục tiêu. Giữ là phương án nếu owner ưu tiên draft. |
| Signed JWT | Có thể kiểm chữ ký ở nhiều instance. Use case hiện cần kiểm active/role và revoke, nên phải thêm state hoặc quy tắc key/token riêng. Chưa có yêu cầu cho phần này. |

## Hợp đồng HTTP

- C-02 nhận `POST /api/v1/auth/login`, JSON có đúng `email`, `password`. Từ chối field thừa/trùng, query thừa, JSON trailing token và credential hỗn hợp. Giới hạn body 8 KiB, áp cho cả request có Content-Length và chunked. Thành công 200 trả `staffId`, `email`, `role`, `accessToken`, `tokenType` là `Bearer` và `expiresAt` UTC.
- C-03 nhận `POST /api/v1/auth/logout`, một Bearer hợp lệ, body vắng hoặc object rỗng. Thu hồi đúng token hiện tại, trả 200 `{"loggedOut":true}`. UI tự bỏ credential đã giữ. Role khác không được điều khiển logout của người dùng khác.
- Dùng `ApiResponses` với `X-Request-ID`, `Cache-Control: no-store` và `{code,message,requestId,details}`. Lỗi thiếu/sai/hết hạn credential trả 401 và `WWW-Authenticate: Bearer realm="staff"`. Unknown email, password sai, account inactive hoặc hash không hỗ trợ trả cùng 401 `AUTHENTICATION_FAILED` ở login.
- 400 `VALIDATION_ERROR`, 413 `PAYLOAD_TOO_LARGE`, 415 `UNSUPPORTED_MEDIA_TYPE`, 403 `FORBIDDEN`, 404 chung `NOT_FOUND` khi object ngoài scope, 429 `RATE_LIMITED` kèm `Retry-After`, 503 `SERVICE_UNAVAILABLE` khi dependency không khả dụng hoặc store đủ chỗ đã hết. Dùng 500 `INTERNAL_ERROR` chung cho lỗi không dự kiến.
- Bearer chỉ nhận trong đúng một header. Scheme không phân biệt hoa thường. Token đúng định dạng cố định, phân biệt hoa thường. Reject duplicate, mixed, empty và oversized headers. Cookie và query không được dùng để xác thực. DTO trả identity và token đã cấp. Spring default user, form login và Basic được tắt.

## Password, token và giới hạn tài nguyên

- Email của profile demo dùng ASCII, trim rồi lowercase `Locale.ROOT`, giới hạn 255 và kiểm format. Dùng lookup tham số hóa theo `LOWER(email)` và unique index V1 `uq_staff_users_email_ci`. Nếu có nhiều match thì fail closed. Case stored không cần sửa. Password dùng nguyên văn, không normalize/truncate, reject empty, malformed Unicode và quá 1.024 UTF-8 bytes.
- Spring Security `Argon2PasswordEncoder` dùng Argon2id v19, salt 16 byte, digest 32 byte, `m=19456 KiB, t=2, p=1`. Kiểm encoded format và cost trước verify. Dùng dummy hash cùng profile cho unknown/inactive/unsupported hash. Latency đo trên synthetic data, không cam kết timing hằng hoặc SLA. [Spring Security password storage 6.5](https://docs.spring.io/spring-security/reference/6.5/features/authentication/password-storage.html) · [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html)
- Dependency gồm `spring-boot-starter-security` 3.5.16, Security 6.5.11 theo Boot BOM và `org.bouncycastle:bcprov-jdk18on:1.85.2`. Đối chiếu dependency tree chạy offline. V1 có `password_hash VARCHAR(255)`. Seed giữ nguyên. Cấp account demo cần workflow riêng và hash đúng profile.
- Store mặc định 512 phiên, một phiên mỗi staff ID theo đề xuất đã duyệt. Token là tiền tố `st_` và 32 byte CSPRNG mã hóa Base64URL không padding. Lưu digest SHA-256 cùng staff ID và expiry. Session hết hạn ở `now >= expiresAt` với TTL tuyệt đối PT2H. Khi giới hạn một phiên, login mới của chính account thu hồi token cũ nguyên tử. Khi cấu hình nhiều phiên, đạt giới hạn per-account hoặc toàn store thì từ chối cấp thêm. Logout thu hồi đúng token hiện tại. Restart xóa store. Không refresh hoặc đồng bộ phiên giữa các instance.
- Mỗi request đọc active/role hiện tại từ DB bằng staff ID lấy từ store. Token được thu hồi nếu request quan sát account inactive hoặc biến mất. Trường hợp deactivate rồi reactivate trước khi có request cần quy trình account management thu hồi chủ động trong tương lai. Role downgrade có hiệu lực ở request tiếp theo, không lưu role trong store. DB lỗi fail closed.
- Throttle trước khâu verify với cửa sổ 5 phút. Tối đa 20 request login hợp lệ về cấu trúc mỗi IP và 5 lần xác thực sai mỗi email chuẩn hóa, áp cả với email chưa tồn tại. Lần đang chạy giữ quota account để tránh vượt ngưỡng đồng thời. Tối đa 4 password verifications đồng thời và 1.024 bản ghi throttle tổng cộng. Khi đầy thì từ chối thêm key. `Retry-After` theo cửa sổ còn lại hoặc 1 giây khi hết slot xác minh. Địa chỉ peer không lấy từ forwarded headers. Chia sẻ IP sau NAT, throttle một account tạm thời do bên khác gây ra, tấn công nhiều nguồn và reset khi restart là giới hạn MVP.

| Cấu hình `chatbot.staff-auth` | Mặc định | Khoảng hợp lệ |
| --- | --- | --- |
| `session-capacity` | 512 | 1–1024 |
| `sessions-per-account` | 1 | 1–5 |
| `attempts-per-ip` | 20 | 1–20 trong 5 phút |
| `failures-per-account` | 5 | 1–5 trong 5 phút |
| `concurrent-verifications` | 4 | 1–4 |
| `throttle-capacity` | 1024 | 2–1024 |

## Security chain, role và object scope

Dùng một chain Staff/Auth/Admin giới hạn đúng namespace, permit đúng method/path login và yêu cầu Bearer cho logout. Phần Staff kiểm role STAFF, Admin kiểm ADMIN. Principal do Backend tạo chỉ dùng trong request. Guest vẫn đi qua `GuestConversationInterceptor`. Không bật cookie auth, CSRF exemption chỉ cho chain bearer. Demo cùng origin. Không cấp CORS wildcard, browser cross-origin không được allow khi origin chưa được phê duyệt. Public deployment cần HTTPS, proxy trust và origin policy được duyệt riêng. WebSocket BE-36 cần chốt cách nhận một credential và recheck quyền trước subscribe.

Scoped assignment query nhận conversation ID, server principal và trạng thái cho phép. Trong BE-27, STAFF chỉ hợp lệ trên chat được gán cho chính staff ID ở `AGENT_ACTIVE`. ADMIN chỉ có namespace Admin trong BE-27, không được suy ra quyền chat toàn bộ. Sai assignment, unassigned, state ngoài scope và missing dùng cùng 404. Không thêm production endpoints để thử RBAC. BE-29 có scope metadata riêng. BE-30/31 phải kiểm quyền và state lại trong transaction của thao tác tương ứng.

## Threat model và kiểm chứng

| ID | Rủi ro và kiểm soát đề xuất | Kiểm thử dự kiến và giới hạn |
| --- | --- | --- |
| T01 | Plaintext password, chỉ dùng Argon2id encoded hash. | Insert fixture qua encoder, scan response và log. |
| T02 | Hash yếu/malformed, kiểm format và cost trước encoder. | Hash không hỗ trợ bị từ chối qua generic 401. |
| T03 | Enumeration, một error cho sai password, unknown và inactive; dummy verify cùng cost. | So status/code/body schema. Timing end-to-end còn ảnh hưởng bởi DB và mạng. |
| T04 | Brute force, giới hạn theo peer và verification slots. | Test request thứ 21, key cap, window expiry. Không coi đây là rate limit phân tán. |
| T05 | Guest được nhận làm Staff, scheme/format/store tách. | Guest header và Guest token bọc Bearer đều bị từ chối. |
| T06 | Staff được nhận làm Guest, Guest parser/store hiện hành độc lập. | Bearer và Staff token bọc Guest đều bị từ chối. |
| T07 | Role/UUID giả, accept schema chặt và derive từ DB. | Header, extra JSON fields và client-supplied staff ID. |
| T08 | STAFF leo quyền ADMIN, rule namespace rõ. | Matrix 401/403/allow qua test handler. |
| T09 | Account inactive, đọc lại ở mỗi request. | Fixture deactivate sau khi login, kiểm 401 và không mutation. |
| T10 | Token hết hạn/revoked, absolute expiry và dissolve store restart. | Test trước/đúng/sau expiry, logout, login mới và store mới. |
| T11 | Chat người khác, scoped assignment/status. | A/B, missing, unassigned và closed cho cùng response ngoài scope. |
| T12 | Context leak, principal request-scoped và Spring cleanup. | Request hợp lệ rồi request vô danh hoặc token role khác. |
| T13 | Credential leak, no-store, không nhận query và redacted diagnostics. | Capture response/log, scan raw token/hash, test header malformed. |
| T14 | Route bypass, exact login exception và role matcher theo segment. | Alternate slash, encoding, unsupported method và future path. |
| T15 | Tăng bộ nhớ/CPU, cap body, throttle map, store và hash concurrency. | Boundary và concurrency tests. Nhiều nguồn vẫn có thể cạnh tranh phiên xử lý. |
| T16 | CSRF/CORS, bearer không tự gửi như cookie, same-origin demo. | Cookie-only request thất bại, preflight ngoài allowlist không được cấp CORS. |
| T17 | DB lỗi fail-open, read lỗi trả 503 và không gọi handler. | Fault probe qua pipeline, quyền state/assignment denied. |
| T18 | Default admin, seed không cấp account, Spring default account không được tạo. | Startup/route test và scan seed/config. |

## PostgreSQL disposable

Catalog chỉ đọc trên PostgreSQL 17.9 xác nhận `ai_chatbot_be27_it` và `ai_chatbot_be27_it_migrator`, `ai_chatbot_be27_it_app`, `ai_chatbot_be27_it_fixture` đều chưa tồn tại. V1 đủ cho Staff và Guest regression. V2 chỉ đổi taxonomy prediction, nên disposable BE-27 dừng Flyway target 1 và giữ AI mặc định tắt. Migrator có CONNECT, USAGE và CREATE trong schema public của disposable. App/fixture có CONNECT và USAGE. Runner chỉ kết nối đúng target và role đã xác minh. Grant chỉ thực hiện trên disposable.

| Role | Quyền | Cột |
| --- | --- | --- |
| app | SELECT | `staff_users(id,email,password_hash,role,is_active)` và toàn bộ cột entity của `customer_sessions(id,public_token_hash,created_at,expires_at)`, `conversations(id,customer_session_id,assigned_staff_id,status,last_message_seq,created_at,updated_at)`, `messages(id,conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,content,request_payload_hash,created_at)` phục vụ Guest/API regression |
| app | INSERT | Đúng các cột entity `customer_sessions`, `conversations` và `messages` ở trên để chạy Guest entry points. Cột assignment/status chỉ tham gia câu INSERT của entity cho session mới, status khởi tạo BOT_ACTIVE và assignee NULL. |
| app | UPDATE | `conversations(last_message_seq)` |
| fixture | SELECT | `staff_users(id,role)`, `customer_sessions(id)`, `conversations(id,assigned_staff_id,status)`, `messages(id)` |
| fixture | INSERT | `staff_users(email,password_hash,role,is_active)`, `customer_sessions(public_token_hash,created_at,expires_at)`, `conversations(customer_session_id,assigned_staff_id,status)`, `messages(conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,content,request_payload_hash,created_at)` |
| fixture | UPDATE | `staff_users(role,is_active)`, `conversations(assigned_staff_id,status)` |

Chỉ grant cột thực sự dùng. App giữ nguyên quyền old Guest cần transaction và counter. Tách các fixture ghi staff của `CustomerMessageIT` và `MessageHistoryIT` ra khỏi runtime role, giữ assertions và guard disposable. Không SELECT audit hoặc prediction để chạy BE-27. Thử denied DML trên app role và hậu kiểm không đổi dữ liệu. Kiểm cleanup theo OID, không dọn tài nguyên có sẵn, không dùng dev/shared. BE-26 HTTP regression trên disposable cũ nằm ngoài quyền do cần V2 và UPDATE state/audit.

## Nghiệm thu và AI Usage Log

| Lệnh trên Java 21.0.10, Maven 3.9.12, release 21 | Kết quả | Log trong `backend/target/be27-final/` |
| --- | --- | --- |
| `mvnw.cmd -o -B -ntp verify` | 611 Surefire, exit 0 | `default-verify.log` dòng 310, 320, 325 |
| `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=StaffCredentialPolicyTest -Dit.test=CustomerMessageIT,MessageHistoryIT,StaffAuthIT verify` | 8 Surefire chạy lại và 34 Failsafe trên PostgreSQL 17.9, exit 0 | `disposable-verify.log` dòng 1974–2036, `disposable-run.log` dòng 33–79 |
| `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration --spring.flyway.target=1` | V1 checksum `159877715`, exit 0 | `disposable-run.log` dòng 8–10 |
| `mvnw.cmd -o -B -ntp dependency:tree -Dincludes=org.springframework.security:*,org.bouncycastle:bcprov-jdk18on` | Security 6.5.11 và BC 1.85.2, exit 0 | `dependency-tree.log` dòng 11–22 |
| Kiểm tra OpenAPI bằng SnakeYAML cached | Key và ref hợp lệ, contract Staff C-02/C-03 và Guest ACK/history khớp, exit 0 | `openapi-check.log` dòng 1 |

Đối chiếu XML xác nhận 645 ca riêng biệt, 653 lượt thực thi, 8 lượt lặp và 0 failures/errors/skipped trong lượt nghiệm thu. Các ca Failsafe gồm 16 `CustomerMessageIT`, 9 `MessageHistoryIT` và 9 `StaffAuthIT`. StaffAuthIT chạy cả REST production của login/logout/Guest và endpoint test-only cho RBAC. PostgreSQL từ chối ghi role/password/active/assignment/state bằng SQLSTATE `42501`. Thử lỗi availability bằng fault probe ở JDBC client qua HTTP thật. Hậu kiểm ACL và V1 giữ nguyên, đúng database và ba role disposable đã được dọn theo OID. Xem `disposable-run.log` dòng 11–32, 74–79.

Baseline 603/603 trước triển khai ở `default-baseline.log`. Hai lượt chẩn đoán default kết thúc exit 1 vì Spring Boot auto-config dựng security mặc định trong foundation hoặc MVC slice. Giữ log riêng và che giá trị credential sinh tạm. Nghiệm thu sau khi loại trừ auto-config này cả ở full app và MVC slice; HTTP chain BE-27 vẫn chạy qua suite PostgreSQL. Các suite dành cho shared test hoặc disposable của task trước, bao gồm BE-26 V2, nằm ngoài lượt kiểm thử được cấp quyền.

Argon2id probe sơ bộ trước triển khai có median 20,2 ms. Probe cuối sau 8 lượt warmup, 24 lượt verify tuần tự bằng cấu hình đã duyệt trên Java 21 và chính các provider đã resolve có median 30,6 ms, p95 37,3 ms, max 41,3 ms, độ dài hash 97 ký tự. Đây là đo encoder trên synthetic data. Xem `argon2-final.log` dòng 2.

| AC | Yêu cầu → kiểm chứng | Kết quả |
| --- | --- | --- |
| AC-27-01 | BR-07/BR-CT-07 và FR → threat model → scope Staff/Guest và route matrix. | PASS |
| AC-27-02 | Một chain scope Staff/Admin/Auth, opaque credentials, full framework integration. | PASS |
| AC-27-03 | C-02/C-03 đúng path, DTO, challenge và error; OpenAPI validation. | PASS |
| AC-27-04 | Argon2id framework encoder, fixture stored hash, bounded encoded profile và dummy verify. | PASS |
| AC-27-05 | Unicode giữ nguyên, giới hạn byte, duplicate/extra fields, trailing JSON, chunked body. | PASS |
| AC-27-06 | Active STAFF login thành công, hỗ trợ email trim/lowercase. | PASS |
| AC-27-07 | Active ADMIN login thành công, role lấy từ DB. | PASS |
| AC-27-08 | Wrong password và unknown có cùng public error. | PASS |
| AC-27-09 | Inactive login và token sau deactivate bị từ chối. | PASS |
| AC-27-10 | CSPRNG 32 byte, prefix tách miền, store SHA-256 digest và no-store. | PASS |
| AC-27-11 | Exact expiry, store restart, rotation/capacity/concurrent issuance, logout giữ phiên độc lập. | PASS |
| AC-27-12 | Role downgrade có hiệu lực request sau; observed deactivate thu hồi các phiên account. | PASS |
| AC-27-13 | Guest/Bearer tách miền khi đổi scheme, duplicate và mixed. | PASS |
| AC-27-14 | Anonymous bị chặn 401 trên cả Staff và Admin. | PASS |
| AC-27-15 | STAFF đến đúng handler Staff qua chain thật. | PASS |
| AC-27-16 | ADMIN đến đúng handler Admin và không tự kế thừa Staff. | PASS |
| AC-27-17 | STAFF gặp 403 trên Admin namespace. | PASS |
| AC-27-18 | Scope query dùng principal và AGENT_ACTIVE. | PASS |
| AC-27-19 | A/B, unassigned, missing và CLOSED không được đọc; 404 chung. | PASS |
| AC-27-20 | Forged role/staff ID không đổi authority hoặc assignment. | PASS |
| AC-27-21 | 400/401/403/404/413/415/429/503, challenge Staff và Guest, JDBC fault fail closed. | PASS |
| AC-27-22 | DTO/no-store, không tạo cookie, capture không có synthetic password/hash/token. | PASS |
| AC-27-23 | Concurrent slots, 20/IP, 5 failed/account, map cap/expiry, 429, forwarding không bypass. | PASS |
| AC-27-24 | HTTP path chính/phụ, encoded/trailing slash, wrong method, preflight ngoài allowlist. | PASS |
| AC-27-25 | Guest A/B, expiry, ACK/replay/history và cursor qua HTTP/PostgreSQL. | PASS |
| AC-27-26 | Synthetic accounts login và ACL trên PostgreSQL V1. | PASS |
| AC-27-27 | ACL theo cột, denied writes SQLSTATE 42501, cleanup. | PASS |
| AC-27-28 | 611 default và 34 PostgreSQL cases chạy bằng Java 21. | PASS |
| AC-27-29 | BE-03, OpenAPI và Backend README đã cập nhật; Guest contracts giữ nguyên. | PASS |
| AC-27-30 | T01–T18, đo Argon2id, giới hạn in-process và CORS/HTTPS policy. | PASS |
| AC-27-31 | V1/V2, seed, DOCX, worktree BE-11 giữ nguyên. AI mặc định false. | PASS |
| AC-27-32 | Chỉ commit BE-27 và xác minh SHA remote. | Git delivery gate |

Codex đối chiếu SRS, contract, V1, dependencies và ACL, đề xuất policy, triển khai sau khi Backend Owner duyệt và chạy test bằng fixture tổng hợp. Nghiệm thu dựa trên log Maven, XML test report, fault probe và ACL PostgreSQL. Nghiệm thu production, BE-41, Staff workflow, WebSocket và tích hợp Frontend thuộc phạm vi riêng.
