# AI Chatbot Backend — BE-08 Flyway V1 Migration

## 1. Backend Overview

Module `backend/` là Spring Boot modular monolith hỗ trợ tích hợp và trình diễn AI Chatbot. Backend sẽ điều phối nghiệp vụ; PostgreSQL là nguồn dữ liệu bền vững, ML Service chỉ phân loại intent. Hiện có application entry point, technical health endpoint và PostgreSQL connection verification.

## 2. Current Milestone

BE-08 thuộc G2, EPIC02, P0; kế thừa BE-06/07. Canonical Flyway V1 đã migrate test trước rồi development bằng hai migrator riêng. Đã kiểm exact10 business tables,70 columns, constraints/indexes, history/validate/rerun và runtime SELECT. Chưa có Entity/Repository Mapping, demo seed, business API, authentication, ML client hoặc WebSocket. Không dùng health để kết luận MVP đã hoạt động.

## 3. Technology Baseline

Backend Owner phê duyệt baseline BE-06 trong hội thoại ngày 25/11/2026. Các lựa chọn sau **CONFIRMED cho BE-06**, không phê duyệt các Pending nghiệp vụ của G1.

| Component | Version / convention | Evidence |
| --- | --- | --- |
| Java target | 21, Maven compiler release21 | Effective POM và production/test class major65 đã kiểm. |
| Development/build/runtime thử nghiệm | Eclipse Temurin JDK25, build25+36-LTS | java/javac/wrapper version; automated tests và JAR smoke dùng JDK25. |
| Spring Boot | 3.5.16 | Approved parent; dependency resolution/build thực tế. |
| Maven | 3.9.12 | Wrapper distribution riêng đã chạy, không gọi Maven toàn máy khi dùng wrapper. |
| Maven Wrapper | 3.3.4, only-script | Sinh bởi Apache Maven Wrapper Plugin; không cần commit wrapper JAR. |
| Identity | io.github.ltacode:chatbot-backend:0.1.0 | Approved coordinates, executable JAR. |
| Root package | io.github.ltacode.aichatbot | Entry point scan các package con của module. |
| Spring Framework | 6.2.19 | Spring Boot dependency management, không pin riêng. |
| Spring Data JPA / Hibernate ORM | 3.5.13 / 6.6.53.Final | Resolved dependency tree. |
| PostgreSQL JDBC | 42.7.11 | Runtime dependency do Boot quản lý. |
| PostgreSQL server / psql client | 17.9 / 17.9 | Native Windows service; actual authenticated SQL và client version ở BE-07. |
| HikariCP | 6.3.3 | Boot-managed; Spring-created HikariDataSource thực sự cấp connection. |
| Flyway Core / PostgreSQL module | 11.7.2 / 11.7.2 | Cùng version từ Boot BOM. |
| JUnit Jupiter | 5.12.2 | Test scope qua spring-boot-starter-test. |

**Java 21 runtime verification: NOT RUN.** `--release21` giới hạn language/API và bytecode target; build/runtime trên JDK25 không thay kiểm chứng chạy trực tiếp JDK21. Không cài JDK mới hoặc đổi system-wide JAVA_HOME trong task.

Spring Boot3.5.16 là bản OSS cuối dòng3.5.x theo [release announcement chính thức](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). Owner chấp nhận cho đồ án/demo ngắn hạn; cần đánh giá nâng cấp khi phát triển dài hạn, không tự nâng4.x ở BE-06. [System requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html) xác nhận hỗ trợ Java25/Maven3.6.3+; dependency tree không chứng minh toàn bộ dependencies không có vulnerability.

| Dependency | Purpose | Scope | Version source | Required now / future usage |
| --- | --- | --- | --- | --- |
| spring-boot-starter-web | Embedded HTTP, MVC/JSON, health | compile | Boot parent | BE-06; REST tasks sau. |
| spring-boot-starter-validation | Bean Validation foundation theo roadmap | compile | Boot parent | Required baseline; DTO validation sau. |
| spring-boot-starter-data-jpa | ORM/persistence dependency foundation | compile | Boot parent | Required baseline; BE-07/09, không mapping ở BE-06. |
| postgresql | PostgreSQL JDBC driver | runtime | Boot parent | Required baseline; BE-07. |
| flyway-core | Versioned migration engine | compile | Boot parent | BE-08 explicit migration profile; normal runtime disabled. |
| flyway-database-postgresql | PostgreSQL support cho Flyway11 | runtime | Boot parent | Required cho planned PostgreSQL/Flyway; BE-08. |
| spring-boot-starter-test | JUnit/Spring Test/HTTP assertions | test | Boot parent | BE-06 và test các task sau. |

Không thêm Actuator, Security, STOMP starter, H2, Testcontainers hoặc thư viện nghiệp vụ. Tomcat WebSocket implementation có trong transitive starter Tomcat không đồng nghĩa đã có endpoint WebSocket/STOMP.

## 4. Project Structure

```text
backend/
├── .env.example
├── .gitignore
├── .mvn/wrapper/maven-wrapper.properties
├── mvnw
├── mvnw.cmd
├── pom.xml
├── README.md
├── src/main/java/io/github/ltacode/aichatbot/
│   ├── AiChatbotApplication.java
│   ├── health/HealthController.java
│   └── config/DatabaseConnectionVerifier.java
├── src/main/resources/
│   ├── application.yml
│   ├── application-local.yml
│   ├── application-test.yml
│   ├── application-migration.yml
│   └── db/migration/V1__init_ai_chatbot.sql
├── src/test/resources/
│   ├── application-foundation.yml
│   └── database/canonical-v1-manifest.json
└── src/test/java/io/github/ltacode/aichatbot/
    ├── ApplicationContextTest.java
    ├── LocalFoundationContextTest.java
    ├── health/HealthEndpointTest.java
    └── database/
        ├── DatabaseConfigurationTest.java
        ├── PostgreSqlConnectionIT.java
        ├── FlywayMigrationIT.java
        └── CanonicalSchemaManifest.java
```

Package theo feature, chỉ tạo package có class thật; `config` có một startup verifier tối thiểu. Không service layer cho constant health, không empty packages hoặc generic base classes. `target/` là generated output bị ignore, không nằm trong source tree bàn giao.

## 5. Prerequisites

JDK có compiler, approved development JDK25; target21. Maven Wrapper dùng PowerShell trên Windows và shell trên Unix; cần truy cập HTTPS Maven Central ở lần tải distribution/dependencies đầu hoặc cache hợp lệ. Không cần cài Maven thủ công. Foundation tests không cần PostgreSQL/FastAPI/Frontend. Local/test integration cần PostgreSQL15+ và hai database/role riêng; máy đã xác minh dùng PostgreSQL17.9 tại `127.0.0.1:5432`, service `postgresql-x64-17`. Linux/macOS execution chưa được kiểm chứng.

## 6. Configuration

`application.yml` chứa application name, `SERVER_PORT` override, safe error response settings và guards `flyway.enabled:false`, `ddl-auto:none`, `sql.init.mode:never`. Không tự kích hoạt local/test mặc định, không global database auto-configuration exclusion hoặc exclusion trên application annotation.

| Profile / variable | Behavior |
| --- | --- |
| local | Real DataSource; dev database `ai_chatbot_dev`, role `ai_chatbot_app`; HTTP loopback, SERVER_PORT/default8080. |
| test | Real DataSource; test database `ai_chatbot_test`, role `ai_chatbot_test_app`; HTTP loopback, random port0. |
| foundation | Chỉ trong test resources; exclude DataSource/ORM/Flyway, không được package vào executable JAR. |
| migration | Explicit short-lived mode, combine local/test; no HTTP server; dedicated Flyway credentials. |
| DB_URL | JDBC host/database URL, bắt buộc; không chứa username/password. |
| DB_USERNAME / DB_PASSWORD | Bắt buộc, nonblank; runtime role riêng, không có credential fallback. |
| FLYWAY_USER / FLYWAY_PASSWORD | Chỉ migration process và migration tests; credentials riêng. URL lấy cùng DB_URL, không separate target override. |
| SPRING_PROFILES_ACTIVE | Chọn local khi chạy dev; integration tests dùng ActiveProfiles(test). |
| SERVER_PORT | Port override; smoke BE-07 dùng18087. CLI server.port có precedence cao hơn. |

`.env.example` là template, để trống password; **Spring Boot không tự đọc `.env`**. Export vào process environment như mục8, không cần dotenv library. `.env`, `.env.*` thực tế, target, IDE files và logs bị ignore; `.env.example` được phép track. Máy local có `.env.local` và `.env.test`, mỗi file chứa đúng DB_URL/DB_USERNAME/DB_PASSWORD; secret khác nhau, sinh ngẫu nhiên, ACL chỉ current user. Không đưa secret vào CLI/log/README; không sử dụng provisioning password cho runtime.

Hikari dùng maximum3/minimum-idle0 cho demo local. `connection-timeout=5000`, `validation-timeout=3000`, `initialization-fail-timeout=5000` tính bằng ms; PG `connectTimeout=3`, `socketTimeout=5` tính bằng giây; startup SQL query timeout5s. Đây là cấu hình kỹ thuật BE-07, không phải SLA nghiệp vụ/ML đã được G1 xác nhận.

## 7. Build Instructions

Từ repository root mở PowerShell, chuyển vào module:

```powershell
Set-Location backend
.\mvnw.cmd -version
.\mvnw.cmd -B -ntp verify
```

`verify` chạy17 foundation/configuration tests, package và Boot repackage, không yêu cầu DB. `clean verify` cũng đã chạy độc lập credentials. Full clean build với PostgreSQL dùng `-Ppostgres-it clean verify` ở mục10, gồm37 tests:17 default +8 connection +12 migration. Artifact: `target/chatbot-backend-0.1.0.jar`; `.jar.original` là JAR trước repackage, không dùng cho smoke test/commit.

Kiểm dependency/effective build configuration sau build:

```powershell
.\mvnw.cmd -B -ntp dependency:tree help:effective-pom '-DoutputFile=target/dependency-tree.txt' '-Doutput=target/effective-pom.xml'
```

Các lệnh Windows trên đã được chạy, exit0. Effective POM có `java.version=21`, `maven.compiler.release=21`; compiler log ghi release21. POSIX equivalent `./mvnw clean verify` là hướng dẫn từ wrapper, **NOT RUN trên Linux/macOS** tại BE-06.

## 8. Run Instructions

Từ `backend/`, kiểm port trước; nếu đã được sử dụng hãy chọn port khác, không dừng process người khác:

```powershell
if (Get-NetTCPConnection -LocalPort 18087 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 18087 is occupied; choose another port.'
}
$taskPairs = Get-Content -LiteralPath .env.local -Raw | ConvertFrom-StringData
foreach ($taskName in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($taskPairs[$taskName])) { throw "Missing $taskName" }
    [Environment]::SetEnvironmentVariable($taskName, $taskPairs[$taskName], 'Process')
}
$env:SERVER_PORT = '18087'
java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local
```

Lệnh trên đã chạy hai lần với JDK25, profile local, port18087, HTTP chỉ listen127.0.0.1. Startup verifier query PostgreSQL trước khi HTTP server hoàn tất startup: result1/database ai_chatbot_dev/role ai_chatbot_app. Mỗi lần đều health200 rồi Ctrl+C: Graceful shutdown complete, Hikari shutdown completed, PID mất và port giải phóng. Các biến chỉ đổi terminal/process environment, không system-wide JAVA_HOME. Dùng terminal riêng; không in `$taskPairs` hoặc environment chứa secrets.

Base configuration chưa là production profile. Một DataSource bean chưa chứng minh DB connection: Hikari khởi tạo pool lazy. Vì ORM chưa hoạt động, `DatabaseConnectionVerifier` chủ động mượn/đóng connection, kiểm PostgreSQL/product/database/role/SELECT1; lỗi cấu hình hoặc kết nối làm startup thất bại. Diagnostic integration test xác nhận lazy pool; không custom DataSource/connection pool.

## 9. Health Endpoint

`GET /health` → HTTP200, application/json, body đúng một field:

```json
{"status":"UP"}
```

Kiểm tra từ terminal khác:

```powershell
curl.exe -i --max-time 10 http://127.0.0.1:18087/health
```

Đã nhận HTTP200/body trên trong smoke test JAR. Health chỉ xác nhận Backend process phục vụ HTTP; không query DB/call ML và không chứng minh PostgreSQL, migration, model, WS hoặc full-system readiness. POST `/health` trả405/Allow GET; business route chưa triển khai trả404. Framework `/error` là technical error handling, không business API mới.

## 10. Testing

Chạy `verify` như mục7: **17 tests:17 passed,0 failures/errors/skipped**. Giữ8 regression assertions từ BE-06; chuyển ba class sang test-only foundation profile, không dùng database exclusion để báo integration PASS.

| Test class | Count | Evidence / assertion |
| --- | --- | --- |
| ApplicationContextTest |3 | Entry point/health component load; isolated foundation profile; không DataSource/EntityManagerFactory/Flyway beans. |
| LocalFoundationContextTest |1 | Tên class giữ từ BE-06; foundation loopback/DDLnone/initnever; synthetic DB variables vẫn không tạo persistence beans. |
| health.HealthEndpointTest |4 | Embedded HTTP random port:GET200 exact JSON, POST405, missing business route404, error không expose exception/trace/message. |
| database.DatabaseConfigurationTest |9 | Thiếu/rỗng từng DB variable; invalid URL/credentials trong URL làm context fail trước kết nối. |
| database.PostgreSqlConnectionIT |8 | Maven postgres-it profile: query/identity/pool/resource close, privileges,5 negative scenarios, lazy pool diagnostic; before/after inventory guard. |
| database.FlywayMigrationIT |12 |V1 history/validate;70 columns/defaults; all constraints/indexes; runtime privileges; rerun;6 constraint fixtures rollback. |

Full integration từ `backend/`, secret file đã được provision đúng target (không dùng dev DB làm test):

```powershell
$taskPairs = Get-Content -LiteralPath .env.test -Raw | ConvertFrom-StringData
$taskMigration = Get-Content -LiteralPath .env.migration.test -Raw | ConvertFrom-StringData
foreach ($taskName in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($taskPairs[$taskName])) { throw "Missing $taskName" }
    [Environment]::SetEnvironmentVariable($taskName, $taskPairs[$taskName], 'Process')
}
foreach ($taskName in @('FLYWAY_USER','FLYWAY_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($taskMigration[$taskName])) { throw "Missing $taskName" }
    [Environment]::SetEnvironmentVariable($taskName, $taskMigration[$taskName], 'Process')
}
Remove-Item Env:SPRING_PROFILES_ACTIVE -ErrorAction SilentlyContinue
.\mvnw.cmd -B -ntp -Ppostgres-it clean verify
```

BE-08 full integration target intentionally guarded: PostgreSQL17, JDBC42.7.11, exact local test DB/runtime/migrator, canonical V1 đã áp dụng.8 connection tests giữ nguyên coverage; empty-schema precondition đổi thành11 tables gồm history, catalog vẫn không bị thay đổi bởi connection tests. Sai mật khẩu/role:28P01; missing DB:3D000; unavailable endpoint:08001; test→dev denied:42501. Đây là connection refused, không mô phỏng firewall blackhole/failover.12 migration tests không reset DB; initial clean migration có evidence riêng, rerun suite không được gọi là clean migration mới.

Reports: `target/surefire-reports/TEST-*.xml`, `target/failsafe-reports/TEST-*.xml` và `.txt`. Không mock application hoặc dùng H2; HTTP tests khởi động server thật. Log có Mockito dynamic-agent warning trên JDK25, không test failure. Không cộng manual startup/restart/psql checks vào37 automated tests. Đây không là benchmark/security certification.

## 11. Database Integration Status

| Area | Status |
| --- | --- |
| JPA/PostgreSQL JDBC/Flyway dependencies | Giữ nguyên Boot-managed dependencies từ BE-06. |
| DataSource | REAL CONNECTION VERIFIED: Spring HikariDataSource, SQL SELECT1/current_database/current_user; dev và test đúng identity. |
| JPA/Flyway runtime | ORM/repositories tạm hoãn; normal local/test Flyway disabled; explicit migration mode enabled. |
| Migration/schema |V1 APPLIED/VALIDATED ở dev/test;10 business tables +technical history; no seed/entities/repositories. |
| Schema inventory |70 business columns;10PK/9FK/7UNIQUE/37CHECK;10 explicit +17 supporting indexes;0 sequences; business rows0. |

Schema ready cho BE-08 không đồng nghĩa business logic/full-system ready. Source ZIP SHA256 và byte equivalence được ghi tại mục15/task record. SQL được chạy bởi Flyway, không psql/raw SQL thay thế.

Database setup tái lập trên development instance được owner cho phép: xác minh target/version và tên chưa tồn tại; tạo LOGIN roles `ai_chatbot_app`/`ai_chatbot_test_app` với NOSUPERUSER/NOCREATEDB/NOCREATEROLE/NOREPLICATION/NOBYPASSRLS/NOINHERIT và không membership; cấp hai secret ngẫu nhiên khác nhau qua local secure input; tạo hai DB tương ứng, owner là provisioning role `postgres`. Không chạy provisioning role trong app.

Trên từng DB mới: revoke PUBLIC CONNECT/CREATE/TEMPORARY; grant CONNECT chỉ runtime role tương ứng; public schema revoke PUBLIC CREATE, grant USAGE cho role đó. Runtime role không có DB CREATE/TEMP hoặc schema CREATE. BE-08 bổ sung scoped migration grants và SELECT trên10 business tables như mục15. Xác minh role flags, ownership và kết nối chéo bị từ chối trước khi chạy app. Không drop/recreate tên có sẵn. Provisioning ở máy hiện tại dùng libpq SCRAM verifier, password không đi vào SQL/CLI, không lưu provisioning secret. Dùng công cụ secure password entry của PostgreSQL khi tái lập thủ công, không ghi password vào SQL file/history.

Local/test files có URL/role đúng mục6 và secret riêng vừa cấp. Cần export explicit như mục8/10. `postgresql.conf`/HBA/service hiện có không thay đổi: server đang listen `*`, host HBA chỉ127.0.0.1/::1 với scram-sha-256. Chỉ kiểm loopback; chưa kiểm TLS/remote firewall. Quyền PUBLIC trên database khác của server không bị sửa; không tuyên bố server-wide isolation.

## 12. Temporary Foundation Configuration

BE-07 gỡ DataSourceAutoConfiguration và FlywayAutoConfiguration exclusions trong local/test; giữ HibernateJpaAutoConfiguration exclusion, đồng thời `spring.data.jpa.repositories.enabled:false` để không tạo shared EntityManager khi ORM chưa hoạt động. Flyway được tắt bằng property, không dựa vào thiếu dependency. Guards DDLnone/initnever ở base configuration. Foundation-only exclusions chuyển sang test resource riêng, không package trong JAR.

BE-08 Owner đã phê duyệt migration identities và scoped grants; chỉ profile migration bật Flyway. Database/schema owners không thay đổi, objects do migrator sở hữu. BE-09 mới bỏ ORM exclusion, bật repository discovery và `ddl-auto:validate` khi mappings có thật. Runtime DML grants để PENDING đến task sử dụng; không dùng Hibernate create/update hoặc bật mapping trong BE-08.

## 13. Known Limitations

Java21 runtime và Linux/macOS builds chưa chạy; dependency vulnerability scan chưa chạy. Boot3.5.x OSS lifecycle đã hết theo approval/release note; review upgrade khi phát triển dài hạn. Authentication/authorization/Guest/Staff/business REST/ML/STOMP chưa được triển khai, Pending G1 giữ nguyên. Không expose foundation public như ứng dụng đã có security/business readiness.

BE-07 smoke/psql/integration chạy ngoài sandbox trên authorized native instance; sandbox không phản ánh đầy đủ host service/network. Hai negative JAR startups cũng đã chạy: wrong password28P01 trong7.310s; unavailable endpoint08001 trong7.064s; exit1 trước HTTP startup. Không dừng PostgreSQL service hoặc process người khác. Local secret files không được phân phối qua Git; thành viên khác tự provision development target và credentials.

## 14. Next Task Readiness

BE-08 cung cấp canonical physical schema/history/manifest và runtime SELECT để review BE-09. UUID, TIMESTAMPTZ, BIGINT, NUMERIC và JSONB cần mapping đúng; enum/string labels, FK và NULL price/stock phải giữ semantics. JPA/repository activation, UTC serialization và task-specific DML grants còn phải triển khai ở task tương ứng. Không bắt đầu BE-09 hoặc suy diễn G1 Pending đã được duyệt.

Evidence/history BE-06 giữ nguyên tại [BE-06 foundation decisions](../docs/backend/BE-06-foundation-decisions.md). Chi tiết BE-07,100 validation scenarios/88 acceptance criteria, permissions và self-review tại [BE-07 database connection decisions](../docs/backend/BE-07-database-connection-decisions.md). Trạng thái implementation là ready for review, không tự ACCEPTED thay owner.

## 15. BE-08 Flyway Migration Runbook

Source canonical: `../AI_Chatbot_PostgreSQL_Package.zip::V1__init_ai_chatbot.sql`,11727 bytes, SHA256 `f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`. File tại `src/main/resources/db/migration/V1__init_ai_chatbot.sql` giữ nguyên bytes UTF-8/LF, không copy optional seed. Source thực tế có37 CHECK, thay cho reference36 trong prompt; Owner đã phê duyệt dùng actual SQL. Không sửa V1 đã áp dụng; schema change tương lai cần migration mới được review.

Explicit migration mode dùng Spring Boot/Flyway đã có, không thêm Maven Flyway plugin/custom production Java. Normal `local`/`test` giữ Flyway disabled, không cần migrator secret. Chỉ combine `test,migration` hoặc `local,migration` khi chủ động migrate; process không mở HTTP và kết thúc sau startup/connection verification. Flyway URL lấy cùng DB_URL; không fallback admin hoặc separate URL. Safety: public schema/history, validate-on-migrate true, clean-disabled true, baseline-on-migrate false, out-of-order false, create-schemas false. Hibernate/repositories vẫn deferred và SQL init never.

Provision trước bằng administrator trên đúng authorized dev/test instance: `ai_chatbot_migrator` chỉ CONNECT dev, `ai_chatbot_test_migrator` chỉ CONNECT test; mỗi role LOGIN/NOSUPERUSER/NOCREATEDB/NOCREATEROLE/NOREPLICATION/NOBYPASSRLS/NOINHERIT,0 memberships, USAGE/CREATE public. Giữ DB owner postgres/schema owner pg_database_owner. Migrator sở hữu/quản lý V1 objects và history do nó tạo. Runtime role chỉ USAGE và SELECT trên đúng10 business tables; không table ownership, DDL, INSERT/UPDATE/DELETE hoặc bất kỳ quyền history. Không GRANT ALL/ON ALL TABLES hoặc default privileges rộng.

Hai file ignored `.env.migration.test`/`.env.migration.local` chỉ chứa FLYWAY_USER/FLYWAY_PASSWORD, dùng secret riêng và current-user-only ACL; tách với runtime `.env.test`/`.env.local`. Không commit/phân phối secret. Provisioning thực tế dùng SCRAM verifier, không password plaintext trong SQL. Khi tái lập thủ công, dùng secure password entry của PostgreSQL, không password literal trong shell/history. Chi tiết exact grants/ownership được ghi trong [BE-08 decision/evidence](../docs/backend/BE-08-flyway-migration-decisions.md).

Trước mỗi initial migration: xác minh database/current_user/server17.9/public, target empty (không user objects/history), source checksum/packaged bytes; không coi database đã migrated là clean. Không tự reset target nếu có objects ngoài dự kiến. Chạy test trước và verify metadata/constraints/validate/rerun, sau đó mới dev. Từ `backend/`, command test đã chạy thực tế:

```powershell
$taskPairs = Get-Content -LiteralPath .env.test -Raw | ConvertFrom-StringData
$taskMigration = Get-Content -LiteralPath .env.migration.test -Raw | ConvertFrom-StringData
foreach ($taskName in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($taskPairs[$taskName])) { throw "Missing $taskName" }
    [Environment]::SetEnvironmentVariable($taskName, $taskPairs[$taskName], 'Process')
}
foreach ($taskName in @('FLYWAY_USER','FLYWAY_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($taskMigration[$taskName])) { throw "Missing $taskName" }
    [Environment]::SetEnvironmentVariable($taskName, $taskMigration[$taskName], 'Process')
}
Remove-Item Env:SPRING_PROFILES_ACTIVE -ErrorAction SilentlyContinue
java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration
```

Dev command dùng cùng loader với `.env.local`/`.env.migration.local`, rồi `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,migration`. Cả hai đã chạy exit0; Flyway V1 execution time thực tế test78ms/dev69ms. History mỗi DB có đúng một successful SQL version1, checksum159877715, installed_by đúng migrator riêng. Lần migrate tiếp theo dùng cùng profile sẽ validate rồi no-op khi up-to-date, không chạy raw V1 lần hai.

Để chạy explicit validate/rerun/schema/constraint verification trên test, nạp đúng5 test env vars như mục10 rồi:

```powershell
.\mvnw.cmd -B -ntp -Ppostgres-it '-Dit.test=FlywayMigrationIT' verify
```

Lệnh đã chạy exit0:12 migration tests; `validatesAppliedMigration` gọi Flyway validate; rerun test kiểm migrationsExecuted0, history/catalog identical.6 synthetic constraint fixtures chạy trong test transactions và rollback cả khi statement làm transaction aborted. Full suite mục10 chạy37 tests, không tác động dev, không gọi clean/reset. Default `clean verify` không cần DB/migration credentials:17 tests. Không gọi verify trên dev như một automated test target.

Expected schema:10 business tables `customer_sessions`, `staff_users`, `conversations`, `messages`, `model_versions`, `intent_predictions`, `products`, `faqs`, `handoff_events`, `training_examples`; thêm technical history.70 business columns;10 PK/9 FK/7 UNIQUE/37 CHECK;10 explicit +17 PK/UNIQUE supporting indexes;0 sequences. Cả dev/test business rows0. Manifest là test resource trích từ source SQL, gắn source SHA; catalog comparisons kiểm type/length/precision/nullability/default/keys/delete action và expression/predicate semantics, không chỉ counts.

Troubleshooting: wrong migration credentials → sửa external credential, không dùng admin fallback; permission denied → kiểm authorized CONNECT/schema grants, không cấp superuser/runtime DDL; nonempty target thiếu history → dừng đánh giá drift, không baseline-on-migrate/reset; checksum/missing/duplicate migration → xác định canonical/applied source, không sửa V1/history hoặc repair. Flyway validate không thay thế actual catalog verification. Không dùng Flyway clean, seed, schema.sql/data.sql hoặc Hibernate create/update để chữa migration lỗi. Failure injection làm hỏng SQL/checksum/nonempty target chưa chạy trên hai DB này; không tuyên bố PASS.

Runtime/demo trước tiên phải kiểm successful V1 history bằng migrator/admin process riêng và catalog metadata; normal health không báo schema readiness. Sau migration chạy lại mục8 bằng runtime credentials, không FLYWAY variables; source health vẫn HTTP-only. PostgreSQL session timezone hiện là Asia/Bangkok; TIMESTAMPTZ lưu thời điểm, không thay global timezone. UTC JSON serialization/session policy còn cần xử lý BE-09/11. Không import seed hoặc bắt đầu Entity Mapping trong BE-08.
