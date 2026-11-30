# BE-41 — Kiểm chứng bảo mật backend

**Quality Gate 2 · VERIFIED cho demo backend loopback.** Baseline `bf2183a439a5d356861e118ecb00a93058684ab2`. Phạm vi gồm FR-01, BR-CT-07, NFR-05/06, contract REST/WebSocket và hai thay đổi được Project Owner duyệt. Bằng chứng kết hợp test BE-41, kiểm phiên bản và advisory, cùng kết quả tích hợp lịch sử ghi riêng.

## Thay đổi đã thực hiện

- Spring Boot 3.5.16 và Java 21 giữ nguyên. Maven resolve đồng nhất `tomcat-embed-core`, `tomcat-embed-el` và `tomcat-embed-websocket` từ 10.1.55 lên 10.1.62. Ba module cùng có mặt trong executable JAR. Smoke xác nhận `Apache Tomcat/10.1.62` trong process chạy HTTP và WebSocket.
- `GuestSessionController` kiểm tối đa 1.024 byte và `CustomerMessageController` kiểm tối đa 65.536 byte thực nhận trước khi parse JSON hoặc gọi service. Quá cap trả `400 VALIDATION_ERROR`. Request có body sai media type vẫn trả 415. Guest session nhận body vắng hoặc object rỗng. CUSTOMER giữ D03-03 với 4.000 Unicode scalar, xác thực owner và idempotency. [API contract](api-contract.md) · [OpenAPI](openapi.yaml)

| Route | N−1 byte | N byte | N+1 byte |
| --- | --- | --- | --- |
| Guest session | 1.023 → 201 | 1.024 → 201 | 1.025 → 400 |
| CUSTOMER message | 65.535 → 201 | 65.536 → 201 | 65.537 → 400 |

Sáu request dùng JSON hợp lệ với padding nằm ngoài content, gửi HTTP/1.1 chunked và Servlet thấy content length `-1`. CUSTOMER có ký tự UTF-8 nhiều byte. Mock service xác nhận các ca quá cap dừng trước khi gọi nghiệp vụ. Smoke cũng kiểm body vắng, JSON lỗi 400 và media type sai 415. Với từ chối, response giữ một `X-Request-ID`, code ổn định, `details` là object và không có marker nội dung/credential trong response hoặc log được kiểm.

## Checklist và mối đe dọa

| AC / tham chiếu | Kiểm soát và bằng chứng | Trạng thái / rủi ro còn lại |
| --- | --- | --- |
| 01 · FR-01, BE-12/27 | Guest CSPRNG 32 byte, lưu SHA-256 trong DB, TTL 2 giờ. Staff CSPRNG 32 byte, digest trong store giới hạn, TTL 2 giờ, logout/revoke và đọc role/active theo request. `GuestTokenServiceTest`, `GuestConversationInterceptorTest`, `StaffCredentialPolicyTest` chạy fresh. | PASS · Token bị lộ còn hiệu lực đến hết TTL hoặc khi bị thu hồi. Khởi động lại làm mất phiên Staff trong bộ nhớ. |
| 02 · BE-27, OWASP | Argon2id 19 MiB, t=2, p=1, salt 16 byte và hash 32 byte. Dummy hash cùng profile cho credential không hợp lệ. `StaffLoginControllerTest` và `StaffCredentialPolicyTest` kiểm auth chung, byte cap, expiry, revoke và throttle bằng clock kiểm soát. `StaffAuthIT` lịch sử kiểm login với hash thật. | PASS · Throttle trong một process. Peer sau NAT có thể dùng chung quota. |
| 03 · BR-CT-07 | Guest thiếu/sai token 401, sai owner cùng 404 với ID không tồn tại. STAFF reply phải đúng assignment và state. STAFF trên Admin write trả 403. ADMIN được queue metadata và Product/FAQ, không có quyền mặc định xem chat riêng. Fresh controller tests kiểm Guest History, submit, handoff, Staff và Admin. `StaffReplyIT`, `AdminKnowledgeConsistencyIT` lịch sử kiểm role/assignment thật và snapshot sau từ chối. | PASS · Các truy cập qua PostgreSQL được xác minh ở task trước. |
| 04 · NFR-05 | Sáu biên HTTP thực nhận; giới hạn nội dung, page size, body Staff auth và giới hạn WebSocket hiện có. Staff login có 5 lần sai/email, 20 request/IP mỗi 5 phút, 4 slot verify và `429 Retry-After`. | PASS trong local scope · Guest quota riêng chưa có. Trước khi public cần duyệt rate-limit policy theo tải và proxy trust. |
| 05 · BE-40, BR-CT-07 | SQL bind input và dùng fragments từ allowlist khi có query động. DTO kiểm field, loại, UUID và bounds. Fresh tests và evidence BE-33–35 kiểm mass assignment, uniqueness, rollback và dữ liệu bị từ chối. | PASS · Driver vẫn có advisory theo version, xem bảng bên dưới. |
| 06 · NFR-05, BE-36–39 | Embedded smoke kiểm Origin, STOMP 1.2, CONNECT hợp lệ/thiếu credential, SUBSCRIBE đúng owner qua broker thật, sai owner bị chặn và close 1002. `ChatStompInterceptorTest` kiểm ACL, client SEND, physical destination và subscription cap. Delivery-time recheck, revocation, frame đang đợi, cross-chat isolation và cleanup qua PostgreSQL dùng evidence lịch sử. | PASS trong local scope · Quyền có thể đổi giữa kiểm cuối và network write. HTTPS/WSS public chưa được kiểm. |
| 07 · NFR-06, BE-40 | Mẫu env dùng placeholder. MockMvc và smoke kiểm redaction theo nhánh và giữ UUID correlation. Staff/Admin bearer chain dùng header chủ động, CSRF exemption giới hạn chain này. Demo cùng origin. ML endpoint từ cấu hình, AI mặc định tắt. | PASS trong local scope · Bảo vệ PII trong log đã kiểm theo fixture. TLS, origin/proxy trust, redaction tại ingress và vòng đời dữ liệu demo cần kiểm riêng trước public. |
| 08 · Dependency | Maven tree, runtime/server info và JAR xác nhận Tomcat 10.1.62. Đối chiếu OSV và vendor với reachability của profile. | PASS trong local scope · Tồn tại version match và advisory có điều kiện. |
| 09 · Regression | Default verify và lượt security tập trung trên Java 21. Kiểm auth, persistence/idempotency theo mức bằng chứng, Guest history, handoff, reply, Admin và error contract BE-40. | PASS · Không phát hiện blocker P0 còn mở trong local scope đã kiểm. |

Project Owner giữ policy demo loopback. FR-01 P0 yêu cầu phiên có thời hạn, token khó đoán và tránh token trong URL/log. NFR-05 vẫn yêu cầu rate limit cấp hệ thống. A-01 hiện chưa quy định quota riêng. Việc tạo nhiều phiên có thể tiêu thụ DB và dung lượng lưu dù body nhỏ. Điều kiện trước public gồm quota đã duyệt, verified HTTPS/WSS, exact Origin và proxy trust. [A-01](api-contract.md#a-01--khởi-tạo-guest-session-và-conversation) · [Realtime contract](realtime-contract.md)

## Dependency và đánh giá advisory

OSV QueryBatch đối chiếu **103 tọa độ Maven**, gồm 77 compile/runtime và 26 test. Trước cập nhật có **22 advisory trên 6 package**, sau cập nhật còn **15 trên 5 package**. Chỉ ba tọa độ Tomcat đổi version. Advisory vendor có thể có kết quả bổ sung ngoài OSV. Mức độ trong bảng là của vendor hoặc OSV. Dải version chỉ ghi nhánh đang dùng.

| Package và version | Advisory / dải ảnh hưởng | Áp dụng và hướng xử lý |
| --- | --- | --- |
| Tomcat embed 10.1.62 | `CVE-2026-77791` Important, 10.1.8–10.1.59. `CVE-2026-118233` Low, 10.1.0-M1–10.1.61. | **Đã vá theo Apache.** Liên quan close WebSocket và HTTP upgrade. Hồi quy chạy với embedded runtime và traffic lành tính. |
| Tomcat embed 10.1.62 | `CVE-2026-79677` Moderate, `CVE-2026-87022` Low và `CVE-2026-76183` Important. Các dải 10.1.x tương ứng kết thúc muộn nhất ở 10.1.59. | **Đã vá theo Apache.** Bảy version match Tomcat ở baseline biến mất khỏi lần query sau. |
| Tomcat embed 10.1.62 | `CVE-2026-133325` Critical, ảnh hưởng 10.1.62. Apache ghi fix dự kiến 10.1.63. `CVE-2026-95517` Moderate liên quan EncryptInterceptor cũ. | **Điều kiện ngoài profile.** Repo dùng Simple Broker một tiến trình, không cấu hình Tomcat cluster TLS-PSK hoặc EncryptInterceptor. Nếu bật clustering, đánh giá riêng và cập nhật phiên bản đã vá. |
| `spring-webmvc` 6.2.19 | `CVE-2026-47890` Low và `CVE-2026-47884` Medium theo Spring. Cả hai ảnh hưởng 6.2.0–6.2.19. | **Điều kiện ngoài profile.** Source dùng REST JSON và STOMP. Không thấy SSE view fragments hoặc XsltView. Spring liệt kê fix 6.2.20 enterprise và 7.0.9 OSS. Nâng framework cần duyệt và regression riêng. |
| `jackson-databind` 2.21.4 | `CVE-2026-59889`, `CVE-2026-54515`, `CVE-2026-77310` Moderate, [2.19.0, 2.21.5). `GHSA-mhm7-754m-9p8w` Moderate, [2.21.0, 2.21.5). | **Điều kiện ngoài đường input đã rà.** API dùng tree và kiểm field/type. Không thấy JsonUnwrapped/JsonView, case-insensitive bean binding, hoặc binding InetAddress từ request. |
| `jackson-databind` 2.21.4 | `CVE-2026-83557`, `CVE-2026-19032` Moderate và `CVE-2026-68497` High, [2.19.0, 2.21.6). | **Điều kiện ngoài đường input đã rà.** Không thấy default typing hoặc request binding tới Path, kiểu XMLGregorianCalendar hay Duration thuộc XML datatype. |
| `jackson-databind` 2.21.4 | `CVE-2026-91776` và `CVE-2026-91777` High, [2.19.0, 2.21.7). | **Điều kiện ngoài đường input đã rà.** Không thấy polymorphic type ID hoặc binding dùng object identity forward references. |
| `jackson-core` 2.21.4 | `CVE-2026-89425` và `CVE-2026-89407` High, [2.19.0, 2.21.7). | **Điều kiện ngoài đường input đã rà.** Controller tạo parser từ byte array/Reader. Không dùng DataInput. Callsite kiểm được của `looksLikeValidNumber` ở typed numeric deserialization. Route parse cây rồi kiểm loại hoặc dùng parser miền đã duyệt. |
| `postgresql` 42.7.11 | `CVE-2026-54291` High, [42.7.4, 42.7.12). Vendor còn công bố `CVE-2026-107314` với requireAuth loại trừ toàn bộ phương thức ở 42.7.11–42.7.13 và các fix bổ sung ở 42.7.15. | **Đường triển khai khác cần đánh giá.** Profile kiểm chứng dùng loopback, cấu hình kết nối chỉ do operator cấp và không thấy điều kiện channel binding, requireAuth đặc biệt, direct TLS hoặc simple query trong source/config tracked. Nếu dùng DB remote, rà TLS và driver đã vá trước triển khai. |
| `log4j-api` 2.24.3 | `CVE-2026-49844` Moderate, [2.13.1, 2.25.5). | **Điều kiện ngoài profile.** Backend dùng SLF4J/Logback và có bridge. Không thấy MapMessage JSON serialization. |

Jackson, pgJDBC, Spring và Log4j API vẫn là **version match còn mở**. Rà source chỉ xác định các điều kiện dùng tính năng trong phạm vi repository. Đánh giá và nâng patch tương thích cần được duyệt trước khi mở public hoặc bật đường dùng liên quan. Các bản phát hành để xem xét gồm Jackson 2.21.8, pgJDBC 42.7.15 và Log4j API bản đã vá tương ứng. [OSV API](https://google.github.io/osv.dev/api/) · [Apache Tomcat](https://tomcat.apache.org/security-10.html) · [Spring SSE](https://spring.io/security/cve-2026-47890/) · [Spring XsltView](https://spring.io/security/cve-2026-47884/) · [Jackson releases](https://github.com/FasterXML/jackson/wiki/Jackson-Releases) · [pgJDBC Security](https://jdbc.postgresql.org/security/) · [pgJDBC 42.7.15](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/) · [Apache Logging Security](https://logging.apache.org/security.html)

## Kiểm thử và minh chứng

Java 21.0.10, `mvnw.cmd -o -B -ntp verify` chạy **803 default test**. Lượt `mvnw.cmd -o -B -ntp -Dtest=<13 security suites> test` chạy **245 test lặp**. Tổng **803 test phân biệt, 1.048 lượt thực thi, 0 failures, 0 errors, 0 skipped**. Trong đó có 12 ca smoke phân biệt, chạy hai lượt. Lượt mặc định kiểm thêm redaction trên wire và log của harness. Không chạy PostgreSQL IT mới, không provisioning hay đổi ACL.

| Bằng chứng mới trong `backend/target/be41-final/` | Dòng |
| --- | --- |
| `tomcat-resolve.log` · ba module Maven và build | 11–16 |
| `dependency-tree-after.log` · version không trộn | 27–28, 47 |
| `osv-querybatch-summary.log` và `osv-querybatch-after-summary.log` · trước/sau | Trước 1–7, sau 1–7 |
| `advisory-source-review.log` · tính năng có điều kiện | 1–10 |
| `focused-verify.log` · lượt security | 229–240, 293–296 |
| `default-verify.log` · biên byte, WebSocket, version runtime và kết quả build | 423–434, 538–548 |
| `test-counts.log` · đếm suite/test và kiểm packaged JAR | 1–4 |
| `openapi-check.log` · hai cap và schema scalar limit | 1 |

Bằng chứng **lịch sử** gồm BE-16/17/28 cho Guest và idempotency, BE-27 cho Argon2id/login/throttle với DB, BE-30/31 cho assignment và write, BE-33–35 cho Admin RBAC và rollback, BE-36–39 cho authorization/revocation, kiểm quyền frame đã xếp hàng, cleanup và transport thật. Smoke BE-41 dùng auth và repository mock, chạy qua WebSocket/Tomcat và broker thật trên loopback. Live TLS, proxy public, vận hành nhiều instance và PostgreSQL end-to-end trên dependency mới chưa được xác minh. [Admin ACL lịch sử](BE-35-acl-knowledge-consistency-report.md) · [Realtime lịch sử](BE-39-realtime-verification.md)

**AI Usage Log.** Project Owner duyệt patch Tomcat, hai cap Guest, quyết định quota loopback và giới hạn kiểm thử. Codex triển khai, dùng lại client test WebSocket, chạy build/test, đối chiếu OSV và advisory vendor, phân loại feature reachability, kiểm diff và chuẩn bị bằng chứng. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4) · [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) · [OWASP WebSocket Security](https://cheatsheetseries.owasp.org/cheatsheets/WebSocket_Security_Cheat_Sheet.html)
