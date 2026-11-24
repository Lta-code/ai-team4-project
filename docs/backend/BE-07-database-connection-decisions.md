# BE-07 — Secure PostgreSQL Database Connection

## 01. Task Summary

| Field | Value |
| --- | --- |
| Task | BE-07 — Secure PostgreSQL Database Connection |
| Epic / milestone / priority | EPIC02 Spring Boot and PostgreSQL Foundation / G2 / P0 |
| Dependency | BE-06, commit8e8fc269d70cbad671d39c6d11e08fecc5d7b412 |
| Initial state | Foundation only; authorized PostgreSQL provisioning prerequisite cần xác nhận |
| Technical result | IMPLEMENTATION_READY_FOR_REVIEW sau các verification dưới đây |
| Snapshot | 25/11/2026, Asia/Saigon; trước commit/push, Git gates đánh dấu riêng |
| Acceptance authority | Backend Owner; tài liệu này không tự đánh dấu ACCEPTED |

Spring Boot thực sự mượn connection từ Boot-created HikariDataSource, chạy SQL trên PostgreSQL17.9 bằng runtime role riêng. Hai database được provision sau khi owner xác nhận native development target và tên database/role. Không migration, business DDL, entity/repository hoặc task BE-08/09. Commit/push evidence cuối nằm trong final report của lượt thực thi; không thể ghi SHA của chính commit chứa tài liệu vào nội dung commit đó.

## 02. Repository and Dependency Verification

- Repository: `D:/Uet/Third_Year/AI/Project/ai-team4-project`; origin `https://github.com/Lta-code/ai-team4-project.git`.
- Branch: `feature/backend`; initial HEAD/origin branch: `8e8fc269d70cbad671d39c6d11e08fecc5d7b412`. BE-06 là ancestor hợp lệ, module tồn tại.
- Fetch trước thay đổi và trước commit: HEAD...origin/feature/backend =0/0. Main/origin/main: `09007f81b562deae0fd9414e383c6bed9855c355`.
- Pre-change actual `mvnw.cmd -B -ntp clean verify`: exit0,8 tests passed,0 failures/errors/skipped;9.672s.
- Ban đầu không có tracked/staged edits. Hai DOCX untracked của user giữ nguyên, không stage.

| User file | SHA256 trước/sau |
| --- | --- |
| Đặc tả Bài Toán.docx | a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b |
| AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx | 88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450 |

Sources đã đọc: SRS/SDD v2.0 ngày30/10/2026 ở DOCX thư mục cha; WBS/DOCX và detailed implementation roadmap trong workspace; PostgreSQL ZIP ở thư mục cha gồm design/DDL/optional seed, chỉ đọc; root/backend README; BE-01..05 contracts; BE-06 foundation decision record; Master BE-07 và owner authorization. Dùng bản DOCX tương ứng, không tự coi là đã đối chiếu thêm PDF khác. Roadmap thực tế không có suffix(2). `Ke_hoach_6_tuan_AI.docx` chưa tìm thấy ở repository/thư mục cha; không suy diễn nội dung. Thiếu file này không chặn connectivity đã mô tả trong các nguồn còn lại.

## 03. Technology Baseline

| Component | Actual version | Evidence | Status |
| --- | --- | --- | --- |
| Java target |21 | Effective POM maven.compiler.release21, production class major65 | Giữ BE-06 |
| Build/test/JAR JDK | Temurin25,25+36-LTS | Wrapper/java version; actual compile/run | Giữ BE-06 |
| Spring Boot |3.5.16 | Parent/effective POM/build | Giữ BE-06 |
| Maven / Wrapper |3.9.12 /3.3.4 only-script | Wrapper properties và execution | Giữ BE-06 |
| PostgreSQL server / client |17.9 /17.9 | Authenticated SQL server_version / psql version | VERIFIED |
| PG JDBC |42.7.11 | JDBC metadata và dependency tree | Giữ BE-06 |
| HikariCP |6.3.3 | Dependency tree, actual pool | Giữ BE-06 |
| Hibernate |6.6.53.Final | Dependency tree; ORM chưa khởi tạo | Giữ BE-06 |
| Flyway core / PG module |11.7.2 /11.7.2 | Dependency tree; enabledfalse | Giữ BE-06 |
| Surefire / Failsafe |3.5.6 /3.5.6 | Boot-managed plugins, actual reports | Chỉ thêm execution profile |

Giữ Java21, group/artifact/version/package, executable JAR,7 explicit dependencies và scopes. Không cài JDK/đổi global JAVA_HOME, không upgrade Boot4, không H2/Testcontainers/Actuator. Java21 runtime verification: **NOT RUN**. Boot3.5.16 final OSS3.5.x được owner chấp nhận cho demo; đánh giá nâng cấp khi phát triển dài hạn. Không coi baseline approval là G1 business approval.

## 04. PostgreSQL Environment

Native Windows service `postgresql-x64-17` đã Running trước task và vẫn Running sau task. Authorized target: `127.0.0.1:5432`, local development, actual server17.9 (170009); binaries `C:/Program Files/PostgreSQL/17/bin`. Docker daemon không sẵn sàng, không dùng/cài/start Docker.

| Purpose | Database | Runtime role | Owner | Provisioned |
| --- | --- | --- | --- | --- |
| Development |ai_chatbot_dev |ai_chatbot_app |postgres |Có, tên chưa tồn tại trước task |
| Integration test |ai_chatbot_test |ai_chatbot_test_app |postgres |Có, tên chưa tồn tại trước task |

Owner xác nhận provisioning identity `postgres`, cho phép tạo đúng hai database và hai role trên instance này. Provisioning credential chỉ từ process environment trong thao tác admin; không dùng làm runtime secret, không ghi vào repo/log/script/command arguments. Hai runtime secrets khác nhau được CSPRNG32 bytes; libpq PQencryptPasswordConn tạo SCRAM verifier trước CREATE ROLE, tránh plaintext password trong SQL/log. Thay đổi ngoài Git: hai DB, hai roles, scoped privileges và hai ignored local secret files có current-user-only ACL. Không đổi service, HBA, postgresql.conf, firewall, database khác hoặc system tools. Không drop/recreate tài nguyên có sẵn.

## 05. Database Role and Permissions

| Role purpose | Identity | Effective privileges | Evidence | Status |
| --- | --- | --- | --- | --- |
| Provisioning |postgres |Admin có sẵn, chỉ provisioning/catalog inspection | Authorized session, DB owner catalog | VERIFIED, không runtime |
| Development |ai_chatbot_app |LOGIN; CONNECT dev; USAGE public | Actual SQL identity, pg_roles/privilege queries | PASS |
| Test |ai_chatbot_test_app |LOGIN; CONNECT test; USAGE public | IT privileges và actual psql | PASS |

Cả hai runtime roles: NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOREPLICATION, NOBYPASSRLS, NOINHERIT;0 role memberships; không sở hữu DB, không DB CREATE/TEMP, không schema CREATE. Database owner postgres; public schema dùng ownership mặc định PostgreSQL, runtime không sở hữu schema.

Trên từng DB mới: REVOKE CONNECT,CREATE,TEMPORARY FROM PUBLIC; GRANT CONNECT đúng role; public schema REVOKE CREATE FROM PUBLIC và GRANT USAGE đúng role. Chưa có bảng nên không có table/sequence grants. Đây là least privilege cho connectivity hiện tại, chưa cấp quyền DML/DDL cho schema tương lai. Catalog xác nhận dev→test false, test→dev false; actual dev→test psql bị permission denied/exit2; test→dev JDBC SQLSTATE42501. Không suy diễn server-wide isolation: PUBLIC privileges ở database khác không bị thay đổi.

## 06. Deliverables and Exact Allowlist

Các đường dẫn dưới được xác định theo allowlist BE-07. Entry point/health controller/wrapper/BE-06 history/G1 documents chỉ đọc. README chỉ cập nhật phần bị ảnh hưởng bởi milestone/configuration/testing/database.

| Path (relative to repository) | Action | Purpose / justification |
| --- | --- | --- |
| backend/src/main/resources/application.yml |Modify |Pool bounds, no migration/DDL/SQL init |
| backend/src/main/resources/application-local.yml |Modify |Environment DataSource, ORM/repository deferred |
| backend/src/main/resources/application-test.yml |Modify |Isolated real PG profile |
| backend/src/test/resources/application-foundation.yml |Create |Test-only DB-independent regression mode |
| backend/src/test/java/io/github/ltacode/aichatbot/ApplicationContextTest.java |Modify |Profile precondition transition;3 tests retained |
| backend/src/test/java/io/github/ltacode/aichatbot/LocalFoundationContextTest.java |Modify |Foundation isolation with synthetic DB vars;1 test retained |
| backend/src/test/java/io/github/ltacode/aichatbot/health/HealthEndpointTest.java |Modify |Only profile transition;4 HTTP tests retained |
| backend/src/test/java/io/github/ltacode/aichatbot/database/DatabaseConfigurationTest.java |Create |9 configuration negative cases |
| backend/src/test/java/io/github/ltacode/aichatbot/database/PostgreSqlConnectionIT.java |Create |8 real PG tests and inventory guards |
| backend/src/main/java/io/github/ltacode/aichatbot/config/DatabaseConnectionVerifier.java |Create |Minimal fail-fast verification, lazy pool evidence §08 |
| backend/.env.example |Modify |3 DB names, empty password; no secret |
| backend/pom.xml |Modify |Only postgres-it Failsafe execution |
| backend/README.md |Modify |Current configuration/setup/run/test/limits |
| docs/backend/BE-07-database-connection-decisions.md |Create |This decision/evidence record |

**14 paths**, no extra source/doc/script files. Existing ignore rules already sufficient, no .gitignore changes. Local `backend/.env.local`, `backend/.env.test` and target reports are ignored runtime/generated resources, không Git deliverables.

| Deliverable | Description | File/runtime evidence | Status at snapshot |
| --- | --- | --- | --- |
| D01–D02 |Environment/version inventory |§03–04; authenticated SQL |PASS |
| D03–D05 |Dedicated dev DB/role and isolated test |§04–05;2 DB/2 role resources |PASS |
| D06–D09 |Env/local/test/foundation configuration |3 main YAML,1 test YAML,.env.example |PASS |
| D10–D13 |DataSource/Hikari/JDBC/positive SQL |Verifier + PostgreSqlConnectionIT |PASS |
| D14–D15 |Invalid credentials/unavailable |ConfigurationTest/IT + negative JAR logs |PASS |
| D16 |Restart/reconnect |§15,2 actual executions |PASS |
| D17 |Regression tests |8 original coverage retained |PASS |
| D18 |Schema invariance |§11, initial/final inventories |PASS |
| D19–D21 |Template/README/decision evidence |Files above |PASS |
| D22–D23 |One commit/verified push |Final report, performed after snapshot |NOT RUN before commit |
| D24 |Final implementation report |Final response,24 sections |Delivered after Git verification |

## 07. Implementation Summary

Spring Boot creates the only DataSource using standard PostgreSQL driver/Hikari auto-configuration. Required URL/user/password come from external DB_URL/DB_USERNAME/DB_PASSWORD; no default credentials, embedded DB or custom pool. Profiles local/test provide bindings and HTTP loopback. Startup verifier rejects missing/blank variables and URLs containing credentials, opens a real JDBC connection, checks PostgreSQL/product/database/user and SELECT1; try-with-resources returns it to pool. Failure reports SQLSTATE with a safe fixed message, without raw driver message/URL/cause.

Pool maximum3/min-idle0 is intentionally small for local demo. Hikari timeouts: connection5000ms, validation3000ms, initialization-fail5000ms. PG driver connect3s/socket5s; startup statement query5s. These are implementation defaults, not approved business/ML SLA or benchmark. No retry loop in verifier.

## 08. BE-06 Configuration Transition

| Area | BE-06 | BE-07 actual | Follow-up |
| --- | --- | --- | --- |
| DataSource |Excluded local/test |Exclusion removed; Boot Hikari real connections |Retain external runtime credentials |
| Flyway |Excluded local/test |Exclusion removed, spring.flyway.enabled=false |BE-08 owner-confirmed activation/identity |
| JPA ORM |Excluded local/test |HibernateJpaAutoConfiguration still excluded |BE-09 remove after migrations |
| Repositories |No DB/ORM |spring.data.jpa.repositories.enabled=false local/test |BE-09 enable with mapped schema |
| Schema generation |DDLnone/initnever guards |Base DDLnone/initnever; no ORM bean |BE-09 consider validate, never update/create |
| Regression tests |local/test with exclusions |Separate test-only foundation profile |Never count as real PG proof |
| Integration execution |None |Explicit Maven postgres-it / Failsafe |Update target guard when schema approved |

**Production verifier justification:** real integration diagnostic creates standard Boot DataSource without verifier; Hikari pool MXBean is null before getConnection and nonnull after real borrow. With JPA deferred, no consumer otherwise touches lazy Hikari pool; initialization-fail-timeout alone does not force a connection at application startup. Minimal SmartInitializingSingleton verifier therefore meets explicit BE-07 fail-fast requirement before HTTP startup, without controller/service/repository/custom pool. Test diagnostic8 proves this, negative JAR executions prove failure path. No framework/enterprise abstraction added.

Missing URL may fail Boot DataSource construction first (blank URL: suitable JDBC URL error); otherwise verifier names missing variable. Either failure is before connection/HTTP, not fallback. Foundation YAML exists only in test resources; verified absent from executable JAR.

## 09. Database Connection Verification

| Property | Development runtime | Test integration |
| --- | --- | --- |
| DataSource |com.zaxxer.hikari.HikariDataSource |Same, exactly1 bean |
| Product / server |PostgreSQL /17.9 |PostgreSQL /17.9 |
| Database |ai_chatbot_dev |ai_chatbot_test |
| Current user |ai_chatbot_app |ai_chatbot_test_app |
| SELECT1 |1 at both startups and psql |1 from actual Spring pool |
| JDBC driver |42.7.11 managed dependency |42.7.11 actual metadata |
| JPA/Flyway beans |Not initialized |Assertions: no EMF/Flyway |
| Resources |Verifier try-with-resources; pool shutdown |Borrow closed; active connections0 |

SQL used by verifier: `SELECT 1, current_database(), current_user`; IT also reads current_setting('server_version') and JDBC metadata. Evidence in actual Failsafe stdout/report plus runtime observations §15; final role/inventory queries run under both runtime roles. Port reachability/admin psql/HTTP alone are not used as connection proof.

## 10. Negative Connection Tests

| Test | Input condition | Expected | Actual category | Status | Evidence |
| --- | --- | --- | --- | --- | --- |
| Wrong password |Random invalid password, correct test role |Reject auth |SQLSTATE28P01 |PASS |IT3 |
| Wrong role |Absent be07_missing_role |Reject auth |SQLSTATE28P01 |PASS |IT4 |
| Missing config |Each of3 DB vars absent |Fail before connect |Safe configuration exception |PASS |3 cases ConfigurationTest |
| Blank config |Each of3 DB vars empty |Fail before connect |Verifier or Boot URL construction exception |PASS |3 cases ConfigurationTest |
| Invalid URL |Non-JDBC, query password, userinfo |Fail, no raw URL in error |Safe DB_URL exception |PASS |3 cases ConfigurationTest; strengthened assertion rerun9/9 |
| Missing DB |Absent be07_missing_database |Reject, no create/fallback |SQLSTATE3D000 |PASS |IT5 |
| Unavailable |Unused loopback port reserved then closed |Bounded failure |SQLSTATE08001,1ms actual |PASS |IT6 |
| Cross-database |Test role→dev DB |Deny CONNECT |SQLSTATE42501 |PASS |IT7 |
| Reverse cross-database |Dev role→test DB |Deny CONNECT |psql exit2, permission denied; SQLSTATE not emitted |PASS |Read-only manual check |
| JAR wrong password |Correct dev role, invalid random password |Exit1 before HTTP |SQLSTATE28P01,7.310s |PASS |target/be07-wrong-password-startup.log |
| JAR unavailable |Closed loopback port |Exit1 before HTTP |SQLSTATE08001,7.064s |PASS |target/be07-unavailable-endpoint-startup.log |

Negative JAR tests are manual runtime checks, not extra JUnit tests. Generated passwords never printed/passed as CLI options. No PostgreSQL service stop, trust-HBA change, real object delete or global environment mutation. Port reservation has ordinary close/connect race; observed actual connection refused; test asserts expected failure. Firewall blackhole/TLS/remote outage/failover: NOT RUN, không suy diễn từ closed-port test. Timeout settings are finite; do not claim a universal fixed failure deadline for every network/DNS environment.

## 11. Schema Safety Verification

Initial baseline taken immediately after empty DB provisioning, before application/test access. Both contained existing default public schema only, no relations. Post-build/restart read-only catalogs and IT before/after guard confirm:

| Object category | Before dev/test | After dev/test | Change | Status |
| --- | --- | --- | --- | --- |
| Business tables |0/0 |0/0 |0 |PASS |
| Sequences |0/0 |0/0 |0 |PASS |
| Views/materialized/other user relations |0/0 |0/0 |0 |PASS |
| flyway_schema_history |Absent/absent |Absent/absent |None |PASS |
| User schemas |public/public |public/public |None |PASS |
| User routines/types |No additions; final catalog inspected |0/0 in both categories |No business definitions |PASS |

Evidence: target/be07-provisioning.json, target/be07-final-inventory.json, Failsafe inventory guard/stdout. New database creation itself and scoped permission changes are authorized provisioning, not business schema migration. No CREATE TABLE/SEQUENCE/business schema/seed/import/Flyway migration execution. No ZIP SQL executed.

## 12. Requirement Coverage

| Source requirement | BE-07 responsibility | Evidence | Status |
| --- | --- | --- | --- |
| Master BE-07 connectivity/least privilege/isolation |Real Spring PG connection; safe credentials; separate runtime/test |§04–10 |IMPLEMENTED for BE-07 |
| Roadmap BE-07 PostgreSQL15+ and env configuration |Native17.9; required3 variables; connection verification |§03/08/09 |IMPLEMENTED |
| SRS architecture PostgreSQL persistence foundation |Prepare connection boundary, preserve modular monolith |DataSource + no extra service |FOUNDATION ONLY |
| SRS integrity/security constraints |No accidental schema changes, no admin runtime or secret commit |§05/11/18 |BE-07 subset verified |
| SRS business FR/BR and G1 REST/ML/WS contracts |No implementation/approval change here |Scope diff §20 |DEFERRED to assigned tasks |
| PostgreSQL ZIP design/migration/optional seed |Read reference, preserve schema for BE-08/09 |§11 |NOT EXECUTED |

Không tuyên bố FR/BR nghiệp vụ đã hoàn thành hoặc concurrency/idempotency/ML fallback đã được kiểm thử trong task connection-only.

### Validation scenarios TC-01..TC-100

Đây là100 validation scenarios, gồm automated/manual/static checks; không phải100 JUnit tests. PASS ở Git/static rows phụ thuộc pre-commit gate thực tế; Git commit/push rows đánh dấu NOT RUN tại snapshot, final report giải quyết bằng actual Git evidence.

| TC ID | Expected/source scenario | Actual evidence | Status |
| --- | --- | --- | --- |
| TC-01 | Repository identity chính xác. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-02 | Branch feature/backend. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-03 | BE-06 dependency commit hợp lệ. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-04 | Backend module tồn tại. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-05 | Java/Spring Boot/Maven baseline được bảo toàn. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-06 | Pre-change regression tests được chạy. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-07 | Existing user files được bảo toàn. | §02: repo/branch/BE-06 hash;8 pre-change tests; SHA256 user files. | PASS |
| TC-08 | PostgreSQL server có thể truy cập. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-09 | Server version được xác minh bằng actual connection. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-10 | Development database tồn tại. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-11 | Test database tồn tại và được phân biệt rõ. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-12 | Development database identity đúng. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-13 | Test database identity đúng. | §04/09: PostgreSQL17.9; actual dev/test identity và SELECT1. | PASS |
| TC-14 | Application role có LOGIN. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-15 | Application role không có SUPERUSER. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-16 | Application role không có CREATEDB. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-17 | Application role không có CREATEROLE. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-18 | Không có replication/BYPASSRLS hoặc role membership dư thừa. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-19 | Runtime không sử dụng provisioning administrator. | §05: catalog privileges; runtime identities khác postgres. | PASS |
| TC-20 | Database network access phù hợp môi trường local/demo. | §18: loopback connections, HBA SCRAM; listener * hiện có. | PASS |
| TC-21 | DB_URL binding đúng. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-22 | DB_USERNAME binding đúng. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-23 | DB_PASSWORD binding đúng. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-24 | Local database-enabled profile hoạt động. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-25 | Test database-enabled profile hoạt động. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-26 | Foundation-only test mode có isolation rõ ràng. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-27 | DataSource exclusions được điều chỉnh đúng phạm vi. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-28 | Flyway migration không hoạt động trong BE-07. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-29 | Hibernate schema generation được vô hiệu hóa. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-30 | SQL initialization không tự tạo dữ liệu/schema. | §08: actual local/test beans; foundation isolation; DDLnone/initnever/Flywayfalse. | PASS |
| TC-31 | Không có hard-coded database credentials. | §18: external secrets; source/staged/report scan. | PASS |
| TC-32 | Missing DB_URL được xử lý đúng. | §10:6 missing/blank cases fail context, không fallback. | PASS |
| TC-33 | Missing DB_USERNAME được xử lý đúng. | §10:6 missing/blank cases fail context, không fallback. | PASS |
| TC-34 | Missing DB_PASSWORD được xử lý đúng. | §10:6 missing/blank cases fail context, không fallback. | PASS |
| TC-35 | Empty configuration không tạo fallback không an toàn. | §10:6 missing/blank cases fail context, không fallback. | PASS |
| TC-36 | Spring-managed DataSource tồn tại. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-37 | DataSource không phải mock. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-38 | Actual database product là PostgreSQL. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-39 | JDBC connection mở thành công. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-40 | SELECT 1 trả kết quả 1. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-41 | current_database() đúng expected database. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-42 | current_user đúng application role. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-43 | Connection metadata xác nhận server/driver phù hợp. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-44 | JDBC resources được đóng đúng cách. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-45 | HikariCP có thể cấp connection thực tế. | §09: PostgreSqlConnectionIT, actual Hikari/query/metadata/resources. | PASS |
| TC-46 | Wrong password bị từ chối. | §10: wrong password SQLSTATE28P01; JAR exit1/7.310s. | PASS |
| TC-47 | Wrong username bị từ chối. | §10: wrong role SQLSTATE28P01. | PASS |
| TC-48 | Non-existent database bị từ chối. | §10: missing database SQLSTATE3D000. | PASS |
| TC-49 | Invalid JDBC URL bị phát hiện. | §10:3 invalid URL cases; safe fixed exception. | PASS |
| TC-50 | Database unavailable dẫn đến connection failure hữu hạn. | §10: closed-port IT08001/1ms; JAR08001/7.064s. | PASS |
| TC-51 | Không retry vô hạn. | §10: closed-port IT08001/1ms; JAR08001/7.064s. | PASS |
| TC-52 | Không fallback sang H2. | §10/18: SQLSTATE categories, no mock/H2/admin fallback; secret scan. | PASS |
| TC-53 | Không fallback sang administrator account. | §10/18: SQLSTATE categories, no mock/H2/admin fallback; secret scan. | PASS |
| TC-54 | Failure nguyên nhân được phân loại đúng. | §10/18: SQLSTATE categories, no mock/H2/admin fallback; secret scan. | PASS |
| TC-55 | Sensitive credentials không xuất hiện trong failure evidence. | §10/18: SQLSTATE categories, no mock/H2/admin fallback; secret scan. | PASS |
| TC-56 | Initial schema inventory được ghi nhận. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-57 | Final schema inventory được ghi nhận. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-58 | Không có business tables được tạo bởi BE-07. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-59 | Không có Flyway history mới được tạo bởi BE-07. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-60 | Không có migration execution. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-61 | Không có seed data được import. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-62 | Không có entity/repository nghiệp vụ mới. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-63 | Không có unexpected schema modifications. | §11: inventory public only/zero objects; no DDL/seed/mapping. | PASS |
| TC-64 | Clean build thành công. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-65 | Foundation tests được thực thi. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-66 | PostgreSQL integration tests được thực thi. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-67 | Negative connection tests được thực thi. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-68 | Existing health behavior được bảo toàn. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-69 | Business route chưa triển khai vẫn không trả success giả. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-70 | Test reports chứa actual execution evidence. | §13/14: Surefire17 + Failsafe8; health404/405/200 assertions. | PASS |
| TC-71 | Database-enabled application khởi động thực tế. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-72 | Local profile được kích hoạt đúng. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-73 | Runtime database connection được xác minh. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-74 | GET /health trả HTTP 200. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-75 | Health response đúng {"status":"UP"}. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-76 | Application shutdown an toàn. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-77 | Application restart thành công. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-78 | Connection sau restart thành công. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-79 | Không để lại application process ngoài dự kiến. | §15:2 startups/queries/health200; graceful+Hikari shutdown, PIDs absent. | PASS |
| TC-80 | .env.example chứa đúng variable names. | §18: check-ignore/.env.example; no secrets/artifacts tracked. | PASS |
| TC-81 | .env.example không chứa secret thật. | §18: check-ignore/.env.example; no secrets/artifacts tracked. | PASS |
| TC-82 | .env thực tế không bị track. | §18: check-ignore/.env.example; no secrets/artifacts tracked. | PASS |
| TC-83 | Generated test artifacts không bị commit. | §18: check-ignore/.env.example; no secrets/artifacts tracked. | PASS |
| TC-84 | README mô tả đúng database setup. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-85 | README mô tả đúng provisioning/runtime roles. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-86 | README commands được kiểm chứng. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-87 | README phân biệt foundation tests và PostgreSQL tests. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-88 | README ghi rõ migration chưa thực hiện. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-89 | Evidence record không chứa credential thật. | §06/08/10/13 và backend README; command results và secret scan. | PASS |
| TC-90 | Chỉ file trong allowlist thay đổi. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-91 | Frontend không thay đổi. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-92 | ML/Data không thay đổi. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-93 | BE-01 đến BE-05 contracts không thay đổi. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-94 | Không có BE-08 implementation. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-95 | Không có BE-09 implementation. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-96 | git diff --check đạt. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-97 | Staged diff đúng phạm vi. | §20/21: explicit14-path allowlist, diff/check/staging gate. | PASS |
| TC-98 | Một commit riêng cho BE-07. | §21: thực hiện sau snapshot này; final report cung cấp commit/push evidence. | NOT RUN trước commit |
| TC-99 | Push thành công và remote commit được xác minh. | §21: thực hiện sau snapshot này; final report cung cấp commit/push evidence. | NOT RUN trước commit |
| TC-100 | Không merge main và user files được bảo toàn. | §02/20/21: main09007f8,2 user files giữ nguyên; xác minh lại sau push. | PASS |

## 13. Automated Test Execution

| Group/class | Discovered | Executed | Passed | Failed | Errors | Skipped | Report |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ApplicationContextTest |3 |3 |3 |0 |0 |0 |target/surefire-reports |
| LocalFoundationContextTest |1 |1 |1 |0 |0 |0 |target/surefire-reports |
| health.HealthEndpointTest |4 |4 |4 |0 |0 |0 |target/surefire-reports |
| database.DatabaseConfigurationTest |9 |9 |9 |0 |0 |0 |target/surefire-reports |
| database.PostgreSqlConnectionIT |8 |8 |8 |0 |0 |0 |target/failsafe-reports |
| Unique total |25 |25 |25 |0 |0 |0 |TEST-*.xml and text/stdout |

Foundation regression=8 original tests. Configuration negatives=9. Real PostgreSQL IT=8 (positive pool/query; privileges;5 negative connection scenarios; real lazy pool diagnostic); initial/final inventory in lifecycle guards, not extra test count. Negative subset is not added again to25. Pre-change8 separate regression baseline, repeated executions not new tests.

Existing assertions preserved with profile precondition transition, no removed/skipped tests. Final targeted strengthening rerun `-Dtest=DatabaseConfigurationTest test`:9 passed,4.929s. It checks exact safe invalid-URL exception, avoiding unrelated startup-failure false positives. Default `verify` with all DB vars/profile removed also passed17 tests,6.479s. Mockito JDK25 dynamic-agent warnings retained, no skip/ignoreFailure flags.

Earlier development attempts failed on assertion/precondition, runner env loading without -Raw, and catalog text||internal-char ambiguity. Fixed explicit PG driver/repository guard/test expected Boot URL error, Get-Content -Raw, and relkind::text; final checks passed. Failures were not hidden or reported as success.

## 14. Build Validation

| Item | Actual result |
| --- | --- |
| Working directory |D:/Uet/Third_Year/AI/Project/ai-team4-project/backend |
| Full clean command |mvnw.cmd -B -ntp -Ppostgres-it clean verify |
| Environment |Only DB vars loaded from ignored .env.test into command process; no secret CLI/-D |
| Exit/time |0 /11.798s |
| Compile |3 production +5 test source files, release21 |
| Tests |17 Surefire +8 Failsafe,25 pass/0 failed/errors/skipped |
| Packaging |Executable Boot JAR, repackage success |
| Artifact |backend/target/chatbot-backend-0.1.0.jar |
| Effective build |dependency:tree + help:effective-pom exit0; compiler release21; class major65 |
| Default mode |mvnw.cmd -B -ntp verify without DB vars, exit0/6.479s/17 pass |

Baseline remains fixed; POM diff only postgres-it profile/Failsafe execution. Artifact/output are ignored, not committed. Stronger assertion after clean build changed test only; affected9 tests rerun successfully, production unchanged. README build/run commands were exercised on Windows, POSIX equivalents NOT RUN.

## 15. Runtime Smoke and Restart

Startup command (secrets only environment): `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local`; SERVER_PORT18087. Environment loader from README uses Get-Content -Raw/ConvertFrom-StringData and validates all3 values; no dotenv/autoload assumption.

| Stage | Actual observed evidence | Result |
| --- | --- | --- |
| First startup |25/11 02:22:12, PID39756, profilelocal, startup1.888s |PASS |
| First SQL |02:22:14: result1/databaseai_chatbot_dev/roleai_chatbot_app |PASS |
| First HTTP |02:22:30: HTTP200 application/json, exact {"status":"UP"} |PASS |
| First shutdown |02:22:34 Ctrl+C: graceful complete + Hikari shutdown completed |PASS |
| Second startup |02:22:48, PID36092, same env/config/port,1.918s |PASS |
| Reconnect |02:22:50: actual same dev identity/result1 |PASS |
| Second HTTP |02:23:04: HTTP200 exact same body |PASS |
| Final shutdown |02:23:08 Ctrl+C: graceful complete + Hikari shutdown completed |PASS |
| Host post-check |Both PIDs absent,18087 no listener; PG service still Running |PASS |

PTY cancellation process status1 accompanies intentional Ctrl+C; application graceful shutdown/pool closure and actual PID/port checks establish result. No database/server restart or failover claim. Health controller source unchanged; health remains process HTTP only, no DB/ML readiness endpoint.

## 16. Acceptance Criteria Results

Snapshot totals: **85 PASS,0 FAIL,0 PARTIAL,0 BLOCKED,3 NOT RUN (AC82–84 pre-commit),0 N/A**. These3 require actual subsequent commit/push/remote verification; final report states final statuses and SHA. No owner acceptance inferred. Final Git/static gates must pass before commit, not document-only evidence.

| AC ID | Status | Evidence | Notes/source criterion |
| --- | --- | --- | --- |
| AC-01 | PASS | §02/03: repo/branch/ancestry; baseline/effective POM/class major65. | Repository đúng dự án. |
| AC-02 | PASS | §02/03: repo/branch/ancestry; baseline/effective POM/class major65. | Target branch feature/backend. |
| AC-03 | PASS | §02/03: repo/branch/ancestry; baseline/effective POM/class major65. | BE-06 dependency được xác minh. |
| AC-04 | PASS | §02/03: repo/branch/ancestry; baseline/effective POM/class major65. | Approved technology baseline không bị thay đổi trái phép. |
| AC-05 | PASS | §04/05/09: actual native17.9; dedicated DBs/roles và test guard. | PostgreSQL server version có evidence thực tế. |
| AC-06 | PASS | §04/05/09: actual native17.9; dedicated DBs/roles và test guard. | PostgreSQL version phù hợp yêu cầu dự án. |
| AC-07 | PASS | §04/05/09: actual native17.9; dedicated DBs/roles và test guard. | Development database được xác định rõ. |
| AC-08 | PASS | §04/05/09: actual native17.9; dedicated DBs/roles và test guard. | Application account được xác định rõ. |
| AC-09 | PASS | §04/05/09: actual native17.9; dedicated DBs/roles và test guard. | Test environment được cô lập phù hợp. |
| AC-10 | PASS | §05: catalog privileges và identities thực tế, admin không chạy app. | Application runtime không sử dụng superuser. |
| AC-11 | PASS | §05: catalog privileges và identities thực tế, admin không chạy app. | Application role không có CREATEDB trái phép. |
| AC-12 | PASS | §05: catalog privileges và identities thực tế, admin không chạy app. | Application role không có CREATEROLE trái phép. |
| AC-13 | PASS | §05: catalog privileges và identities thực tế, admin không chạy app. | Effective privileges được review. |
| AC-14 | PASS | §05: catalog privileges và identities thực tế, admin không chạy app. | Provisioning credentials không được dùng làm runtime credentials. |
| AC-15 | PASS | §18: authorized loopback/SCRAM; existing listener * được ghi rõ. | Database network access phù hợp phạm vi. |
| AC-16 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | DB_URL được cấu hình. |
| AC-17 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | DB_USERNAME được cấu hình. |
| AC-18 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | DB_PASSWORD được cấu hình. |
| AC-19 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | Credentials lấy từ external configuration an toàn. |
| AC-20 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | Không hard-code database password. |
| AC-21 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | Không đưa credentials vào JDBC URL hoặc command arguments. |
| AC-22 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | Không có real secrets trong repository changes. |
| AC-23 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | .env.example được cập nhật. |
| AC-24 | PASS | §06/08/18:3 required env vars, ignored user-only secret files, secret scan. | Ignore rules bảo vệ local secret files. |
| AC-25 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | Local database-enabled configuration hoạt động. |
| AC-26 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | Test database-enabled configuration hoạt động. |
| AC-27 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | Foundation regression tests có isolation phù hợp. |
| AC-28 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | Temporary DataSource exclusions từ BE-06 được xử lý đúng. |
| AC-29 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | Spring Boot tạo DataSource thật. |
| AC-30 | PASS | §08/09/13: local/test Hikari; foundation profile chỉ test; lazy diagnostic. | HikariCP hoạt động đúng phạm vi. |
| AC-31 | PASS | §09: real PostgreSQL query/result1/test identity, dev startup identity. | PostgreSQL JDBC connection thành công. |
| AC-32 | PASS | §09: real PostgreSQL query/result1/test identity, dev startup identity. | Actual SQL query thành công. |
| AC-33 | PASS | §09: real PostgreSQL query/result1/test identity, dev startup identity. | SELECT 1 trả kết quả đúng. |
| AC-34 | PASS | §09: real PostgreSQL query/result1/test identity, dev startup identity. | Database identity được xác minh. |
| AC-35 | PASS | §09: real PostgreSQL query/result1/test identity, dev startup identity. | Application role identity được xác minh. |
| AC-36 | PASS | §10: wrong credentials28P01, missing DB3D000. | Invalid password được kiểm thử thực tế. |
| AC-37 | PASS | §10: wrong credentials28P01, missing DB3D000. | Invalid password connection bị từ chối. |
| AC-38 | PASS | §10: wrong credentials28P01, missing DB3D000. | Invalid username được kiểm thử phù hợp. |
| AC-39 | PASS | §10: wrong credentials28P01, missing DB3D000. | Invalid database name được kiểm thử phù hợp. |
| AC-40 | PASS | §10:9 configuration cases; safe invalid-URL error. | Missing/invalid configuration được xử lý đúng. |
| AC-41 | PASS | §10/13: unavailable08001/1ms và JAR7.064s, no H2/mock/admin fallback. | Database unavailable được kiểm thử thực tế. |
| AC-42 | PASS | §10/13: unavailable08001/1ms và JAR7.064s, no H2/mock/admin fallback. | Connection failure có timeout hữu hạn. |
| AC-43 | PASS | §10/13: unavailable08001/1ms và JAR7.064s, no H2/mock/admin fallback. | Không có insecure credential fallback. |
| AC-44 | PASS | §10/13: unavailable08001/1ms và JAR7.064s, no H2/mock/admin fallback. | Không sử dụng H2 để chứng minh PostgreSQL. |
| AC-45 | PASS | §10/13: unavailable08001/1ms và JAR7.064s, no H2/mock/admin fallback. | Không dùng mock để báo real connection PASS. |
| AC-46 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Không có database schema được tạo trái phạm vi. |
| AC-47 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Hibernate không tự tạo hoặc sửa schema. |
| AC-48 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Flyway migration chưa được thực thi. |
| AC-49 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Không tạo business tables. |
| AC-50 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Không tạo Flyway schema history trước BE-08. |
| AC-51 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Không tạo entity/repository nghiệp vụ. |
| AC-52 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Không import demo seed. |
| AC-53 | PASS | §11/20: before/after inventory zero user objects; guards và no mapping/seed. | Schema inventory trước/sau được đối chiếu. |
| AC-54 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | Existing foundation regression coverage được bảo toàn hoặc thay thế hợp lý. |
| AC-55 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | Foundation automated tests thực sự được chạy. |
| AC-56 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | PostgreSQL integration tests thực sự được chạy. |
| AC-57 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | Negative connection tests quan trọng được chạy. |
| AC-58 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | Clean build thành công. |
| AC-59 | PASS | §13/14:8 regressions +9 config +8 IT; actual reports/build exit0. | Test failures không bị che giấu. |
| AC-60 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Database-enabled application thực sự khởi động được. |
| AC-61 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Runtime database connectivity có evidence. |
| AC-62 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | GET /health vẫn trả HTTP 200. |
| AC-63 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Health response contract không thay đổi. |
| AC-64 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Health response không chứa sensitive data. |
| AC-65 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Application restart thành công. |
| AC-66 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Database reconnect sau restart được kiểm chứng. |
| AC-67 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Application shutdown an toàn. |
| AC-68 | PASS | §15:2 dev JAR startups, real SQL/health200/reconnect/graceful shutdown. | Không để lại process ngoài dự kiến. |
| AC-69 | PASS | §06–19 và backend README; real commands/results và pending decisions. | README được cập nhật đúng implementation. |
| AC-70 | PASS | §06–19 và backend README; real commands/results và pending decisions. | Database setup instructions có thể tái lập. |
| AC-71 | PASS | §06–19 và backend README; real commands/results và pending decisions. | Test execution instructions chính xác. |
| AC-72 | PASS | §06–19 và backend README; real commands/results và pending decisions. | Database migration status được ghi rõ. |
| AC-73 | PASS | §06–19 và backend README; real commands/results và pending decisions. | Temporary configuration và giới hạn được giải thích. |
| AC-74 | PASS | §06–19 và backend README; real commands/results và pending decisions. | Decision/evidence record đầy đủ. |
| AC-75 | PASS | §17: no unresolved CRITICAL/HIGH findings. | Không có unresolved CRITICAL/HIGH finding cản trở task. |
| AC-76 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | Chỉ allowed files được thay đổi. |
| AC-77 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | Frontend, ML và Data không bị chỉnh sửa. |
| AC-78 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | G1 contracts không bị thay đổi trái phép. |
| AC-79 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | Không triển khai BE-08/09. |
| AC-80 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | git diff --check đạt. |
| AC-81 | PASS | §20/21: allowed14 files only, preserved contracts/user files; diff/stage gate. | Staged files đúng phạm vi. |
| AC-82 | NOT RUN trước commit | §21: pre-commit snapshot; final report xác minh SHA/push/remote. | Một commit riêng được tạo khi đủ điều kiện. |
| AC-83 | NOT RUN trước commit | §21: pre-commit snapshot; final report xác minh SHA/push/remote. | Commit được push lên feature/backend nếu không có blocker. |
| AC-84 | NOT RUN trước commit | §21: pre-commit snapshot; final report xác minh SHA/push/remote. | Remote commit được xác minh. |
| AC-85 | PASS | §20–24: preserved files/main, distinct actual/pending/NOT RUN evidence. | User files được bảo toàn. |
| AC-86 | PASS | §20–24: preserved files/main, distinct actual/pending/NOT RUN evidence. | Không tự merge main. |
| AC-87 | PASS | §20–24: preserved files/main, distinct actual/pending/NOT RUN evidence. | Actual results, pending decisions và limitations được phân biệt rõ. |
| AC-88 | PASS | §20–24: preserved files/main, distinct actual/pending/NOT RUN evidence. | Không có tuyên bố hoàn thành thiếu bằng chứng. |

## 17. Technical Self-review

| Finding ID | Severity | Description | Evidence | Fix | Resolution |
| --- | --- | --- | --- | --- | --- |
| SR01 |MEDIUM |Lazy Hikari bean can allow HTTP without connection |IT8 MXBean before/after borrow |Minimal startup verifier before HTTP complete |RESOLVED |
| SR02 |MEDIUM |Repositories auto-config creates shared EM without ORM |Actual failed configuration test attempt |Repositories enabledfalse local/test; no EMF assertions |RESOLVED |
| SR03 |MEDIUM |Broad invalid-URL assertion could pass unrelated failure |Review of configuration test |Exact safe error + no raw URL assertions;9 rerun pass |RESOLVED |
| SR04 |LOW |Catalog relkind internal char needs explicit cast |Actual PostgreSQL error in inventory setup |relkind::text;8 IT then passed |RESOLVED |
| SR05 |LOW |Environment loader treated lines as separate hashtables |Initial integration boot URL empty |Get-Content -Raw + nonblank guards; actual default/full runs |RESOLVED |
| SR06 |LOW |Existing server listen* beyond desired app loopback |Preflight SHOW/HBA inspection |Keep host config untouched; document loopback SCRAM HBA/remote NOT RUN |LIMITATION documented |

No unresolved CRITICAL/HIGH finding. No enterprise infrastructure/custom connection framework. No masking failing tests, dummy H2, admin runtime, ignored failing SQL, schema side effects or code outside allowlist. Technical review here is self-review, not an independent security audit.

## 18. Security Review

- Least privilege: §05 role flags/ownership/DB+schema permissions verified for both runtime identities, no excess memberships or peer CONNECT.
- Authentication: existing host HBA is SCRAM for127.0.0.1/::1, wrong-password actual28P01; trust not added.
- Network: application/DB connections use loopback. Existing PG listener* unchanged; no host access rule permitting other IPs found in inspected non-replication HBA entries. Remote firewall/TLS/path tests NOT RUN. Not a statement that entire server/network is secure.
- Secrets: distinct generated dev/test passwords external only; ignored files have inheritance disabled, current user FullControl only. Parent admin env credential not written to files. No real credential in CLI args/JDBC URL, committed YAML/template/docs or exception evidence.
- Startup errors: safe fixed message/SQLSTATE; invalid URL not echoed; no logs of password/properties/env. Hikari default INFO only; no debug/trace SQL/credential logging.
- Git/log safety: pre-commit scanner checks actual known admin/dev/test secret values against candidate source/docs, generated reports/logs and staged blobs, prints filenames/status only; check-ignore confirms local secrets/target ignored and .env.example trackable. No automatic claim of complete secret-scanner coverage or absence of all historic secrets.
- Existing PUBLIC access on unrelated DBs not changed; migration/runtime permission split for future schema pending, no grant ALL/schema ownership shortcut.
- DB user is server login identity, not application customer/staff authentication; no business authentication implemented.

## 19. Pending Decisions

| Decision ID | Topic | Status | Owner | Evidence | Affected tasks |
| --- | --- | --- | --- | --- | --- |
| BE07-P01 |Migration execution identity |PENDING |Backend Owner/Data |Runtime intentionally lacks DDL, postgres only provisioning now |BE-08 |
| BE07-P02 |Future business schema ownership/table+sequence grants |PENDING |Backend Owner/Data |Empty public schema, no object ownership decision made |BE-08/09 |
| BE07-P03 |Flyway activation/profile/test migration policy |PENDING |Backend Owner |enabledfalse, ZIP read only |BE-08 |
| BE07-P04 |JPA activation and ddl-auto:validate |PENDING |Backend Owner |ORM/repositories deferred until mapped schema |BE-09 |
| BE07-P05 |Portable PostgreSQL test target/version/CI provisioning |PENDING |Team |Current IT intentionally exact local17.9 target, no container/CI added |BE-08+ |
| G1-PENDING |Existing business decisions in BE-01..05 |UNCHANGED |Owners recorded in G1 |Contracts not modified/approved by BE-07 |Assigned business tasks |

Only local target/names/provisioning permission confirmed by current owner authorization. No invented approval of G1 thresholds/session TTL/authentication/WS/Admin policies.

## 20. Scope Verification

Static diff/allowlist gate checks14 listed paths only. No Frontend/ML/Data/catalog/dataset/source SRS edits; no G1 BE-01..05 or BE-06 history edits. No migration SQL, schema10 tables, entity/repository, demo seed, business REST, authentication/authorization, WebSocket, ML client, BE-08/09 implementation. Root README unchanged. User DOCX hashes unchanged, untracked and not staged. No DB/drop/rename/delete cleanup, no other project service/process stopped.

## 21. Git Result and Publication Gate

Expected single commit message: `feat(backend): configure secure PostgreSQL connectivity`.
Target: `feature/backend`, ordinary push to origin, no force/amend/merge/rebase/main mutation.
At this file's snapshot: commit/push **NOT RUN**; actual full/short SHA, commit URL, push result and ls-remote verification supplied in final implementation report after publication. Do not interpret snapshot's3 NOT RUN Git ACs as a fabricated completed action.

Before commit: git diff --check; explicit14-file allowlist; complete staged diff/secret scan; user file hashes; protected G1/BE-06/health/entrypoint/wrapper unchanged; required reports; no target/secret staged. After push: HEAD=origin/feature/backend=remote ref; one commit after BE-06, main unchanged; clean tracked tree plus only2 pre-existing untracked DOCX. No PR/main merge performed.

## 22. Remaining Risks and Blockers

No blocker for BE-07 technical connectivity scope. Remaining limitations: Java21 direct runtime NOT RUN; Linux/macOS/CI/container/TLS/remote/firewall blackhole/failover/security scan/load tests NOT RUN. Dependency/JDK lifecycle warnings documented, no upgrade or warning suppression. Existing PG listen* requires network-policy review if environment scope changes. Secrets and provisioning are machine-local, not portable Git artifacts. Empty-schema test guard deliberately needs review after approved migration. Missing six-week plan not inferred. Future migration permissions must be decided; current app roles cannot run migrations. G1 business Pending remain Pending.

## 23. Readiness for BE-08

Native PG17.9 server running, dev/test identities known, restricted real JDBC connections verified, public schema empty, Flyway11.7.2 dependencies present. PostgreSQL ZIP design/DDL available and unexecuted. Technical input available for BE-08 review, but migration identity, schema ownership/object grants and activation/test policy require confirmation before execution. BE-08 may enable Flyway after review; BE-09 may enable ORM/repositories/validate. Do not grant app superuser/create-schema to bypass those decisions. No task08/09 executed.

## 24. Final Conclusion

BE-07 technical objective is implemented and supported by actual Spring PostgreSQL SQL/query/identity evidence, role permissions, negative cases,25 automated tests, two successful dev startups/reconnects and unchanged schema. Status: **IMPLEMENTATION_READY_FOR_REVIEW** after successful publication gate; no ACCEPTED claim. Final report resolves commit/push criteria after this pre-commit evidence snapshot. Stop after BE-07.

Technical references: [PostgreSQL17 GRANT](https://www.postgresql.org/docs/17/sql-grant.html), [libpq password encryption](https://www.postgresql.org/docs/17/libpq-misc.html), [Hikari configuration](https://github.com/brettwooldridge/HikariCP#configuration-knobs-baby), [Spring Boot3.5 database initialization](https://docs.spring.io/spring-boot/3.5/how-to/data-initialization.html). Actual versions/behavior rely on local runtime/tests, not documentation-only proof.
