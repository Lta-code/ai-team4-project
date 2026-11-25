# BE-08 — Flyway V1 PostgreSQL Migration Report

## 01. Task Summary

| Field | Value |
| --- | --- |
| Task / epic |BE-08 Integrate Flyway V1 PostgreSQL Migration / EPIC02 Spring Boot and PostgreSQL Foundation |
| Milestone / priority |G2 / P0 |
| Dependency |BE-07 commit52debbc2d3afa75058c5333e627efe596a14eb74 +canonical PostgreSQL ZIP |
| Initial status |Preflight passed; migration roles/permissions initially awaiting owner approval |
| Owner decision |User “BE-08 — MIGRATION AUTHORIZATION APPROVAL”,25/11/2026, explicit full package approval |
| Technical result |IMPLEMENTATION_READY_FOR_REVIEW, publication gates recorded separately |
| Snapshot |Before commit/push; Git-only TC149/150 and AC108/109/110 resolved in final response |
| Acceptance |No ACCEPTED claim; implementation self-review, not owner/human acceptance |

Real Flyway V1 migrated a clean test DB first, then dev only after full test schema/validate/rerun/constraint checks passed. Same canonical bytes preserved. Normal app runs without migration credentials/Flyway activation. No entities/repositories/seed or BE-09.

## 02. Repository and Dependency

Workspace `D:/Uet/Third_Year/AI/Project/ai-team4-project`; origin `https://github.com/Lta-code/ai-team4-project.git`; branch feature/backend. Initial HEAD=origin/feature/backend=`52debbc2d3afa75058c5333e627efe596a14eb74`, dependency ancestry verified. Fetch divergence0/0; main/origin/main=`09007f81b562deae0fd9414e383c6bed9855c355`. Final SHA/remote proof supplied after publication in final response.

Pre-change default clean verify17 pass/9.266s; postgres-it clean verify25 pass/10.543s, exit0 and0 failures/errors/skipped. Initial tracked/index clean before BE-08 preparation. Before approval, only canonical copy, explicit profile/template and preflight record prepared; no role/grant/migration executed. After explicit approval, authorized provisioning/migration proceeded.

| Preserved untracked user file | SHA256 before/after |
| --- | --- |
| Đặc tả Bài Toán.docx |a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b |
| AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx |88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450 |

Sources read: parent SRS DOCX v2.0/30-10-2026 Ch6/7, integrity/security/decision sections; root detailed roadmap BE07–11 (actual filename without suffix(2)); parent ZIP design/V1; G1 database-related contracts; actual BE06/07 configuration/tests/README/history. No alternate PDF claimed read. Source ZIP one canonical V1 entry; no competing physical schema candidate found. Historical docs/G1/SRS remain read-only.

## 03. Technology Baseline

| Component | Actual version | Evidence | Status |
| --- | --- | --- | --- |
| Java target |21 |effective POM compiler release21; production class major65 |UNCHANGED |
| Development/runtime JDK |Eclipse Temurin25,25+36-LTS |actual compile/test/JAR runs |UNCHANGED |
| Spring Boot |3.5.16 |parent/effective POM |UNCHANGED |
| Maven / Wrapper |3.9.12 /3.3.4 only-script |wrapper execution/properties |UNCHANGED |
| PostgreSQL server/client |17.9 /17.9 |authenticated SQL/psql |UNCHANGED |
| JDBC / HikariCP |42.7.11 /6.3.3 |metadata/dependency tree/real pool |UNCHANGED |
| Flyway core/PG module |11.7.2 /11.7.2 |existing Boot-managed dependencies |UNCHANGED |
| Hibernate |6.6.53.Final |dependency tree; ORM deferred |UNCHANGED |
| Surefire/Failsafe |3.5.6 /3.5.6 |existing postgres-it profile/reports |UNCHANGED |

POM/wrapper/dependencies/coordinates/package unchanged; no Maven Flyway plugin, extra runtime dependency, new JDK or global JAVA_HOME change. **Java21 runtime verification: NOT RUN.** Boot3.5.16 approved short demo lifecycle limitation retained, no upgrade.

## 04. Canonical SQL Source

| Property | Actual |
| --- | --- |
| Source |D:/Uet/Third_Year/AI/Project/AI_Chatbot_PostgreSQL_Package.zip::V1__init_ai_chatbot.sql |
| Archive SHA256 |6d1a3a8c06cbb25995dfe826390398b7253c23808ee3b83c6071d0c0386c2ab8 |
| Source size/encoding |11727 bytes, UTF-8,230 LF,0 CRLF |
| Source SHA256 |f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951 |
| Destination |backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql |
| Destination SHA256 |Same source SHA; byte-for-byte copy |
| Packaged migration |JAR BOOT-INF/classes/db/migration/V1__init_ai_chatbot.sql, same bytes before execution |
| Header |SRS2.0 Ch7,30/10/2026, PostgreSQL15+, existing empty DB |
| Source review |10 tables,70 columns,10PK/9FK/7UNIQUE/**37CHECK**,10 explicit indexes |

Full SQL read, only CREATE TABLE/INDEX; no seed/INSERT/UPDATE/DELETE/DROP/TRUNCATE/destructive operations. Built-in gen_random_uuid() supported on17.9, no extension installed. No SQL rewritten after application. Reference36 CHECK in prompt differs from actual37; re-extracted count and owner approval explicitly accept actual canonical source. No schema change to force reference counts.

Git conversion risk: canonical bytes are LF. Stage this SQL with per-command `git -c core.autocrlf=false add -- backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql`; compare source/working/index/committed/JAR bytes. No global Git config or new attributes file.

## 05. Migration Decisions

| ID | Topic | Status | Evidence | Owner | Affected |
| --- | --- | --- | --- | --- | --- |
| DEC01 |Canonical source |VERIFIED |§04 hash/bytes |Backend Owner |BE08+ |
| DEC02 |Dev/test identities |CONFIRMED+VERIFIED |approval; actual identities |Backend Owner |BE08+ |
| DEC03 |Target public |CONFIRMED+VERIFIED |existing schema, no schema creation |Backend Owner |BE08/09 |
| DEC04 |Explicit Boot migration profile |CONFIRMED+IMPLEMENTED |approval/application-migration.yml |Backend Owner |BE08+ |
| DEC05 |Two restricted migrator roles |CONFIRMED+VERIFIED |approval/catalog/installed_by |Backend Owner |BE08+ |
| DEC06 |DB/schema owner unchanged; migrators own new objects |CONFIRMED+VERIFIED |owner catalog |Backend Owner |BE08/09 |
| DEC07 |Runtime USAGE/SELECT exactly10 tables |CONFIRMED+VERIFIED |approval/effective privileges/read0 |Backend Owner |BE08/09 |
| DEC08 |Separate generated migration secrets outside Git |CONFIRMED+IMPLEMENTED |ignored files/user-only ACL |Backend Owner |BE08+ |
| DEC09 |Activation only explicit process |CONFIRMED+VERIFIED |normal app no migration variables/logs |Backend Owner |BE08+ |
| DEC10 |public.flyway_schema_history |IMPLEMENTED+VERIFIED |catalog/history |Backend |BE08+ |
| DEC11 |Validate-on-migrate, explicit validate/catalog checks |IMPLEMENTED+VERIFIED |logs/API/assertions |Backend |BE08+ |
| DEC12 |Use initially empty authorized test DB, no reset |VERIFIED |initial inventory/first migrate log |Backend |BE08 |
| DEC13 |Synthetic fixtures in test-only transactions, rollback |VERIFIED |6 tests and final rows0 |Backend |BE08 |
| DEC14 |Nonempty unexpected target: stop, no baseline/reset |IMPLEMENTED policy |README/preflight; injection NOT RUN |Backend |BE08+ |
| DEC15 |Checksum mismatch: stop, no edit/repair/history write |IMPLEMENTED policy |README; injection NOT RUN |Backend |BE08+ |
| DEC16 |Migration failure: inspect state, no cleanup shortcut |IMPLEMENTED policy |README; injection NOT RUN |Backend |BE08+ |
| DEC17 |JPA/repositories deferred, DDLnone/initnever |VERIFIED |unchanged main configs/tests |Backend |BE08/09 |
| DEC18 |Mapping/JPA validate/DML grants later |PENDING future implementation |§29, no entities now |Backend Owner |BE09+ |

Approval does not confirm G1 business decisions. Physical source refinements are not newly approved business policy: FAQ subtopic/active uniqueness, payload hash/canonicalization, staff attribution, composite reply FK, trimmed content cap4000, NULL unknown price/stock, at-most-one active model and training consent flag remain physical schema implementation facts. API/ML length semantics, FAQ matching/hash policy/precision/thresholds/retention remain G1 Pending where recorded.

## 06. Database Environment

Native service postgresql-x64-17 Running before/after; local127.0.0.1:5432, authenticated server17.9. No service/HBA/postgresql.conf/firewall/timezone/global changes. Approved two existing dev/test DBs only; no additional/disposable DB creation, reset or drop.

| Target | Initial | Final | Ownership |
| --- | --- | --- | --- |
| ai_chatbot_test |public only;0 user relations/history |10 business tables +history;27 business indexes;0 sequences;rows0 |DBpostgres, schema pg_database_owner unchanged |
| ai_chatbot_dev |same clean baseline, rechecked just before migrate |same canonical schema/history,rows0 |same owners unchanged |

Outside Git: two new migrator roles, CONNECT/USAGE/CREATE scoped to peer DB/schema, two ignored migration secret files; runtime SELECT on exactly10 business tables after migration. No broad/default grants, no other databases changed.

## 07. Role and Privilege Matrix

| Role | Database | Purpose | Effective privileges | Ownership | Evidence |
| --- | --- | --- | --- | --- | --- |
| postgres |authorized local instance |Provision only |existing admin; create roles/scoped grants |existing DB owner |owner approval, provisioning |
| ai_chatbot_test_migrator |ai_chatbot_test |Flyway/test constraints |LOGIN,CONNECT,public USAGE/CREATE; no admin/DB CREATE/TEMP/membership/peer CONNECT |own V1 tables/indexes/history |catalog/history |
| ai_chatbot_migrator |ai_chatbot_dev |Flyway |same restricted scope, dev only |own V1 objects/history |catalog/history |
| ai_chatbot_test_app |ai_chatbot_test |Normal/test runtime |USAGE +SELECT10 tables; no DML/DDL/history privileges |no migration objects |actual reads/grants inspection |
| ai_chatbot_app |ai_chatbot_dev |Normal runtime |same dev scope |no migration objects |actual reads/grants inspection |

Migrator flags: LOGIN,NOSUPERUSER,NOCREATEDB,NOCREATEROLE,NOREPLICATION,NOBYPASSRLS,NOINHERIT,0 memberships; peer CONNECT=false. Runtime roles retain corresponding non-admin flags/0 memberships, schema CREATE=false and no object ownership, therefore no owner-based ALTER/DROP. Runtime history privileges SELECT/INSERT/UPDATE/DELETE/TRUNCATE/REFERENCES/TRIGGER all false. No GRANT ALL or ON ALL TABLES (would include history), no default privileges. Runtime INSERT/UPDATE/DELETE kept Pending to appropriate tasks; no unnecessary sequence grants (V1 has no sequences).

Provisioning used existing process admin credential; CSPRNG32-byte secrets distinct from runtime, libpq SCRAM verifier rather than plaintext SQL. Normal processes never receive admin/migrator passwords. Existing PUBLIC grants on other databases not modified; no claim of server-wide isolation.

## 08. Deliverables and Exact Changed Files

| Path | Action | Purpose |
| --- | --- | --- |
| backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql |Create |canonical original bytes |
| backend/src/main/resources/application-migration.yml |Create |explicit Flyway mode/safety, no HTTP |
| backend/.env.example |Modify |safe migration variable names/empty secrets |
| backend/src/test/resources/database/canonical-v1-manifest.json |Create |source-derived expected schema with SHA |
| backend/src/test/java/io/github/ltacode/aichatbot/database/CanonicalSchemaManifest.java |Create |test-only catalog comparison helper |
| backend/src/test/java/io/github/ltacode/aichatbot/database/FlywayMigrationIT.java |Create |12 migration/metadata/privilege/constraint tests |
| backend/src/test/java/io/github/ltacode/aichatbot/database/PostgreSqlConnectionIT.java |Modify |retain8 regressions; migrated-schema precondition |
| backend/README.md |Modify affected sections |runbook/current state/tests/policy |
| docs/backend/BE-08-flyway-migration-decisions.md |Create/update |this evidence record |

Exact9 paths, all within prompt allowlist. Existing base/local/test configs,3 foundation classes, production Java, POM, wrapper and .gitignore unchanged. No provisioning framework/script needed. Secret files/target reports not Git deliverables.

| Deliverable | Description | File/runtime evidence | Status |
| --- | --- | --- | --- |
| D01–D03 |Canonical provenance/checksum |§04 +SQL bytes |PASS |
| D04–D07 |Identity/ownership/strategy/config/V1 |§05–09 |PASS |
| D08–D10 |Dev/test migration/history |§10–11/19 |PASS |
| D11–D15 |Schema/table/column/constraint/index inventory |§12–15 +manifest |PASS |
| D16–D19 |Runtime rights/rerun/validate/critical smoke |§16–18 |PASS |
| D20–D24 |Regressions/template/README/record/build |§20–21 +files |PASS |
| D25–D26 |One commit/remote push |§27/final response after snapshot |NOT RUN pre-commit |
| D27 |Final implementation report |this30-section record +final Git report |Prepared before publication |

## 09. Flyway Configuration

Primary strategy A: Spring Boot auto-configuration in explicit short-lived migration profile, combine test/migration or local/migration. Existing Flyway dependencies, no CLI plugin or custom production migration class. Normal local/test keep spring.flyway.enabled=false and require runtime DB vars only.

| Property | Migration value | Rationale |
| --- | --- | --- |
| spring.main.web-application-type |none |short-lived migration process, no HTTP server |
| spring.flyway.enabled |true |explicit profile only |
| url |DB_URL |same target as runtime, no separate URL drift |
| user/password |FLYWAY_USER/FLYWAY_PASSWORD |separate required nonblank external secret convention |
| locations |classpath:db/migration |one canonical V1, no seed |
| default-schema/schemas/table |public/public/flyway_schema_history |existing schema/technical history |
| create-schemas |false |do not create schema automatically |
| validate-on-migrate / naming |true /true |migration checks enabled |
| clean-disabled |true |no clean |
| baseline-on-migrate/out-of-order |false/false |no unsafe bypass |
| fail-on-missing-locations |true |fail wrong classpath/location |

Property names checked against [Spring Boot3.5 migration properties](https://docs.spring.io/spring-boot/3.5/appendix/application-properties/index.html) and actual version. Normal runtime has no Flyway bean, ORM/repositories remain deferred, ddl-auto none, SQL init never. Migration process briefly holds runtime+Flyway credentials; separation is process lifecycle, not a claim of absolute in-process credential isolation.

## 10. Clean Test Database Migration

Immediately before execution: exact ai_chatbot_test/ai_chatbot_test_migrator/public/server17.9 verified;0 user relations/history; source/JAR bytes SHA match. No V1 executed by psql.

Command from backend, credentials injected only via process env from .env.test and .env.migration.test:
`java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration`.

Actual25/11/2026 16:10:53–55, exit0, process3.247s; Flyway “Empty Schema”, creates history, applies1 migration, nowv1; Flyway execution78ms. Runtime verifier also reports result1/test runtime identity, then Hikari shutdown complete. Evidence: target/be08-test-initial-migrate.log (redacted/secret-scanned). This is clean first migration evidence; later suite reruns do not recreate that condition.

## 11. Flyway History

| Field | Test | Development |
| --- | --- | --- |
| installed_rank /version |1 /1 |1 /1 |
| description/type/script |init ai chatbot /SQL /V1__init_ai_chatbot.sql |same |
| checksum |159877715 |159877715 |
| installed_by |ai_chatbot_test_migrator |ai_chatbot_migrator |
| installed_on (DB representation) |2026-11-25T16:10:55.029464 |2026-11-25T16:17:40.971313 |
| execution_time |78ms |69ms |
| success |true |true |

Exactly1 successful versioned SQL V1 in each, no failed/unexpected V2. History location public.flyway_schema_history; technical table not counted as business data. Checksum validated by Flyway against canonical resource; SHA256 file provenance is distinct from Flyway CRC checksum. History never edited manually.

## 12. Table Verification

| Expected table | Actual table | Column verification | Status |
| --- | --- | --- | --- |
| customer_sessions | customer_sessions | 4 columns; full metadata checked | PASS |
| staff_users | staff_users | 6 columns; full metadata checked | PASS |
| conversations | conversations | 7 columns; full metadata checked | PASS |
| messages | messages | 10 columns; full metadata checked | PASS |
| model_versions | model_versions | 6 columns; full metadata checked | PASS |
| intent_predictions | intent_predictions | 7 columns; full metadata checked | PASS |
| products | products | 10 columns; full metadata checked | PASS |
| faqs | faqs | 7 columns; full metadata checked | PASS |
| handoff_events | handoff_events | 6 columns; full metadata checked | PASS |
| training_examples | training_examples | 7 columns; full metadata checked | PASS |

History is the11th technical table, checked separately. Actual schemas/routines/types not expanded beyond source objects;0 application sequences. All business row counts0 at final inspection.

## 13. Column Verification

70 columns in source-derived JSON manifest; expected/source rows below matched test catalog and full dev/test semantic snapshot. format_type compares UUID/TIMESTAMPTZ/BIGINT/INTEGER/NUMERIC precision-scale/JSONB/VARCHAR/CHAR length; order and NOT NULL/default checked too. Default expressions are cast to expected column type before comparison to normalize equivalent catalog casts. No entity mapping inference.

| Column | Expected type | Actual type | Expected/actual nullability | Expected/actual default | Status |
| --- | --- | --- | --- | --- | --- |
| customer_sessions.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| customer_sessions.public_token_hash | `character varying(128)` | `character varying(128)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| customer_sessions.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| customer_sessions.expires_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| staff_users.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| staff_users.email | `character varying(255)` | `character varying(255)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| staff_users.password_hash | `character varying(255)` | `character varying(255)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| staff_users.role | `character varying(20)` | `character varying(20)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| staff_users.is_active | `boolean` | `boolean` | NOT NULL / NOT NULL | `TRUE` / `true` | PASS |
| staff_users.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| conversations.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| conversations.customer_session_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| conversations.assigned_staff_id | `uuid` | `uuid` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| conversations.status | `character varying(24)` | `character varying(24)` | NOT NULL / NOT NULL | `'BOT_ACTIVE'` / `'BOT_ACTIVE'::character varying` | PASS |
| conversations.last_message_seq | `bigint` | `bigint` | NOT NULL / NOT NULL | `0` / `0` | PASS |
| conversations.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| conversations.updated_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| messages.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| messages.conversation_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| messages.replied_to_message_id | `uuid` | `uuid` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| messages.client_message_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| messages.sequence_no | `bigint` | `bigint` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| messages.sender_type | `character varying(16)` | `character varying(16)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| messages.sender_staff_user_id | `uuid` | `uuid` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| messages.content | `text` | `text` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| messages.request_payload_hash | `character(64)` | `character(64)` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| messages.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| model_versions.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| model_versions.version | `character varying(40)` | `character varying(40)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| model_versions.training_dataset_hash | `character varying(128)` | `character varying(128)` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| model_versions.metrics_json | `jsonb` | `jsonb` | NOT NULL / NOT NULL | `'{}'::JSONB` / `'{}'::jsonb` | PASS |
| model_versions.active | `boolean` | `boolean` | NOT NULL / NOT NULL | `FALSE` / `false` | PASS |
| model_versions.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| intent_predictions.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| intent_predictions.message_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| intent_predictions.model_version_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| intent_predictions.intent_code | `character varying(40)` | `character varying(40)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| intent_predictions.confidence | `numeric(6,5)` | `numeric(6,5)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| intent_predictions.decision | `character varying(20)` | `character varying(20)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| intent_predictions.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| products.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| products.sku | `character varying(80)` | `character varying(80)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| products.name | `character varying(255)` | `character varying(255)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| products.category | `character varying(120)` | `character varying(120)` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| products.price | `numeric(12,2)` | `numeric(12,2)` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| products.stock_qty | `integer` | `integer` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| products.attributes_json | `jsonb` | `jsonb` | NOT NULL / NOT NULL | `'{}'::JSONB` / `'{}'::jsonb` | PASS |
| products.is_active | `boolean` | `boolean` | NOT NULL / NOT NULL | `TRUE` / `true` | PASS |
| products.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| products.updated_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| faqs.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| faqs.intent_code | `character varying(40)` | `character varying(40)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| faqs.subtopic | `character varying(80)` | `character varying(80)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| faqs.question | `text` | `text` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| faqs.answer_template | `text` | `text` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| faqs.is_active | `boolean` | `boolean` | NOT NULL / NOT NULL | `TRUE` / `true` | PASS |
| faqs.updated_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| handoff_events.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| handoff_events.conversation_id | `uuid` | `uuid` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| handoff_events.staff_user_id | `uuid` | `uuid` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| handoff_events.reason | `character varying(100)` | `character varying(100)` | NULL allowed / NULL allowed | `NULL` / `NULL` | PASS |
| handoff_events.event_type | `character varying(24)` | `character varying(24)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| handoff_events.created_at | `timestamp with time zone` | `timestamp with time zone` | NOT NULL / NOT NULL | `CURRENT_TIMESTAMP` / `CURRENT_TIMESTAMP` | PASS |
| training_examples.id | `uuid` | `uuid` | NOT NULL / NOT NULL | `gen_random_uuid()` / `gen_random_uuid()` | PASS |
| training_examples.text | `text` | `text` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| training_examples.intent_code | `character varying(40)` | `character varying(40)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| training_examples.split | `character varying(12)` | `character varying(12)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| training_examples.source_type | `character varying(20)` | `character varying(20)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |
| training_examples.consent_verified | `boolean` | `boolean` | NOT NULL / NOT NULL | `FALSE` / `false` | PASS |
| training_examples.dataset_version | `character varying(40)` | `character varying(40)` | NOT NULL / NOT NULL | `NULL` / `NULL` | PASS |

CanonicalSchemaManifest uses PostgreSQL EXPLAIN(VERBOSE,FORMAT JSON) without ANALYZE to normalize expected/source and actual expressions with the same parser/type resolution. This performs no DDL and does not execute expressions or write business data. Plan Output comparison preserves expression semantics and avoids fragile removal of parentheses/casts. JSON manifest is regenerated from reviewed source before final validation and tied to SQL SHA.

## 14. Constraint Verification

| Type | Expected from source | Actual | Definitions/validated state | Status |
| --- | --- | --- | --- | --- |
| Primary keys |10 |10 |UUID id keys; supporting indexes |PASS |
| Foreign keys |9 |9 |ordered columns/targets/RESTRICT/NO ACTION/validated/not deferrable |PASS |
| UNIQUE table constraints |7 |7 |ordered key columns |PASS |
| CHECK |37 |37 |all source expressions vs catalog EXPLAIN outputs |PASS |
| Total |63 |63 |excluding technical history |PASS |

Kinds: p=PK,f=FK,u=UNIQUE,c=CHECK. Source manifest lists each expected name/type/columns/expression; actual full definitions below. Dev/test definitions identical after ownership differences normalized.

| Table | Constraint | Kind | Actual definition, matched source | Status |
| --- | --- | --- | --- | --- |
| customer_sessions | customer_sessions_pkey | p | `PRIMARY KEY (id)` | PASS |
| customer_sessions | customer_sessions_public_token_hash_key | u | `UNIQUE (public_token_hash)` | PASS |
| customer_sessions | ck_customer_sessions_token_hash | c | `CHECK (public_token_hash::text ~ '^[0-9a-f]{64}$'::text)` | PASS |
| customer_sessions | ck_customer_sessions_expiry | c | `CHECK (expires_at > created_at)` | PASS |
| staff_users | staff_users_pkey | p | `PRIMARY KEY (id)` | PASS |
| staff_users | ck_staff_users_email | c | `CHECK (email::text = btrim(email::text) AND email::text <> ''::text)` | PASS |
| staff_users | ck_staff_users_password_hash | c | `CHECK (btrim(password_hash::text) <> ''::text)` | PASS |
| staff_users | ck_staff_users_role | c | `CHECK (role::text = ANY (ARRAY['STAFF'::character varying, 'ADMIN'::character varying]::text[]))` | PASS |
| conversations | conversations_pkey | p | `PRIMARY KEY (id)` | PASS |
| conversations | conversations_customer_session_id_fkey | f | `FOREIGN KEY (customer_session_id) REFERENCES customer_sessions(id) ON DELETE RESTRICT` | PASS |
| conversations | conversations_assigned_staff_id_fkey | f | `FOREIGN KEY (assigned_staff_id) REFERENCES staff_users(id) ON DELETE RESTRICT` | PASS |
| conversations | ck_conversations_status | c | `CHECK (status::text = ANY (ARRAY['BOT_ACTIVE'::character varying, 'WAITING_AGENT'::character varying, 'AGENT_ACTIVE'::character varying, 'CLOSED'::character varying]::text[]))` | PASS |
| conversations | ck_conversations_seq | c | `CHECK (last_message_seq >= 0)` | PASS |
| conversations | ck_conversations_assignee | c | `CHECK (status::text = 'AGENT_ACTIVE'::text AND assigned_staff_id IS NOT NULL OR (status::text = ANY (ARRAY['BOT_ACTIVE'::character varying, 'WAITING_AGENT'::character varying]::text[])) AND assigned_staff_id IS NULL OR status::text = 'CLOSED'::text)` | PASS |
| conversations | ck_conversations_dates | c | `CHECK (updated_at >= created_at)` | PASS |
| messages | messages_pkey | p | `PRIMARY KEY (id)` | PASS |
| messages | messages_conversation_id_fkey | f | `FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE RESTRICT` | PASS |
| messages | messages_sender_staff_user_id_fkey | f | `FOREIGN KEY (sender_staff_user_id) REFERENCES staff_users(id) ON DELETE RESTRICT` | PASS |
| messages | uq_messages_conversation_seq | u | `UNIQUE (conversation_id, sequence_no)` | PASS |
| messages | uq_messages_conversation_client | u | `UNIQUE (conversation_id, client_message_id)` | PASS |
| messages | uq_messages_conversation_id | u | `UNIQUE (conversation_id, id)` | PASS |
| messages | ck_messages_seq | c | `CHECK (sequence_no > 0)` | PASS |
| messages | ck_messages_sender | c | `CHECK (sender_type::text = ANY (ARRAY['CUSTOMER'::character varying, 'BOT'::character varying, 'STAFF'::character varying, 'SYSTEM'::character varying]::text[]))` | PASS |
| messages | ck_messages_staff_attribution | c | `CHECK (sender_type::text = 'STAFF'::text AND sender_staff_user_id IS NOT NULL OR sender_type::text <> 'STAFF'::text AND sender_staff_user_id IS NULL)` | PASS |
| messages | ck_messages_content | c | `CHECK (length(btrim(content)) >= 1 AND length(btrim(content)) <= 4000)` | PASS |
| messages | ck_messages_payload_hash | c | `CHECK (request_payload_hash IS NULL OR request_payload_hash ~ '^[0-9a-f]{64}$'::text)` | PASS |
| messages | ck_messages_customer_hash | c | `CHECK (sender_type::text <> 'CUSTOMER'::text OR request_payload_hash IS NOT NULL)` | PASS |
| messages | fk_messages_reply_same_conversation | f | `FOREIGN KEY (conversation_id, replied_to_message_id) REFERENCES messages(conversation_id, id) ON DELETE RESTRICT` | PASS |
| model_versions | model_versions_pkey | p | `PRIMARY KEY (id)` | PASS |
| model_versions | model_versions_version_key | u | `UNIQUE (version)` | PASS |
| model_versions | ck_model_versions_version | c | `CHECK (btrim(version::text) <> ''::text)` | PASS |
| model_versions | ck_model_versions_metrics | c | `CHECK (jsonb_typeof(metrics_json) = 'object'::text)` | PASS |
| intent_predictions | intent_predictions_pkey | p | `PRIMARY KEY (id)` | PASS |
| intent_predictions | intent_predictions_message_id_key | u | `UNIQUE (message_id)` | PASS |
| intent_predictions | intent_predictions_message_id_fkey | f | `FOREIGN KEY (message_id) REFERENCES messages(id) ON DELETE RESTRICT` | PASS |
| intent_predictions | intent_predictions_model_version_id_fkey | f | `FOREIGN KEY (model_version_id) REFERENCES model_versions(id) ON DELETE RESTRICT` | PASS |
| intent_predictions | ck_intent_predictions_intent | c | `CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[]))` | PASS |
| intent_predictions | ck_intent_predictions_confidence | c | `CHECK (confidence >= 0::numeric AND confidence <= 1::numeric)` | PASS |
| intent_predictions | ck_intent_predictions_decision | c | `CHECK (decision::text = ANY (ARRAY['AUTO_REPLY'::character varying, 'HANDOFF'::character varying, 'CLARIFY'::character varying]::text[]))` | PASS |
| products | products_pkey | p | `PRIMARY KEY (id)` | PASS |
| products | products_sku_key | u | `UNIQUE (sku)` | PASS |
| products | ck_products_sku | c | `CHECK (btrim(sku::text) <> ''::text)` | PASS |
| products | ck_products_name | c | `CHECK (btrim(name::text) <> ''::text)` | PASS |
| products | ck_products_price | c | `CHECK (price IS NULL OR price >= 0::numeric)` | PASS |
| products | ck_products_stock | c | `CHECK (stock_qty IS NULL OR stock_qty >= 0)` | PASS |
| products | ck_products_attributes | c | `CHECK (jsonb_typeof(attributes_json) = 'object'::text)` | PASS |
| products | ck_products_dates | c | `CHECK (updated_at >= created_at)` | PASS |
| faqs | faqs_pkey | p | `PRIMARY KEY (id)` | PASS |
| faqs | ck_faqs_intent | c | `CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[]))` | PASS |
| faqs | ck_faqs_subtopic | c | `CHECK (btrim(subtopic::text) <> ''::text)` | PASS |
| faqs | ck_faqs_content | c | `CHECK (btrim(question) <> ''::text AND btrim(answer_template) <> ''::text)` | PASS |
| handoff_events | handoff_events_pkey | p | `PRIMARY KEY (id)` | PASS |
| handoff_events | handoff_events_conversation_id_fkey | f | `FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE RESTRICT` | PASS |
| handoff_events | handoff_events_staff_user_id_fkey | f | `FOREIGN KEY (staff_user_id) REFERENCES staff_users(id) ON DELETE RESTRICT` | PASS |
| handoff_events | ck_handoff_events_type | c | `CHECK (event_type::text = ANY (ARRAY['REQUESTED'::character varying, 'CLAIMED'::character varying, 'RETURNED'::character varying, 'CLOSED'::character varying]::text[]))` | PASS |
| handoff_events | ck_handoff_events_actor | c | `CHECK ((event_type::text <> ALL (ARRAY['CLAIMED'::character varying, 'RETURNED'::character varying]::text[])) OR staff_user_id IS NOT NULL)` | PASS |
| training_examples | training_examples_pkey | p | `PRIMARY KEY (id)` | PASS |
| training_examples | ck_training_examples_text | c | `CHECK (btrim(text) <> ''::text)` | PASS |
| training_examples | ck_training_examples_intent | c | `CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[]))` | PASS |
| training_examples | ck_training_examples_split | c | `CHECK (split::text = ANY (ARRAY['train'::character varying, 'val'::character varying, 'test'::character varying]::text[]))` | PASS |
| training_examples | ck_training_examples_source | c | `CHECK (source_type::text = ANY (ARRAY['synthetic'::character varying, 'permitted_real'::character varying]::text[]))` | PASS |
| training_examples | ck_training_examples_permission | c | `CHECK (source_type::text <> 'permitted_real'::text OR consent_verified IS TRUE)` | PASS |
| training_examples | ck_training_examples_dataset | c | `CHECK (btrim(dataset_version::text) <> ''::text)` | PASS |

Composite messages(conversation_id,replied_to_message_id) FK retained; message seq/client UUID uniqueness retained. CHECK/UNIQUE do not implement terminal states, concurrent claim, idempotent replay/HTTP409, model activation transaction, consent evidence or correct ML decisions.

## 15. Index Verification

10 explicit indexes +17 PK/UNIQUE supporting indexes =27 business indexes. History supporting indexes excluded. Keys/order/DESC/NULL ordering, uniqueness, B-tree method, expressions, predicates, valid/ready all checked. Source and catalog predicates/expressions normalized using same read-only EXPLAIN comparison.

| Index | Type | Actual definition, matched expected keys/expression/predicate | Status |
| --- | --- | --- | --- |
| uq_staff_users_email_ci | UNIQUE / btree | `CREATE UNIQUE INDEX uq_staff_users_email_ci ON public.staff_users USING btree (lower((email)::text))` | PASS |
| ix_conversations_status_updated | regular / btree | `CREATE INDEX ix_conversations_status_updated ON public.conversations USING btree (status, updated_at DESC)` | PASS |
| ix_conversations_session_created | regular / btree | `CREATE INDEX ix_conversations_session_created ON public.conversations USING btree (customer_session_id, created_at DESC)` | PASS |
| ix_messages_replied_to | regular / btree | `CREATE INDEX ix_messages_replied_to ON public.messages USING btree (replied_to_message_id) WHERE (replied_to_message_id IS NOT NULL)` | PASS |
| uq_model_versions_single_active | UNIQUE / btree | `CREATE UNIQUE INDEX uq_model_versions_single_active ON public.model_versions USING btree ((1)) WHERE (active IS TRUE)` | PASS |
| ix_intent_predictions_model | regular / btree | `CREATE INDEX ix_intent_predictions_model ON public.intent_predictions USING btree (model_version_id)` | PASS |
| ix_products_active_category_price | regular / btree | `CREATE INDEX ix_products_active_category_price ON public.products USING btree (category, price) WHERE (is_active IS TRUE)` | PASS |
| uq_faqs_active_intent_subtopic | UNIQUE / btree | `CREATE UNIQUE INDEX uq_faqs_active_intent_subtopic ON public.faqs USING btree (intent_code, subtopic) WHERE (is_active IS TRUE)` | PASS |
| ix_handoff_events_conversation_created | regular / btree | `CREATE INDEX ix_handoff_events_conversation_created ON public.handoff_events USING btree (conversation_id, created_at DESC)` | PASS |
| ix_training_examples_dataset_split | regular / btree | `CREATE INDEX ix_training_examples_dataset_split ON public.training_examples USING btree (dataset_version, split, intent_code)` | PASS |

| Table | Supporting index | Constraint | Actual state | Status |
| --- | --- | --- | --- | --- |
| conversations | conversations_pkey | conversations_pkey | unique, valid, ready | PASS |
| customer_sessions | customer_sessions_pkey | customer_sessions_pkey | unique, valid, ready | PASS |
| customer_sessions | customer_sessions_public_token_hash_key | customer_sessions_public_token_hash_key | unique, valid, ready | PASS |
| faqs | faqs_pkey | faqs_pkey | unique, valid, ready | PASS |
| handoff_events | handoff_events_pkey | handoff_events_pkey | unique, valid, ready | PASS |
| intent_predictions | intent_predictions_message_id_key | intent_predictions_message_id_key | unique, valid, ready | PASS |
| intent_predictions | intent_predictions_pkey | intent_predictions_pkey | unique, valid, ready | PASS |
| messages | messages_pkey | messages_pkey | unique, valid, ready | PASS |
| model_versions | model_versions_pkey | model_versions_pkey | unique, valid, ready | PASS |
| model_versions | model_versions_version_key | model_versions_version_key | unique, valid, ready | PASS |
| products | products_pkey | products_pkey | unique, valid, ready | PASS |
| products | products_sku_key | products_sku_key | unique, valid, ready | PASS |
| staff_users | staff_users_pkey | staff_users_pkey | unique, valid, ready | PASS |
| training_examples | training_examples_pkey | training_examples_pkey | unique, valid, ready | PASS |
| messages | uq_messages_conversation_client | uq_messages_conversation_client | unique, valid, ready | PASS |
| messages | uq_messages_conversation_id | uq_messages_conversation_id | unique, valid, ready | PASS |
| messages | uq_messages_conversation_seq | uq_messages_conversation_seq | unique, valid, ready | PASS |

No indexes added for speculative performance tuning. Single active model index means at most one, not at least one; active FAQ uniqueness includes intent+subtopic, not intent alone.

## 16. Constraint Smoke Tests

| Test | Synthetic fixture | Expected/actual SQLSTATE | Actual constraint/index | Rollback | Status |
| --- | --- | --- | --- | --- | --- |
| Duplicate SKU |two products,same random SKU |23505 |products_sku_key |verified0 rows |PASS |
| Missing FK |conversation/random missing session UUID |23503 |conversations_customer_session_id_fkey |verified |PASS |
| Negative price |product valid SKU/name,price-1 |23514 |ck_products_price |verified |PASS |
| Cross-conversation reply |session,2 conversations,message/reply across them |23503 |fk_messages_reply_same_conversation |verified |PASS |
| Second active model |two distinct synthetic versions,active true |23505 |uq_model_versions_single_active |verified |PASS |
| Duplicate active FAQ |same intent/random subtopic |23505 |uq_faqs_active_intent_subtopic |verified |PASS |

Only ai_chatbot_test_migrator inserts fixtures, transactions autoCommitfalse. Exact PSQLException SQLSTATE and constraint name asserted; finally rollback after aborted transaction, no further statements before rollback. New runtime connection confirms all10 tables rows0 after each fixture. No personal data/passwords/demo seed/staff account/model activation persisted. Not BE-11 full integrity/concurrency coverage.

## 17. Runtime Role Access

Both runtime roles execute real SELECT count on each of10 tables, all0. Each table SELECT true; INSERT/UPDATE/DELETE/TRUNCATE/REFERENCES/TRIGGER false; all object owners are respective migrators, runtime schema CREATE false. History all privileges false including SELECT; metadata inspection by catalog remains available. Owner-based ALTER/DROP unavailable (no ownership/membership). Dev/test peer CONNECT false; existing negative JDBC test confirms test→dev42501. Migrator peer CONNECT false too. No admin/migrator fallback for app reads.

## 18. Migration Validate and Rerun

FlywayMigrationIT.validatesAppliedMigration calls validateWithResult(), validationSuccessful=true, source checksum matched, exact successful V1 metadata inspected. Separate rerun test takes history/catalog before, calls Flyway.migrate(), migrationsExecuted=0, compares both snapshots unchanged, then validates again. Logs: schema1 up-to-date/no migration necessary. Schema catalog checks are separate from Flyway validate; validate alone does not prove no manual drift.

Programmatic Flyway test API validates the same classpath V1/configured public target as primary Boot profile, not a separate production migration mechanism. Normal runtime Flyway disabled, rerun requires explicit migration command/test. No V1 raw SQL rerun, IF NOT EXISTS rewrite, clean, repair or baseline.

## 19. Development Migration

Only after12 migration tests passed and schema/constraints/indexes/runtime test checks succeeded. Rechecked dev target ai_chatbot_dev/ai_chatbot_migrator/public, clean catalog0, canonical/JAR SHA. Command:
`java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,migration`
with only approved dev/runtime+migration environment files.

Actual16:17:39–41, exit0, process2.536s; Flyway V1 applied,69ms; verifier SQL1 as ai_chatbot_app, pool shutdown. Evidence target/be08-dev-initial-migrate.log. Dev SELECT granted on exactly10 named business tables. Full read-only catalog query uses same schema snapshot as test; after mapping table owner names only, dev/test JSON identical: table/column/default/constraint/index definitions same. History timestamps/installed_by differ as expected, checksum/version/script equal. Final0 business rows/0 sequences; no dev constraint fixtures.

## 20. Automated Test Results

| Group/class | Discovered | Executed | Passed | Failed | Errors | Skipped |
| --- | --- | --- | --- | --- | --- | --- |
| ApplicationContextTest |3 |3 |3 |0 |0 |0 |
| LocalFoundationContextTest |1 |1 |1 |0 |0 |0 |
| HealthEndpointTest |4 |4 |4 |0 |0 |0 |
| DatabaseConfigurationTest |9 |9 |9 |0 |0 |0 |
| PostgreSqlConnectionIT |8 |8 |8 |0 |0 |0 |
| FlywayMigrationIT |12 |12 |12 |0 |0 |0 |
| Total unique |37 |37 |37 |0 |0 |0 |

Surefire17, Failsafe20.8 original connection tests retained, only empty-schema precondition replaced with migrated11-table state and after-inventory unchanged assertion retained. Foundation/config/health classes untouched. Test helper not a JUnit test.6 constraint negatives subset of12, not added again.150 validation scenarios below include manual/static checks, not150 automated tests. Reports target/surefire-reports and target/failsafe-reports. Repeated runs/preflight counts not added to37.

Earlier development: SQLException AssertJ overload ambiguous fixed explicit Throwable cast; CHECK fixture invalid conversation status hit assignee before status (two constraints), changed fixture to negative product price violating exactly one named CHECK. Failures recorded/fixed, no weakened assertion/ignored/skipped test. Initial37 CHECK extraction corrected reference36 without editing SQL. Mockito/JDK25 dynamic-agent warning retained.

## 21. Build Validation

| Command, from backend | Exit | Actual result | Duration |
| --- | --- | --- | --- |
| mvnw.cmd -B -ntp clean verify, no DB/Flyway vars |0 |17 tests,release21,repackage |10.724s |
| mvnw.cmd -B -ntp -Ppostgres-it clean verify, test5 vars |0 |17 Surefire+20 Failsafe=37 pass |15.609s |
| mvnw.cmd -B -ntp -Ppostgres-it -Dit.test=FlywayMigrationIT verify |0 |17 default+12 selected migration tests |11.458s |
| dependency:tree help:effective-pom, target output files |0 |baseline resolved/compiler21 |1.767s |

Full source compile3 production +7 test sources. Artifact backend/target/chatbot-backend-0.1.0.jar; class major65, canonical SQL bytes packaged. No skipTests/ignoreFailure, no DB credentials in -D/CLI. Actual pre-clean migration evidence preserved/restored as generated files without overwriting latest reports; target ignored. No generated artifacts staged.

## 22. Application Runtime Verification

Normal command `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local`, SERVER_PORT18087. Load only3 runtime DB vars; remove FLYWAY_USER/PASSWORD and SPRING_FLYWAY_USER/PASSWORD in command process. Both migration variable presence booleans false; no migration profile/Flyway execution.

| Stage | Actual observation | Status |
| --- | --- | --- |
| Startup1 |16:22:01,PID33044,local,1.927s |PASS |
| SQL1 |16:22:02,result1,ai_chatbot_dev/ai_chatbot_app |PASS |
| Health1 |16:22:27,HTTP200,application/json,exact {"status":"UP"} |PASS |
| Shutdown1 |16:22:32,Ctrl+C,graceful+Hikari complete |PASS |
| Startup2 |16:22:38,PID26560,same normal configuration,1.835s |PASS |
| Reconnect |16:22:40,same SQL1/runtime identity |PASS |
| Health2 |16:22:59,HTTP200,exact same body |PASS |
| Final shutdown |16:23:03,graceful+Hikari complete |PASS |
| Host final check |both PIDs absent,18087 no listener,PG service Running |PASS |
| DB after restart |same single V1/history/schema,all business rows0 |PASS |

PTY Ctrl+C status1 is intentional interruption; application shutdown logs and PID/port checks verify graceful closure. No database restart/failover claim. Health source/contract unchanged: process HTTP only, not DB/ML/schema readiness.

## 23. Acceptance Criteria Results

Pre-commit snapshot: **111 PASS,0 FAIL/PARTIAL/BLOCKED,3 NOT RUN (AC108–110 Git publication),0 N/A**. Final report resolves those3 with actual commit/push/remote evidence. Java21/remote/failure injection NOT RUN limitations are separate scope items, not fabricated acceptance failures or PASS.

| AC ID | Status | Evidence | Notes/source criterion |
| --- | --- | --- | --- |
| AC-01 | PASS | §02–03: repo/branch/BE-07; unchanged baseline/effective build. | Repository identity được xác minh. |
| AC-02 | PASS | §02–03: repo/branch/BE-07; unchanged baseline/effective build. | Branch feature/backend. |
| AC-03 | PASS | §02–03: repo/branch/BE-07; unchanged baseline/effective build. | BE-07 dependency được xác minh. |
| AC-04 | PASS | §02–03: repo/branch/BE-07; unchanged baseline/effective build. | Technology baseline được bảo toàn. |
| AC-05 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Canonical V1 có thể truy cập. |
| AC-06 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Canonical V1 có provenance rõ ràng. |
| AC-07 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Source SHA-256 được ghi nhận. |
| AC-08 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Migration file khớp canonical source. |
| AC-09 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Migration filename đúng. |
| AC-10 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Migration location đúng. |
| AC-11 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Không duplicate migration version. |
| AC-12 | PASS | §04:source/destination SHA/bytes/naming; no changes after applied. | Không chỉnh sửa V1 đã áp dụng. |
| AC-13 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Migration target được xác minh. |
| AC-14 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Test database clean state được xác minh trước initial migration hoặc có clean database evidence thay thế hợp lệ. |
| AC-15 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Migration execution strategy rõ ràng. |
| AC-16 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Migration identity được xác định. |
| AC-17 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Migration permissions được xác minh. |
| AC-18 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Runtime role không dùng superuser. |
| AC-19 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Provisioning administrator không dùng làm runtime account. |
| AC-20 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Runtime role không có quyền DDL ngoài policy. |
| AC-21 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Runtime role không có quyền chỉnh migration history. |
| AC-22 | PASS | §05–07/17: approved targets/roles/ownership/least privileges. | Development/test isolation được giữ. |
| AC-23 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Không hard-code credentials. |
| AC-24 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Không commit secrets. |
| AC-25 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Flyway dependencies tương thích. |
| AC-26 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Flyway configuration phù hợp strategy. |
| AC-27 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Migration validation được giữ. |
| AC-28 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Clean bị disable theo policy. |
| AC-29 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Không dùng baseline-on-migrate để che giấu non-empty database. |
| AC-30 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Không dùng repair để bỏ qua mismatch. |
| AC-31 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | Hibernate không tạo schema. |
| AC-32 | PASS | §09/25: required external credentials, safety properties, unchanged ORM/SQL guards. | SQL initialization không tạo schema/seed ngoài scope. |
| AC-33 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | Flyway V1 thực sự chạy trên PostgreSQL. |
| AC-34 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | Test database migration thành công. |
| AC-35 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | Successful V1 history record tồn tại. |
| AC-36 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | History script name đúng. |
| AC-37 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | History checksum hợp lệ. |
| AC-38 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | History migration identity phù hợp. |
| AC-39 | PASS | §10–11: clean test V1 actual success/history/checksum/installed_by. | Không có unexpected migration failure. |
| AC-40 | PASS | §12–13:10-table set and70 columns/source metadata match. | Exact 10-table business set đúng. |
| AC-41 | PASS | §12–13:10-table set and70 columns/source metadata match. | customer_sessions đúng source. |
| AC-42 | PASS | §12–13:10-table set and70 columns/source metadata match. | staff_users đúng source. |
| AC-43 | PASS | §12–13:10-table set and70 columns/source metadata match. | conversations đúng source. |
| AC-44 | PASS | §12–13:10-table set and70 columns/source metadata match. | messages đúng source. |
| AC-45 | PASS | §12–13:10-table set and70 columns/source metadata match. | model_versions đúng source. |
| AC-46 | PASS | §12–13:10-table set and70 columns/source metadata match. | intent_predictions đúng source. |
| AC-47 | PASS | §12–13:10-table set and70 columns/source metadata match. | products đúng source. |
| AC-48 | PASS | §12–13:10-table set and70 columns/source metadata match. | faqs đúng source. |
| AC-49 | PASS | §12–13:10-table set and70 columns/source metadata match. | handoff_events đúng source. |
| AC-50 | PASS | §12–13:10-table set and70 columns/source metadata match. | training_examples đúng source. |
| AC-51 | PASS | §12–13:10-table set and70 columns/source metadata match. | Column definitions đúng source. |
| AC-52 | PASS | §12–13:10-table set and70 columns/source metadata match. | Data types đúng source. |
| AC-53 | PASS | §12–13:10-table set and70 columns/source metadata match. | Nullability đúng source. |
| AC-54 | PASS | §12–13:10-table set and70 columns/source metadata match. | Defaults đúng source. |
| AC-55 | PASS | §12–13:10-table set and70 columns/source metadata match. | Numeric precision/scale đúng source. |
| AC-56 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Primary keys đúng source. |
| AC-57 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Foreign keys đúng source. |
| AC-58 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Foreign key delete policies đúng source. |
| AC-59 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | UNIQUE constraints đúng source. |
| AC-60 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | CHECK constraints đúng source. |
| AC-61 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Index inventory đúng source. |
| AC-62 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Index columns/order đúng source. |
| AC-63 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Partial index predicates đúng source. |
| AC-64 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Expression index expressions đúng source. |
| AC-65 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Message sequence uniqueness được bảo toàn. |
| AC-66 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Message idempotency uniqueness được bảo toàn. |
| AC-67 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Composite reply foreign key được bảo toàn. |
| AC-68 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Conversation state/assignee constraints được bảo toàn. |
| AC-69 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Sender attribution constraints được bảo toàn. |
| AC-70 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Sáu intent labels được bảo toàn. |
| AC-71 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Single active model constraint được bảo toàn. |
| AC-72 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Active FAQ intent/subtopic constraint được bảo toàn. |
| AC-73 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Product NULL semantics được bảo toàn. |
| AC-74 | PASS | §14–15:all63 constraints/27 indexes, canonical definitions and semantics preserved. | Training consent constraint được bảo toàn. |
| AC-75 | PASS | §16:6 synthetic test-only violations/expected states+constraint, complete rollback. | Selected constraint smoke tests được thực thi. |
| AC-76 | PASS | §16:6 synthetic test-only violations/expected states+constraint, complete rollback. | Constraint test failures đúng nguyên nhân. |
| AC-77 | PASS | §16:6 synthetic test-only violations/expected states+constraint, complete rollback. | Test fixtures không làm thay đổi development data. |
| AC-78 | PASS | §18:Flyway validate; rerun0 and unchanged history/catalog. | Flyway validate đạt. |
| AC-79 | PASS | §18:Flyway validate; rerun0 and unchanged history/catalog. | Flyway rerun không áp dụng lại V1. |
| AC-80 | PASS | §18:Flyway validate; rerun0 and unchanged history/catalog. | Không tạo duplicate successful V1 record. |
| AC-81 | PASS | §18:Flyway validate; rerun0 and unchanged history/catalog. | Schema inventory ổn định sau rerun. |
| AC-82 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Development migration thành công. |
| AC-83 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Development history hợp lệ. |
| AC-84 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Development schema khớp canonical source. |
| AC-85 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Development/test business schemas tương đương. |
| AC-86 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Runtime role có quyền đọc tables cần thiết. |
| AC-87 | PASS | §17/19:development migration success; schema equivalence;runtime SELECT;rows0. | Không có unintended seed data. |
| AC-88 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Foundation regression coverage được bảo toàn. |
| AC-89 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Default build đạt. |
| AC-90 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | PostgreSQL integration build đạt. |
| AC-91 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Migration tests thực sự chạy. |
| AC-92 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Application khởi động thành công sau migration. |
| AC-93 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Runtime database connectivity được xác minh. |
| AC-94 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Health endpoint giữ nguyên HTTP 200 contract. |
| AC-95 | PASS | §20–22:regressions retained,37 tests pass,normal app twice/SQL1/HTTP200. | Application restart thành công. |
| AC-96 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Backend README được cập nhật. |
| AC-97 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Decision/evidence record đầy đủ. |
| AC-98 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Environment template và ignore rules phù hợp. |
| AC-99 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Không unresolved CRITICAL/HIGH finding cản trở task. |
| AC-100 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Không triển khai Entity/Repository Mapping. |
| AC-101 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Không triển khai demo seed. |
| AC-102 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Không sửa Frontend/ML/Data. |
| AC-103 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Không sửa G1 contracts trái phép. |
| AC-104 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Chỉ allowed files thay đổi. |
| AC-105 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | User files được bảo toàn. |
| AC-106 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | git diff --check đạt. |
| AC-107 | PASS | §08/24–26:README,decision record,scope,self-review,checksums,secret/stage validation. | Staged diff đúng scope và không có secret. |
| AC-108 | NOT RUN pre-commit | §27:NOT RUN at pre-commit snapshot; final report gives actual Git evidence. | Một commit riêng được tạo khi đủ điều kiện. |
| AC-109 | NOT RUN pre-commit | §27:NOT RUN at pre-commit snapshot; final report gives actual Git evidence. | Push đúng feature/backend. |
| AC-110 | NOT RUN pre-commit | §27:NOT RUN at pre-commit snapshot; final report gives actual Git evidence. | Remote commit được xác minh. |
| AC-111 | PASS | §26–30:main unchanged, Pending/NOT RUN separated, no business/BE-09 claims. | Main không bị merge bởi task. |
| AC-112 | PASS | §26–30:main unchanged, Pending/NOT RUN separated, no business/BE-09 claims. | Actual evidence, pending decisions và limitations được phân biệt. |
| AC-113 | PASS | §26–30:main unchanged, Pending/NOT RUN separated, no business/BE-09 claims. | Không tuyên bố business features đã hoàn thành chỉ vì schema tồn tại. |
| AC-114 | PASS | §26–30:main unchanged, Pending/NOT RUN separated, no business/BE-09 claims. | Không tự triển khai BE-09 trở đi. |

### Validation Matrix TC01–TC150

Each objective/precondition/input/expected is the original source scenario; grouped execution commands/methods and evidence above provide actual conditions/results. PASS only for the named validation, not for broader unexecuted failure injection/business behavior. Test category: source/review TC09–18; security TC19–31; config TC32–42; migration TC43–52; metadata TC53–102; constraint SQL TC103–110; lifecycle TC111–116; dev SQL TC117–124; tests/runtime TC125–137; docs/Git remaining.

| TC ID | Objective / expected | Actual/evidence | Status |
| --- | --- | --- | --- |
| TC-01 | Repository đúng. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-02 | Branch feature/backend. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-03 | BE-07 dependency tồn tại. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-04 | Java/Spring/Maven baseline giữ nguyên. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-05 | Flyway dependencies resolve thành công. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-06 | Pre-change foundation tests chạy. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-07 | Pre-change PostgreSQL tests chạy hoặc ghi nhận pre-existing failure. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-08 | User files được bảo toàn. | §02–03/20: Git, BE-07 SHA,17/25 pre-change tests, preserved hashes. | PASS |
| TC-09 | Canonical V1 tìm thấy. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-10 | Source provenance rõ ràng. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-11 | Source checksum được ghi nhận. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-12 | Destination migration khớp source. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-13 | Migration filename đúng. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-14 | Không duplicate migration version. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-15 | Không destructive SQL ngoài scope. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-16 | Không seed trong V1. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-17 | SQL tương thích PostgreSQL thực tế. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-18 | Expected schema manifest được trích xuất từ source. | §04/13–15: ZIP/source SHA; parser manifest; naming/SQL safety and actual metadata. | PASS |
| TC-19 | Development target chính xác. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-20 | Test target chính xác. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-21 | Migration identity đúng. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-22 | Migration role có quyền cần thiết. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-23 | Migration role không có superuser không cần thiết. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-24 | Runtime role không phải superuser. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-25 | Runtime role không có schema CREATE trái policy. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-26 | Runtime role không sở hữu migration objects ngoài policy. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-27 | Runtime role không thể sửa Flyway history theo effective privileges. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-28 | Provisioning administrator không nằm trong runtime configuration. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-29 | Development/test isolation được bảo toàn. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-30 | Credentials không bị hard-code. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-31 | Local secrets không bị track. | §05–07/17/25: approved roles, catalog privileges, isolated secrets and peer CONNECT. | PASS |
| TC-32 | Migration location đúng. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-33 | Versioned migration V1 được discover. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-34 | Flyway hoạt động trong intended mode. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-35 | Foundation test mode không tự chạy migration. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-36 | Validate-on-migrate policy phù hợp. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-37 | Baseline-on-migrate không được bật trái phép. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-38 | Clean disabled. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-39 | Out-of-order không bật trái policy. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-40 | Hibernate ddl-auto=none. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-41 | SQL initialization không tự chạy. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-42 | Không sử dụng H2. | §09: explicit profile; Boot properties; unchanged base guards; no H2. | PASS |
| TC-43 | Initial test database inventory ghi nhận. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-44 | Initial database sạch được xác minh. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-45 | Flyway V1 chạy thực tế. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-46 | Migration execution thành công. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-47 | Flyway history được tạo. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-48 | Successful V1 record tồn tại. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-49 | Migration script name đúng. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-50 | Migration checksum hợp lệ. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-51 | Installed-by identity đúng. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-52 | Không có unexpected failed migration. | §10–11: actual clean test migration; V1 success/checksum159877715/migrator. | PASS |
| TC-53 | Exact business table set đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-54 | customer_sessions đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-55 | staff_users đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-56 | conversations đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-57 | messages đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-58 | model_versions đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-59 | intent_predictions đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-60 | products đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-61 | faqs đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-62 | handoff_events đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-63 | training_examples đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-64 | Flyway history không bị đếm vào 10 business tables. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-65 | Column names đúng canonical manifest. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-66 | UUID columns đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-67 | UUID defaults đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-68 | TIMESTAMPTZ columns đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-69 | BIGINT sequence columns đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-70 | NUMERIC precision/scale đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-71 | JSONB columns đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-72 | VARCHAR/CHAR length đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-73 | Nullability đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-74 | Boolean/default expressions đúng. | §12–13: exact10 business tables/70 columns/defaults/types; manifest assertions. | PASS |
| TC-75 | Primary key inventory đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-76 | Foreign key inventory đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-77 | Foreign key referenced columns đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-78 | Foreign key delete policy đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-79 | UNIQUE constraint inventory đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-80 | CHECK constraint inventory đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-81 | Message conversation/sequence uniqueness tồn tại. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-82 | Message conversation/clientMessageId uniqueness tồn tại. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-83 | Message composite reply foreign key đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-84 | Conversation state/assignee CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-85 | Message sender attribution CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-86 | Customer payload hash CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-87 | Confidence range CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-88 | Product non-negative price/stock CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-89 | FAQ non-empty content/subtopic CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-90 | Training consent CHECK đúng. | §14: all63 constraints; keys/delete actions/validated; CHECK expression plans. | PASS |
| TC-91 | Explicit index inventory đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-92 | Primary/unique supporting indexes tồn tại. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-93 | Staff email LOWER expression unique index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-94 | Conversation status/updated index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-95 | Conversation session/created index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-96 | Replied-to partial index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-97 | Single active model partial unique index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-98 | Intent prediction model index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-99 | Product active/category/price partial index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-100 | FAQ active intent/subtopic partial unique index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-101 | Handoff conversation/created index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-102 | Training dataset/split/intent index đúng. | §15:10 explicit +17 supporting indexes; key order/expression/predicate/validity. | PASS |
| TC-103 | Duplicate unique key bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-104 | Invalid foreign key bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-105 | Invalid CHECK value bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-106 | Cross-conversation message reply bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-107 | Hai active model records bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-108 | Duplicate active FAQ intent/subtopic bị từ chối. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-109 | SQLSTATE hoặc constraint failure identity được xác minh. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-110 | Synthetic test fixtures được rollback hoặc cleanup an toàn. | §16:6 real constraint failures, expected SQLSTATE/name and transaction rollback. | PASS |
| TC-111 | Flyway validate đạt. | §18: validate, rerun migrationsExecuted0; identical history/catalog. | PASS |
| TC-112 | Migration rerun thành công. | §18: validate, rerun migrationsExecuted0; identical history/catalog. | PASS |
| TC-113 | Không thực thi V1 lần thứ hai. | §18: validate, rerun migrationsExecuted0; identical history/catalog. | PASS |
| TC-114 | Không tạo duplicate versioned V1 record. | §18: validate, rerun migrationsExecuted0; identical history/catalog. | PASS |
| TC-115 | Schema inventory không đổi sau rerun. | §18: validate, rerun migrationsExecuted0; identical history/catalog. | PASS |
| TC-116 | Migration failure cases được đánh giá và ghi execution status. | §28:6 migration failure-injection cases assessed, individually NOT RUN; no fabricated PASS. | PASS |
| TC-117 | Development state xác minh trước migration. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-118 | Development V1 migration thành công. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-119 | Development history hợp lệ. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-120 | Development schema khớp canonical source. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-121 | Development/test schema tương đương về business definitions. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-122 | Runtime dev role truy cập được tables cần thiết. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-123 | Runtime test role truy cập được tables cần thiết. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-124 | Không có unexpected seed data. | §17/19:dev V1, exact semantic catalog match,10 scoped SELECT grants,0 business rows. | PASS |
| TC-125 | Foundation regression tests PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-126 | Configuration tests PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-127 | Existing PostgreSQL connection tests được giữ hoặc điều chỉnh hợp lý. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-128 | Migration integration tests thực sự chạy. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-129 | Default clean build PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-130 | PostgreSQL integration build PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-131 | Application startup PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-132 | Actual runtime SELECT 1 PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-133 | GET /health HTTP 200. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-134 | Health response giữ nguyên. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-135 | Application restart PASS. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-136 | Runtime role giữ đúng identity. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-137 | Application shutdown an toàn. | §20–22:37 automated tests; two clean builds;2 normal runtime/reconnect/shutdown. | PASS |
| TC-138 | README migration instructions chính xác. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-139 | README test instructions chính xác. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-140 | Environment template không chứa secrets. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-141 | Decision record có migration evidence. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-142 | Không triển khai Entity Mapping. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-143 | Không import demo seed. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-144 | Không sửa Frontend/ML/Data. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-145 | Không sửa G1 contracts trái phép. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-146 | Chỉ allowlisted files thay đổi. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-147 | git diff --check đạt. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-148 | Staged diff không có secrets. | §08/24–27: runbook/evidence, scope/checksum/secret/diff/staged gates. | PASS |
| TC-149 | Một commit riêng. | §27: performed after this snapshot; final response resolves commit/remote evidence. | NOT RUN pre-commit |
| TC-150 | Push feature/backend và remote verification. | §27: performed after this snapshot; final response resolves commit/remote evidence. | NOT RUN pre-commit |

## 24. Technical Self-review

| ID | Severity | Finding/evidence | Impact | Fix/resolution |
| --- | --- | --- | --- | --- |
| SR08-01 |MEDIUM |Reference36 CHECK vs actual37 |wrong schema expectations |source-derived manifest37,owner confirmed;RESOLVED |
| SR08-02 |MEDIUM |CHECK fixture violated status+assignee,actual assignee failure |false failure attribution |negative price fixture isolates ck_products_price;all12 then pass;RESOLVED |
| SR08-03 |LOW |SQLException is Throwable and Iterable,AssertJ overload ambiguous |test compile failed |cast Throwable,compile/tests pass;RESOLVED |
| SR08-04 |MEDIUM |Naive string comparison would misread PG casts/IN/ANY/BETWEEN |metadata false positive/negative |same PG EXPLAIN Output normalization,70 columns/37CHECK/10 explicit indexes checked;RESOLVED |
| SR08-05 |LOW |core.autocrlf may alter canonical Git bytes |checksum/provenance portability |per-command staging,source/index/commit/JAR SHA gate;RESOLVED by publication checks |
| SR08-06 |LOW |Existing session timezone Asia/Bangkok |serialization expectations not yet verified |no global change;TIMESTAMPTZ correct,UTC JSON/session policy deferred BE09/11;DOCUMENTED |

No unresolved CRITICAL/HIGH finding. No custom production migration framework, extra infrastructure/dependencies, duplicated migration tools, out-of-scope implementation or destructive cleanup. This is technical self-review, not an independent human review.

## 25. Security and Data Safety

Owner explicitly authorized native target/postgres provisioning/two migrators/scoped runtime SELECT/explicit profile/generated local migration secrets. Prior approval was not assumed; no DB mutation before new authorization. Provisioning admin never app runtime or regular Flyway identity.

Ignored files .env.local/.env.test (runtime) and .env.migration.local/.env.migration.test (migrator), separate secrets,current-user-only protected ACL. Example file has empty passwords. Admin process secret never saved. Actual known5 secrets checked against source/docs/staged/committed blobs and generated text reports/logs, print only status/filenames on failure. Not a comprehensive historic/vulnerability certification.

Existing loopback SCRAM/HBA and server listener* unchanged; no new remote access/trust, no global policy/default grants. Runtime grants exclude history, DML/DDL/ownership. Migrators have no admin privileges/DB CREATE/TEMP/memberships/peer access. Only canonical new schema objects and approved grants/roles created; no existing data/delete/drop/reset/seed. All test fixture writes test-only and rollback, final rows0. [PostgreSQL17 privileges](https://www.postgresql.org/docs/17/ddl-priv.html) informed scoped grant choices; actual catalog assertions are evidence.

## 26. Scope Verification

Exact9 allowed files. No Frontend/ML/Data/SRS/G1/root README/historical BE06/07 report edits. No Entity/Repository Mapping, authentication, business REST, ML client, decision engine, WebSocket, seed, V2 migration or BE09+ work. Entry point/health/verifier/POM/wrapper unchanged. Two user DOCX SHA unchanged and untracked, never staged. No destructive system/DB operations, Flyway clean/repair/baseline/reset, pgcrypto/Docker install or global changes.

## 27. Git Result

Required single commit `feat(backend): integrate Flyway V1 database migration`, ordinary push feature/backend only. At this evidence snapshot commit/push NOT RUN; actual full/short SHA/URL and ls-remote evidence in final response after execution. Document cannot contain its own final commit SHA without circular content.

Gates: explicit9 paths; no user/secrets/artifacts staged; git diff --check and cached check; baseline/history preservation; canonical source/working/JAR/index/commit bytes all equal. Canonical SQL staged with core.autocrlf=false per command only. After commit inspect exact file list/single commit after52debbc, compare committed SQL before push. No amend/force/rebase/merge/PR, main remains09007f8. After push verify HEAD=origin/feature/backend=remote; tracked tree clean plus only2 pre-existing untracked DOCX.

## 28. Remaining Risks and Pending Decisions

| Item | Status / rationale | Owner / next scope |
| --- | --- | --- |
| Runtime INSERT/UPDATE/DELETE grants |PENDING;only approved SELECT now |Backend Owner,BE09/business tasks |
| ORM/repository mapping/validate activation |PENDING;schema ready, mappings absent |BE09 |
| UTC JSON serialization/session policy |NOT RUN;PG sessionAsia/Bangkok,typesTIMESTAMPTZ;no global change |BE09/11 |
| G1 FAQ/hash/length/ML precision/threshold/retention policies |UNCHANGED Pending |G1 owners |
| Java21 runtime /Linux/macOS/CI |NOT RUN;JDK25 release21 verified |Team |
| TLS/remote/firewall blackhole/failover/load/security scan |NOT RUN;local demo scope |Future if scope changes |
| Repeated fresh DB migration per suite |NOT RUN;initial clean run evidenced once;existing DB never reset |Future portable test strategy |
| Full integrity/concurrency/upgrade suite |NOT IMPLEMENTED;selected constraints only |BE11 |
| Migration wrong credentials /missing CREATE |Failure injection NOT RUN;flags/grants/auth guards reviewed |Test strategy if disposable target authorized |
| Malformed SQL /checksum mutation |NOT RUN;do not modify applied V1 |Disposable test environment needed |
| Nonempty no-history /wrong migration target injection |NOT RUN;preflight/same URL/guards evaluated |No current targets damaged |

TC116 records assessment/status of failure cases, not a claim those injections passed. No disposable DB requested/created; no dangerous mutation simply to turn NOT RUN into PASS. No BE08 technical blocker remains once publication completes; owner acceptance separate.

## 29. Readiness for BE-09

Actual stable physical schema backed by source manifest and full dev/test catalogs; V1 validated/rerun,permissions documented. Mapping requirements: UUID ids/defaults; TIMESTAMPTZ→time-aware Java/time serialization; BIGINT→Long seq; NUMERIC12,2 and6,5→BigDecimal; JSONB objects/encoding; canonical string enum labels; nullable values (unknown price/stock), staff attribution and composite reply FK; no unsafe cascade deletes. Required runtime task-specific DML still pending approval/implementation. Only BE09 removes Hibernate exclusion/enables repositories and ddl-auto validate when mappings exist. No entity/repository code created here.

## 30. Final Conclusion

BE-08 technical migration/schema objectives are implemented with real clean test+dev Flyway execution,exact canonical metadata/history,validate/rerun,least privileges,37 passing automated tests and normal app restart evidence. Status **IMPLEMENTATION_READY_FOR_REVIEW** after Git publication gates, never ACCEPTED on owner's behalf. Final response resolves pre-commit Git rows and provides actual commit/remote outcome. Stop at BE-08.
