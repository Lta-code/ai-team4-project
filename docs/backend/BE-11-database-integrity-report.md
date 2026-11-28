# BE-11 — PostgreSQL Database Integrity Testing

## Tích hợp BE-11 trên `feature/backend`

Baseline `38d78b3` đã giao BE-10 và có BE-CR-01 `6c69e4c` trong ancestry. Hai file BE-11 được sao chép từ detached worktree tại `97afcbd`, giữ nguyên bản gốc. Phase A ghi nhận 80 ca integrity PASS trong Failsafe reports lịch sử. Các mục sau phần tổng hợp này lưu lại phạm vi và kết quả của Phase A.

### Schema và dữ liệu

- Combined regression dùng `127.0.0.1:5432/ai_chatbot_test` với PostgreSQL 17.9. JDBC fixtures chạy bằng `ai_chatbot_test_app`. `ai_chatbot_test_migrator` đọc history và chỉ dùng cho Flyway regression cùng thu hồi quyền tạm.
- Test database áp dụng V1 với Flyway checksum `159877715`. `FlywayMigrationIT` ghim target V1 dù V2 có trong classpath. BE-11 kiểm nhãn legacy hợp lệ và dùng `UNKNOWN` để kiểm nhãn ngoài cả hai tập prediction. Các fixture product và FAQ dùng identity test riêng và luôn rollback.
- Minh chứng thực thi BE-CR-01 tại `backend/target/be-cr-01-phase3/postgresql-validation.log`. Database sạch áp dụng V1 rồi V2, validate thành công và rerun 0 migration. Upgrade V1 → V2 giữ nguyên legacy rows, UUID, FK và V1 history. PostgreSQL xác minh tập 16 nhãn prediction, giữ CHECK FAQ và Training. Tái sử dụng kết quả trên đúng migration đã bàn giao.
- SHA-256 V1 `f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`. SHA-256 V2 `413022d706894202be8768ac2c9d967190682ca76b27c3cf8d081c4f0f7e3979`.

### Ca kiểm thử counter rollback

1. Test tạo fixture conversation với counter `1` và message sequence `1` trong transaction. `UPDATE ... RETURNING` trên đúng cột `last_message_seq` phải trả `2`. `INSERT` với sequence `2` và client message ID trùng phải thất bại ở `uq_messages_conversation_client`, SQLSTATE `23505`.
2. Ca savepoint xác nhận counter về `1` và tập message khớp toàn bộ snapshot trước update. Lần thử tiếp theo lấy lại sequence `2` và insert thành công. Transaction fixture được rollback ở teardown.
3. Ca full rollback xác nhận PostgreSQL báo transaction aborted (`25P02`) sau lỗi gốc. JDBC rollback toàn transaction, sau đó kết nối runtime chỉ đọc mới đối chiếu số dòng 10 bảng với baseline. Phạm vi là fixture chưa commit trên test dùng chung.

### Lệnh xác minh lại

Từ database `ai_chatbot_test`, role sở hữu `public.conversations` (`ai_chatbot_test_migrator`) áp dụng quyền cột tạm trong cửa sổ test.

```sql
GRANT UPDATE (last_message_seq) ON TABLE public.conversations TO ai_chatbot_test_app;
```

Xác minh không có quyền UPDATE cả bảng hoặc UPDATE trên cột conversation khác. Từ `backend/`, nạp credentials test và migrator của test theo mục 12, rồi chạy `./mvnw.cmd -o -B -ntp -Ppostgres-it verify` trên Windows. Sau khi kiểm thử, dùng cùng table owner để khôi phục baseline.

```sql
REVOKE UPDATE (last_message_seq) ON TABLE public.conversations FROM ai_chatbot_test_app RESTRICT;
```

### Kết quả kiểm chứng cuối

- `test-compile` PASS với Java release 21. Combined regression **227/227 PASS**, gồm 17 Surefire và 210 Failsafe (82 integrity, 54 seed, 54 JPA, 12 Flyway, 8 connection). Có 0 failures, 0 errors và 0 skipped.
- Cả hai ca counter chạy bằng `ai_chatbot_test_app`. `UPDATE ... RETURNING` trả `2` từ baseline `1`, rồi `INSERT` thất bại vì `uq_messages_conversation_client` (`23505`). Rollback về savepoint khôi phục counter `1` và tập messages, lần thử lại lấy sequence `2`. Ca full rollback xác nhận SQLSTATE `25P02` khi transaction đã abort, sau đó rollback và kiểm tra cả 10 bảng từ kết nối mới. Toàn bộ fixture nằm trong transaction thử nghiệm.
- Development từng có một grant nhầm trên cột cho `ai_chatbot_test_app`. Table owner `ai_chatbot_migrator` thu hồi đúng grant đó trước khi chạy regression. Kiểm tra qua kết nối mới xác nhận role test thiếu cả `UPDATE` cột lẫn `CONNECT` dev. Tất cả 28 products, 36 FAQ và 28 stock NULL khớp fingerprint BE-10 sau thu hồi.
- Trên test, quyền tạm có hiệu lực đúng một cột khi chạy regression. Table owner `ai_chatbot_test_migrator` thu hồi quyền sau test. Quyền khôi phục gồm `SELECT` và `INSERT` trên 10 business tables, `UPDATE` chỉ trên `products(attributes_json, price, updated_at)`. V1 checksum và Flyway history giữ nguyên, rerun 0 migration, cả 10 bảng trở về 0 dòng.
- Logs tại `backend/target/be11-final`. `combined-regression.log` ghi tổng số test và hai ca rollback. `test-pre-post.log` ghi history và số dòng trước/sau. `dev-grant-restoration.log` và `test-permission-restoration.log` ghi cả hai lần thu hồi. `dev-demo-readonly.log` ghi đối chiếu demo.

---

## Lưu trữ kết quả Phase A

## 01. Task / technical status / authorization

BE-11 / EPIC02 / G2 / P0. Backend Owner Nguyễn Huy Dũng. Ngày25/11/2026, Asia/Saigon.
**Final status: BLOCKED cho toàn bộ BE-11; Phase A independent tests implemented và verified.**
Không ACCEPTED/Mark Done/BE-12 readiness claim.

User đã phê duyệt **BE11-D01 only**: detached worktree
`D:/Uet/Third_Year/AI/Project/ai-team4-project-be11/`, base
`97afcbd1daee714fc408c8aad90a89ec0a57ed5d`.
Không approval mới cho database grants/resources. D02/D03/D04 vẫn PENDING.
BE-10 dependency vẫn BLOCKED; Phase B integration/delivery NOT RUN.
Git worktree chỉ cô lập source, test database shared; các suites đã chạy tuần tự, pre/post activity không có concurrent owner runtime session.

## 02. Repository baseline / protected workspace

Original `D:/Uet/Third_Year/AI/Project/ai-team4-project`: branch feature/backend,
HEAD=origin/feature/backend=`97afcbd1daee714fc408c8aad90a89ec0a57ed5d`.
main/origin/main=`09007f81b562deae0fd9414e383c6bed9855c355`.
BE-08 `25c867fe8f3a77944197417f46261da0a15f651e` và BE-09 ancestry checks exit0.
Remote https://github.com/Lta-code/ai-team4-project.git, fetch không divergence.

Execution worktree detached tại approved path, cùng base SHA. Actual command:
`git worktree add --detach D:\Uet\Third_Year\AI\Project\ai-team4-project-be11 97afcbd1daee714fc408c8aad90a89ec0a57ed5d`.
Không branch mới, stage/commit/push/reset/stash/rebase/merge hoặc worktree cleanup.
Không copy ignored secrets; loader đọc original secure files và inject process env.

Original sáu BE-10 paths, hai user DOCX, V1 và original Git index được snapshot byte hashes trước/sau.
Bảng §15 giữ exact hashes và status. BE-10 original dirty README/source/report không bị chỉnh sửa hoặc tích hợp.
Baseline worktree committed BE-09 không chứa50 BE-10 tests: reference91, không141.

Checkout V1 lần đầu bị Git core.autocrlf=true đổi LF→CRLF (11957 bytes/SHA36a482f...).
HEAD blob vẫn canonical11727 bytes/SHAf8fe586b..., normalized checkout chỉ khác CRLF.
Các lệnh restore/checkout-index đã không bỏ conversion; actual baseline checksum guard fail, không bỏ assertion.
Đã copy nguyên verified HEAD blob về new worktree, không sửa SQL nội dung hoặc DB. HEAD/index/working V1 sau đó cùng hash canonical; baseline/final tests pass.
Git status vẫn có thể báo stat-only M cho V1 với core.autocrlf=true dù git diff không có patch; §14/15 ghi limitation này. Không stage V1 hoặc thay global Git config.

Java Temurin25+36-LTS, target21/compiler release21/class major65; Maven wrapper3.9.12/3.3.4.
Boot3.5.16, PG17.9/JDBC42.7.11, Hibernate6.6.53.Final/Flyway11.7.2; baseline không upgrade.
**Java 21 runtime verification: NOT RUN.** Không cài JDK/Docker hoặc đổi system JAVA_HOME.

## 03. Source inventory / precedence

| Source đã đọc | Actual location / relevant scope |
| --- | --- |
| SRS/SDD v2.0,30/10/2026 | Original parent Đặc tả Bài Toán.docx; §3.2–3.4/FR-03/04/§6.3/§7.3–7.6/§8 idempotency |
| Root coarse WBS | Original Đặc tả Bài Toán.docx; khác SRS cùng tên |
| Detailed roadmap | Original AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx (không suffix(2)); BE-08–11,15/16,43 |
| PostgreSQL ZIP | Parent AI_Chatbot_PostgreSQL_Package.zip; canonical V1/design; không execute optional seed |
| G1 docs | BE-01-requirements-review,auth-state-contract,api-contract,ml-contract/OpenAPI relevant constraints/service boundaries |
| Historical reports | BE-07/08/09; BE-10-demo-seed-decisions read-only từ original; BE-10 vẫn partial |
| Implementation | Committed/current original README read-only; POM/profiles,10entities/repos; CanonicalSchemaManifest,FlywayMigrationIT,JpaRepositoryIT,PostgreSqlConnectionIT,config/foundation và original DemoSeedIT read-only |
| Missing / unresolved | Official catalog/FAQ BE-10, disposable migration target, approved version-upgrade interpretation; không invent source |

SRS SHA256 `5d7be5b80c0d427556971980edbe37d6c60308a7d75e820635424b707d81c742`.
ZIP SHA256 `6d1a3a8c06cbb25995dfe826390398b7253c23808ee3b83c6071d0c0386c2ab8`.
Roadmap/user-file hashes §15. Không claim đã đọc PDF.
Physical schema authority là actual canonical SQL/catalog; business authority là SRS/approved decisions. Không sửa nguồn để tests pass.

## 04. WBS / requirement mapping và existing evidence

| Source | Required objective | Phase A mapping / boundary |
| --- | --- | --- |
| Roadmap BE-11.1, SRS§7.3–7.6 | FK/PK/UNIQUE/CHECK/status/sender/sequence/active model/FAQ | §05 matrices, new runtime JDBC80 cases +existing91 |
| Roadmap BE-11.2, SRS§6.3/FR-03 | Increment counter +message insert atomic, failed insert không tăng sai | Independent INSERT rollback verified; UPDATE specimen §09 BLOCKED D02 |
| Roadmap BE-11.3 | Clean/upgraded migration, UTC/date | ExistingV1 validate/rerun PASS; fresh/with-data/upgrade BLOCKED; temporal tests PASS |
| Roadmap BE-15/16 | API sequence/idempotent replay/concurrent requests | Future service scope; no REST/service implementation hoặc concurrency guarantee |
| Roadmap BE-43 | End-to-end transactional/race/security/REST tests | Future integration scope; không triển khai ở BE-11 |
| SRS BR-05/06/07/08/09 | Bot/agent, idempotency, ACL, CLOSED, model traceability | DB constraints chỉ bảo vệ physical local facts; service gaps §06 |

Existing tests reviewed before adding new coverage:
- FlywayMigrationIT: full source/catalog definitions, history/validate/rerun;6 negative smoke fixtures dùng migrator, **không** lấy chúng làm runtime-role proof.
- JpaRepositoryIT:10 entity/70column/13query read-back, enum positives, NULL/zero/JSONB, UTC Instant/Jackson, runtime sku NOT NULL/UNIQUE, JSON-array CHECK, cross-conversation reply FK.
- PostgreSqlConnectionIT: actual runtime datasource/permissions/isolation/negative connectivity.
- Original DemoSeedIT50 cases chỉ đọc; seed-policy tests khác physical DB constraints, không copy hoặc chạy trong detached baseline.
Không disable/sửa tests/helper/config đã có, không thêm dependency/framework.

## 05. Constraint/index/NOT NULL coverage matrix

Business catalog có63 constraints (10PK+9FK+7UNIQUE+37CHECK),27 indexes (10explicit+17supporting),70 columns/60NOTNULL. Flyway history riêng có1PK/10columns/2indexes nên toàn public là11tables/80columns/64constraints/29indexes; không gộp vào business counts.
Source line theo canonical V1; physical definitions dưới đây từ pg_get_constraintdef/pg_get_indexdef actual snapshot. Positive graph/mapping read-back tái sử dụng JpaRepositoryIT khi phù hợp; negative mới dùng runtime, không dùng migrator.

### 05.1. Tất cả63 physical constraints

| Table / constraint | Kind / columns | V1 line | Actual definition | Behavioral evidence / status |
| --- | --- | --- | --- | --- |
| conversations / ck_conversations_assignee | c; status, assigned_staff_id | 49 | CHECK (status::text = 'AGENT_ACTIVE'::text AND assigned_staff_id IS NOT NULL OR (status::text = ANY (ARRAY['BOT_ACTIVE'::character varying, 'WAITING_AGENT'::character varying]::text[])) AND assigned_staff_id IS NULL OR status::text = 'CLOSED'::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_conversations_assignee];23514 exact named CHECK |
| conversations / ck_conversations_dates | c; updated_at, created_at | 54 | CHECK (updated_at >= created_at) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_conversations_dates];23514 exact named CHECK |
| conversations / ck_conversations_seq | c; last_message_seq | 47 | CHECK (last_message_seq >= 0) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_conversations_seq];23514 exact named CHECK |
| conversations / ck_conversations_status | c; status | 44 | CHECK (status::text = ANY (ARRAY['BOT_ACTIVE'::character varying, 'WAITING_AGENT'::character varying, 'AGENT_ACTIVE'::character varying, 'CLOSED'::character varying]::text[])) | PARTIAL: Unsupported label UNKNOWN rejected23514 by ck_conversations_assignee (also violates status CHECK). Definition verified; direct isolated ck_conversations_status error cannot be produced with assignee CHECK intact. |
| conversations / conversations_assigned_staff_id_fkey | f; assigned_staff_id | 39 | FOREIGN KEY (assigned_staff_id) REFERENCES staff_users(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[conversations_assigned_staff_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| conversations / conversations_customer_session_id_fkey | f; customer_session_id | 38 | FOREIGN KEY (customer_session_id) REFERENCES customer_sessions(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[conversations_customer_session_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| conversations / conversations_pkey | p; id | 37 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[conversations];23505 exact conversations_pkey |
| customer_sessions / ck_customer_sessions_expiry | c; expires_at, created_at | 16 | CHECK (expires_at > created_at) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_customer_sessions_expiry];23514 exact named CHECK |
| customer_sessions / ck_customer_sessions_token_hash | c; public_token_hash | 14 | CHECK (public_token_hash::text ~ '^[0-9a-f]{64}$'::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_customer_sessions_token_hash];23514 exact named CHECK |
| customer_sessions / customer_sessions_pkey | p; id | 10 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[customer_sessions];23505 exact customer_sessions_pkey |
| customer_sessions / customer_sessions_public_token_hash_key | u; public_token_hash | 11 | UNIQUE (public_token_hash) | PASS: PostgreSqlIntegrityIT.uncoveredUniqueKeysRejectExactOrCaseInsensitiveDuplicates;23505 |
| faqs / ck_faqs_content | c; question, answer_template | 180 | CHECK (btrim(question) <> ''::text AND btrim(answer_template) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_faqs_content];23514 exact named CHECK |
| faqs / ck_faqs_intent | c; intent_code | 175 | CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_faqs_intent];23514 exact named CHECK |
| faqs / ck_faqs_subtopic | c; subtopic | 179 | CHECK (btrim(subtopic::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_faqs_subtopic];23514 exact named CHECK |
| faqs / faqs_pkey | p; id | 167 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[faqs];23505 exact faqs_pkey |
| handoff_events / ck_handoff_events_actor | c; event_type, staff_user_id | 199 | CHECK ((event_type::text <> ALL (ARRAY['CLAIMED'::character varying, 'RETURNED'::character varying]::text[])) OR staff_user_id IS NOT NULL) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_handoff_events_actor];23514 exact named CHECK |
| handoff_events / ck_handoff_events_type | c; event_type | 196 | CHECK (event_type::text = ANY (ARRAY['REQUESTED'::character varying, 'CLAIMED'::character varying, 'RETURNED'::character varying, 'CLOSED'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_handoff_events_type];23514 exact named CHECK |
| handoff_events / handoff_events_conversation_id_fkey | f; conversation_id | 191 | FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[handoff_events_conversation_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| handoff_events / handoff_events_pkey | p; id | 190 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[handoff_events];23505 exact handoff_events_pkey |
| handoff_events / handoff_events_staff_user_id_fkey | f; staff_user_id | 192 | FOREIGN KEY (staff_user_id) REFERENCES staff_users(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[handoff_events_staff_user_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| intent_predictions / ck_intent_predictions_confidence | c; confidence | 133 | CHECK (confidence >= 0::numeric AND confidence <= 1::numeric) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_intent_predictions_confidence];23514 exact named CHECK |
| intent_predictions / ck_intent_predictions_decision | c; decision | 136 | CHECK (decision::text = ANY (ARRAY['AUTO_REPLY'::character varying, 'HANDOFF'::character varying, 'CLARIFY'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_intent_predictions_decision];23514 exact named CHECK |
| intent_predictions / ck_intent_predictions_intent | c; intent_code | 129 | CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_intent_predictions_intent];23514 exact named CHECK |
| intent_predictions / intent_predictions_message_id_fkey | f; message_id | 123 | FOREIGN KEY (message_id) REFERENCES messages(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[intent_predictions_message_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| intent_predictions / intent_predictions_message_id_key | u; message_id | 123 | UNIQUE (message_id) | PASS: PostgreSqlIntegrityIT.uncoveredUniqueKeysRejectExactOrCaseInsensitiveDuplicates;23505 |
| intent_predictions / intent_predictions_model_version_id_fkey | f; model_version_id | 124 | FOREIGN KEY (model_version_id) REFERENCES model_versions(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[intent_predictions_model_version_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| intent_predictions / intent_predictions_pkey | p; id | 122 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[intent_predictions];23505 exact intent_predictions_pkey |
| messages / ck_messages_content | c; content | 87 | CHECK (length(btrim(content)) >= 1 AND length(btrim(content)) <= 4000) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_content];23514 exact named CHECK |
| messages / ck_messages_customer_hash | c; sender_type, request_payload_hash | 94 | CHECK (sender_type::text <> 'CUSTOMER'::text OR request_payload_hash IS NOT NULL) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_customer_hash];23514 exact named CHECK |
| messages / ck_messages_payload_hash | c; request_payload_hash | 90 | CHECK (request_payload_hash IS NULL OR request_payload_hash ~ '^[0-9a-f]{64}$'::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_payload_hash];23514 exact named CHECK |
| messages / ck_messages_sender | c; sender_type | 79 | CHECK (sender_type::text = ANY (ARRAY['CUSTOMER'::character varying, 'BOT'::character varying, 'STAFF'::character varying, 'SYSTEM'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_sender];23514 exact named CHECK |
| messages / ck_messages_seq | c; sequence_no | 78 | CHECK (sequence_no > 0) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_seq];23514 exact named CHECK |
| messages / ck_messages_staff_attribution | c; sender_type, sender_staff_user_id | 82 | CHECK (sender_type::text = 'STAFF'::text AND sender_staff_user_id IS NOT NULL OR sender_type::text <> 'STAFF'::text AND sender_staff_user_id IS NULL) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_messages_staff_attribution];23514 exact named CHECK |
| messages / fk_messages_reply_same_conversation | f; conversation_id, replied_to_message_id | 97 | FOREIGN KEY (conversation_id, replied_to_message_id) REFERENCES messages(conversation_id, id) ON DELETE RESTRICT | PASS: JpaRepositoryIT.crossConversationReplyIsRejectedThroughRepositoryAtCompositeForeignKey;23503/runtime; new validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| messages / messages_conversation_id_fkey | f; conversation_id | 64 | FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[messages_conversation_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| messages / messages_pkey | p; id | 63 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[messages];23505 exact messages_pkey |
| messages / messages_sender_staff_user_id_fkey | f; sender_staff_user_id | 69 | FOREIGN KEY (sender_staff_user_id) REFERENCES staff_users(id) ON DELETE RESTRICT | PASS: PostgreSqlIntegrityIT.missingParentFailsAtExactForeignKeyUnderRuntimeRole[messages_sender_staff_user_id_fkey];23503; validGraph positive; ON DELETE RESTRICT / ON UPDATE NO ACTION verified catalog-only, no DELETE/UPDATE-parent tests. |
| messages / uq_messages_conversation_client | u; conversation_id, client_message_id | 75 | UNIQUE (conversation_id, client_message_id) | PASS: PostgreSqlIntegrityIT.messageKeysAreUniqueWithinConversationButReusableAcrossConversations;23505, cross-conversation positive |
| messages / uq_messages_conversation_id | u; conversation_id, id | 77 | UNIQUE (conversation_id, id) | PARTIAL: Definition verified; global messages PK is stronger and enforces unique id. Isolated violation of this redundant composite UNIQUE not executed; no disabling PK. |
| messages / uq_messages_conversation_seq | u; conversation_id, sequence_no | 74 | UNIQUE (conversation_id, sequence_no) | PASS: PostgreSqlIntegrityIT.messageKeysAreUniqueWithinConversationButReusableAcrossConversations;23505, cross-conversation positive |
| model_versions / ck_model_versions_metrics | c; metrics_json | 114 | CHECK (jsonb_typeof(metrics_json) = 'object'::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_model_versions_metrics];23514 exact named CHECK |
| model_versions / ck_model_versions_version | c; version | 113 | CHECK (btrim(version::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_model_versions_version];23514 exact named CHECK |
| model_versions / model_versions_pkey | p; id | 107 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[model_versions];23505 exact model_versions_pkey |
| model_versions / model_versions_version_key | u; version | 108 | UNIQUE (version) | PASS: PostgreSqlIntegrityIT.uncoveredUniqueKeysRejectExactOrCaseInsensitiveDuplicates;23505 |
| products / ck_products_attributes | c; attributes_json | 159 | CHECK (jsonb_typeof(attributes_json) = 'object'::text) | PASS: JpaRepositoryIT.jsonArrayRootIsRejectedAtActualDatabaseCheck; new malformedJsonAndValidWrongShapeHaveDifferentSqlStates adds object-shape23514 vs syntax22P02 |
| products / ck_products_dates | c; updated_at, created_at | 160 | CHECK (updated_at >= created_at) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_products_dates];23514 exact named CHECK |
| products / ck_products_name | c; name | 155 | CHECK (btrim(name::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_products_name];23514 exact named CHECK |
| products / ck_products_price | c; price | 157 | CHECK (price IS NULL OR price >= 0::numeric) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_products_price];23514 exact named CHECK |
| products / ck_products_sku | c; sku | 154 | CHECK (btrim(sku::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_products_sku];23514 exact named CHECK |
| products / ck_products_stock | c; stock_qty | 158 | CHECK (stock_qty IS NULL OR stock_qty >= 0) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_products_stock];23514 exact named CHECK |
| products / products_pkey | p; id | 144 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[products];23505 exact products_pkey |
| products / products_sku_key | u; sku | 145 | UNIQUE (sku) | PASS: JpaRepositoryIT.duplicateSkuFailsAtActualDatabaseUniqueConstraint;23505/runtime |
| staff_users / ck_staff_users_email | c; email | 28 | CHECK (email::text = btrim(email::text) AND email::text <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_staff_users_email];23514 exact named CHECK |
| staff_users / ck_staff_users_password_hash | c; password_hash | 29 | CHECK (btrim(password_hash::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_staff_users_password_hash];23514 exact named CHECK |
| staff_users / ck_staff_users_role | c; role | 30 | CHECK (role::text = ANY (ARRAY['STAFF'::character varying, 'ADMIN'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_staff_users_role];23514 exact named CHECK |
| staff_users / staff_users_pkey | p; id | 22 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[staff_users];23505 exact staff_users_pkey |
| training_examples / ck_training_examples_dataset | c; dataset_version | 227 | CHECK (btrim(dataset_version::text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_dataset];23514 exact named CHECK |
| training_examples / ck_training_examples_intent | c; intent_code | 216 | CHECK (intent_code::text = ANY (ARRAY['PRODUCT_SEARCH'::character varying, 'PRODUCT_INFO'::character varying, 'SHIPPING_POLICY'::character varying, 'RETURN_POLICY'::character varying, 'HUMAN_SUPPORT'::character varying, 'OTHER'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_intent];23514 exact named CHECK |
| training_examples / ck_training_examples_permission | c; source_type, consent_verified | 224 | CHECK (source_type::text <> 'permitted_real'::text OR consent_verified IS TRUE) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_permission];23514 exact named CHECK |
| training_examples / ck_training_examples_source | c; source_type | 221 | CHECK (source_type::text = ANY (ARRAY['synthetic'::character varying, 'permitted_real'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_source];23514 exact named CHECK |
| training_examples / ck_training_examples_split | c; split | 220 | CHECK (split::text = ANY (ARRAY['train'::character varying, 'val'::character varying, 'test'::character varying]::text[])) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_split];23514 exact named CHECK |
| training_examples / ck_training_examples_text | c; text | 215 | CHECK (btrim(text) <> ''::text) | PASS: PostgreSqlIntegrityIT.invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes[ck_training_examples_text];23514 exact named CHECK |
| training_examples / training_examples_pkey | p; id | 208 | PRIMARY KEY (id) | PASS: PostgreSqlIntegrityIT.primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct[training_examples];23505 exact training_examples_pkey |

### 05.2. Tất cả27 business indexes

| Index | Table / V1 line | Actual definition | Evidence / limitation |
| --- | --- | --- | --- |
| conversations_pkey | conversations / 36 | CREATE UNIQUE INDEX conversations_pkey ON public.conversations USING btree (id) | Supporting conversations_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| customer_sessions_pkey | customer_sessions / 9 | CREATE UNIQUE INDEX customer_sessions_pkey ON public.customer_sessions USING btree (id) | Supporting customer_sessions_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| customer_sessions_public_token_hash_key | customer_sessions / 9 | CREATE UNIQUE INDEX customer_sessions_public_token_hash_key ON public.customer_sessions USING btree (public_token_hash) | Supporting customer_sessions_public_token_hash_key; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| faqs_pkey | faqs / 166 | CREATE UNIQUE INDEX faqs_pkey ON public.faqs USING btree (id) | Supporting faqs_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| handoff_events_pkey | handoff_events / 189 | CREATE UNIQUE INDEX handoff_events_pkey ON public.handoff_events USING btree (id) | Supporting handoff_events_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| intent_predictions_message_id_key | intent_predictions / 121 | CREATE UNIQUE INDEX intent_predictions_message_id_key ON public.intent_predictions USING btree (message_id) | Supporting intent_predictions_message_id_key; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| intent_predictions_pkey | intent_predictions / 121 | CREATE UNIQUE INDEX intent_predictions_pkey ON public.intent_predictions USING btree (id) | Supporting intent_predictions_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| ix_conversations_session_created | conversations / 58 | CREATE INDEX ix_conversations_session_created ON public.conversations USING btree (customer_session_id, created_at DESC) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_conversations_status_updated | conversations / 56 | CREATE INDEX ix_conversations_status_updated ON public.conversations USING btree (status, updated_at DESC) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_handoff_events_conversation_created | handoff_events / 203 | CREATE INDEX ix_handoff_events_conversation_created ON public.handoff_events USING btree (conversation_id, created_at DESC) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_intent_predictions_model | intent_predictions / 140 | CREATE INDEX ix_intent_predictions_model ON public.intent_predictions USING btree (model_version_id) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_messages_replied_to | messages / 102 | CREATE INDEX ix_messages_replied_to ON public.messages USING btree (replied_to_message_id) WHERE (replied_to_message_id IS NOT NULL) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_products_active_category_price | products / 162 | CREATE INDEX ix_products_active_category_price ON public.products USING btree (category, price) WHERE (is_active IS TRUE) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| ix_training_examples_dataset_split | training_examples / 229 | CREATE INDEX ix_training_examples_dataset_split ON public.training_examples USING btree (dataset_version, split, intent_code) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. |
| messages_pkey | messages / 62 | CREATE UNIQUE INDEX messages_pkey ON public.messages USING btree (id) | Supporting messages_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| model_versions_pkey | model_versions / 106 | CREATE UNIQUE INDEX model_versions_pkey ON public.model_versions USING btree (id) | Supporting model_versions_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| model_versions_version_key | model_versions / 106 | CREATE UNIQUE INDEX model_versions_version_key ON public.model_versions USING btree (version) | Supporting model_versions_version_key; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| products_pkey | products / 143 | CREATE UNIQUE INDEX products_pkey ON public.products USING btree (id) | Supporting products_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| products_sku_key | products / 143 | CREATE UNIQUE INDEX products_sku_key ON public.products USING btree (sku) | Supporting products_sku_key; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| staff_users_pkey | staff_users / 21 | CREATE UNIQUE INDEX staff_users_pkey ON public.staff_users USING btree (id) | Supporting staff_users_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| training_examples_pkey | training_examples / 207 | CREATE UNIQUE INDEX training_examples_pkey ON public.training_examples USING btree (id) | Supporting training_examples_pkey; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| uq_faqs_active_intent_subtopic | faqs / 185 | CREATE UNIQUE INDEX uq_faqs_active_intent_subtopic ON public.faqs USING btree (intent_code, subtopic) WHERE (is_active IS TRUE) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. Runtime faqPartialUniquenessAllowsHistoryAndDifferentPairsWithoutSeedPolicy;23505; inactive duplicates allowed. |
| uq_messages_conversation_client | messages / 75 | CREATE UNIQUE INDEX uq_messages_conversation_client ON public.messages USING btree (conversation_id, client_message_id) | Supporting uq_messages_conversation_client; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| uq_messages_conversation_id | messages / 77 | CREATE UNIQUE INDEX uq_messages_conversation_id ON public.messages USING btree (conversation_id, id) | Supporting uq_messages_conversation_id; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| uq_messages_conversation_seq | messages / 74 | CREATE UNIQUE INDEX uq_messages_conversation_seq ON public.messages USING btree (conversation_id, sequence_no) | Supporting uq_messages_conversation_seq; definition verified in FlywayMigrationIT.explicitAndSupportingIndexesPreserveKeysOrderExpressionsAndPredicates; parent constraint coverage above |
| uq_model_versions_single_active | model_versions / 117 | CREATE UNIQUE INDEX uq_model_versions_single_active ON public.model_versions USING btree ((1)) WHERE (active IS TRUE) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. Runtime activeModelIndexAllowsZeroAndInactiveVersionsButRejectsSecondActive;23505. |
| uq_staff_users_email_ci | staff_users / 33 | CREATE UNIQUE INDEX uq_staff_users_email_ci ON public.staff_users USING btree (lower((email)::text)) | Catalog definition verified by same existing index test; no performance/query-planner usage claim. Runtime uncoveredUniqueKeys[staff_email_ci];23505, lower(email) collision. |

### 05.3. Tất cả60 NOT NULL columns

Catalog verification covers all70 columns/types/defaults/notNull in existing CanonicalSchemaManifest/FlywayMigrationIT. Explicit NULL behavior thực thi11 columns:10 table representatives mới +products.sku existing JpaRepositoryIT;49 columns còn lại **catalog-only**, không tự gọi đó là49 negative tests. Không nhân tests theo quota khi SQL-level NOT NULL semantics đã có representative evidence; AC07 ghi PARTIAL về behavioral exhaustiveness.

| Table.column | Type / V1 line | Definition evidence | Behavioral NULL test |
| --- | --- | --- | --- |
| conversations.id | uuid / 37 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| conversations.customer_session_id | uuid / 38 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| conversations.status | character varying(24) / 40 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| conversations.last_message_seq | bigint / 41 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| conversations.created_at | timestamp with time zone / 42 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| conversations.updated_at | timestamp with time zone / 43 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| customer_sessions.id | uuid / 10 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| customer_sessions.public_token_hash | character varying(128) / 11 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| customer_sessions.created_at | timestamp with time zone / 12 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| customer_sessions.expires_at | timestamp with time zone / 13 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.id | uuid / 167 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.intent_code | character varying(40) / 168 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.subtopic | character varying(80) / 170 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.question | text / 171 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.answer_template | text / 172 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| faqs.is_active | boolean / 173 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| faqs.updated_at | timestamp with time zone / 174 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| handoff_events.id | uuid / 190 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| handoff_events.conversation_id | uuid / 191 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| handoff_events.event_type | character varying(24) / 194 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| handoff_events.created_at | timestamp with time zone / 195 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.id | uuid / 122 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.message_id | uuid / 123 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.model_version_id | uuid / 124 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.intent_code | character varying(40) / 125 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.confidence | numeric(6,5) / 126 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| intent_predictions.decision | character varying(20) / 127 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| intent_predictions.created_at | timestamp with time zone / 128 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.id | uuid / 63 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.conversation_id | uuid / 64 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.client_message_id | uuid / 66 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| messages.sequence_no | bigint / 67 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.sender_type | character varying(16) / 68 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.content | text / 70 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| messages.created_at | timestamp with time zone / 73 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| model_versions.id | uuid / 107 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| model_versions.version | character varying(40) / 108 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| model_versions.metrics_json | jsonb / 110 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| model_versions.active | boolean / 111 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| model_versions.created_at | timestamp with time zone / 112 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| products.id | uuid / 144 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| products.sku | character varying(80) / 145 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: JpaRepositoryIT.missingRequiredFieldIsRejectedByActualDatabaseNotNullConstraint;23502 sku |
| products.name | character varying(255) / 146 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| products.attributes_json | jsonb / 150 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| products.is_active | boolean / 151 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| products.created_at | timestamp with time zone / 152 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| products.updated_at | timestamp with time zone / 153 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| staff_users.id | uuid / 22 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| staff_users.email | character varying(255) / 23 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| staff_users.password_hash | character varying(255) / 24 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |
| staff_users.role | character varying(20) / 25 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| staff_users.is_active | boolean / 26 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| staff_users.created_at | timestamp with time zone / 27 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.id | uuid / 208 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.text | text / 209 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.intent_code | character varying(40) / 210 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.split | character varying(12) / 211 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.source_type | character varying(20) / 212 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.consent_verified | boolean / 213 | pg_attribute.attnotnull=true; canonical column comparison PASS | NOT RUN per-column; catalog NOT NULL verified (not a behavioral PASS) |
| training_examples.dataset_version | character varying(40) / 214 | pg_attribute.attnotnull=true; canonical column comparison PASS | PASS: explicitNullRejectsRepresentativeRequiredColumnInEveryTable;23502 exact column |


## 06. Physical guarantees và business/service gaps

- Message sequence/client keys unique theo conversation; cùng seq/client ID ở conversation khác được chấp nhận. Không chứng minh API replay/409 payload conflict hoặc worker dedup.
- Composite FK enforce reply cùng conversation; nullable replied_to_message_id NULL hợp lệ. ON DELETE RESTRICT / ON UPDATE NO ACTION được kiểm catalog, chưa thực hiện DELETE-parent tests vì không có quyền/lifecycle.
- Status/sender CHECK enforce stored labels/combinations. CLOSED có thể giữ assignee; BOT_ACTIVE/WAITING_AGENT không có assignee; STAFF message phải có staff reference, non-STAFF không có.
- CHECK không enforce transition/ACL/BOT suppression trong AGENT_ACTIVE/CLOSED. Positive physical graph có BOT reference trong agent conversation, không claim hành vi ứng dụng này được phép.
- Prediction FK/UNIQUE không enforce message sender CUSTOMER hoặc exactly-once classification; service BE-19/24 còn trách nhiệm.
- Active model index bảo đảm at-most-one,0 active physically allowed; không chứng minh ML readiness/activation policy. Các model/staff rows chỉ synthetic transaction fixtures, không official account/model activation.
- Active FAQ pair unique theo exact intent/subtopic, inactive duplicates allowed; không là seed identity/matching algorithm hoặc Data taxonomy approval.
- Counter CHECK chỉ >=0, messages sequence >0; DB không tự bảo đảm counter=max(message seq). Atomic counter operation/service thuộc BE-15, test specimen chưa chạy UPDATE.
- NUMERIC casts có rounding trước CHECK: product1.001 lưu1.00; overflow22003. NaN price được physical CHECK>=0 chấp nhận (actual INSERT/price::text read-back). Đây là service finite-value validation gap, không sửa V1 trong task.
- Consent boolean synthetic/permitted_real test representation không là actual consent evidence; không import training data/real customer PII.

## 07. Database identity, least privilege và isolation

Actual endpoint127.0.0.1:5432, PostgreSQL17.9. Test ai_chatbot_test/runtime ai_chatbot_test_app; dev ai_chatbot_dev/runtime ai_chatbot_app.
Current_user=session_user verified; search_path "$user", public; current_schema public; server timezone Asia/Bangkok existing.
Test guards expected/actual database/role/endpoint/schema before DML; mismatch simulated safely on authorized test connection, không thử write vào actual dev hoặc unauthorized role.

Baseline/postflight cả10 business tables ở mỗi DB0 rows. Active models0 trước tests, không deactivate existing model.
Preflight chỉ1 backend là inspection connection, activeOtherRuntimeSessions0. No concurrent suites/owner process killed.
@BeforeAll refuses occupied fixture target (existing BE-08 also requires isolated empty testDB). Per-test connection transaction +5s statement/2s lock timeouts.
Negative test savepoint before invalid INSERT, exact root SQLSTATE/constraint/column; rollback before query tiếp, không pass nhầm42501/25P02.
@AfterEach outer rollback/close rồi fresh runtime connection so toàn bộ10 counts với baseline. Preserve all parent/child fixtures; no DELETE/TRUNCATE cleanup.

Permissions actual giữ nguyên:
- Test SELECT/INSERT đúng10business tables, column UPDATE products(price,attributes_json,updated_at) baseline; new BE-11 tests chỉ SELECT/INSERT.
- No UPDATE conversations.last_message_seq/updated_at, no table-wide UPDATE/DELETE/TRUNCATE/CREATE/history access, no admin flags/memberships/peer CONNECT.
- Dev SELECT-only, chỉ normal runtime/read-only inspection, không write tests.
- Migrators chỉ existing migration regression/read-only catalog/history; không dùng thay runtime để chứng minh new constraints.
Không GRANT/REVOKE/CREATE ROLE/DB/schema, ownership/HBA/global config change.
Ignored credentials không được copy vào worktree, không CLI/system properties/password outputs.

Pre/post full catalog/history/counts/identity/counter privileges comparison exact equal.
Evidence target/be11-readonly-prepost.json và target/be11-postflight-database.json, ignored.

## 08. Automated execution / actual results

| Run | Actual unique tests / result | Duration / exit |
| --- | --- | --- |
| Initial baseline attempts | Default17 PASS, Flyway class guard checksum failure do CRLF; không coi failed runs PASS | Full exit1; no schema/history change |
| Corrected independent baseline | Default17; full91=17+8+12+54,0fail/error/skip |10.637s/18.303s,exit0 |
| Focused new class |80 new integrity cases +17 default in verify lifecycle,0fail/error/skip |33.579s,exit0 |
| Final default clean verify |17 PASS, no DB/migration vars |23.377s,exit0 |
| Final independent full clean verify |**171 unique tests**=17Surefire+154Failsafe (80new+54JPA+12Flyway+8connection),0fail/error/skip |01:02min,exit0 (final retest sau UUID evidence; prior171-run55.727s) |
| Combined BE-10+BE-11 | NOT RUN/BLOCKED, dependency/integration approval chưa có |Không dự đoán actual count |

Không cộng17default vào171 một lần nữa;80new không phải quota hoặc45Master TC count.
Full XML actual: target/surefire-reports/TEST-*.xml, target/failsafe-reports/TEST-*.xml.
Final logs: target/be11-final-default.log, target/be11-final-integration.log.
Earlier target artifacts bị clean xóa; baseline/focused execution facts đã ghi ở đây, không claim deleted files vẫn tồn tại.

New case groups:
10PK;10representativeNOTNULL;8missingFK;1positiveFKgraph;36CHECK cases (35direct+1status-overlap);4other unique keys;11 focused scenario methods for message scope/model/FAQ/state/bounds/numeric/JSON/insert rollback/guard/timestamp/default.
Detailed method names và each expected field ở §05, source PostgreSqlIntegrityIT.
No JDBC/JPA cache-only proof: prepared SQL read-back hoặc existing JPA flush/clear.
New negative SQLSTATEs23502/23503/23505/23514,22003,22P02; all intended metadata assertions passed.
Existing tests91 retained; original BE-10 141 reported is historical/current-original-worktree evidence, không phải count của worktree này.

## 09. Counter transaction design / BE11-D02 PENDING

**NOT RUN / BLOCKED**, không executable UPDATE test bị skip ẩn.
No column UPDATE permission observed before/after; không thử làm UPDATE rồi coi permission denial là rollback proof.

Exact proposed delta (chưa execute):
| Database | Role | Table | Column | Privilege | Purpose | Duration / cleanup |
| --- | --- | --- | --- | --- | --- | --- |
| ai_chatbot_test | ai_chatbot_test_app | public.conversations | last_message_seq | UPDATE only | Test-only allocation/late-failure rollback | Một approved validation window, revoke đúng grant sau khi kết thúc |
No updated_at grant cần thiết: specimen chỉ counter, timestamps giữ nguyên vẫn thỏa updated_at>=created_at.
Owner/migrator cấp quyền trong process riêng nếu user approve; runtime role làm specimen. Không migrate/superuser workaround.

```sql
-- PROPOSAL ONLY, NOT EXECUTED:
GRANT UPDATE (last_message_seq) ON TABLE public.conversations TO ai_chatbot_test_app;
REVOKE UPDATE (last_message_seq) ON TABLE public.conversations FROM ai_chatbot_test_app;
```

Planned specimen sau approval, fixture tạo trước savepoint:
1. Baseline conversation N=1 và message set M={seq1,clientK}, valid parent/session.
2. Savepoint S **trước UPDATE**.
3. UPDATE last_message_seq=last_message_seq+1 WHERE fixtureId RETURNING last_message_seq; assert actual row1/value2.
4. INSERT new message seq2 nhưng duplicate clientK, intended23505 uq_messages_conversation_client, other fields valid.
5. Rollback to S; assert counter1 và full M IDs/values unchanged.
6. Next valid UPDATE RETURNING2 +INSERT new clientId/seq2 succeeds; outer rollback removes fixtures.
No claim về committed durability hoặc concurrency/service correctness.
Executed independent insert rollback chỉ chứng minh first INSERT succeeded→late23505→message snapshot restored, counter remained1 **without UPDATE**; không thay thế AC16/17.

## 10. Migration clean / existing / with-data / version upgrade

| Scenario | Actual status/evidence |
| --- | --- |
| Existing V1 validate/current checksum/catalog | PASS: FlywayMigrationIT validatesAppliedMigration +full metadata tests |
| Authorized existing V1 rerun | PASS: rerunExecutesZeroMigrationsAndPreservesHistoryAndSchema, migrationsExecuted0, history/schema same |
| Fresh clean migration BE-11 | BLOCKED D03: no approved disposable DB/schema/roles/resource lifecycle; no CREATE/DROP/reset |
| Historical BE-08 clean migration | Previous report records successful test/dev V1 apply; **historical**, not fresh BE-11 PASS |
| Existing migrated V1 with committed fixture data across rerun | NOT RUN D03: no approved disposable committed baseline; shared test fixtures rollback only |
| Actual V1→V2 upgrade | NOT RUN / acceptance interpretation PENDING D04: inventory chỉ V1, không tạo V2 giả |

V1 file/source/JAR11727 bytes, SHA256 f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951.
Mỗi dev/test history đúng1successful V1,checksum159877715; installed history unchanged before/after.
Không Flyway clean/repair/baseline/Hibernate DDL hoặc seed. Default runtime Flyway disabled.
D03 cần owner approve disposable lifecycle/identities/least grants/credential handling/cleanup trước future execution; chưa provision để lách gate.
D04 owner quyết định cách nghiệm thu WBS “upgraded DB” khi không có migration version mới; Codex không tự mark N/A/accepted.

## 11. Timezone / precision / date evidence

New timestampOffsetsPreserveSameMicrosecondInstantWhileSessionDisplayChanges:
input2026-11-25T07:00:00.123456+07:00 ⇒ Instant2026-11-25T00:00:00.123456Z;
SET LOCAL Asia/Bangkok rồi UTC, actual JDBC OffsetDateTime→Instant identical, textual display changes expected.
New databaseTimestampDefaultUsesTransactionTimeNotAnApplicationClock checks default created_at/updated_at=transaction_timestamp and <=clock_timestamp.
Existing JpaRepositoryIT non-UTC Instant round-trip preserves PG microsecond rounding; existing Spring ObjectMapper test-only payload serializes UTC ISO Instant.
Session settings transaction-local, rollback/close restores; no server timezone UTC claim (actual server session default Asia/Bangkok). No new API/DTO production format.

## 12. Exact commands / secure loader

Working directory execution workspace/backend. Existing original secure files đọc read-only, never copied; dưới đây không chứa secrets.

Default command thực tế:
```powershell
foreach ($taskName in @('DB_URL','DB_USERNAME','DB_PASSWORD','FLYWAY_USER','FLYWAY_PASSWORD','SPRING_PROFILES_ACTIVE')) {
    Remove-Item -LiteralPath "Env:$taskName" -ErrorAction SilentlyContinue
}
.\mvnw.cmd -B -ntp clean verify
```

Focused runtime tests, no migration vars:
```powershell
$be11OriginalBackend = 'D:\Uet\Third_Year\AI\Project\ai-team4-project\backend'
$taskPairs = Get-Content -LiteralPath "$be11OriginalBackend\.env.test" -Raw | ConvertFrom-StringData
foreach ($taskName in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
    [Environment]::SetEnvironmentVariable($taskName,$taskPairs[$taskName],'Process')
}
foreach ($taskName in @('FLYWAY_USER','FLYWAY_PASSWORD','SPRING_PROFILES_ACTIVE')) {
    Remove-Item -LiteralPath "Env:$taskName" -ErrorAction SilentlyContinue
}
.\mvnw.cmd -B -ntp -Ppostgres-it '-Dit.test=PostgreSqlIntegrityIT' verify
```

Full regression cần thêm existing migration credentials chỉ cho baseline Flyway tests:
```powershell
$migrationPairs = Get-Content -LiteralPath "$be11OriginalBackend\.env.migration.test" -Raw | ConvertFrom-StringData
foreach ($taskName in @('FLYWAY_USER','FLYWAY_PASSWORD')) {
    [Environment]::SetEnvironmentVariable($taskName,$migrationPairs[$taskName],'Process')
}
.\mvnw.cmd -B -ntp -Ppostgres-it clean verify
$LASTEXITCODE
```

Actual loader dùng đúng -Raw; không print taskPairs/env/password, không system-wide JAVA_HOME.
No Maven Flyway plugin được phát minh; existing regression uses approved Flyway API/profile.
Save reports trước clean tiếp theo; generated artifacts ignored.

## 13. Normal runtime / liveness

Actual worktree JAR normal local startup bằng original .env.local3runtime vars, no Flyway credentials, SERVER_PORT18087.
PID21660,25/11 23:24:38–44+07,10repos/EMF initialized, ddl-auto validate, actual SQL1/dev role verified, started6.502s.
GET http://127.0.0.1:18087/health lúc23:25:14:HTTP200 exact {"status":"UP"}.
Ctrl+C23:25:18:graceful shutdown complete,EMF/Hikari closed; process absent/port18087free, PGservice still Running.
Intentional Ctrl+C process exit1 không là startup failure. Health chỉ HTTP liveness/JPA startup evidence, không ML/full-system readiness.
Postflight no dev/test business rows; không test writes lên dev.

## 14. Technical self-review / findings

| Finding | Severity / evidence | Resolution / retest / remaining |
| --- | --- | --- |
| SR11-01 | HIGH preflight: Git checkout CRLF changed V1 SHA, actual baseline Flyway guard failed | RESOLVED: exact verified HEAD bytes restored, no SQL changes; baseline91/final171 pass, JAR SHA canonical |
| SR11-02 | HIGH mandatory gate: D02 counter UPDATE not approved | Remains BLOCKED AC16/17; no unauthorized UPDATE/grant; specimen §09 |
| SR11-03 | HIGH mandatory gate: fresh migration resource/upgrade interpretation missing | Remains BLOCKED D03/D04; no new DB/V2/reset |
| SR11-04 | HIGH dependency gate: BE-10 final blocked | No combined integration/commit/push; owner must explicitly resume Phase B |
| SR11-05 | MEDIUM physical/business gap: NaN price accepted, numeric cast rounds | Observed actual DB behavior and source; document finite/raw precision validation for future service, no V1 fix outside scope |
| SR11-06 | LOW coverage interpretation: redundant message composite UNIQUE, overlapping status/assignee CHECK | Actual metadata/error names recorded; no constraint disabled to force a specific violation |
| SR11-07 | LOW behavioral coverage:49 NOTNULL columns catalog-only | Explicit matrix/gap; no false per-column behavioral PASS/quota tests |
| SR11-08 | LOW Git worktree stat flag: V1 may show M with zero patch | HEAD/index/working bytes identical, no staged changes; no source patch transferred; preserve raw evidence rather than hide flag/config change |

No unresolved CRITICAL/HIGH defect found in new permitted tests; mandatory permission/resource/dependency HIGH gates remain, so full status BLOCKED.
Negative inputs isolate intended constraint except documented unavoidable overlap; unexpected wrong-field failures would fail assertions.
No production code/schema/contract fix, no owner-migrator substitution, no mocks/hidden skips. Self-review không independent audit.

## 15. Original preservation / exact file inventory / Git delivery

Exact new allowlist:
| Path relative execution worktree | Action / purpose |
| --- | --- |
| backend/src/test/java/io/github/ltacode/aichatbot/database/PostgreSqlIntegrityIT.java | Create,80 focused runtime physical/temporal/insert rollback cases |
| docs/backend/BE-11-database-integrity-report.md | Create,coverage/decisions/evidence/runbook/AC/report |

README/helper/POM/profiles/entities/repositories/BE-10 files không sửa; README run instructions được đặt trong report để tránh shared dirty path.
V1 checkout byte restoration là preparation về nguyên HEAD, không source patch. Git diff tracked content empty, index tree entries unchanged; raw stat M limitation §02/14.
Không stage/commit/push hoặc commit URL BE-11; detached HEAD vẫn97afcbd, original feature/backend/remote same, main09007f8.
Worktree retained, không tự cleanup. Phase B cần owner xác nhận BE-10 đủ dependency +explicit resume/transfer approval; chỉ transfer approved new paths sau conflict review, run combined regression, rồi xét one BE-11 commit.

Protected original hashes:
| Original path | SHA256 before/after |
| --- | --- |
| backend/scripts/seed/apply-demo-seed.sql | 42815d1efc2b5abac3cb298e07a1082ba08e582f78ea585ff004f99b38de63b8 |
| backend/scripts/seed/verify-demo-seed.sql | 58a40a37401fa6191fc8d949c638673a5c5dd1a87dd917579b59a4fc38f9d3ce |
| backend/src/test/resources/database/be10-demo-fixture.json | 466f363506ba005e8dbd5f51bfa3ac6110be850bd7edb84821bb0918bc033c16 |
| backend/src/test/java/io/github/ltacode/aichatbot/database/DemoSeedIT.java | c5990789484d2db52fa5552fc858345d1972659dfdd8fba32b3e2d981b98e7f5 |
| backend/README.md | 9c68cda1dc75b2ce3f1eb17998cf321982d7852446fb4dd54ea8b91e5b0f9788 |
| docs/backend/BE-10-demo-seed-decisions.md | 0280377c41180b5cdca3a3a85377b4dc2008da8f1dc1544dcbec41ec3bb538d3 |
| Đặc tả Bài Toán.docx | a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b |
| AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx | 88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450 |
| backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql | f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951 |
| .git/index | e17ef57f5f705f286e3c8895466ea4db97c5443926fa76aea6407fb9743cf268 |

Original status giữ nguyên dirty README +5 BE-10 untracked files +2 DOCX; original branch/HEAD/index và10 protected byte hashes so với initial snapshot ĐÃ PASS. Final validation: exact2 new allowed files; tracked content diff và staged files trống; whitespace/EOF/Markdown fences và đủ45TC/39AC/20Q đã kiểm. Known-secret scan12 source/log/XML files:0matches. V1 HEAD/index/working/JAR cùng canonical SHA, production/test classmajor65, full171 tests0fail/error/skipped. Evidence target/be11-final-validation.json. Raw Git stat-only V1 M vẫn được ghi trung thực; không source patch hoặc staging.

## 16. Master validation scenarios TC01–TC45

Shared preconditions/role/guard/isolation §07; expected fixtures from validRow/parents/checks method source, synthetic UUIDs generated per test and referenced within transaction. Actual row UUID evidence appears in JUnit XML testcase/system-out and BE11 inserted_fixture/negative_fixture lines (no password/token/payload logging). Reused tests referenced by exact class/method; prior BE-08 owner-role smoke evidence is not substituted for runtime behavior.

| TC | Input/action/expected | Actual / evidence locator | Status |
| --- | --- | --- | --- |
| TC01 | Read actual schema manifest; definitions/counts match V1 or explicit mismatch. | §05 full63constraints/27indexes/70cols, canonical metadata tests actual PASS. | PASS |
| TC02 | Duplicate PK after valid insert → 23505 intended key; no duplicate. | primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct,10tables,23505 exactPK. | PASS |
| TC03 | Explicit NULL required field → 23502 intended column; default omission separate. | explicitNullRejectsRepresentativeRequiredColumnInEveryTable,10columns+existingJpa sku;23502 exactcolumn. Defaults separately tested; not all60 behavioral cases. | PASS |
| TC04 | Valid parent-child inserts across FK inventory succeed. | validGraphSatisfiesAllForeignKeysAndAllowsNullableReferences +existing10entity round-trips;9FK graph valid. | PASS |
| TC05 | Missing parent for each uncovered FK → 23503 exact FK. | missingParentFailsAtExactForeignKeyUnderRuntimeRole8 +existingJpa composite reply23503. | PASS |
| TC06 | Nullable FK NULL valid where declared; non-null missing parent fails. | validGraph/validRow nullable assignee/author/reply/actor plus missing-nonnull FK variants. | PASS |
| TC07 | Reply same conversation succeeds; cross conversation fails exact composite FK if present. | new validGraph positive; JpaRepositoryIT.crossConversationReplyIsRejectedThroughRepositoryAtCompositeForeignKey23503. | PASS |
| TC08 | SKU/staff/session/model/prediction uniqueness per actual manifest → intended 23505. | new unique cases session/model/prediction/emailCI +Jpa SKU; all named23505; redundant composite UNIQUE catalog+PK implication. | PASS |
| TC09 | Duplicate sequence within conversation → 23505; different conversation same seq allowed. | messageKeysAreUniqueWithinConversationButReusableAcrossConversations;23505 seq, cross-scope allowed. | PASS |
| TC10 | Duplicate client_message_id within conversation → 23505; cross scope per V1. | same messageKeys method;23505 client key, cross-scope allowed. | PASS |
| TC11 | Valid conversation statuses/assignment fixtures. | JpaRepositoryIT.conversationStatusLabelsPersistWithValidAssignee +new closedMayRetainAssignee...;all4labels/closedstaff. | PASS |
| TC12 | Unsupported status → intended 23514. | checks[ck_conversations_status]:UNKNOWN rejected23514 ck_conversations_assignee, documented overlap. | PASS |
| TC13 | Invalid assigned-staff combination → CHECK failure if enforced; else documented gap. | checks[ck_conversations_assignee] +closedMayRetainAssignee...;AGENTnull/BOTstaff/WAITINGstaff fail exactCHECK. | PASS |
| TC14 | Valid sender types/required staff reference combinations. | JpaRepositoryIT.senderLabelsPersistWithValidAttribution +new validGraph STAFF;nullable nonstaff positives. | PASS |
| TC15 | Invalid sender label/combination → exact constraint if present. | checks[ck_messages_sender/staff_attribution] and new nonstaff-with-staff;exact23514. | PASS |
| TC16 | Sequence/counter zero/negative/bounds according to V1. | sequenceContentConfidenceAndIntegerBoundaries... seq0/-1reject,LongMAX accepted;counter-1INSERT CHECK; no counter arithmetic proof. | PASS |
| TC17 | First active synthetic model + inactive versions valid; second active → exact index 23505. | activeModelIndexAllowsZeroAndInactiveVersionsButRejectsSecondActive;runtime synthetic index23505. | PASS |
| TC18 | Zero active allowed if physical schema; report at-most-one guarantee. | same activeModelIndex method initialactive0, parentinactive +multipleinactive;at-most-one. | PASS |
| TC19 | Active FAQ distinct pairs valid, duplicate pair → exact partial index 23505. | faqPartialUniquenessAllowsHistoryAndDifferentPairsWithoutSeedPolicy;active distinctpairs valid,duplicate23505 exactindex. | PASS |
| TC20 | Inactive FAQ duplicates/active+inactive per actual predicate. | same FAQ method inactive duplicates/active+inactive accepted, physical semantics distinct from seed policy. | PASS |
| TC21 | Invalid intent/subtopic/decision/enum values per actual CHECK. | checks method invalidstoredlabels/fields,23514 exactCHECKs;Java enumconverters not used as DB proof. | PASS |
| TC22 | Confidence lower/upper boundary 0/1 where applicable; outside range fails intended CHECK. | existingJpa confidenceNumericBoundaryRoundTrip0/1;new bounds negative/above1 CHECK23514. | PASS |
| TC23 | Numeric overflow/precision test isolates driver/DB conversion from CHECK. | numericRoundingOverflowAndNan... price1.001→1.00/overflow22003/NaN storedtext;integeroverflow22003 separate. | PASS |
| TC24 | Price NULL/zero preserved; negative fails where enforced. | existingJpa nullPriceAndStockStayUnknownWhileZeroRemainsZero;new negativeprice23514. | PASS |
| TC25 | Stock NULL/zero preserved; negative fails. | same existingJpa NULL/zero;new stock-1CHECK andINTmax/overflow. | PASS |
| TC26 | JSONB object/nested/Unicode readback; malformed/shape invalid cases per V1. | existingJpa nestedJSON/Unicode, new malformedJson...22P02 vs validstringroot23514;metricsarrayCHECK. | PASS |
| TC27 | Other actual CHECK constraints incl. training/source/split/handoff/temporal per manifest. | checks table-by-table training/source/consent/split/handoff/temporal etc;all37 accounted, overlap/catalog limits §05. | PASS |
| TC28 | Independent insert rollback: valid DML before late failure, fixture absent after rollback. | validInsertBeforeLateViolationRollsBackWithoutClaimingCounterUpdate:actual successfulINSERT→late23505→same message snapshot. | PASS |
| TC29 | Authorized successful test-only counter increment + message insert consistent in same transaction. | §09 D02 UPDATE(last_message_seq) not approved. No UPDATE performed; independent INSERT rollback cannot satisfy this counter scenario. | BLOCKED |
| TC30 | Authorized update succeeds before failing insert, rollback to pre-update savepoint, counter/message set unchanged. | §09 D02 UPDATE(last_message_seq) not approved. No UPDATE performed; independent INSERT rollback cannot satisfy this counter scenario. | BLOCKED |
| TC31 | After rollback, next valid allocation succeeds with expected N+1; no lost counter within test. | §09 D02 UPDATE(last_message_seq) not approved. No UPDATE performed; independent INSERT rollback cannot satisfy this counter scenario. | BLOCKED |
| TC32 | Full transaction rollback/fresh connection read of committed baseline only isolated authorized target; otherwise NOT RUN. | §09/10 no isolated authorized committed baseline target; fresh read after ephemeral rollback is not committed-state specimen. | NOT RUN |
| TC33 | Target/identity guard mismatch stops DML; safely simulate within authorized test target. | expectedTargetAndRoleMismatchesStopBeforeAnyDml, safe expected mismatch on actualtestrole;no alternateactualDBwrite. | PASS |
| TC34 | Fixed timestamp offset inputs map to same Instant across UTC/non-UTC session; microsecond precision. | timestampOffsetsPreserveSameMicrosecondInstantWhileSessionDisplayChanges +existingJpa nonUTC rounding. | PASS |
| TC35 | Timestamp default range and existing JSON formatting verify actual semantics; no new API. | databaseTimestampDefaultUsesTransactionTimeNotAnApplicationClock;existingJpa UTC test-only JSON payload. | PASS |
| TC36 | Existing V1 validate/checksum/catalog unchanged; authorized rerun zero migrations. | existingFlyway validatesAppliedMigration and rerunExecutesZeroMigrationsAndPreservesHistoryAndSchema;current execution. | PASS |
| TC37 | Authorized clean DB migration V1, successful history1, expected catalog, no auto seed. | §10 D03 no approved disposable clean target; BE08 clean migration evidence historical only. | BLOCKED |
| TC38 | Already migrated target with data preservation; actual upgrade only if version exists and approved. | §10 no approved with-data disposable target or V2; existing emptyV1 rerun verified separately, not version upgrade. | NOT RUN |
| TC39 | Effective privileges and existing row snapshots before/after unchanged except authorized delta. | §07 pre/post snapshots/grants equal,all0,no approveddelta applied. | PASS |
| TC40 | Default regression actual results and exit0. | §08 default17pass/exit0,independentDBvarsremoved. | PASS |
| TC41 | Independent full PostgreSQL regression actual results and exit0. | §08 independentfull171pass/exit0=91base+80new,noBE10source/tests copied. | PASS |
| TC42 | Runtime JPA validation and health liveness, no write tests dev. | §13 actualnormalruntime10repos/EMF/health200/gracefulshutdown,no devwrites. | PASS |
| TC43 | Original BE-10 protected files/USER DOCX unchanged; scope/diff check. | §15 original protectedhashes/status/index compared unchanged;exactnewallowlist2files. | PASS |
| TC44 | Combined BE-10+BE-11 full regression after dependency and transfer approval. | §01/15 BE10final dependency+explicit integration gate pending; no combined regression. | BLOCKED |
| TC45 | Optional bounded two-connection concurrency scenario only approved isolated resources; service tests deferred. | Optional bounded concurrency deferred; no approved isolated committed fixtures/lifecycle; BE15/43 service work not done. | NOT RUN |

TC summary {"PASS":37,"BLOCKED":5,"NOT RUN":3}.45validation scenarios không phải80new/171full automated test count.

## 17. Acceptance matrix AC01–AC39

| AC | Criterion | Actual evidence / applicability | Status |
| --- | --- | --- | --- |
| AC01 | Correct repo/branch/base ancestry; actual preflight outputs. | §02 actual branch/base/ancestry/remote. | PASS |
| AC02 | BE-10 dependency status verified; phase A/B explicit. | §01/04 BE10actualBLOCKED;PhaseA vsBexplicit. | PASS |
| AC03 | Workspace strategy authorized; original BE-10/user files preserved by hashes/status. | §01 D01userapprovedworktree;§15 protectedoriginalhashes. | PASS |
| AC04 | Exact WBS and SRS mapping with source locations. | §03/04 SRS6.3/7.3–7.6 +actualroadmapBE11/15/16/43. | PASS |
| AC05 | Canonical V1 hash and catalog counts reconciled; actual manifest. | §05 actualbusinesscounts63/27/70,37CHECK;§02canonicalhashreconciled. | PASS |
| AC06 | FK inventory coverage matrix with intended positive/negative outcomes or explicit gaps. | §05 all9FK positive/negative runtime or explicitcatalogdelete limitation. | PASS |
| AC07 | PK/UNIQUE/NOT NULL inventory coverage with precise assertions. | §05 completeinventory,10PKbehavior/UNIQUEcoverage;1redundantUQ notisolated,11/60NNbehavior +49catalog-only. | PARTIAL |
| AC08 | CHECK inventory coverage (actual 37 expected), no unreported gaps. | §05 all37CHECKaccounted,36directbehavior +statusindirectrejection byassignee,definitionverified;notisolatedstatusCHECKerror. | PARTIAL |
| AC09 | Conversation statuses and actual assignment constraints tested. | §05/08 allstatuses+assigneecombinations/overlap recorded. | PASS |
| AC10 | Sender type and actual related constraints tested. | §05/08 validJPA4senders+newlabel/attributionCHECKnegatives. | PASS |
| AC11 | Per-conversation sequence/client key uniqueness verified. | §05/08 actualmessagekeys scopedpositive/negative. | PASS |
| AC12 | Cross-conversation reply invariant verified per V1. | §05 compositeFK existingruntimeJPA +newpositivegraph. | PASS |
| AC13 | Partial unique active model tested with isolated synthetic records. | §05/08 runtimeactive-modelindex syntheticfixtures rolledback. | PASS |
| AC14 | Active FAQ subtopic uniqueness and inactive semantics tested. | §05/08 activeFAQ/history distinctpairs semantics. | PASS |
| AC15 | NULL/numeric/JSONB/enum boundary semantics evidence. | §05/08 physicalNULL/numeric/JSONB/enum behavior andservicegaps. | PASS |
| AC16 | Test-only successful counter increment + message insert evidence; D02 approval if needed. | §09 D02notapproved;noUPDATE/counterrollbackproof,nextallocationNOTRUN. | BLOCKED |
| AC17 | Late-failure rollback proves successful UPDATE undone and message set unchanged; exact SQLSTATE. | §09 D02notapproved;noUPDATE/counterrollbackproof,nextallocationNOTRUN. | BLOCKED |
| AC18 | Transaction scope clearly stated, no fake committed-state guarantee. | §07/09/10 nofalsecommittedstateclaim;counterUPDATE NOTRUN. | PASS |
| AC19 | Actual UTC Instant/precision/date format verification. | §11 actualfixedInstant/offset/sessiontime/default/JSONexistingmapper. | PASS |
| AC20 | Existing migration validate/history/checksum and authorized rerun evidence. | §10 actualV1validate/rerun/historyunchanged,currentregression. | PASS |
| AC21 | Clean migration on authorized isolated DB or explicit blocked/historical evidence (not current PASS). | §10 noapprovedisolatedcleantarget;historicalBE08notfreshPASS. | BLOCKED |
| AC22 | Upgrade requirement resolved with actual version path or owner-confirmed interpretation; no invented V2. | §10 inventoryV1-only,upgradeacceptanceD04ownerdecisionpending. | BLOCKED |
| AC23 | Authorized role/target/effective permissions verified; no unapproved grants. | §07 actualtestrole/target/effectivegrants,noapprovaldelta. | PASS |
| AC24 | No test writes to dev and all fixtures isolated; before/after evidence. | §07/13 testonlyruntimewrites,allfixtures0after,devreadonlysmoke. | PASS |
| AC25 | V1/history/schema preserved; no new default migration. | §02/07/10 canonicalV1HEAD/index/working/JAR,noDB/schema/historymutation. | PASS |
| AC26 | Default build actual PASS, no DB requirement. | §08 actual17defaultPASS/noDBvars. | PASS |
| AC27 | Independent full suite actual PASS; all reports/exit codes. | §08 actual171fullPASS,nozero-testdiscovery. | PASS |
| AC28 | Regression objectives preserved; no skipped/disabled tests hidden. | §04/08 existing91preserved,noneedited/disabled,0skipped. | PASS |
| AC29 | Runtime JPA validate/health checked or status and reason reported. | §13 actualEMF/10repos/health200/gracefulshutdown. | PASS |
| AC30 | SQL vs service guarantees and future coverage gaps recorded. | §06 explicitDBvsservice/future coverage. | PASS |
| AC31 | BE-11 report includes coverage, findings, commands and evidence. | Thisreport fullmatrix/findings/commands/evidence/statuses. | PASS |
| AC32 | No unrelated code, modules, BE-10 or next task changes. | §15 onlynewtest/report;originalsharedfilesuntouched;V1checkoutcanonicalrestorationexplained. | PASS |
| AC33 | No secrets, safe artifact scan. | §07/15 finalknown-secretscan/noignoredcredentialcopy. | PASS |
| AC34 | BE-10 final dependency gate satisfied before integration/delivery. | §01/15 BE10finaldependencyandPhaseBresume/transfernotapproved;nocombinedrun. | BLOCKED |
| AC35 | Combined full regression actual PASS after integration with final BE-10. | §01/15 BE10finaldependencyandPhaseBresume/transfernotapproved;nocombinedrun. | BLOCKED |
| AC36 | No unresolved critical/high mandatory blocker. | §14 HIGHmandatory permission/resource/dependency gates remain;notnewtestcorrectnessdefects. | BLOCKED |
| AC37 | One BE-11 commit, exact staging, remote verification after full gate. | §15 explicitPhaseA nostage/commit/push;noactualBE11SHA/link. | BLOCKED |
| AC38 | No main merge or history rewrite, user files preserved. | §02/15 no mainmerge/historyrewrite;originalhashespreserved. | PASS |
| AC39 | Final report distinguishes actual vs historical, partial vs final. | §01/08/10/18 historical/current/partial/finalevidence separated. | PASS |

AC summary {"PASS":29,"PARTIAL":2,"BLOCKED":8}.Không đổi mandatory gate thành N/A để claim ready. FullBE11BLOCKED,permittedPhaseAtestsverified.

## 18. Final Output Contract cross-reference

| Q | Actual result / evidence |
| --- | --- |
| Q01 | §01 BE11/EPIC02/G2/P0,PhaseA,fullstatusBLOCKED. |
| Q02 | §02/15 originalbranch/HEAD/remote/ancestry/worktree/hashproof. |
| Q03 | §01/04 BE10actualBLOCKED,independentvsblockedobjectives. |
| Q04 | §03/04/06 sourceinventory/precedence/reconciliation/missingData/resources. |
| Q05 | §07 actualDB/testrole/grants,noapproveddeltaexecuted. |
| Q06 | §05 full63constraint/27index/60NNmatrix+source lines/definitions/methods/status. |
| Q07 | §05/08 exact23502/23503/23505/23514,labels/composite/scope;catalog-onlylimits. |
| Q08 | §06/08 syntheticmodel/FAQphysicaltests,notactivation/matchingapproval. |
| Q09 | §09 N1/UPDATE/failedINSERT/rollback/nextN+1specimenplanned;NOTRUN D02,nofakeproof. |
| Q10 | §10 currentvalidate/rerunPASS,clean/withdata/upgradeblocked/historicalseparated. |
| Q11 | §11 microsecondInstant/offset/default/Jacksonexistingevidence. |
| Q12 | §07 fullpre/postequal,allrows0,sourcehistorygrantsunchanged. |
| Q13 | §08 baseline91,new80,total171,default17included,0fail/error/skip. |
| Q14 | §12 exactcwd/commands/exits/reports;§13 actualruntime. |
| Q15 | §17 AC01–39 statuses/evidence/applicability,mandatoryblockers. |
| Q16 | §14 severity/findings/fixes/remaining;selfreviewnotindependentaudit. |
| Q17 | §15 actualnew2paths,READMEdeferred,protectedfiles/security/scope. |
| Q18 | §15 PhaseA noGitdelivery/noinventedcommitURL,mainunchanged. |
| Q19 | §19 JDK21/concurrency/service/migration/officialseed/dependencylimitations. |
| Q20 | §19 actualevidence/screenshotguidance/nextactions;noBE12implementation. |

## 19. Remaining gates / evidence guidance / Phase A stop

- BE11-D02: owner quyết định exact temporary counter-column UPDATE/revoke package §09. Chưa được duyệt, không tự cấp.
- BE11-D03/D04: isolated migration resource lifecycle và version-upgrade acceptance khi chỉV1. Không tự tạo DB/role/V2/committed fixture.
- BE10 final dependency: official source/permissions/committed seed và owner confirmation vẫn pending. Không tự giải quyết bằng BE11 hoặc chạy root BE10suite concurrently.
- Phase B chỉ explicit owner resume/approvedtransfer sau BE10acceptance; run combined regression và các mandatorygates trước oneBE11commit. Không remove worktree hoặc commitpartial để unblock.
- Java21directruntime,Windows-otherplatform/CI,actualwrongDBorrolewrite,DELETEreferentialruntime,concurrentserviceclaims/callbacks/committeddurability **NOT RUN**.
- Exactallocatedcounterproof NOTRUN dù newinsertrollback PASS. No service/auth/API/ML/WS/BE12/15/16/43implementation.
- Gitstat-onlyV1M phải được hiểu cùngzero patch vàexactHEAD/index/workingSHA; không stage hoặc transfer V1 vớiBE11patch.
- Evidence thực: final Surefire/Failsafe XML/logs, BE11fixtureUUID/SQLSTATE lines, readonlyprepost JSON vàruntime tooloutput.
- Nếu cần ảnh evidence, mở actualfinal test summary để chụp **BE-11_Test_Validation.png**. Sequence rollback ảnh **BE-11_Sequence_Rollback.png** chỉ sau testUPDATE thật đã được duyệt/chạy; hiện không có. Migration evidence chỉ sauactualauthorizedfresh run.
- **BE-11_GitHub_Commit.png** chỉ sauactualpublishedBE11commit; hiện không cócommit. Không tạo synthetic/fake screenshots; screenshot capture NOTRUN.
- BE12/G2overall readiness chưa đủ do cácgatestrên; chỉ đánhgiádependency,không triểnkhai tasktiếp.
Dừng sau PhaseAreport vàretained isolated changes. Không tự ACCEPTED/MarkDone.
