# BE-45 — Backend handover

**BACKEND HANDOVER READY cho phạm vi local, BE-45 tổng thể PARTIALLY VERIFIED.** Backend source tại `03f3b3726f5ae35a72f9a05ad5e6f99628bcb712` đã build và package từ snapshot sạch. BE-44 Level A đã bàn giao. E2E React và FastAPI/PhoBERT thật còn chờ tích hợp.

## Manifest bàn giao

| Hạng mục | Phiên bản hoặc vị trí |
|---|---|
| Source build | [Commit `03f3b3726f5ae35a72f9a05ad5e6f99628bcb712`](https://github.com/Lta-code/ai-team4-project/commit/03f3b3726f5ae35a72f9a05ad5e6f99628bcb712) · 271 file trong snapshot đều khớp Git blob ID |
| Toolchain | Java 21.0.10 · Maven Wrapper 3.3.4 / Maven 3.9.12 · Windows, cache Maven sẵn có |
| Web runtime | Spring Boot 3.5.16 · Spring Framework 6.2.19 · Spring Security 6.5.11 · Tomcat 10.1.62 |
| Database | PostgreSQL server 17.9 theo evidence cũ · pgJDBC 42.7.11 · Flyway Core và PostgreSQL 11.7.2 |
| Dependencies liên quan | Jackson Core/Databind 2.21.4 · Log4j API 2.24.3 · Bouncy Castle 1.85.2 |
| JAR | `backend/target/be45-final/chatbot-backend-0.1.0.jar` · 70.725.895 byte · SHA-256 `f81b1116b798521bd011b699c2214a126ead71fcfc9639a81822be067c13ca77` |
| Entrypoint | `org.springframework.boot.loader.launch.JarLauncher` → `io.github.ltacode.aichatbot.AiChatbotApplication` · 261 application classes, bytecode major 65 |
| Quick-start | [Backend README](../../backend/README.md) · [Env mẫu](../../backend/.env.example) |
| Contracts | [OpenAPI](openapi.yaml) · [REST](api-contract.md) · [Auth/state](auth-state-contract.md) · [Realtime](realtime-contract.md) · [ML](ml-contract.md) |
| DB và fixture | [Flyway V1/V2](../../backend/src/main/resources/db/migration) · [Canonical seed v2.1.0 và guard](../../backend/scripts/seed) · [Quyền seed BE-10](BE-10-demo-seed-decisions.md) |
| Kiểm chứng và demo | [BE-43 harness](../../backend/scripts/be43_postgres.py) · [BE-44 harness](../../backend/scripts/be44_demo.py) · [Kịch bản và cách chạy Level A](BE-44-e2e-verification.md) |

JAR và log là artifact local dưới `backend/target/be45-final/`. Bản bàn giao Git gồm source và tài liệu. SHA-256 ở trên nhận diện file sinh trong lượt này.

## Kiểm chứng BE-45

**Fresh · clean workspace với cache Maven sẵn có.** Archive ZIP được pin bằng commit trên. Lượt đầu dừng trước Maven vì `core.autocrlf=true` làm `README.md` trong ZIP khác blob. Lượt đạt dùng override LF trong riêng lệnh archive. Đã xác nhận comment ZIP, danh sách file và từng blob của bản giải nén. Workspace tạm ban đầu không có `target/`.

```powershell
git -c core.autocrlf=false -c core.eol=lf archive --format=zip --output $sourceZip 03f3b3726f5ae35a72f9a05ad5e6f99628bcb712
Expand-Archive -LiteralPath $sourceZip -DestinationPath $cleanSource

# Từ backend/ trong bản giải nén, với JAVA_HOME trỏ JDK 21
.\mvnw.cmd -version
.\mvnw.cmd -o -B -ntp clean verify
.\mvnw.cmd -o -B -ntp dependency:tree '-DoutputFile=target/dependency-tree.txt'
& "$env:JAVA_HOME\bin\java.exe" '-Djarmode=tools' -jar target/chatbot-backend-0.1.0.jar list-layers
Get-FileHash -Algorithm SHA256 -LiteralPath target/chatbot-backend-0.1.0.jar
```

`$sourceZip` và `$cleanSource` là đường dẫn riêng trong thư mục tạm vừa tạo cho lượt build. Các lệnh trên đã thực thi. **822/822 Surefire**, 38 XML suite, **0 failures, 0 errors, 0 skipped**. Failsafe không được gọi. JAR chứa V1/V2 đúng bytes và bốn layer dự kiến. Audit đầu so toàn bộ compile/runtime tree với `BOOT-INF/lib` nên báo lệch. Audit sau kiểm trực tiếp nội dung 10 starter JAR chỉ có metadata và đối chiếu thành công 67 Maven artifacts thực đóng gói cùng một Boot jar-mode tool. JAR, XML và dependency tree đã được giữ lại trước khi xóa đúng thư mục tạm của từng lượt.

| Hoạt động | Trạng thái xác minh |
|---|---|
| Maven Wrapper, clean verify, dependency tree, jar-mode, hash | **Fresh BE-45** trên Windows với cache offline. |
| `java -jar … --spring.profiles.active=local`, `GET /health`, shutdown | **Lịch sử**. BE-07 xác minh JAR local. BE-44 tiếp tục xác minh Spring Boot, PostgreSQL và HTTP thật trên Java 21. README đã được đối chiếu lại với profile và entry point. |
| `java -jar … --spring.profiles.active=local,migration`, Flyway V1/V2, seed BE-10 | **Lịch sử**. BE-08 xác minh CLI migration local. BE-25 và BE-43 xác minh V1/V2, BE-43 xác minh clean/upgrade, BE-10 xác minh seed guard và BE-44 nạp payload canonical. |
| `python -B backend/scripts/be44_demo.py` | **Lịch sử BE-44**. 10 kịch bản HTTP, STOMP và PostgreSQL thật với ML stub. Approval disposable của lượt đó đã hết. |
| Cài trên máy mới, Maven cache rỗng, Linux/macOS, React real mode, live ML | **Chưa kiểm chứng**. |

BE-45 chỉ kiểm chứng build, tài liệu và artifact. Startup ứng dụng độc lập, migration, seed và E2E không được chạy lại. Tài liệu setup chạy theo [Backend README](../../backend/README.md).

## Contract và phạm vi tích hợp

Các path bên dưới dùng prefix `/api/v1`, trừ `/health` và WebSocket `/ws/chat`. Đối chiếu theo controller và OpenAPI tại snapshot. Trường tóm tắt trạng thái ở đầu OpenAPI còn bỏ sót một số route đã triển khai, trong khi từng operation có đặc tả riêng. [OpenAPI](openapi.yaml)

| Phạm vi | Route và hành vi đã triển khai |
|---|---|
| Liveness và Guest | `GET /health`. `POST /guest-sessions` tạo session/conversation và trả `201`. |
| CUSTOMER và Guest History | `POST/GET /conversations/{conversationId}/messages` dùng Guest auth. Submit mới trả `201`, replay cùng key và payload trả `200`, xung đột trả `409 IDEMPOTENCY_CONFLICT`. History dùng `afterSeq` và `pageSize`, cursor là chuỗi thập phân. |
| Guest handoff | `POST /conversations/{conversationId}/handoff` nhận body vắng hoặc `{}`, trả `202` khi thành công. |
| Staff | `POST /auth/login`, `POST /auth/logout`, `GET /staff/queue`, `POST /staff/conversations/{conversationId}/claim`, `POST /staff/conversations/{conversationId}/messages`. Bearer auth và quyền trên hội thoại áp dụng theo từng route. |
| Catalog/Admin | Public `GET /products`. Admin `GET/POST /admin/products` và `/admin/faqs`, `PATCH` theo id. Bật/tắt qua `isActive`. |
| Realtime | STOMP 1.2 tại `/ws/chat` với origin chính xác, CONNECT auth và quyền subscription theo Guest/Staff. `MESSAGE_CREATED` mang metadata. Guest đọc nội dung và đọc bù qua REST History. |

Lỗi REST dùng `{code,message,requestId,details}` với `X-Request-ID` để đối chiếu. **Conversation State REST** `GET /conversations/{conversationId}` còn draft. **Staff History REST** chưa có. `GET /auth/csrf`, `GET /auth/me`, return-to-bot và Admin statistics chưa thuộc phạm vi vận hành của bản bàn giao. [REST và mã lỗi](api-contract.md) · [Realtime và cursor](realtime-contract.md)

## Bằng chứng lịch sử và bảo mật

| Task | Bằng chứng đã lưu |
|---|---|
| BE-40 | Validation, error envelope, redaction và 791 default tests. [Báo cáo](BE-40-validation-error-verification.md) |
| BE-41 | Hai body cap, role/token boundary và Tomcat hardening. 803 default tests và 245 lượt focused lặp. [Báo cáo](BE-41-security-verification.md) |
| BE-42 | 822 default và 394 lượt focused lặp ở nghiệm thu. Hai lỗi setup Mockito của lượt focused đầu đã được sửa. [Báo cáo](BE-42-unit-test-verification.md) |
| BE-43 | 822 Surefire và 34 PostgreSQL Failsafe. Clean/upgrade Flyway, transaction, ACL và concurrency. [Báo cáo](BE-43-postgres-integration-verification.md) |
| BE-44 | 822 default và 10 kịch bản Level A riêng. JDK 21, PostgreSQL, HTTP/STOMP thật và ML stub. [Báo cáo](BE-44-e2e-verification.md) |

Các suite chồng lặp giữa các task. Kết quả mới của BE-45 ở mục riêng.

**Rà soát advisory.** Đối chiếu dependency tree, thư viện trong JAR và cấu hình production source tại snapshot. Demo dùng loopback và Simple Broker, không có cấu hình Tomcat clustering. Source bàn giao dùng REST JSON/STOMP, không thấy Spring SSE view fragments hoặc `XsltView` cho hai advisory BE-41 đã ghi. Kiểm tra đường binding Jackson và log bridge chưa thấy các chế độ đặc thù nêu trong BE-41, gồm polymorphic default typing và Log4j `MapMessage`. pgJDBC `42.7.11` vẫn nằm trong dải advisory channel binding với chế độ `require`, trong khi cấu hình demo không đặt chế độ đó. Các version match và rủi ro phụ thuộc cấu hình vẫn còn, đặc biệt khi thay đổi tích hợp hoặc đưa lên public. [Chi tiết và phạm vi BE-41](BE-41-security-verification.md#dependency-và-đánh-giá-advisory) · [Apache Tomcat](https://tomcat.apache.org/security-10.html) · [pgJDBC](https://jdbc.postgresql.org/security/) · [Spring SSE](https://spring.io/security/cve-2026-47890/) · [Spring XSLT](https://spring.io/security/cve-2026-47884/)

Scan theo mẫu đối chiếu source tracked, tài liệu bàn giao, app entries trong JAR và evidence local. Env mẫu để trống password. Hai DOCX untracked không vào archive và JAR. PR #1 có Git ref, trạng thái **chưa xác minh** vì GitHub connector trả `404`. Không suy diễn approval hoặc merge.

## Điều kiện còn mở

- **Trí Anh** bàn giao React đã đồng bộ History, handoff, STOMP, Staff và Admin contract. Real mode cần chạy với Backend thật.
- **Bảo** bàn giao FastAPI/PhoBERT, command, artifact, `modelVersion` và wire đã chốt. ML stub trong Level A chứng minh luồng Backend với input kiểm soát.
- **Dũng** chốt phạm vi Staff demo trong phiên và xử lý riêng nếu Staff History hoặc Conversation State là tiêu chí bắt buộc. Deployment ACL, Guest rate limit và HTTPS/WSS public vẫn là phạm vi mở.
- **Dương** giữ nguồn dữ liệu demo canonical. Dữ liệu mẫu đã xác minh 28 sản phẩm, 36 FAQ và tồn kho NULL theo [BE-10](BE-10-demo-seed-decisions.md).

## Minh chứng local

| Nội dung | Đường dẫn trong `backend/target/be45-final/` |
|---|---|
| Archive, Maven exit, artifact, cleanup | `clean-workspace.log` dòng 6, 8–18 |
| Compile Java 21 và test | `clean-verify.log` dòng 16, 25, 550 và 560 · `surefire-xml/` |
| Manifest, bytecode, V1/V2 và dependencies | `package-audit.log` dòng 1–17 · `package-verification.json` |
| Lượt đầu và cách khắc phục | `clean-workspace-first-attempt.log` dòng 7–8 · `package-audit-first-attempt.log` dòng 1 |
| Soát source, tài liệu và secret | `handover-review.log` |

**AI Usage Log.** Project Owner duyệt ba file, archive pin, build offline và giới hạn kiểm chứng. Codex rà contract và hướng dẫn, xác minh source archive, chạy Maven trên Java 21, phân tích XML/JAR và rà bằng chứng/advisory. Chủ môi trường tiếp tục quyết định ACL và điều kiện bàn giao tích hợp. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
