# AI Chatbot Backend — Persistence Foundation và Demo Seed

## 1. Backend Overview

Module `backend/` là Spring Boot modular monolith hỗ trợ tích hợp và trình diễn AI Chatbot. Backend sẽ điều phối nghiệp vụ; PostgreSQL là nguồn dữ liệu bền vững, ML Service chỉ phân loại intent. Hiện có application entry point, technical health endpoint và PostgreSQL connection verification.

## 2. Current Milestone

Backend có PostgreSQL persistence foundation và cơ chế seed demo riêng của BE-10. `ai_chatbot_dev` đã seed catalog v2.1.0 gồm 28 sản phẩm và 36 FAQ đã chọn. Xem mục 17 để chạy verification hoặc chuẩn bị import trên môi trường demo được duyệt.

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
│   ├── config/DatabaseConnectionVerifier.java
│   ├── session/             # CustomerSession + repository
│   ├── staff/               # StaffUser + role + repository
│   ├── conversation/        # Conversation + status + repository
│   ├── message/             # Message + sender type + repository
│   ├── model/               # ModelVersion + repository
│   ├── prediction/          # IntentPrediction + decision + repository
│   ├── intent/              # shared IntentCode
│   ├── product/             # Product + repository
│   ├── faq/                 # Faq + repository
│   ├── handoff/             # HandoffEvent + type + repository
│   └── training/            # TrainingExample +2 enums/converters + repository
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
        ├── CanonicalSchemaManifest.java
        └── JpaRepositoryIT.java
```

Package theo feature, chỉ tạo package có class thật; `config` có một startup verifier tối thiểu. Không service layer cho constant health, không empty packages hoặc generic base classes. `target/` là generated output bị ignore, không nằm trong source tree bàn giao.

## 5. Prerequisites

JDK có compiler, approved development JDK25; target21. Maven Wrapper dùng PowerShell trên Windows và shell trên Unix; cần truy cập HTTPS Maven Central ở lần tải distribution/dependencies đầu hoặc cache hợp lệ. Không cần cài Maven thủ công. Foundation tests không cần PostgreSQL/FastAPI/Frontend. Local/test integration cần PostgreSQL15+ và hai database/role riêng; máy đã xác minh dùng PostgreSQL17.9 tại `127.0.0.1:5432`, service `postgresql-x64-17`. Linux/macOS execution chưa được kiểm chứng.

## 6. Configuration

`application.yml` chứa application name, `SERVER_PORT` override, safe error response settings và guards `flyway.enabled:false`, `ddl-auto:none`, `sql.init.mode:never`. Không tự kích hoạt local/test mặc định, không global database auto-configuration exclusion hoặc exclusion trên application annotation.

| Profile / variable | Behavior |
| --- | --- |
| local | Real DataSource/JPA/repositories; ddl-auto validate; dev role ai_chatbot_app SELECT-only; HTTP loopback, SERVER_PORT/default8080. |
| test | Real JPA/repositories/validate; test role ai_chatbot_test_app có approved scoped DML; HTTP loopback, random port0. |
| foundation | Chỉ trong test resources; exclude DataSource/ORM/Flyway, không được package vào executable JAR. |
| migration | Explicit short-lived mode, combine local/test; no HTTP; dedicated Flyway credentials; ORM/repositories excluded,DDLnone. |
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

`verify` chạy các test mặc định, package và Boot repackage, không yêu cầu DB. Từ BE-12, phần mặc định gồm 17 foundation/configuration tests và 29 Guest Token Service tests. PostgreSQL regression dùng profile `postgres-it`. Hai ca counter rollback của BE-11 cần quyền cột tạm theo báo cáo BE-11. Artifact chạy được là `target/chatbot-backend-0.1.0.jar`.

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

Base configuration chưa là production profile. Một DataSource bean chưa chứng minh DB connection: Hikari khởi tạo pool lazy. Verifier từ BE-07 chủ động mượn/đóng connection, kiểm PostgreSQL/product/database/role/SELECT1; diagnostic integration test vẫn xác nhận lazy pool riêng. BE-09 ORM cũng dùng connection để validate schema, không thêm custom DataSource/connection pool.

BE-09 bổ sung validation credentials/URL ở BeanFactory phase trước khi Hibernate mượn connection, rồi giữ SQL identity verification sau singleton initialization. Dùng EnvironmentAware và lazy DataSource provider vì early processor không dùng constructor injection qua BeanPostProcessor chưa khởi tạo. Không thêm custom DataSource/transaction manager. Local/test OSIVfalse, Hibernate JDBC timezoneUTC; base DDLnone chỉ là fallback, local/test override validate. Normal app không cần migration variables.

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
| database.JpaRepositoryIT |54 |10 entity round-trips/70 columns,13 actual queries,28 enum label cases,UUID/time/numeric/JSONB/updates/negative tests; runtime identity và after-transaction rollback checks. |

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

Reports: `target/surefire-reports/TEST-*.xml`, `target/failsafe-reports/TEST-*.xml` và `.txt`. Full BE-09 clean build exit0,17 Surefire+74 Failsafe=91 pass,0 failures/errors/skipped,17.282s; default clean build10.206s. Không mock/H2; HTTP tests chạy server thật. Mockito/JDK25 dynamic-agent warning giữ nguyên. Không cộng manual SQL/runtime checks vào automated count. Đây không là benchmark/security certification.

## 11. Database Integration Status

| Area | Status |
| --- | --- |
| JPA/PostgreSQL JDBC/Flyway dependencies | Giữ nguyên Boot-managed dependencies từ BE-06. |
| DataSource | REAL CONNECTION VERIFIED: Spring HikariDataSource, SQL SELECT1/current_database/current_user; dev và test đúng identity. |
| JPA/Flyway runtime |10 Entity/10 repositories, actual EMF/schema validation; normal Flyway disabled; explicit migration mode enabled và ORM excluded. |
| Migration/schema |V1 APPLIED/VALIDATED ở dev/test,bytes không đổi;10 business tables +technical history; no seed/new migrations. |
| Schema inventory |70 business columns;10PK/9FK/7UNIQUE/37CHECK;10 explicit +17 supporting indexes;0 sequences; business rows0. |

Schema ready cho BE-08 không đồng nghĩa business logic/full-system ready. Source ZIP SHA256 và byte equivalence được ghi tại mục15/task record. SQL được chạy bởi Flyway, không psql/raw SQL thay thế.

Database setup tái lập trên development instance được owner cho phép: xác minh target/version và tên chưa tồn tại; tạo LOGIN roles `ai_chatbot_app`/`ai_chatbot_test_app` với NOSUPERUSER/NOCREATEDB/NOCREATEROLE/NOREPLICATION/NOBYPASSRLS/NOINHERIT và không membership; cấp hai secret ngẫu nhiên khác nhau qua local secure input; tạo hai DB tương ứng, owner là provisioning role `postgres`. Không chạy provisioning role trong app.

Trên từng DB mới: revoke PUBLIC CONNECT/CREATE/TEMPORARY; grant CONNECT chỉ runtime role tương ứng; public schema revoke PUBLIC CREATE, grant USAGE cho role đó. Runtime role không có DB CREATE/TEMP hoặc schema CREATE. BE-08 bổ sung scoped migration grants và SELECT trên10 business tables như mục15. Xác minh role flags, ownership và kết nối chéo bị từ chối trước khi chạy app. Không drop/recreate tên có sẵn. Provisioning ở máy hiện tại dùng libpq SCRAM verifier, password không đi vào SQL/CLI, không lưu provisioning secret. Dùng công cụ secure password entry của PostgreSQL khi tái lập thủ công, không ghi password vào SQL file/history.

Local/test files có URL/role đúng mục6 và secret riêng vừa cấp. Cần export explicit như mục8/10. `postgresql.conf`/HBA/service hiện có không thay đổi: server đang listen `*`, host HBA chỉ127.0.0.1/::1 với scram-sha-256. Chỉ kiểm loopback; chưa kiểm TLS/remote firewall. Quyền PUBLIC trên database khác của server không bị sửa; không tuyên bố server-wide isolation.

## 12. Temporary Foundation Configuration

BE-07 gỡ DataSourceAutoConfiguration và FlywayAutoConfiguration exclusions trong local/test; giữ HibernateJpaAutoConfiguration exclusion, đồng thời `spring.data.jpa.repositories.enabled:false` để không tạo shared EntityManager khi ORM chưa hoạt động. Flyway được tắt bằng property, không dựa vào thiếu dependency. Guards DDLnone/initnever ở base configuration. Foundation-only exclusions chuyển sang test resource riêng, không package trong JAR.

BE-09 đã bỏ ORM exclusion/repository disabled ở local/test, bật validate và OSIVfalse. Foundation test profile giữ DB/JPA/Flyway exclusions; explicit migration profile thêm ORM/repository isolation,DDLnone để migrate không cần schema tồn tại trước. Database/schema/object ownership không đổi. Development vẫn SELECT-only, test có exact authorized DML ở mục16. Các DML khác tiếp tục PENDING, không Hibernate create/update.

## 13. Known Limitations

Java21 runtime và Linux/macOS builds chưa chạy; dependency vulnerability scan chưa chạy. Boot3.5.x OSS lifecycle đã hết theo approval/release note; review upgrade khi phát triển dài hạn. Authentication/authorization/Guest/Staff/business REST/ML/STOMP chưa được triển khai, Pending G1 giữ nguyên. Không expose foundation public như ứng dụng đã có security/business readiness.

BE-07 smoke/psql/integration chạy ngoài sandbox trên authorized native instance; sandbox không phản ánh đầy đủ host service/network. Hai negative JAR startups cũng đã chạy: wrong password28P01 trong7.310s; unavailable endpoint08001 trong7.064s; exit1 trước HTTP startup. Không dừng PostgreSQL service hoặc process người khác. Local secret files không được phân phối qua Git; thành viên khác tự provision development target và credentials.

## 14. Next Task Readiness

BE-09 cung cấp persistence layer đã kiểm PostgreSQL thật. BE-10 có thể review seed/import riêng sau khi có catalog/FAQ và quyền DML môi trường phù hợp được duyệt; BE-11 còn full integrity/concurrency/upgrade tests. Business DTO/ACL/idempotency/sequence/claim/ML/WS chưa triển khai. Không bắt đầu BE-10/11 ở task này hoặc suy diễn G1 Pending đã được duyệt.

Evidence/history BE-06 giữ nguyên tại [BE-06 foundation decisions](../docs/backend/BE-06-foundation-decisions.md). Chi tiết BE-07,100 validation scenarios/88 acceptance criteria, permissions và self-review tại [BE-07 database connection decisions](../docs/backend/BE-07-database-connection-decisions.md). Trạng thái implementation là ready for review, không tự ACCEPTED thay owner.

## 15. BE-08 Flyway Migration Runbook

Source canonical: `../AI_Chatbot_PostgreSQL_Package.zip::V1__init_ai_chatbot.sql`,11727 bytes, SHA256 `f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`. File tại `src/main/resources/db/migration/V1__init_ai_chatbot.sql` giữ nguyên bytes UTF-8/LF, không copy optional seed. Source thực tế có37 CHECK, thay cho reference36 trong prompt; Owner đã phê duyệt dùng actual SQL. Không sửa V1 đã áp dụng; schema change tương lai cần migration mới được review.

Explicit migration mode dùng Spring Boot/Flyway đã có, không thêm Maven Flyway plugin/custom production Java. Normal `local`/`test` giữ Flyway disabled, không cần migrator secret. Chỉ combine `test,migration` hoặc `local,migration` khi chủ động migrate; process không mở HTTP và kết thúc sau startup/connection verification. Flyway URL lấy cùng DB_URL; không fallback admin hoặc separate URL. Safety: public schema/history, validate-on-migrate true, clean-disabled true, baseline-on-migrate false, out-of-order false, create-schemas false. Hibernate/repositories vẫn deferred và SQL init never.

Provision trước bằng administrator trên đúng authorized dev/test instance: `ai_chatbot_migrator` chỉ CONNECT dev, `ai_chatbot_test_migrator` chỉ CONNECT test; mỗi role LOGIN/NOSUPERUSER/NOCREATEDB/NOCREATEROLE/NOREPLICATION/NOBYPASSRLS/NOINHERIT,0 memberships, USAGE/CREATE public. Giữ DB owner postgres/schema owner pg_database_owner. Migrator sở hữu/quản lý V1 objects và history do nó tạo. Baseline BE-08 runtime grants là USAGE/SELECT10 tables; BE-09 chỉ mở rộng test INSERT/3 column UPDATE ở mục16, không table ownership/DDL/history hoặc broad DML. Không GRANT ALL/ON ALL TABLES hoặc default privileges rộng.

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

Lệnh đã chạy exit0:12 migration tests; `validatesAppliedMigration` gọi Flyway validate; rerun test kiểm migrationsExecuted0, history/catalog identical.6 synthetic constraint fixtures chạy trong test transactions và rollback cả khi statement làm transaction aborted. Full suite mục10 hiện chạy141 tests, không ghi dev, không gọi database clean/reset. Default `clean verify` không cần DB/migration credentials:17 tests. Không gọi verify trên dev như một automated test target.

Expected schema:10 business tables `customer_sessions`, `staff_users`, `conversations`, `messages`, `model_versions`, `intent_predictions`, `products`, `faqs`, `handoff_events`, `training_examples`; thêm technical history.70 business columns;10 PK/9 FK/7 UNIQUE/37 CHECK;10 explicit +17 PK/UNIQUE supporting indexes;0 sequences. Cả dev/test business rows0. Manifest là test resource trích từ source SQL, gắn source SHA; catalog comparisons kiểm type/length/precision/nullability/default/keys/delete action và expression/predicate semantics, không chỉ counts.

Troubleshooting: wrong migration credentials → sửa external credential, không dùng admin fallback; permission denied → kiểm authorized CONNECT/schema grants, không cấp superuser/runtime DDL; nonempty target thiếu history → dừng đánh giá drift, không baseline-on-migrate/reset; checksum/missing/duplicate migration → xác định canonical/applied source, không sửa V1/history hoặc repair. Flyway validate không thay thế actual catalog verification. Không dùng Flyway clean, seed, schema.sql/data.sql hoặc Hibernate create/update để chữa migration lỗi. Failure injection làm hỏng SQL/checksum/nonempty target chưa chạy trên hai DB này; không tuyên bố PASS.

Runtime/demo trước tiên kiểm successful V1 history bằng process riêng; normal health vẫn HTTP-only. BE-09 normal startup validate mappings, không FLYWAY variables. PostgreSQL session timezone vẫn Asia/Bangkok; test SET LOCAL America/New_York giữ đúng Instant, không đổi global timezone. UTC test-only payload serialization đã pass; future business DTO serialization chưa triển khai. Không import seed trong task mapping.

## 16. BE-09 Persistence Conventions and Tests

10 entities có UUID identifier do Hibernate GenerationType.UUID tạo trước INSERT; null ID được Spring Data coi là new/persist, không assigned-ID merge workaround. DB gen_random_uuid() defaults giữ nguyên nhưng không được dùng cho những Hibernate INSERT đã cung cấp id. Không BaseEntity/inheritance/Lombok/custom equality. Default Object.toString không chứa fields;3 hash properties có JsonIgnore. Không trả Entity qua API.

| Feature | Entity / Repository | Basic queries |
| --- | --- | --- |
| session |CustomerSession /CustomerSessionRepository |public token hash |
| staff |StaffUser /StaffUserRepository |email ignore case |
| conversation |Conversation /ConversationRepository |customer session,createdAt/id order |
| message |Message /MessageRepository |conversation+client ID;after sequence,sequence ASC |
| model |ModelVersion /ModelVersionRepository |version;Optional active model |
| prediction |IntentPrediction /IntentPredictionRepository |message ID |
| product |Product /ProductRepository |SKU;SKU+active |
| faq |Faq /FaqRepository |intent+subtopic+active |
| handoff |HandoffEvent /HandoffEventRepository |conversation,createdAt/id order |
| training |TrainingExample /TrainingExampleRepository |dataset version+split,id order |

Tổng13 derived methods có matching/not-found/scoping/ordering tests; không fuzzy matching/authorization/business workflows. FK dùng scalar UUID fields, một writable mapping mỗi column; composite reply FK vẫn do PostgreSQL enforce. Không association graph/cascade/orphan removal, fetch policy N/A; future service phải query/authorize trong transaction phù hợp. JpaRepository có delete methods không đồng nghĩa DB role được cấp DELETE.

Instant cho TIMESTAMPTZ. @PrePersist điền createdAt/updatedAt còn thiếu bằng application clock ở microsecond precision; caller có thể truyền explicit values. expiresAt bắt buộc caller truyền, không TTL mới. updatedAt chỉ thay khi caller set; DEFAULT không là update trigger. BigDecimal precision12,2/6,5; price/stock NULL giữ UNKNOWN, không đổi0. JsonNode +JdbcTypeCode(JSON),new empty object defaults; JSONB root object,semantic content không key order. TEXT không Lob/OID; payload hash JdbcTypeCode(CHAR) length64.6 domain enums dùng STRING;DatasetSplit/TrainingSourceType dùng2 converters bảo toàn lowercase. Không thêm native enum/schema/version columns.

Owner đã duyệt đúng grants trên test: INSERT10 business tables; UPDATE riêng products(price,attributes_json,updated_at). Product DynamicUpdate bảo đảm selected writes chỉ chứa dirty columns này. Không table-wide UPDATE/DELETE/TRUNCATE/DDL/history access; development ai_chatbot_app vẫn SELECT-only. Grants thực hiện bởi owner trong process riêng, credentials không đổi. Các quyền ghi khác cần phê duyệt theo task sử dụng; không mở rộng để CRUD tùy ý.

JpaRepositoryIT dùng ai_chatbot_test_app và actual Spring DataSource/JPA transactions, guard database/user trước mỗi write. Suite yêu cầu isolated empty fixture target; nếu đã có dữ liệu thì dừng, không reset. Mỗi test save→flush→clear→findById/read-back và so đủ mapped fields; Spring rollback sau test,AfterTransaction kiểm counts trở về baseline. Negative SQL errors23502/23503/23505/23514 được phân loại bằng actual PostgreSQL cause; converter invalid label là Java IllegalArgumentException riêng. Không DELETE để cleanup.

Để chạy riêng54 JPA cases không cần migration credentials, từ backend/ nạp3 vars .env.test như mục10, gỡ FLYWAY_USER/FLYWAY_PASSWORD và SPRING_PROFILES_ACTIVE ở process rồi:

```powershell
.\mvnw.cmd -B -ntp -Ppostgres-it '-Dit.test=JpaRepositoryIT' verify
```

Lệnh đã chạy exit0,54/54 JPA cases pass. Full suite mục10 cần thêm migration vars chỉ để existing Flyway regression API dùng identity riêng; Repository datasource vẫn test runtime role. 190 scenarios và145 acceptance criteria không phải automated test count. Chi tiết70-column matrix,decisions/evidence/limitations tại [BE-09 entity/repository report](../docs/backend/BE-09-entity-repository-decisions.md). Chưa chạy Java21 direct runtime, validation-failure injection bằng ALTER schema, Linux/macOS/CI hoặc full BE-11 suite.

## 17. BE-10 — Catalog và FAQ demo

Dataset [electronics-retail-v2.1.0.sql](scripts/seed/electronics-retail-v2.1.0.sql) chuyển từ nguồn v2.1.0 của Dương. Có 28 sản phẩm active, 28 tồn kho NULL và 36 FAQ active thuộc taxonomy FAQ hiện hành. Giá là snapshot tại nguồn, kèm nhà bán, khu vực và ngày kiểm tra trong attributes_json.source. Chi tiết mapping và lựa chọn FAQ nằm trong [BE-10 report](../docs/backend/BE-10-demo-seed-decisions.md).

Hai lệnh dùng chung [apply-demo-seed.sql](scripts/seed/apply-demo-seed.sql). Core xác minh địa chỉ loopback, database, session role, schema và quyền SELECT/INSERT trên public.products và public.faqs trước DML. Seed chạy theo lệnh riêng ngoài vòng đời Flyway và application startup.

- Product xác định theo SKU. FAQ dùng UUID cố định theo cặp intent/subtopic nguồn. Các giá trị, ID và timestamps của hàng trùng khớp được giữ nguyên.
- Dòng mới được INSERT. Payload khác, trùng pair với UUID khác hoặc pair mơ hồ làm toàn batch rollback. Dùng một người thao tác và tránh ghi Admin đồng thời.

### Xác minh trên test database

Từ backend/, dùng PostgreSQL 17 psql và nhập mật khẩu test role ở prompt hoặc dùng credential loader local đã có. Schema cần áp dụng Flyway V1. Entry script chạy first run và rerun trong một transaction rồi ROLLBACK.

```powershell
psql -X -h 127.0.0.1 -p 5432 -U ai_chatbot_test_app -d ai_chatbot_test -A -t -v be10_official=1 -f scripts/seed/verify-demo-seed.sql
```

Kỳ vọng trên test trống là first run insert 28 products và 36 FAQs. Rerun insert 0 và skip 28 products, 36 FAQs. Dòng BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED xác nhận rollback. Để thay bằng [fixture kỹ thuật](src/test/resources/database/be10-demo-fixture.json), truyền BE10_SEED_DATASET_BASE64 như integration test và bỏ tham số be10_official.

Để chạy riêng 54 seed integration tests, nạp credentials test hiện có như mục 10.

```powershell
.\mvnw.cmd -B -ntp -Ppostgres-it '-Dit.test=DemoSeedIT' verify
```

### Import development

Ngày 28/11/2026, import đầu tiên trên `ai_chatbot_dev` đã commit 28 products và 36 FAQ. Rerun qua kết nối mới skip đủ 64 dòng. Read-back sau mỗi lần commit xác nhận cùng payload, UUID và timestamps. Chủ sở hữu hai bảng đã thu hồi hai quyền `INSERT` tạm và xác minh `ai_chatbot_app` vẫn đọc được toàn bộ dataset với quyền `SELECT`.

Để import lại trên môi trường đã duyệt, xác minh `ai_chatbot_dev`, role `ai_chatbot_app` và quyền `SELECT`/`INSERT` trên đúng `public.products` và `public.faqs` trước khi chạy.

```powershell
psql -X -h 127.0.0.1 -p 5432 -U ai_chatbot_app -d ai_chatbot_dev -A -t -f scripts/seed/seed-demo.sql
```

Mỗi lần chạy xác minh toàn bộ payload trước COMMIT. Kiểm tra exit code và marker BE10_DEMO_SEED_COMMITTED, sau đó đọc lại dữ liệu bằng kết nối mới. Chạy lại cùng lệnh để kiểm chứng exact-match skip giữa hai transaction đã commit. Thu hồi quyền `INSERT` tạm bằng role sở hữu hai bảng và kiểm tra role runtime đã về quyền đọc. Nếu gặp conflict hoặc mất kết nối, kiểm tra committed state trước khi chạy lại. Môi trường demo sạch cần database riêng do owner chuẩn bị.

## 18. BE-12 — Guest Token Service

`GuestTokenService` hoạt động trong `local` và `test` khi dùng JPA. `issue()` chuẩn bị 32 byte ngẫu nhiên bằng `SecureRandom`, mã hóa Base64URL không padding và tính SHA-256 hex thường trên chính chuỗi token. Kết quả cung cấp digest, `createdAt` và `expiresAt` để BE-13 lưu trong transaction tạo phiên. Raw token chỉ có trong kết quả phát hành nội bộ, được ẩn khi serialize JSON hoặc in `toString()`.

`validate(rawToken)` nhận credential đã tách khỏi transport. Nó kiểm tra hình thức canonical, tìm `CustomerSession` bằng digest và trả session ID nếu `now < expiresAt`. Token thiếu, sai hoặc hết hạn cho kết quả rỗng. Lỗi truy vấn trả exception chung. BE-14 xác nhận `Authorization: Guest <opaque-token>` cho Guest REST demo.

Profile demo `local` nạp `chatbot.guest.ttl=PT2H` từ [application-local.yml](src/main/resources/application-local.yml). Token hết hạn đúng hai giờ sau thời điểm phát hành đã lưu. Cấu hình dùng ISO-8601 dương với precision microsecond để khớp PostgreSQL. Biến môi trường `CHATBOT_GUEST_TTL` có thể ghi đè qua cấu hình Spring Boot. Khi profile chưa cấu hình TTL, validation vẫn dùng expiry của session đã lưu, còn `issue()` báo thiếu cấu hình. `PT5M` chỉ dùng trong fixture tích hợp PostgreSQL.

## 19. BE-13 — Khởi tạo guest session và conversation

`POST /api/v1/guest-sessions` nhận request anonymous, body rỗng hoặc `{}` với `Content-Type: application/json`. Endpoint áp dụng A-01 của [REST contract](../docs/backend/api-contract.md) và trả `201 Created` với `sessionToken`, `conversationId`, `status`, `createdAt`, `expiresAt`. Response có `Cache-Control: no-store` và `X-Request-ID`. Ví dụ `sessionToken` phải dùng giá trị minh họa đã che khi đưa vào log hoặc ảnh.

Service lấy digest và timestamps từ `GuestTokenService`, ghi session rồi ghi conversation có FK trỏ đến session vừa tạo. Conversation bắt đầu ở `BOT_ACTIVE`, `last_message_seq=0`, assignee `NULL`. Service proxy commit cả hai INSERT trước khi trả về controller. Nếu một INSERT thất bại, transaction rollback và endpoint trả lỗi đã chuẩn hóa. Chính sách rate limit trong BE-03 vẫn chờ quyết định.

### Quyền runtime demo chờ phê duyệt

`ai_chatbot_test_app` có đủ quyền để chạy integration tests. `ai_chatbot_app` trên `ai_chatbot_dev` đang có `SELECT` nhưng thiếu quyền `INSERT` cho hai bảng. Khi được phê duyệt, role sở hữu bảng `ai_chatbot_migrator` có thể chạy đúng hai lệnh sau trên `ai_chatbot_dev`.

```sql
GRANT INSERT (id, public_token_hash, created_at, expires_at)
ON TABLE public.customer_sessions TO ai_chatbot_app;

GRANT INSERT (id, customer_session_id, assigned_staff_id, status, last_message_seq, created_at, updated_at)
ON TABLE public.conversations TO ai_chatbot_app;
```

Các cột trên tương ứng hai câu INSERT của Hibernate. Mỗi dòng truy vấn sau cần trả `can_insert = true` trên `ai_chatbot_dev`.

```sql
SELECT current_database(), required.table_name, required.column_name,
       has_column_privilege('ai_chatbot_app', 'public.' || required.table_name,
                            required.column_name, 'INSERT') AS can_insert
FROM (VALUES
    ('customer_sessions','id'), ('customer_sessions','public_token_hash'),
    ('customer_sessions','created_at'), ('customer_sessions','expires_at'),
    ('conversations','id'), ('conversations','customer_session_id'),
    ('conversations','assigned_staff_id'), ('conversations','status'),
    ('conversations','last_message_seq'), ('conversations','created_at'),
    ('conversations','updated_at')
) AS required(table_name, column_name);
```

## 20. BE-14 — Guest authentication và conversation ownership

`GuestAuthenticationService` dùng cùng lookup và expiry của `GuestTokenService.validate()`. Kết quả mới phân biệt token hết hạn để trả lỗi phù hợp. `GuestPrincipal` mang UUID session đã xác thực và chỉ sống trong request. Interceptor xóa principal khi kết thúc request. `ConversationOwnershipService.findOwned(conversationId, principal)` truy vấn PostgreSQL bằng cả conversation ID và session ID.

MVC guard áp dụng cho handler được map dưới `/api/v1/conversations/{conversationId}` và các path con, trên mọi HTTP method đã map. `/health` và `POST /api/v1/guest-sessions` vẫn public. `GuestConversationIT` dùng handler test-only để kiểm chứng luồng. BE-14 chưa có production handler gửi message hoặc đọc history.

**Contract Guest REST Backend demo đã duyệt** ngày 29/11/2026 theo D02-01 và phần Guest của D02-11. Nhận một `Authorization: Guest <opaque-token>`, scheme không phân biệt hoa thường. Token thiếu hoặc sai trả `401 UNAUTHENTICATED`, token hết hạn trả `401 SESSION_EXPIRED`. Cả hai có `WWW-Authenticate: Guest`. Sai owner và conversation không tồn tại trả cùng `404 NOT_FOUND`. UUID sai trả `400 VALIDATION_ERROR` sau xác thực. Lookup DB không khả dụng trả `503 SERVICE_UNAVAILABLE`. Lỗi dùng `{code, message, requestId, details}` với `X-Request-ID` và `Cache-Control: no-store`. Staff authentication và CLOSED history thuộc quyết định riêng.

### Tích hợp BE-15 và BE-17

Handler nhận principal qua `@RequestAttribute(GuestPrincipal.REQUEST_ATTRIBUTE)` và dùng path variable `conversationId`. BE-15 phải gọi scoped lookup bằng principal và conversation ID trong cùng transaction với mutation. BE-17 cần scope truy vấn history theo conversation đã được kiểm quyền. Cả hai task kiểm thử lại guard trên endpoint thực tế. Rule theo state và nhánh Staff dùng chung history cần được xử lý theo contract của task tương ứng.

### Ma trận kiểm thử BE-14

| Cases | Kiểm chứng | Suite |
| --- | --- | --- |
| TC-01, TC-05 | Token hợp lệ lập đúng principal, gồm scheme viết hoa và trộn hoa thường. Token hợp lệ về format nhưng chưa lưu bị từ chối. | `GuestConversationIT` |
| TC-02–04, TC-08–09 | Từ chối header thiếu/rỗng/sai scheme/sai format/trùng. Query, cookie, body và custom header không xác thực được. | `GuestConversationInterceptorTest`, `GuestConversationIT` |
| TC-06–07 | Token hết hạn hoặc đúng ranh giới `now == expiresAt` trả `401 SESSION_EXPIRED`, dùng Clock cố định. | `GuestConversationIT` |
| TC-10 | Lỗi lookup token hoặc conversation được mô phỏng. Trả `503` đã che nội dung và không cấp principal. | `GuestConversationInterceptorTest` |
| TC-11–17, TC-25 | Hai owner truy cập đúng conversation trên PostgreSQL. GET, POST và PATCH chéo bị chặn. Sai owner trả cùng lỗi với UUID không tồn tại. | `GuestConversationIT` |
| TC-18–20 | Client không thể đổi owner qua header/query/body. UUID sai trả 400. Request thiếu xác thực bị chặn trước handler. | `GuestConversationIT` |
| TC-21–24 | Issuance anonymous, health, lifecycle principal giữa hai request, không trả token/digest/owner trong lỗi. CORS preflight không gọi handler. | `GuestConversationIT`, `GuestConversationInterceptorTest` |

## 21. BE-15 — CUSTOMER message và cấp sequence

`POST /api/v1/conversations/{conversationId}/messages` dùng BE-14 và chỉ nhận `clientMessageId` và `content`. Service khóa conversation theo session ID bằng `FOR NO KEY UPDATE`. Với key mới, service kiểm tra state, cập nhật `last_message_seq` và lưu CUSTOMER message trong cùng transaction. ACK `201` được tạo sau commit. `BOT_ACTIVE`, `WAITING_AGENT` và `AGENT_ACTIVE` cho phép key mới. Key mới trên `CLOSED` trả `409 CONVERSATION_CLOSED`.

ACK dùng `sequenceNo` dạng chuỗi thập phân. Body UTF-8 có tối đa 4.000 Unicode scalar values trong `content`. BE-15 loại content trống, chỉ gồm Unicode White_Space, chứa NUL hoặc surrogate đơn lẻ. Nội dung hợp lệ giữ nguyên sau JSON decode. Hash SHA-256 hex thường nhận JSON gọn UTF-8 chỉ có field `content`.

Quyền runtime BE-15 cũng đủ cho BE-16. [Transaction, quyền runtime và kiểm chứng BE-15](../docs/backend/BE-15-message-decisions.md)

## 22. BE-16 — Idempotency và retry

Sau khi khóa row theo owner, service tra `(conversationId, clientMessageId)` với isolation `READ COMMITTED`. Retry cùng decoded content cho message CUSTOMER trả `200` và toàn bộ ACK gốc. Payload hoặc sender khác trả `409 IDEMPOTENCY_CONFLICT`. Cả hai nhánh giữ nguyên message, counter và state. Backend Owner duyệt áp dụng thứ tự này cả khi conversation `CLOSED`. Auth vẫn đi trước mọi tra cứu.

Chỉ message mới đã commit mới đủ điều kiện cho xử lý downstream trong các task sau. Retry theo key hoạt động dựa trên PostgreSQL qua các lần khởi động. [Quyết định và kiểm chứng BE-16](../docs/backend/BE-16-idempotency-decisions.md)

## 23. BE-17 — Message history và cursor

Gửi `GET /api/v1/conversations/{conversationId}/messages?afterSeq=0&pageSize=5` cùng `Authorization: Guest <opaque-token>`. Guest owner có token còn hiệu lực đọc được cả conversation `CLOSED`. Mỗi lần đọc xác minh quyền sở hữu và trả `Cache-Control: no-store`. Staff/Admin cần tích hợp authentication và ACL trong các task sau.

- `afterSeq` là chuỗi thập phân chuẩn từ `0` đến `9223372036854775807`, mặc định `0`. Chỉ lấy tin có sequence lớn hơn cursor theo thứ tự tăng dần.
- `pageSize` mặc định 50, hợp lệ 1–100. Backend đọc thêm tối đa một row để tính `hasMore`. Tham số sai, trùng hoặc thừa trả `400`.
- Lưu `nextSeq` sau khi xử lý trang để tiếp tục phân trang hoặc recovery. Trang rỗng trả `messages: []`, giữ cursor đầu vào và `hasMore: false`. Tin commit sau truy vấn có thể xuất hiện ở request tiếp theo.

Với 12 tin nhắn và `pageSize=5`, ba trang trả sequence `1..5`, `6..10`, `11..12` và cursor lần lượt `"5"`, `"10"`, `"12"`. [Contract và kiểm chứng G3 Guest REST](../docs/backend/BE-17-history-decisions.md)

## 24. BE-18 — ML HTTP client nội bộ

Client gọi `POST /v1/analyze` theo draft PhoBERT của BE-CR-01 và chỉ gửi field `text`. Bean được tạo khi startup và chỉ kết nối khi caller gọi `analyze`. Guest REST tiếp tục sử dụng các luồng BE-12–BE-17.

| Property | Environment | Mặc định |
| --- | --- | --- |
| `chatbot.ml.base-url` | `ML_SERVICE_BASE_URL` | Bỏ trống. Khởi động bình thường, gọi client trả `INVALID_CONFIGURATION`. |
| `chatbot.ml.connect-timeout` | `ML_CONNECT_TIMEOUT` | `200ms` |
| `chatbot.ml.read-timeout` | `ML_READ_TIMEOUT` | `1200ms` cho cả thời gian đợi headers và đọc body |

Cấu hình origin HTTP/HTTPS nội bộ đã được duyệt trong môi trường tương ứng, ví dụ loopback trong mock test. Origin chỉ gồm scheme, host và port tùy chọn. Giá trị đã cấu hình sai làm startup fail fast. Hai timeout là mặc định kỹ thuật cho demo. Client thực hiện một lượt gọi ở tầng ứng dụng, giới hạn response 64 KiB và phân loại lỗi riêng với prediction hợp lệ `FALLBACK`.

Từ thư mục Backend, chạy `.\mvnw.cmd -o -B -ntp "-Dtest=MlHttpClientTest,MlClientConfigurationTest" verify` để kiểm HTTP mock loopback và configuration. Backend Owner duyệt nghiệm thu client bằng mock. Wire signoff và endpoint live vẫn chờ ML Owner. [Contract, lỗi và evidence BE-18](../docs/backend/BE-18-ml-client-decisions.md)

## 25. BE-19 — Prediction persistence và model registry

`PredictionPersistenceService.persist(messageId, analysis, decision)` là service nội bộ cho CUSTOMER message đã commit. Caller truyền decision tường minh. Registry lookup dùng đúng version ML khai báo, gồm version đã đăng ký nhưng inactive. Version chưa đăng ký trả lỗi và cần xử lý qua quy trình bàn giao registry riêng.

Confidence phải biểu diễn chính xác dưới `NUMERIC(6,5)`. Retry trùng message, model, intent, score và decision trả prediction đã lưu. Retry khác dữ liệu trả conflict. NER giữ transient. Service cần V2 để lưu 11 nhãn PhoBERT. Dev và shared test hiện ở V1, nên kiểm chứng ghi prediction chạy trên disposable V1→V2. [Schema, quyền và kết quả BE-19](../docs/backend/BE-19-prediction-decisions.md)

## 26. BE-20 — Xử lý AI sau commit

Tin CUSTOMER mới gửi trong `BOT_ACTIVE` chỉ được đưa vào executor sau khi PostgreSQL commit. REST trả ACK độc lập với ML. Worker kiểm tra state trước inference và trước khi lưu prediction qua BE-19. Retry theo từng stage, tối đa hai lần gọi mỗi stage, backoff 100 ms và ngân sách 10 giây để bắt đầu stage hoặc retry. Khi queue đầy hoặc ứng dụng shutdown, xử lý AI có thể kết thúc mà tin CUSTOMER đã commit vẫn đọc được.

`AI_PROCESSING_ENABLED` mặc định `false`. Chỉ bật trên môi trường có một `AiDecisionProvider` thật, ML được xác nhận, registry đúng version, schema V2 và quyền runtime cần thiết. Hàng đợi nằm trong bộ nhớ của một tiến trình và mất khi tiến trình dừng. [Quyết định và kiểm chứng BE-20](../docs/backend/BE-20-async-processing-decisions.md)

## 27. BE-21 — Trích xuất slot và chuẩn hóa entity

`SlotExtractor.extract(customerText, analysis)` trả các ứng viên SKU/tên, danh mục, thuộc tính có kiểu, điều kiện giá VND và issues cho BE-22/BE-24. Với “tai nghe Bluetooth dưới 300k”, kết quả giữ yêu cầu tai nghe chưa có trong catalog, `connection=Bluetooth` và điều kiện `price < 300000.00`. BE-22 cần xử lý tiêu chí chưa hỗ trợ trước khi dùng các bộ lọc còn lại để tra catalog.

Kiểm thử bằng `.\mvnw.cmd -o -B -ntp verify` với Java 21. Slot extraction dùng dữ liệu trong bộ nhớ. [Quyết định, grammar và kiểm chứng BE-21](../docs/backend/BE-21-slot-extraction-decisions.md)

## 28. BE-22 — Tra cứu sản phẩm active

`ProductLookupService.lookup(intent, slots)` dùng output BE-21 để tra catalog active. Bộ lọc hợp lệ kết hợp AND. Kết quả phân biệt exact, candidate, ambiguous, partial và lỗi. “Tai nghe Bluetooth dưới 300k” giữ yêu cầu tai nghe và trả `UNSUPPORTED_CRITERIA`, kể cả khi có chuột Bluetooth dưới cùng giá trần.

Giá và tồn kho NULL giữ unknown. Kết quả tối đa 20 mỗi tập, có cờ truncation. PostgreSQL integration dùng V1 và các role disposable riêng. [Policy, quyền và kiểm chứng BE-22](../docs/backend/BE-22-product-lookup-decisions.md)

## 29. BE-23 — FAQ matching theo intent và subtopic

`FaqMatchingService.match(customerText, intent)` dùng mapping PhoBERT được duyệt cho shipping và return. Khi chỉ có một subtopic rõ, service tra đúng hàng active và trả template tĩnh nguyên văn. Nhiều topic, yêu cầu cá nhân và dữ liệu thiếu có outcome riêng để BE-24 xử lý.

Phí giao, chọn khung giờ và thời lượng giao dùng ba khóa riêng. Seed canonical hiện thiếu FAQ active `SHIPPING_TIME`, nên câu hỏi thời lượng trả `FAQ_NOT_AVAILABLE`. Ca lookup thời lượng thành công trong PostgreSQL dùng fixture tổng hợp. [Policy, coverage và kiểm chứng BE-23](../docs/backend/BE-23-faq-matching-decisions.md)

## 30. BE-24 — Decision Engine

Decision Engine áp safety override trước score và chỉ cho `AUTO_REPLY` khi intent, thông tin khách yêu cầu và evidence phù hợp. Ngưỡng demo `AI_CONFIDENCE_THRESHOLD` mặc định `0.80`, hợp lệ trong `(0,1]`, dùng BigDecimal. Đây là giá trị vận hành demo đã duyệt. BE-20 nhận `DecisionResult` gồm reasonCode và evidence, giữ nguyên qua retry và chỉ truyền decision enum sang BE-19.

`AI_PROCESSING_ENABLED` vẫn mặc định `false`. [Policy, decision table và kiểm chứng BE-24](../docs/backend/BE-24-decision-engine-decisions.md)

## 31. BE-25 — Lưu BOT reply an toàn

Sau khi prediction commit, worker render `AUTO_REPLY` từ evidence hiện có. BOT chỉ được lưu khi hội thoại vẫn `BOT_ACTIVE` dưới cùng row lock dùng cho CUSTOMER. BOT tham chiếu tin CUSTOMER cùng hội thoại, dùng chung `last_message_seq` và phát `BotMessageCommitted` nội bộ sau commit. `CLARIFY` và `HANDOFF` được ghi nhận riêng để BE-26 xử lý.

BOT ghi một lần cho mỗi lần xử lý và giữ nguyên prediction nếu giao dịch ghi BOT thất bại. Replays trùng nội dung không tạo row hoặc event mới. Kiểm thử PostgreSQL cần database disposable riêng với V1/V2 và ba role giới hạn. Chi tiết policy, quyền và minh chứng nằm trong tài liệu BE-25. [Quyết định và kiểm chứng BE-25](../docs/backend/BE-25-bot-reply-decisions.md)

## 32. BE-26 — ML failure và fallback

Yêu cầu gặp nhân viên nhận diện rõ ràng được xử lý trước ML. Lỗi ML terminal hoặc prediction terminal có thể yêu cầu handoff một lần khi còn budget. CLARIFY dùng mẫu đã duyệt và giao dịch BOT của BE-25. Valid FALLBACK và low confidence giữ prediction thật với decision CLARIFY.

Handoff chỉ chuyển `BOT_ACTIVE → WAITING_AGENT` và ghi audit `REQUESTED` trong một giao dịch. Logic dùng chung khóa hội thoại với CUSTOMER và BOT. Fault injection kiểm history qua REST, status và audit qua các kết nối PostgreSQL độc lập. `AI_PROCESSING_ENABLED` tiếp tục mặc định `false`. [Quyết định và kiểm chứng BE-26](../docs/backend/BE-26-ml-fallback-decisions.md) · [Ma trận G4](../docs/backend/G4-verification-summary.md)

## 33. BE-27 — Staff login và RBAC

`POST /api/v1/auth/login` nhận email và password của tài khoản Staff/Admin đã được cấp. Password được xác minh bằng Argon2id. Response trả Bearer opaque hạn 2 giờ. Gửi `Authorization: Bearer <token>` trên Staff hoặc Admin REST. `POST /api/v1/auth/logout` thu hồi token hiện tại. Guest tiếp tục dùng `Authorization: Guest <token>`.

Chain Staff/Admin đọc lại active/role từ PostgreSQL ở mỗi request. Truy cập hội thoại cần assignment và `AGENT_ACTIVE`. Login giới hạn theo IP và account trong cửa sổ 5 phút, tối đa 4 xác minh Argon2 đồng thời. Phiên và throttle lưu trong một process. Cần quy trình cấp tài khoản riêng và HTTPS trước khi cung cấp dịch vụ công khai. [Hợp đồng, cấu hình và kiểm chứng BE-27](../docs/backend/BE-27-staff-auth-decisions.md)

## 34. BE-28 — Guest yêu cầu nhân viên

`POST /api/v1/conversations/{conversationId}/handoff` dùng `Authorization: Guest <token>` của owner. Request có thể bỏ body hoặc gửi `{}` với `Content-Type: application/json`. Giới hạn body là 1.024 byte thực nhận. Guest đang ở `BOT_ACTIVE` nhận HTTP 202 với `{"status":"WAITING_AGENT"}` sau khi chuyển trạng thái và ghi audit cùng commit. Guest đang ở `WAITING_AGENT` nhận lại cùng response mà không thêm audit hoặc đổi timestamp. `AGENT_ACTIVE` và `CLOSED` trả hai mã lỗi 409 riêng.

Frontend có thể cập nhật trạng thái từ response khi Guest bấm yêu cầu nhân viên. Sau reconnect hoặc khi AI tự chuyển trạng thái, B-04 không cung cấp state hiện tại. B-03 và thông báo realtime cần triển khai riêng. `AI_PROCESSING_ENABLED` vẫn mặc định `false`. [Quyết định và kiểm chứng BE-28](../docs/backend/BE-28-handoff-decisions.md)

## 35. BE-29 — Hàng chờ nhân viên

`GET /api/v1/staff/queue` nhận Staff Bearer của tài khoản active có role STAFF hoặc ADMIN. Response chỉ trả `conversationId`, `status` và `createdAt` UTC cho hội thoại `WAITING_AGENT` chưa gán. Quyền xem hàng chờ không cấp quyền đọc nội dung hội thoại.

`page` mặc định 0, tối đa 999. `pageSize` mặc định 50, hợp lệ 1–100. Hàng chờ xếp theo thời điểm tạo hội thoại rồi UUID tăng dần. Trang 999 trả `hasMore: false`. Khi dữ liệu thay đổi giữa hai lần đọc, offset có thể lặp hoặc bỏ qua item. Frontend có thể refresh từ trang 0. [Quyết định và kiểm chứng BE-29](../docs/backend/BE-29-staff-queue-decisions.md)

## 36. BE-30 — Nhân viên nhận hội thoại

`POST /api/v1/staff/conversations/{conversationId}/claim` chỉ cho STAFF active dùng Staff Bearer. Gửi request không body hoặc `{}` với JSON, tối đa 1.024 byte thực nhận. Backend gán hội thoại `WAITING_AGENT` chưa có người nhận cho chính caller, chuyển `AGENT_ACTIVE` và ghi một audit `CLAIMED` trước khi trả 200. Claim lặp trả `409 CLAIM_CONFLICT`. ADMIN tiếp tục xem queue theo BE-29.

Frontend refresh queue khi nhận 200 hoặc 409. Một yêu cầu đã commit làm item rời queue. Mã 503 có thể biểu thị commit chưa rõ kết quả. Transaction claim giữ nguyên message counter và history. [Quyết định và kiểm chứng BE-30](../docs/backend/BE-30-staff-claim-decisions.md)

## 37. BE-31 — Staff Reply

`POST /api/v1/staff/conversations/{conversationId}/messages` nhận `clientMessageId` và `content` từ STAFF active đang được gán ở `AGENT_ACTIVE`. Tin mới trả 201 sau commit, replay hợp lệ trả lại ACK với 200. Counter dùng chung với CUSTOMER và BOT. Sender Staff lấy từ Bearer principal. Nội dung hợp lệ được giữ nguyên, tối đa 4.000 Unicode scalar values và body 65.536 byte thực nhận.

Guest owner đọc được tin STAFF đã commit qua B-02. UI Staff có thể hiển thị ACK, còn đọc lại lịch sử sau refresh cần API Staff History được phê duyệt riêng. [Quyết định và kiểm chứng BE-31](../docs/backend/BE-31-staff-reply-decisions.md)

## 38. BE-32 — Product Catalog API

`GET /api/v1/products` là endpoint public chỉ đọc sản phẩm active. Nhận `q` (chuỗi con literal trong tên/SKU), `category`, `minPrice`, `maxPrice`, `page` và `pageSize`. Cận giá VND inclusive. `page` mặc định `0`, hợp lệ `0–999`. `pageSize` mặc định `50`, hợp lệ `1–100`. Kết quả xếp theo `created_at ASC, id ASC`. Tải trang tiếp theo khi `hasMore` là `true`.

Danh mục demo gồm `dien_thoai`, `laptop`, `may_tinh_de_ban`, `may_tinh_bang`, `man_hinh`, `phu_kien`. Giá và tồn kho chưa biết trả `null`. Route chỉ công khai `id`, `sku`, `name`, `category`, `price`, `stockQty`, `attributes` với bốn key đã duyệt. Rate limit riêng của E-01 được hoãn đến BE-41. [Contract E-01](../docs/backend/api-contract.md#e-01--tra-cứu-catalog-sản-phẩm-active) · [Quyết định và kiểm chứng BE-32](../docs/backend/BE-32-product-catalog-decisions.md)

## 39. BE-33 — Admin Product Management

ADMIN active dùng Staff Bearer để gọi `GET /api/v1/admin/products`, `POST /api/v1/admin/products` và `PATCH /api/v1/admin/products/{productId}`. Danh sách Admin mặc định gồm cả sản phẩm active và inactive. UI có thể lấy lại ID từ danh sách để sửa hoặc kích hoạt lại. SKU chuẩn hóa chữ hoa khi tạo và bất biến sau đó. POST và PATCH chỉ trả thành công sau commit.

PATCH giữ các field bỏ qua. `isActive: false` ẩn sản phẩm khỏi catalog public và các lượt lookup Bot sau commit. `isActive: true` kích hoạt lại. Gửi `attributes` để thay nhóm bốn key được quản lý, với `{}` để xóa nhóm đó. PostgreSQL giữ provenance và các thuộc tính ngoài nhóm này. Giới hạn body JSON là 8.192 byte thực nhận. [Contract F-01–F-03](../docs/backend/api-contract.md#f-01--danh-sách-quản-trị-product) · [Quyết định và kiểm chứng BE-33](../docs/backend/BE-33-admin-product-decisions.md)

## 40. BE-34 — Admin FAQ Management

ADMIN active dùng Staff Bearer với `GET /api/v1/admin/faqs`, `POST /api/v1/admin/faqs` và `PATCH /api/v1/admin/faqs/{faqId}`. Danh sách mặc định trả cả active và inactive. Lọc bằng `q`, `intentCode`, `subtopic` và `isActive`, sắp xếp theo `updated_at ASC, id ASC`. Chỉnh sửa đồng thời có thể làm hàng đổi trang. Frontend có thể tải lại từ trang 0.

FAQ giữ sáu intent legacy. Một cặp intent/subtopic chỉ có tối đa một bản active. PATCH hỗ trợ vô hiệu hóa hoặc kích hoạt lại và giữ field bị bỏ qua. `answerTemplate` là văn bản literal. Frontend cần hiển thị bằng text để giữ nội dung khỏi bị diễn giải như HTML. FAQ active ngoài routing BE-23 vẫn quản lý được qua Admin. Nội dung `SHIPPING_TIME` vẫn thiếu trong seed canonical. Giới hạn request là 32.768 byte thực nhận, độc lập với giới hạn Unicode scalar của từng field. Rate limit riêng hoãn đến BE-41. [Contract G-01–G-03](../docs/backend/api-contract.md#g-01--danh-sách-quản-trị-faq) · [Quyết định và kiểm chứng BE-34](../docs/backend/BE-34-admin-faq-decisions.md)

## 41. BE-36 — WebSocket/STOMP

Runtime `local` và `test` cung cấp native WebSocket `/ws/chat`, STOMP 1.2 và Simple Broker một instance. Dùng `v12.stomp` khi upgrade. STOMP CONNECT nhận đúng một native header `Authorization`, giá trị `Guest <opaque-token>` hoặc `Bearer <opaque-token>`. Chờ `CONNECTED` trước khi đăng ký. Guest owner và STAFF đúng assignee được phép theo ma trận. ADMIN chỉ đăng ký được queue event. Client gửi tin qua REST. [Ma trận ACL và ví dụ STOMP.js](../docs/backend/realtime-contract.md#profile-backend-demo-đã-duyệt-ở-be-36)

`CHAT_WS_ALLOWED_ORIGINS` nhận danh sách HTTP(S) origins chính xác phân tách bằng dấu phẩy. Mặc định cho phép `http://localhost:8080` và `http://127.0.0.1:8080`. Với Vite qua proxy, đặt rõ `http://localhost:5173`. Public dùng origin HTTPS đã duyệt và WSS. Logic REST và CORS REST dùng cấu hình hiện có.

Kiểm thử từ `backend/` trên Java 21. Chạy `verify` trước để biên dịch test và package. Với Failsafe, dùng đúng `ai_chatbot_be36_it` đã áp V1 và app/fixture role với quyền đã duyệt. Cấp credentials riêng qua environment `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BE36_FIXTURE_USERNAME`, `BE36_FIXTURE_PASSWORD`.

```powershell
.\mvnw.cmd -o -B -ntp verify
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=ChatWebSocketIT failsafe:integration-test failsafe:verify
```

## 42. BE-37 — MESSAGE_CREATED sau commit

Backend phát `MESSAGE_CREATED` cho tin CUSTOMER, BOT và STAFF đã commit vào `/user/queue/conversations/{conversationId}/messages`. Payload có `type`, `conversationId`, `messageId`, `sequenceNo` dạng chuỗi thập phân và `senderType`. REST History cung cấp nội dung. Frontend chịu được event bị mất hoặc trùng và có thể dùng `messageId` để dedup. [Payload và ACL realtime](../docs/backend/realtime-contract.md#message_created-đã-duyệt-ở-be-37)

Sau khi Spring lấy frame ra khỏi bộ đệm, Backend kiểm credential còn hiệu lực và quyền hiện hành của từng socket trước khi ghi ra transport. Rollback, replay và BOT bị suppress giữ nguyên hành vi cũ. Reconnect/backfill và kiểm thử tải thuộc BE-38/39.

Kiểm thử từ `backend/` bằng Java 21. Chuẩn bị database V1-only `ai_chatbot_be37_it` và đúng app/fixture role trước bước Failsafe. Truyền credential riêng qua `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BE37_FIXTURE_USERNAME` và `BE37_FIXTURE_PASSWORD`.

```powershell
.\mvnw.cmd -o -B -ntp verify
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=MessageCreatedIT failsafe:integration-test failsafe:verify
```

## 43. BE-38 — Reconnect và REST backfill

Guest reconnect `/ws/chat`, chờ `CONNECTED`, gửi SUBSCRIBE cho cùng hội thoại và đọc `GET /api/v1/conversations/{conversationId}/messages` từ `afterSeq` đã merge. Phân trang bằng `nextSeq` và `hasMore`. `MESSAGE_CREATED` kích hoạt đọc REST, và client dedup theo `messageId`, sắp xếp bằng `BigInt(sequenceNo)`. Sau reconnect chạy lại tail một lần. Khi tab hiển thị, đề xuất reconcile mỗi 30 giây và khi focus hoặc online trở lại. [Hướng dẫn tích hợp và pseudocode](../docs/backend/realtime-contract.md#reconnect-và-rest-backfill-cho-guest-ở-be-38)

`ReconnectBackfillIT` dùng Backend harness với WebSocket/STOMP và PostgreSQL thật. Chuẩn bị disposable `ai_chatbot_be38_it` V1-only và đúng app/fixture role đã duyệt, sau đó chạy bằng Java 21 từ `backend/`. Cấp credential qua `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BE38_FIXTURE_USERNAME` và `BE38_FIXTURE_PASSWORD`.

```powershell
.\mvnw.cmd -o -B -ntp verify
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=ReconnectBackfillIT failsafe:integration-test failsafe:verify
```

Staff History, Conversation State REST và React E2E cần xác minh riêng. Guest recovery phụ thuộc vào quyền hiện tại và REST hoạt động.

## 44. BE-39 — Kiểm chứng realtime security và tải demo

BE-39 dùng production code hiện có. Bộ kiểm thử đọc cấu hình transport thật, tách lỗi vượt giới hạn STOMP 64 KiB khỏi lỗi chính sách SEND, và đo ba lượt tải local. Mỗi lượt có 10 socket, 5 hội thoại, 5 Guest gửi đồng thời, 50 POST và 100 cặp socket–message kỳ vọng. [Phạm vi, số đo và giới hạn](../docs/backend/BE-39-realtime-verification.md)

Chạy từ `backend/` bằng Java 21. Chuẩn bị `ai_chatbot_be39_it` canonical V1-only với quyền đã duyệt. Cấp `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BE39_FIXTURE_USERNAME` và `BE39_FIXTURE_PASSWORD` qua environment. Đặt `BE39_REALTIME_TEST_TARGET=true` cho lượt tích hợp này. Các suite cũ giữ database riêng khi chạy theo cấu hình gốc.

```powershell
.\mvnw.cmd -o -B -ntp verify
.\mvnw.cmd -o -B -ntp -Ppostgres-it test-compile dependency:tree
$be37 = 'MessageCreatedIT#queuedRecipientIsRecheckedAndControlSocketStillReceives+rechecksAfterSpringBufferDequeuesTheSecondFrame+waitsForCommitAndDropsRollbackOrCheckFailure+invalidServerFramesFailClosedWhileControlFramesPass+botCommitReplaySuppressionAndRollbackUseExistingWritePath+publicationFailurePreservesRestAckAndStoredRow'
$selection = "ChatWebSocketIT,$be37,ReconnectBackfillIT,RealtimeSecurityLoadIT"
.\mvnw.cmd -o -B -ntp -Ppostgres-it "-Dit.test=$selection" failsafe:integration-test failsafe:verify
```

## 45. BE-40 — Validation và xử lý lỗi REST

Frontend dùng `code` để xử lý lỗi và giữ `requestId` để đối chiếu log. Lỗi REST có JSON `{code, message, requestId, details}`, một `X-Request-ID` khớp body và `Cache-Control: no-store`. Guest History trả 400 cho cursor/page size sai, 500 cho lỗi nội bộ bất ngờ. Guest token gọi route Staff trả 401 với Staff Bearer challenge. Staff login bị throttle trả 429 và `Retry-After` tính bằng giây. Giới hạn body 8.192 byte của login/logout dùng `413 PAYLOAD_TOO_LARGE`. Rate limit Guest session chưa triển khai.

Giữ nguyên `clientMessageId` khi retry gửi tin sau lỗi mạng hoặc 5xx và đối chiếu History nếu chưa rõ kết quả commit. Lỗi ML sau khi CUSTOMER đã commit đi qua fallback bất đồng bộ. [Bảng mã lỗi và cách xử lý](../docs/backend/api-contract.md#7-error-contract) · [Báo cáo kiểm chứng BE-40](../docs/backend/BE-40-validation-error-verification.md)

Chạy từ `backend/` bằng Java 21. Bộ kiểm thử mặc định không cần PostgreSQL.

```powershell
.\mvnw.cmd -o -B -ntp verify
```

## 46. BE-41 — Security hardening cho demo local

Backend dùng embedded Tomcat 10.1.62 trên Java 21 và Spring Boot 3.5.16. Tạo Guest session nhận body vắng hoặc object JSON rỗng tối đa 1.024 byte. Gửi CUSTOMER message nhận tối đa 65.536 byte và 4.000 Unicode scalar sau decode. Hai route đếm byte thực nhận, kể cả chunked, và trả `400 VALIDATION_ERROR` khi quá cap. Body có media type sai tiếp tục trả 415.

Staff login giữ throttle của BE-27. Guest session chưa có quota riêng trong demo loopback. Trước khi triển khai public cần duyệt rate-limit policy và xác minh REST HTTPS, WebSocket WSS, Origin allowlist và proxy trust. [Checklist, advisory và bằng chứng BE-41](../docs/backend/BE-41-security-verification.md)

## 47. BE-42 — Kiểm thử nghiệp vụ Backend

Nhóm test BE-42 chạy bằng Java 21. Handoff, claim và BOT persistence dùng service thật với repository mock để kiểm outcome, audit và các ca từ chối. Các ca Decision Engine dùng đầu vào ML tổng hợp để kiểm ưu tiên human handoff, confidence và dữ liệu sản phẩm thiếu. [Ma trận rule, lệnh chạy và bằng chứng](../docs/backend/BE-42-unit-test-verification.md)

## 48. BE-43 — PostgreSQL integration testing

Chạy default verify bằng Java 21. Sau khi Project Owner duyệt tài nguyên disposable cho lượt chạy, dùng harness BE-43 với PostgreSQL 17.9 local và Python 3.11+. Harness chạy Flyway clean/upgrade trên hai database riêng, kiểm payload catalog/FAQ, rồi chạy các selector Failsafe đã duyệt theo thứ tự Admin → Chat → Prediction. Mỗi nhóm có ACL theo cột riêng. Harness thu hồi quyền giữa các nhóm và dọn đúng tài nguyên đã tạo theo OID. [Cách chạy và bản đồ minh chứng](../docs/backend/BE-43-postgres-integration-verification.md)

## 49. BE-44 — Demo tích hợp Backend

Level A đã chạy đủ 10 kịch bản bằng Spring Boot, PostgreSQL 17.9, HTTP/STOMP thật và ML stub local. Dùng `backend/scripts/be44_demo.py` từ repo root sau khi có approval và default verify bằng Java 21. Harness áp canonical V1/V2, kiểm 28 sản phẩm và 36 FAQ, rồi đóng process và dọn đúng database cùng ba role disposable theo OID. React real mode và FastAPI/PhoBERT thật còn chờ bàn giao. [Tái lập demo, checklist tích hợp và minh chứng](../docs/backend/BE-44-e2e-verification.md)
