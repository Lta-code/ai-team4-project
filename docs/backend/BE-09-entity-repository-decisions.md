# BE-09 — JPA Entity and Repository Mapping Report

## 01. Task Summary

| Field | Actual |
| --- | --- |
| Task |BE-09 JPA Entity and Repository Mapping,EPIC02/G2,P0 |
| Dependency |BE-08 commit25c867fe8f3a77944197417f46261da0a15f651e |
| Initial status |Preflight passed, additional test DML initially pending |
| Owner approval |Async reply “Phê duyệt gói DML BE-09”,25/11/2026 |
| Technical result |IMPLEMENTATION_READY_FOR_REVIEW after publication gates |
| Snapshot |Pre-commit; Git-only criteria resolved in final response |
| Acceptance |No ACCEPTED claim; self-review is not human/independent acceptance |

10 entities/70 physical columns/10 repositories/13 derived methods implemented and exercised with real PostgreSQL runtime role.54 new JPA tests plus37 retained tests=91 unique automated cases. No V1/schema changes/seed/business service/API/BE10 work.

## 02. Repository and Dependency

Workspace D:/Uet/Third_Year/AI/Project/ai-team4-project; origin https://github.com/Lta-code/ai-team4-project.git; feature/backend. Initial HEAD/origin=25c867fe8f3a77944197417f46261da0a15f651e; BE08 ancestry verified,fetch divergence0/0. Main/origin09007f81b562deae0fd9414e383c6bed9855c355. Final commit/push after this snapshot recorded in final response.

Both user attachments compared from MASTER marker: same requirements; expanded copy preserves generic Repository type arguments/path placeholders omitted by formatting in condensed copy. No semantic task conflict or invented extra scope.

Pre-change default17 and full PostgreSQL37 tests passed; pre-change full build28.722s. Initial tracked/index clean, two unrelated untracked DOCX preserved:

| File | SHA256 before/after |
| --- | --- |
| Đặc tả Bài Toán.docx |a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b |
| AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx |88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450 |

Sources: canonical V1 read in BE08 and byte reverified here; actual PG metadata/source manifest; BE06–08 configuration/tests/reports; SRS v2.0 Ch6/7/security/integrity, root detailed roadmap BE08–17 and database-related G1 contracts already reviewed and unchanged. Actual roadmap filename lacks suffix(2); parent SRS DOCX used, no claim of separate PDF review. Historical BE06–08/G1/source docs read-only.

## 03. Technology Baseline

Java target21,development/test/runtime Temurin25;Spring Boot3.5.16,Maven3.9.12,PG17.9,JDBC42.7.11,Hikari6.3.3,Hibernate6.6.53.Final,Flyway core/PG11.7.2,Spring Data JPA3.5.13,Wrapper3.3.4. POM/wrapper/7 dependencies/coordinates/package unchanged. Effective compiler release21 and class major65 checked; no extra JSONB library/Lombok/H2/Actuator/Security/infrastructure. **Java21 runtime verification: NOT RUN.**

Technical references: [Hibernate6.6 UUID identifiers](https://docs.jboss.org/hibernate/orm/6.6/introduction/pdf/Hibernate_Introduction.pdf), [Spring Data entity state detection](https://docs.spring.io/spring-data/jpa/reference/jpa/entity-persistence.html). Local compile/schema/persistence execution, not documentation alone, establishes behavior.

## 04. Canonical Schema Verification

V1 path backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql;11727 UTF-8/LF bytes. SHA256 before/after/source/JAR/committed baseline:
`f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`.

Both DBs:exact10 business tables/70 columns/10PK/9FK/7UNIQUE/37CHECK/10 explicit+17 supporting indexes/0 sequences. History exactly1 successful V1,script V1__init_ai_chatbot.sql,Flyway checksum159877715,installed_by respective ai_chatbot_migrator/ai_chatbot_test_migrator. No new history/version/schema objects. Initial/final business rows0,observed rather than assumed/reset.

Read-only catalog verification uses existing BE08 CanonicalSchemaManifest SQL; before/after snapshots semantically identical, dev/test differ only object owner role. V1/history never written by BE09; no migration/V2/entity generation DDL.

## 05. Entity Inventory

| Entity | Table | Mapped columns | Expected | Status |
| --- | --- | --- | --- | --- |
| CustomerSession | customer_sessions | 4 | 4 | PASS |
| StaffUser | staff_users | 6 | 6 | PASS |
| Conversation | conversations | 7 | 7 | PASS |
| Message | messages | 10 | 10 | PASS |
| ModelVersion | model_versions | 6 | 6 | PASS |
| IntentPrediction | intent_predictions | 7 | 7 | PASS |
| Product | products | 10 | 10 | PASS |
| Faq | faqs | 7 | 7 | PASS |
| HandoffEvent | handoff_events | 6 | 6 | PASS |
| TrainingExample | training_examples | 7 | 7 | PASS |

No FlywayHistoryEntity/BaseEntity/inheritance. Field access consistent; public no-arg constructors,typed getters/setters (ID read-only to caller),no business logic.

## 06. Column Mapping Matrix

Source expected definitions come from immutable V1/BE08 manifest,not field-count guesses. Actual metamodel/column annotation set exactly matches source and all mapped fields compared after database flush/clear/read-back. Scalar FK counted once; no read-only association duplicates.

| Table | Column | SQL type | Java field | Java type | Mapping | Status |
| --- | --- | --- | --- | --- | --- | --- |
| customer_sessions | id | uuid | CustomerSession.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| customer_sessions | public_token_hash | character varying(128) | CustomerSession.publicTokenHash | String | @JsonIgnore; @Column(name = "public_token_hash", nullable = false, length = 128) | PASS |
| customer_sessions | created_at | timestamp with time zone | CustomerSession.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| customer_sessions | expires_at | timestamp with time zone | CustomerSession.expiresAt | Instant | @Column(name = "expires_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| staff_users | id | uuid | StaffUser.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| staff_users | email | character varying(255) | StaffUser.email | String | @Column(name = "email", nullable = false, length = 255) | PASS |
| staff_users | password_hash | character varying(255) | StaffUser.passwordHash | String | @JsonIgnore; @Column(name = "password_hash", nullable = false, length = 255) | PASS |
| staff_users | role | character varying(20) | StaffUser.role | StaffRole | @Enumerated(EnumType.STRING); @Column(name = "role", nullable = false, length = 20) | PASS |
| staff_users | is_active | boolean | StaffUser.active | Boolean | @Column(name = "is_active", nullable = false) | PASS |
| staff_users | created_at | timestamp with time zone | StaffUser.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| conversations | id | uuid | Conversation.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| conversations | customer_session_id | uuid | Conversation.customerSessionId | UUID | @Column(name = "customer_session_id", nullable = false) | PASS |
| conversations | assigned_staff_id | uuid | Conversation.assignedStaffId | UUID | @Column(name = "assigned_staff_id", nullable = true) | PASS |
| conversations | status | character varying(24) | Conversation.status | ConversationStatus | @Enumerated(EnumType.STRING); @Column(name = "status", nullable = false, length = 24) | PASS |
| conversations | last_message_seq | bigint | Conversation.lastMessageSeq | Long | @Column(name = "last_message_seq", nullable = false) | PASS |
| conversations | created_at | timestamp with time zone | Conversation.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| conversations | updated_at | timestamp with time zone | Conversation.updatedAt | Instant | @Column(name = "updated_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| messages | id | uuid | Message.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| messages | conversation_id | uuid | Message.conversationId | UUID | @Column(name = "conversation_id", nullable = false) | PASS |
| messages | replied_to_message_id | uuid | Message.repliedToMessageId | UUID | @Column(name = "replied_to_message_id", nullable = true) | PASS |
| messages | client_message_id | uuid | Message.clientMessageId | UUID | @Column(name = "client_message_id", nullable = false) | PASS |
| messages | sequence_no | bigint | Message.sequenceNo | Long | @Column(name = "sequence_no", nullable = false) | PASS |
| messages | sender_type | character varying(16) | Message.senderType | SenderType | @Enumerated(EnumType.STRING); @Column(name = "sender_type", nullable = false, length = 16) | PASS |
| messages | sender_staff_user_id | uuid | Message.senderStaffUserId | UUID | @Column(name = "sender_staff_user_id", nullable = true) | PASS |
| messages | content | text | Message.content | String | @Column(name = "content", nullable = false, columnDefinition = "text") | PASS |
| messages | request_payload_hash | character(64) | Message.requestPayloadHash | String | @JsonIgnore; @JdbcTypeCode(SqlTypes.CHAR); @Column(name = "request_payload_hash", nullable = true, length = 64) | PASS |
| messages | created_at | timestamp with time zone | Message.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| model_versions | id | uuid | ModelVersion.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| model_versions | version | character varying(40) | ModelVersion.version | String | @Column(name = "version", nullable = false, length = 40) | PASS |
| model_versions | training_dataset_hash | character varying(128) | ModelVersion.trainingDatasetHash | String | @Column(name = "training_dataset_hash", nullable = true, length = 128) | PASS |
| model_versions | metrics_json | jsonb | ModelVersion.metricsJson | JsonNode | @JdbcTypeCode(SqlTypes.JSON); @Column(name = "metrics_json", nullable = false, columnDefinition = "jsonb") | PASS |
| model_versions | active | boolean | ModelVersion.active | Boolean | @Column(name = "active", nullable = false) | PASS |
| model_versions | created_at | timestamp with time zone | ModelVersion.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| intent_predictions | id | uuid | IntentPrediction.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| intent_predictions | message_id | uuid | IntentPrediction.messageId | UUID | @Column(name = "message_id", nullable = false) | PASS |
| intent_predictions | model_version_id | uuid | IntentPrediction.modelVersionId | UUID | @Column(name = "model_version_id", nullable = false) | PASS |
| intent_predictions | intent_code | character varying(40) | IntentPrediction.intentCode | IntentCode | @Enumerated(EnumType.STRING); @Column(name = "intent_code", nullable = false, length = 40) | PASS |
| intent_predictions | confidence | numeric(6,5) | IntentPrediction.confidence | BigDecimal | @Column(name = "confidence", nullable = false, precision = 6, scale = 5) | PASS |
| intent_predictions | decision | character varying(20) | IntentPrediction.decision | PredictionDecision | @Enumerated(EnumType.STRING); @Column(name = "decision", nullable = false, length = 20) | PASS |
| intent_predictions | created_at | timestamp with time zone | IntentPrediction.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| products | id | uuid | Product.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| products | sku | character varying(80) | Product.sku | String | @Column(name = "sku", nullable = false, length = 80) | PASS |
| products | name | character varying(255) | Product.name | String | @Column(name = "name", nullable = false, length = 255) | PASS |
| products | category | character varying(120) | Product.category | String | @Column(name = "category", nullable = true, length = 120) | PASS |
| products | price | numeric(12,2) | Product.price | BigDecimal | @Column(name = "price", nullable = true, precision = 12, scale = 2) | PASS |
| products | stock_qty | integer | Product.stockQty | Integer | @Column(name = "stock_qty", nullable = true) | PASS |
| products | attributes_json | jsonb | Product.attributesJson | JsonNode | @JdbcTypeCode(SqlTypes.JSON); @Column(name = "attributes_json", nullable = false, columnDefinition = "jsonb") | PASS |
| products | is_active | boolean | Product.active | Boolean | @Column(name = "is_active", nullable = false) | PASS |
| products | created_at | timestamp with time zone | Product.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| products | updated_at | timestamp with time zone | Product.updatedAt | Instant | @Column(name = "updated_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| faqs | id | uuid | Faq.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| faqs | intent_code | character varying(40) | Faq.intentCode | IntentCode | @Enumerated(EnumType.STRING); @Column(name = "intent_code", nullable = false, length = 40) | PASS |
| faqs | subtopic | character varying(80) | Faq.subtopic | String | @Column(name = "subtopic", nullable = false, length = 80) | PASS |
| faqs | question | text | Faq.question | String | @Column(name = "question", nullable = false, columnDefinition = "text") | PASS |
| faqs | answer_template | text | Faq.answerTemplate | String | @Column(name = "answer_template", nullable = false, columnDefinition = "text") | PASS |
| faqs | is_active | boolean | Faq.active | Boolean | @Column(name = "is_active", nullable = false) | PASS |
| faqs | updated_at | timestamp with time zone | Faq.updatedAt | Instant | @Column(name = "updated_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| handoff_events | id | uuid | HandoffEvent.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| handoff_events | conversation_id | uuid | HandoffEvent.conversationId | UUID | @Column(name = "conversation_id", nullable = false) | PASS |
| handoff_events | staff_user_id | uuid | HandoffEvent.staffUserId | UUID | @Column(name = "staff_user_id", nullable = true) | PASS |
| handoff_events | reason | character varying(100) | HandoffEvent.reason | String | @Column(name = "reason", nullable = true, length = 100) | PASS |
| handoff_events | event_type | character varying(24) | HandoffEvent.eventType | HandoffEventType | @Enumerated(EnumType.STRING); @Column(name = "event_type", nullable = false, length = 24) | PASS |
| handoff_events | created_at | timestamp with time zone | HandoffEvent.createdAt | Instant | @Column(name = "created_at", nullable = false, columnDefinition = "timestamp with time zone") | PASS |
| training_examples | id | uuid | TrainingExample.id | UUID | @Id; @GeneratedValue(strategy = GenerationType.UUID); @Column(name = "id", nullable = false, updatable = false) | PASS |
| training_examples | text | text | TrainingExample.text | String | @Column(name = "text", nullable = false, columnDefinition = "text") | PASS |
| training_examples | intent_code | character varying(40) | TrainingExample.intentCode | IntentCode | @Enumerated(EnumType.STRING); @Column(name = "intent_code", nullable = false, length = 40) | PASS |
| training_examples | split | character varying(12) | TrainingExample.split | DatasetSplit | @Convert(converter = DatasetSplitConverter.class); @Column(name = "split", nullable = false, length = 12) | PASS |
| training_examples | source_type | character varying(20) | TrainingExample.sourceType | TrainingSourceType | @Convert(converter = TrainingSourceTypeConverter.class); @Column(name = "source_type", nullable = false, length = 20) | PASS |
| training_examples | consent_verified | boolean | TrainingExample.consentVerified | Boolean | @Column(name = "consent_verified", nullable = false) | PASS |
| training_examples | dataset_version | character varying(40) | TrainingExample.datasetVersion | String | @Column(name = "dataset_version", nullable = false, length = 40) | PASS |

DB defaults stay unchanged. Java constructor defaults match boolean/sequence/status/empty JSON object source defaults where applicable; timestamp generation and UUID differences explained below. No float/double/OID/ordinal/native enum/new version columns.

## 07. Package Structure

Root io.github.ltacode.aichatbot; original app/health/config retained. Actual added package contents:

| Feature package | Actual classes |
| --- | --- |
| session | CustomerSession, CustomerSessionRepository |
| staff | StaffUser, StaffUserRepository, StaffRole |
| conversation | Conversation, ConversationRepository, ConversationStatus |
| message | Message, MessageRepository, SenderType |
| model | ModelVersion, ModelVersionRepository |
| prediction | IntentPrediction, IntentPredictionRepository, PredictionDecision |
| product | Product, ProductRepository |
| faq | Faq, FaqRepository |
| handoff | HandoffEvent, HandoffEventRepository, HandoffEventType |
| training | TrainingExample, TrainingExampleRepository, DatasetSplit, TrainingSourceType, DatasetSplitConverter, TrainingSourceTypeConverter |
| intent | IntentCode (shared by prediction/faq/training) |

30 new production files:10 entities,10 repositories,8 enums,2 converters. No empty future packages/services/controllers/DTO mappers. New test JpaRepositoryIT stays in existing database test package.

Exact40-path scope:these30 files; application-local.yml/application-test.yml/application-migration.yml;existing DatabaseConnectionVerifier;existing DatabaseConfigurationTest/PostgreSqlConnectionIT/FlywayMigrationIT;new JpaRepositoryIT;backend README;this report. POM/base YAML/foundation YAML/template/wrapper/health/BE08 helper+manifest/canonical SQL unchanged.

## 08. Identifier Strategy

All10 @Id UUID +@GeneratedValue(strategy=GenerationType.UUID),no id setter/no assigned-id Persistable workaround. Fresh ID null makes Spring Data save persist; tests assert returned same instance,non-null UUID,actual DB ID and findById after clear. Object identity hashCode stays stable across generated ID because no equals/hashCode override.

Hibernate generates UUID in Java before INSERT; PostgreSQL gen_random_uuid default remains for other callers but is not invoked when Hibernate supplies ID. No sequence/IDENTITY/table generator,new columns or default edits. No claim that equal IDs across different Entity instances imply Object.equals equality; future collection/proxy equality decisions require their use case.

## 09. Temporal and UTC Mapping

All TIMESTAMPTZ use Instant,columnDefinition timestamp with time zone. @PrePersist in timestamp-bearing entities fills missing createdAt and updatedAt using application Instant.now truncated to microseconds; supplied values retained. updatedAt defaults to createdAt where both exist,not automatic @PreUpdate. expiresAt must be supplied; fixed1-hour fixture is not a token TTL decision.

Actual fixed2026-11-25T00:00:00.123456Z round-trips; test SET LOCAL America/New_York retains same moment.100ns remainder example reads back at PG microsecond precision; do not promise all nanoseconds or universal truncation/rounding. Local/test Hibernate JDBC time_zone UTC; server/session baseline remains Asia/Bangkok,global timezone untouched.

Spring ObjectMapper serializes a test-only TimePayload(Instant) to exact ISO8601 Z JSON. No business DTO/controller created,so no claim of completed future REST timestamp serialization. Lifecycle timestamp test verifies missing values filled and read from DB.

## 10. Numeric and Nullability

Product.price BigDecimal12,2,confidence BigDecimal6,5,stockQty nullable Integer,BIGINT fields Long. Tests preserve1234567.89/scale2,confidence0.87654/scale5,boundaries0.00000 and1.00000,NULL unknown price/stock and valid zero0.00/0. No floating-point equality,money formatting or proposed ML rounding policy. PG may round excess scale; no blanket reject guarantee or new business rounding decision.

## 11. JSONB Mapping

Model metricsJson and Product attributesJson use JsonNode,@JdbcTypeCode(JSON),jsonb columnDefinition,per-instance empty object defaults. Actual pg_typeof=jsonb/jsonb_typeof=object,empty/nested/Unicode/integer/boolean values and semantic equality verified through DB. Not JSON string/double encoding/OID/custom UserType/external dependency.

Selected update replaces attributes JsonNode,flushes/clears/reloads and compares semantically despite different key order. In-place mutation guarantee NOT RUN/not claimed. Array root negative rejected by ck_products_attributes23514. Model active/data registry service not implemented.

## 12. Enum Mapping

| Enum | Exact stored values | Strategy | Actual evidence | Status |
| --- | --- | --- | --- | --- |
| StaffRole | STAFF, ADMIN | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| ConversationStatus | BOT_ACTIVE, WAITING_AGENT, AGENT_ACTIVE, CLOSED | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| SenderType | CUSTOMER, BOT, STAFF, SYSTEM | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| IntentCode | PRODUCT_SEARCH, PRODUCT_INFO, SHIPPING_POLICY, RETURN_POLICY, HUMAN_SUPPORT, OTHER | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| PredictionDecision | AUTO_REPLY, HANDOFF, CLARIFY | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| HandoffEventType | REQUESTED, CLAIMED, RETURNED, CLOSED | Enumerated STRING/VARCHAR | parameterized actual SQL storage/read-back | PASS |
| DatasetSplit | train, val, test | explicit AttributeConverter, no Enumerated | parameterized actual SQL storage/read-back | PASS |
| TrainingSourceType | synthetic, permitted_real | explicit AttributeConverter, no Enumerated | parameterized actual SQL storage/read-back | PASS |

28 parameterized cases,not28 additional scenarios added twice to54. Converter invalid uppercase storage labels rejected as Java IllegalArgumentException before SQL. No @Enumerated+@Convert on same field; no ORDINAL/native database enum. IntentCode shared across3 features,source CHECK labels unchanged.

## 13. Relationship Matrix

| Entity | FK columns | Target | Nullability | Mapping | Fetch | Cascade |
| --- | --- | --- | --- | --- | --- | --- |
| Conversation | customer_session_id | customer_sessions(id) | NOT NULL | scalar UUID (customerSessionId), DB FK | N/A | none |
| Conversation | assigned_staff_id | staff_users(id) | nullable | scalar UUID (assignedStaffId), DB FK | N/A | none |
| Message | conversation_id | conversations(id) | NOT NULL | scalar UUID (conversationId), DB FK | N/A | none |
| Message | sender_staff_user_id | staff_users(id) | nullable | scalar UUID (senderStaffUserId), DB FK | N/A | none |
| Message | conversation_id+replied_to_message_id | messages(conversation_id,id) | NOT NULL+nullable | scalar UUID (conversationId+repliedToMessageId), DB FK | N/A | none |
| IntentPrediction | message_id | messages(id) | NOT NULL | scalar UUID (messageId), DB FK | N/A | none |
| IntentPrediction | model_version_id | model_versions(id) | NOT NULL | scalar UUID (modelVersionId), DB FK | N/A | none |
| HandoffEvent | conversation_id | conversations(id) | NOT NULL | scalar UUID (conversationId), DB FK | N/A | none |
| HandoffEvent | staff_user_id | staff_users(id) | nullable | scalar UUID (staffUserId), DB FK | N/A | none |

All references are scalar UUID,explicit writable column once. Fetch N/A because no ORM association graph; no eager/lazy proxy behavior claimed. No bidirectional collections,cascade or orphanRemoval. DB enforces existing FK/RESTRICT; normal service must query/authorize relationships later.

Composite messages(conversation_id,replied_to_message_id)→messages(conversation_id,id) unchanged; no simple ORM FK invented. Valid same-conversation reply round-trip and repository cross-conversation23503 prove physical semantics. No sequence/claim/state transition/idempotency/ACL behavior implemented by scalar fields or repositories.

## 14. Repository Inventory

All extend JpaRepository<Entity,UUID>,no implementations/generic DAO/BaseRepository/CRUD service.13 custom methods:

| Repository | Entity | ID type | Actual custom methods | Evidence |
| --- | --- | --- | --- | --- |
| CustomerSessionRepository | CustomerSession | UUID | Optional&lt;CustomerSession&gt; findByPublicTokenHash(String publicTokenHash); | matching/not-found/scope/order checks in customerSession test |
| StaffUserRepository | StaffUser | UUID | Optional&lt;StaffUser&gt; findByEmailIgnoreCase(String email); | matching/not-found/scope/order checks in staffUser test |
| ConversationRepository | Conversation | UUID | List&lt;Conversation&gt; findByCustomerSessionIdOrderByCreatedAtAscIdAsc(UUID customerSessionId); | matching/not-found/scope/order checks in conversation test |
| MessageRepository | Message | UUID | Optional&lt;Message&gt; findByConversationIdAndClientMessageId(UUID conversationId, UUID clientMessageId); List&lt;Message&gt; findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(UUID conversationId, Long afterSequence); | matching/not-found/scope/order checks in message test |
| ModelVersionRepository | ModelVersion | UUID | Optional&lt;ModelVersion&gt; findByActiveTrue(); Optional&lt;ModelVersion&gt; findByVersion(String version); | matching/not-found/scope/order checks in modelVersion test |
| IntentPredictionRepository | IntentPrediction | UUID | Optional&lt;IntentPrediction&gt; findByMessageId(UUID messageId); | matching/not-found/scope/order checks in prediction test |
| ProductRepository | Product | UUID | Optional&lt;Product&gt; findBySku(String sku); Optional&lt;Product&gt; findBySkuAndActiveTrue(String sku); | matching/not-found/scope/order checks in product test |
| FaqRepository | Faq | UUID | Optional&lt;Faq&gt; findByIntentCodeAndSubtopicAndActiveTrue(IntentCode intentCode, String subtopic); | matching/not-found/scope/order checks in faq test |
| HandoffEventRepository | HandoffEvent | UUID | List&lt;HandoffEvent&gt; findByConversationIdOrderByCreatedAtAscIdAsc(UUID conversationId); | matching/not-found/scope/order checks in handoffEvent test |
| TrainingExampleRepository | TrainingExample | UUID | List&lt;TrainingExample&gt; findByDatasetVersionAndSplitOrderByIdAsc(String datasetVersion, DatasetSplit split); | matching/not-found/scope/order checks in trainingExample test |

No speculative filtering/pagination/locks/business workflow queries. JpaRepository exposed delete methods do not imply role DELETE rights. Repository lookup is not authorization boundary.

## 15. Database Permissions

Owner async reply explicitly approved exact package before GRANT. Separate object-owner process used ai_chatbot_test_migrator only for scoped grant; never Repository datasource. No new role/password/ownership/global/default privileges.

| Database/role | Tables | Before | Added | Purpose/evidence |
| --- | --- | --- | --- | --- |
| ai_chatbot_test /ai_chatbot_test_app |exact10 business tables |SELECT,USAGE |INSERT |round-trip10 entities,actual privilege+write tests |
| same |products(price,attributes_json,updated_at) |no UPDATE |column-level UPDATE only |BigDecimal/NULL/JSON replacement/time tests |
| ai_chatbot_dev /ai_chatbot_app |business tables |SELECT,USAGE |NONE |normal startup/read validation only |
| both runtime roles |history/schema/admin scope |no history/DDL/admin/peer privileges |NONE |negative privilege assertions/catalog |

Executed grant (not migration SQL):GRANT INSERT on10 explicit table names;GRANT UPDATE(price,attributes_json,updated_at) ON products to test app. No table-wide UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,CREATE or history privileges. Product DynamicUpdate emits only changed columns approved; real update passes with narrow grants. Actual catalog confirms test column update set exactly3,dev none,all roles non-superuser/no extra memberships/peer CONNECT. Current runtime DML is test capability,not production business grant approval.

## 16. JPA Configuration

| Mode | JPA/repos | DDL policy | Flyway | Other |
| --- | --- | --- | --- | --- |
| local |Boot auto-config enabled;10 repos |validate |disabled |OSIVfalse,JDBC timezoneUTC |
| test |same,isolated runtime role |validate |disabled |actual PostgreSQL,no replacement/H2 |
| foundation |existing exclusions retained |base none |excluded |default tests no DB credentials |
| local/test +migration |Hibernate excluded,repos disabled |none override |explicit enabled,dedicated credentials |no HTTP,classpath V1 |

No custom EMF/DataSource/transaction manager or scanning framework. Existing root scan finds all actual packages.

Direct BE09 conflict: Hibernate now borrows connection before old SmartInitializingSingleton verifier. Invalid config could reach driver first; actual9-negative regression initially failed. Existing verifier now additionally validates required vars/URL in BeanFactoryPostProcessor,using EnvironmentAware/lazy DataSource provider (constructor-injection postprocessor attempt failed because BPP not yet active). SQL identity query retained after singleton initialization. Blank URL error now names DB_URL before Boot construction;6 missing/blank and3 invalid URL cases retained and pass. No early pool creation,URL/credential echo or new management framework.

## 17. Hibernate Schema Validation

Actual EMF initialized under Hibernate6.6.53.Final with environment ddl-auto validate and **factory.getProperties().get("hibernate.hbm2ddl.auto")=validate** asserted. Metamodel exactly10 expected Entity classes,10 repository beans,70 unique annotated source columns with nullability/type checks. Hibernate accepts UUID/TIMESTAMPTZ/CHAR64/JSONB/NUMERIC/VARCHAR physical schema.

This startup/property/metamodel/persistence evidence proves configured validation ran successfully; not a claim Hibernate checks every CHECK/index/FK business invariant. BE08 full catalog tests retained separately. Schema validation failure injection via ALTER/malformed schema NOT RUN,no authorized disposable schema requested;canonical dev/test never modified to force failure.

## 18. Entity Round-trip Results

Every row below saves via actual repository under ai_chatbot_test_app,flushes SQL,clears persistence context,finds again from DB,asserts different object reference and all @Column field values. Scalar FK targets are created in dependency order. Actual Spring-managed DataSource/JPA transaction,not raw-owner JDBC for repository proof.

| Entity | Operation | Flush | Clear | DB read-back | Status |
| --- | --- | --- | --- | --- | --- |
| CustomerSession | repository save/findById, field-by-field read-back | yes | yes | customer_sessions actual PG, runtime role | PASS |
| StaffUser | repository save/findById, field-by-field read-back | yes | yes | staff_users actual PG, runtime role | PASS |
| Conversation | repository save/findById, field-by-field read-back | yes | yes | conversations actual PG, runtime role | PASS |
| Message | repository save/findById, field-by-field read-back | yes | yes | messages actual PG, runtime role | PASS |
| ModelVersion | repository save/findById, field-by-field read-back | yes | yes | model_versions actual PG, runtime role | PASS |
| IntentPrediction | repository save/findById, field-by-field read-back | yes | yes | intent_predictions actual PG, runtime role | PASS |
| Product | repository save/findById, field-by-field read-back | yes | yes | products actual PG, runtime role | PASS |
| Faq | repository save/findById, field-by-field read-back | yes | yes | faqs actual PG, runtime role | PASS |
| HandoffEvent | repository save/findById, field-by-field read-back | yes | yes | handoff_events actual PG, runtime role | PASS |
| TrainingExample | repository save/findById, field-by-field read-back | yes | yes | training_examples actual PG, runtime role | PASS |

Additional fixtures cover nullable/nonnull staff references,valid same-conversation reply,Unicode text,large BIGINT,model Optional.empty before active fixture,JSON/default values and consent metadata as synthetic fixtures only. Test PERMITTED_REAL/true represents a constraint/converter fixture,not evidence of real consent/data permission.

## 19. Repository Query Results

All13 methods executed after flush/clear in10 entity round-trip tests. Session hash lookup matching/absent;staff case-insensitive matching/absent;conversation scope+createdAt/id order+wrong session;message conversation/client key and sequence ascending/after boundary;active model absent/present and version absent;prediction by message/absent;SKU and active-only inactive/absent;FAQ exact intent/subtopic with2 topics+inactive;handoff scope/order/absent;training dataset+converted split and mismatches.

Message history ordered by sequenceNo,not timestamp. Test sequence above JS safe integer demonstrates physical BIGINT/Java Long only,not a new wire/API numeric limit. Optional lookups do not fallback to inactive/arbitrary row.

## 20. Update and Negative Tests

| Case | Actual result | Boundary/rollback | Status |
| --- | --- | --- | --- |
| Product price/JSON/updatedAt replacement |12.34,new nested object,explicit TIME+1s read-back;then priceNULL |only3 granted columns,DynamicUpdate |PASS |
| Missing required SKU |PostgreSQL23502,column sku |actual SQL;not falsely attributed to pre-SQL Hibernate |PASS |
| Duplicate SKU |23505,products_sku_key |actual repository flush |PASS |
| Invalid JSON array root |23514,ck_products_attributes |actual jsonb DB CHECK |PASS |
| Cross-conversation reply |23503,fk_messages_reply_same_conversation |actual composite DB FK |PASS |
| Unknown uppercase converter storage value |Java IllegalArgumentException |no SQL claimed |PASS |
| Rollback after each JPA test |Spring test transaction rollback,AfterTransaction actual counts=initial0 |no SQL on aborted transaction before rollback |PASS |

No retention/delete/concurrency/sequence allocation/service errors tested as BE11/business functionality. Negative SQL logs may include synthetic fixture diagnostics,not real personal data/secrets; hashes/raw message/training content are not logged by entity toString.

## 21. Automated Test Results

| Class/group | Discovered | Executed | Passed | Failed | Errors | Skipped |
| --- | --- | --- | --- | --- | --- | --- |
| ApplicationContextTest |3 |3 |3 |0 |0 |0 |
| LocalFoundationContextTest |1 |1 |1 |0 |0 |0 |
| HealthEndpointTest |4 |4 |4 |0 |0 |0 |
| DatabaseConfigurationTest |9 |9 |9 |0 |0 |0 |
| PostgreSqlConnectionIT |8 |8 |8 |0 |0 |0 |
| FlywayMigrationIT |12 |12 |12 |0 |0 |0 |
| JpaRepositoryIT |54 |54 |54 |0 |0 |0 |
| Total unique |91 |91 |91 |0 |0 |0 |

17 Surefire+74 Failsafe.54 includes28 enum parameterized labels,10 primary entity round-trips,metamodel/lifecycle/time/JSON/precision/query/update/negative/security/privilege cases; do not add subsets/repeats to91. Reports target/surefire-reports and target/failsafe-reports;full logs target/be09-default-build.log and be09-integration-build.log. No mocks/H2/skips.

Retained regression transitions:default foundation classes unchanged;configuration9 retain missing/blank/invalidURL coverage;connection8 now expect EMF/10 entities instead of absence,retain all real connection/negative/isolation/inventory guards;migration12 expect approved INSERT while retaining no broad UPDATE/DELETE/history/DDL protections. BE08 canonical helper/manifest unchanged.

Last added assertion reads actual EMF hbm2ddl.auto,affected54-class rerun passed without migrator env;not only YAML. Full91 clean build predates this test-only strengthening,production unchanged. No failures hidden:early guard/lifecycle/AssertJ overload/missing-field expected category were corrected and affected tests rerun.

## 22. Database Safety

Initial/final dev/test schema snapshot equals canonical/source and each other except owners;10 tables/70 cols/63 constraints/27 indexes/0 sequences. SHA256 V1 unchanged,no V2 or history edits;checksum159877715/successV1 retained.

Observed initial/final rows0 in both. JpaRepositoryIT refuses occupied isolated fixture target instead of resetting/deleting;guard checks actual URL/database/user before every write.54 tests transactions rollback,AfterTransaction confirms counts;final independent read-only checks also0. Development startup does not save entities/seed;dev SELECT-only unchanged. No business DDL generated by Hibernate validate.

## 23. Build Validation

Working directory backend. Exact commands:
- `mvnw.cmd -B -ntp clean verify`:exit0,17 default tests,10.206s,DB/migration vars removed in command process.
- `mvnw.cmd -B -ntp -Ppostgres-it clean verify`:exit0,91 tests,17.282s,test runtime vars+separate migration vars only for Flyway regression.
- `mvnw.cmd -B -ntp -Ppostgres-it -Dit.test=JpaRepositoryIT verify`:exit0,54 JPA cases(+17 default);runtime3 vars only,no migration variables;latest stronger assertion rerun12.446s.
- dependency:tree help:effective-pom:exit0,1.693s,approved versions/release21.

Compile33 production/8 test source files,target21;executable backend/target/chatbot-backend-0.1.0.jar. Class major65,JAR canonical bytes checked. POM/compiler/toolchain not changed,no skipTests. JDK25 dynamic Mockito agent warning retained,no suppression/dependency addition.

## 24. Runtime Verification

Normal command `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local`,SERVER_PORT18087,only3 dev runtime vars;FLYWAY_USER/PASSWORD/SPRING_FLYWAY_USER/PASSWORD removed. Runtime role ai_chatbot_app still SELECT-only.

| Check | Actual evidence25/11/2026 Asia/Saigon | Status |
| --- | --- | --- |
| Startup |17:11:15,PID3440,profilelocal,3.517s |PASS |
| Repositories |scan found10 interfaces |PASS |
| Hibernate |6.6.53.Final,EMF initialized with validate |PASS |
| Connection |17:11:18,result1,ai_chatbot_dev/ai_chatbot_app |PASS |
| HTTP |17:11:44,200 application/json,exact {"status":"UP"} |PASS |
| Shutdown |17:11:47,graceful complete,EMF closing,Hikari completed |PASS |
| Host post-check |PID absent,18087 no listener,PG service Running |PASS |

No normal Flyway/seed/business writes. Separate explicit test,migration command exit0 at17:11:08–09,Flyway validate/no pending migration,SQL identity correct,Hikari shutdown;assert no EMF/repository initialization in migration mode. Evidence target/be09-migration-profile.log. Health source/semantics unchanged,not schema/DB/ML readiness. Ctrl+C PTY status1 is expected intentional interruption,graceful/PID checks establish result.

## 25. Acceptance Criteria

Pre-commit snapshot **142 PASS,0 FAIL/PARTIAL/BLOCKED,3 NOT RUN (AC141–143 Git publication),0 N/A**. Final response resolves Git rows after actual commit/push/remote;document cannot embed its own final commit SHA. Non-required validation-failure injection/Java21 runtime limitations remain separately NOT RUN,not fabricated PASS.

| AC ID | Status | Evidence | Source criterion/notes |
| --- | --- | --- | --- |
| AC-01 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Repository identity đúng. |
| AC-02 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Branch đúng. |
| AC-03 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | BE-08 dependency verified. |
| AC-04 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Canonical V1 integrity verified. |
| AC-05 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Technology baseline unchanged. |
| AC-06 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Database identity verified. |
| AC-07 | PASS | §02–04:repo/BE08/canonical/actual database baseline. | Schema baseline verified. |
| AC-08 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Mapping matrix đầy đủ. |
| AC-09 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Package organization hợp lý. |
| AC-10 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Có đúng 10 business Entity classes. |
| AC-11 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | CustomerSession mapping đúng. |
| AC-12 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | StaffUser mapping đúng. |
| AC-13 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Conversation mapping đúng. |
| AC-14 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Message mapping đúng. |
| AC-15 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | ModelVersion mapping đúng. |
| AC-16 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | IntentPrediction mapping đúng. |
| AC-17 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Product mapping đúng. |
| AC-18 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Faq mapping đúng. |
| AC-19 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | HandoffEvent mapping đúng. |
| AC-20 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | TrainingExample mapping đúng. |
| AC-21 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Mapping đủ 70 physical columns. |
| AC-22 | PASS | §05–07/17:10 entities/70 columns,source-backed manifest+metamodel. | Không duplicate writable column mapping. |
| AC-23 | PASS | §08–09/18:UUID lifecycle/Instant/microseconds/nonUTC+UTC payload. | UUID mapping đúng. |
| AC-24 | PASS | §08–09/18:UUID lifecycle/Instant/microseconds/nonUTC+UTC payload. | Identifier generation hoạt động. |
| AC-25 | PASS | §08–09/18:UUID lifecycle/Instant/microseconds/nonUTC+UTC payload. | TIMESTAMPTZ mapping đúng. |
| AC-26 | PASS | §08–09/18:UUID lifecycle/Instant/microseconds/nonUTC+UTC payload. | Timestamp round-trip thành công. |
| AC-27 | PASS | §08–09/18:UUID lifecycle/Instant/microseconds/nonUTC+UTC payload. | UTC representation foundation được kiểm chứng phù hợp scope. |
| AC-28 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | Numeric precision/scale đúng. |
| AC-29 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | BigDecimal mapping đúng. |
| AC-30 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | Nullable price semantics được bảo toàn. |
| AC-31 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | Nullable stock semantics được bảo toàn. |
| AC-32 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | JSONB metrics mapping đúng. |
| AC-33 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | JSONB attributes mapping đúng. |
| AC-34 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | JSONB round-trip thành công. |
| AC-35 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | TEXT mapping đúng. |
| AC-36 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | CHAR(64) mapping đúng. |
| AC-37 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | BIGINT mapping đúng. |
| AC-38 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | VARCHAR lengths phù hợp. |
| AC-39 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | Nullability phù hợp source. |
| AC-40 | PASS | §06/10–11/18:types/nullability/generation/JSONB/BigDecimal/CHAR64/round-trips. | Default/generation behavior rõ ràng. |
| AC-41 | PASS | §12:8 enum types,28 actual stored-label cases. | StaffRole mapping đúng. |
| AC-42 | PASS | §12:8 enum types,28 actual stored-label cases. | ConversationStatus mapping đúng. |
| AC-43 | PASS | §12:8 enum types,28 actual stored-label cases. | SenderType mapping đúng. |
| AC-44 | PASS | §12:8 enum types,28 actual stored-label cases. | IntentCode mapping đúng. |
| AC-45 | PASS | §12:8 enum types,28 actual stored-label cases. | PredictionDecision mapping đúng. |
| AC-46 | PASS | §12:8 enum types,28 actual stored-label cases. | HandoffEventType mapping đúng. |
| AC-47 | PASS | §12:8 enum types,28 actual stored-label cases. | DatasetSplit lowercase persistence đúng. |
| AC-48 | PASS | §12:8 enum types,28 actual stored-label cases. | TrainingSourceType lowercase persistence đúng. |
| AC-49 | PASS | §12:8 enum types,28 actual stored-label cases. | Không ORDINAL storage. |
| AC-50 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Foreign key mapping đúng. |
| AC-51 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Nullable relationships đúng. |
| AC-52 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Composite message reply FK được bảo toàn. |
| AC-53 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Không unsafe cascade. |
| AC-54 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Không orphan removal trái policy. |
| AC-55 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Fetch strategy có căn cứ. |
| AC-56 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Entity equality strategy không gây lỗi lifecycle rõ ràng. |
| AC-57 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Sensitive fields không xuất hiện trong logging mặc định. |
| AC-58 | PASS | §13/27:scalar FK/composite physical constraint,no cascade,identity equality/safe hashes. | Không expose Entity qua REST. |
| AC-59 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | CustomerSessionRepository tồn tại. |
| AC-60 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | StaffUserRepository tồn tại. |
| AC-61 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | ConversationRepository tồn tại. |
| AC-62 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | MessageRepository tồn tại. |
| AC-63 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | ModelVersionRepository tồn tại. |
| AC-64 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | IntentPredictionRepository tồn tại. |
| AC-65 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | ProductRepository tồn tại. |
| AC-66 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | FaqRepository tồn tại. |
| AC-67 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | HandoffEventRepository tồn tại. |
| AC-68 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | TrainingExampleRepository tồn tại. |
| AC-69 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Repository ID type đúng. |
| AC-70 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Repository methods phù hợp Entity properties. |
| AC-71 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Basic query execution thành công. |
| AC-72 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Query not-found behavior đúng. |
| AC-73 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Active query semantics đúng nếu được implement. |
| AC-74 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Message query ordering đúng nếu được implement. |
| AC-75 | PASS | §14/19:10 UUID repos/13 new query executions,Optional/scoping/active/order. | Không query implementation dư thừa ngoài task. |
| AC-76 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Authorized DML grants được xác minh. |
| AC-77 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Test runtime identity đúng. |
| AC-78 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Runtime không sử dụng superuser. |
| AC-79 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Runtime không sử dụng migrator thay thế. |
| AC-80 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Runtime không có DDL ngoài policy. |
| AC-81 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Runtime không có quyền chỉnh migration history. |
| AC-82 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Dev/test isolation giữ nguyên. |
| AC-83 | PASS | §15:owner approved exact DML,test role identity,no DDL/history/dev writes. | Write tests chỉ chạy test database. |
| AC-84 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | CustomerSession round-trip đạt. |
| AC-85 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | StaffUser round-trip đạt. |
| AC-86 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Conversation round-trip đạt. |
| AC-87 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Message round-trip đạt. |
| AC-88 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | ModelVersion round-trip đạt. |
| AC-89 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | IntentPrediction round-trip đạt. |
| AC-90 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Product round-trip đạt. |
| AC-91 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Faq round-trip đạt. |
| AC-92 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | HandoffEvent round-trip đạt. |
| AC-93 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | TrainingExample round-trip đạt. |
| AC-94 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Actual SQL persistence được chứng minh. |
| AC-95 | PASS | §18:all10 actual PostgreSQL save/flush/clear/read-back,70 fields. | Flush/clear/read-back được thực hiện. |
| AC-96 | PASS | §20:3-column update/rollback/expected SQLSTATE and Java converter errors. | Selected update tests đạt. |
| AC-97 | PASS | §20:3-column update/rollback/expected SQLSTATE and Java converter errors. | Test fixture rollback/cleanup đạt. |
| AC-98 | PASS | §20:3-column update/rollback/expected SQLSTATE and Java converter errors. | Selected mapping constraint smoke tests đạt. |
| AC-99 | PASS | §20:3-column update/rollback/expected SQLSTATE and Java converter errors. | Expected failure cause được kiểm chứng. |
| AC-100 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | EntityManagerFactory thực sự khởi tạo. |
| AC-101 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | JPA Repository beans được khởi tạo. |
| AC-102 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | ddl-auto=validate có hiệu lực. |
| AC-103 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Hibernate schema validation thành công. |
| AC-104 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Không Hibernate schema generation. |
| AC-105 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Không SQL initialization ngoài scope. |
| AC-106 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Foundation profile isolation được bảo toàn. |
| AC-107 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Explicit migration profile hoạt động phù hợp. |
| AC-108 | PASS | §16–17/21:actual EMF validate,foundation isolation,explicit migration noJPA/no-op. | Flyway normal runtime policy giữ nguyên. |
| AC-109 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Không chỉnh canonical migration. |
| AC-110 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Flyway checksum/history không bị sửa trái phép. |
| AC-111 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Schema inventory không thay đổi. |
| AC-112 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Existing business data được bảo toàn. |
| AC-113 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Không persistent test fixtures ngoài dự kiến. |
| AC-114 | PASS | §22:canonical/history/schema/row counts unchanged,no seed. | Không demo seed. |
| AC-115 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Foundation regression coverage được giữ. |
| AC-116 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | PostgreSQL connectivity regression được giữ. |
| AC-117 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Migration regression được giữ. |
| AC-118 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Default clean build đạt. |
| AC-119 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | PostgreSQL integration build đạt. |
| AC-120 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | New persistence tests thực sự chạy. |
| AC-121 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Không skip critical integration tests. |
| AC-122 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Application startup thành công. |
| AC-123 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Runtime database connectivity đạt. |
| AC-124 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Runtime schema validation đạt. |
| AC-125 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | GET /health giữ nguyên. |
| AC-126 | PASS | §21/23–24:91 automated pass,clean builds,normal startup/SQL1/HTTP200/shutdown. | Graceful shutdown đạt. |
| AC-127 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Backend README cập nhật. |
| AC-128 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Mapping/decision record đầy đủ. |
| AC-129 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Pending decisions có owner và impact. |
| AC-130 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Không unresolved critical/high findings cản trở task. |
| AC-131 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Không hard-coded credentials. |
| AC-132 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Không commit secrets. |
| AC-133 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Chỉ allowed paths thay đổi. |
| AC-134 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Frontend/ML/Data không đổi. |
| AC-135 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | G1 contracts không bị sửa trái phép. |
| AC-136 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Không triển khai business services. |
| AC-137 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Không triển khai BE-10 hoặc BE-11 toàn diện. |
| AC-138 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | User files được bảo toàn. |
| AC-139 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | git diff –check đạt. |
| AC-140 | PASS | §26–30:docs/pending/findings/secret/scope/userfiles/diff/stage gates. | Staged diff đúng scope. |
| AC-141 | NOT RUN pre-commit | §29:NOT RUN at snapshot; final Git proof resolves these criteria. | Một commit riêng. |
| AC-142 | NOT RUN pre-commit | §29:NOT RUN at snapshot; final Git proof resolves these criteria. | Push đúng feature/backend. |
| AC-143 | NOT RUN pre-commit | §29:NOT RUN at snapshot; final Git proof resolves these criteria. | Remote commit verified. |
| AC-144 | PASS | §28–31:main unchanged,no inflated claims/BE10+,limitations explicit. | Không merge main. |
| AC-145 | PASS | §28–31:main unchanged,no inflated claims/BE10+,limitations explicit. | Actual results và limitations được phân biệt. |

### Validation scenarios TC01–TC190

190 scenarios include automated/manual/static/Git checks,not190 JUnit tests. Original objective/expected below;group sections provide actual preconditions/input command or test method/result/evidence. Scalar relationship fetch is N/A by design but policy/physical FK criteria checked. Optional schema-failure injection NOT RUN,not part of successful validation claim.

| TC ID | Objective/expected | Actual/evidence | Status |
| --- | --- | --- | --- |
| TC-01 | Repository identity. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-02 | Target branch. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-03 | BE-08 ancestry. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-04 | Canonical V1 checksum. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-05 | Flyway history baseline. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-06 | PostgreSQL server identity. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-07 | Initial schema inventory. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-08 | Pre-change default tests. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-09 | Pre-change PostgreSQL tests. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-10 | User file preservation. | §02–04: repo/ancestry/hash/metadata;17/37 pre-change; user hashes. | PASS |
| TC-11 | Có đúng 10 Entity mappings. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-12 | CustomerSession mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-13 | StaffUser mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-14 | Conversation mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-15 | Message mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-16 | ModelVersion mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-17 | IntentPrediction mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-18 | Product mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-19 | Faq mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-20 | HandoffEvent mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-21 | TrainingExample mapping. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-22 | Mapping đủ 70 physical columns. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-23 | Không có Entity cho flyway_schema_history. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-24 | Không duplicate writable columns. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-25 | Entity package scanning hợp lệ. | §05–07/17:10 entities/70 source columns, actual metamodel and validation. | PASS |
| TC-26 | UUID Java type. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-27 | UUID actual SQL type. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-28 | Identifier generation hoạt động. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-29 | Persisted ID đúng. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-30 | Query by UUID thành công. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-31 | Không tạo sequences. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-32 | Không đổi database UUID defaults. | §08: generated UUID null-id persist/DB ID round-trip;0 sequences/defaults unchanged. | PASS |
| TC-33 | VARCHAR mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-34 | TEXT mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-35 | CHAR(64) mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-36 | BIGINT mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-37 | INTEGER mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-38 | Nullable Integer giữ NULL. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-39 | BOOLEAN mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-40 | UUID FK mapping đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-41 | Nullability đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-42 | Character lengths đúng. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-43 | Defaults/generation behavior được giải thích. | §06/10–11/18: exact mappings, full-field flush/clear/read-back. | PASS |
| TC-44 | TIMESTAMPTZ mapping đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-45 | Instant round-trip đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-46 | PostgreSQL timestamp precision được xử lý đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-47 | Non-UTC session timezone không làm lệch instant. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-48 | created_at mapping đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-49 | updated_at mapping đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-50 | expires_at mapping đúng. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-51 | UTC serialization foundation test. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-52 | Không đổi global database timezone. | §09: fixed Instant/microseconds/non-UTC SET LOCAL/UTC ObjectMapper payload. | PASS |
| TC-53 | Product price BigDecimal. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-54 | Product price precision/scale. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-55 | Product price NULL. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-56 | Stock NULL. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-57 | Confidence BigDecimal. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-58 | Confidence precision/scale. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-59 | Confidence boundary 0. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-60 | Confidence boundary 1. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-61 | Không float/double mapping cho money/confidence. | §10: price/confidence decimals/scales/NULL/zero/0and1 boundaries. | PASS |
| TC-62 | metrics_json mapping. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-63 | attributes_json mapping. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-64 | Empty JSON object. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-65 | Nested JSON object. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-66 | Unicode JSON content. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-67 | Numeric/boolean JSON fields. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-68 | Semantic read-back. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-69 | Actual PostgreSQL JSONB type. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-70 | Không double-encoded JSON. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-71 | JSONB update nếu thuộc test scope. | §11/20: JSONB semantic round-trip/type/root/object/replacement update. | PASS |
| TC-72 | StaffRole String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-73 | ConversationStatus String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-74 | SenderType String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-75 | IntentCode String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-76 | PredictionDecision String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-77 | HandoffEventType String mapping. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-78 | DatasetSplit lowercase storage. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-79 | TrainingSourceType lowercase storage. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-80 | Enum converter read-back. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-81 | Không ordinal storage. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-82 | Stored values khớp canonical CHECK labels. | §12:28 parameterized enum labels, lowercase converter+actual SQL reads. | PASS |
| TC-83 | CustomerSession–Conversation mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-84 | Assigned staff nullable mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-85 | Conversation–Message mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-86 | Message sender staff mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-87 | Message replied-to mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-88 | Composite reply FK semantics. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-89 | Message–IntentPrediction mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-90 | ModelVersion–IntentPrediction mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-91 | Conversation–HandoffEvent mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-92 | StaffUser–HandoffEvent mapping. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-93 | Không unsafe cascade remove. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-94 | Không orphan removal trái policy. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-95 | Không duplicate writable foreign key. | §13: scalar UUIDs, DB FK/composite enforcement; no associations/cascade/dup columns. | PASS |
| TC-96 | CustomerSessionRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-97 | StaffUserRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-98 | ConversationRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-99 | MessageRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-100 | ModelVersionRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-101 | IntentPredictionRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-102 | ProductRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-103 | FaqRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-104 | HandoffEventRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-105 | TrainingExampleRepository bean. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-106 | UUID Repository identifier type. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-107 | Derived queries khởi tạo hợp lệ. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-108 | Actual basic query execution. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-109 | Not-found behavior. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-110 | Active filtering. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-111 | Deterministic ordering nếu query yêu cầu. | §14/19:10 repository beans/UUID IDs;13 actual derived queries,negative scope/order. | PASS |
| TC-112 | CustomerSession save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-113 | StaffUser save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-114 | Conversation save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-115 | Message save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-116 | ModelVersion save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-117 | IntentPrediction save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-118 | Product save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-119 | Faq save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-120 | HandoffEvent save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-121 | TrainingExample save/read. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-122 | Flush thực sự chạy. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-123 | Persistence context được clear. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-124 | Read-back từ database thật. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-125 | Selected UPDATE operations. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-126 | Transaction rollback. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-127 | Không persistent test fixtures. | §18–20:10 repository round-trips,flush/clear,approved updates,AfterTransaction counts. | PASS |
| TC-128 | Test database identity đúng. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-129 | Test runtime role đúng. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-130 | Runtime role không phải superuser. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-131 | Runtime role không có DDL privileges. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-132 | DML grants đúng authorization. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-133 | Không cấp DELETE ngoài scope. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-134 | Không quyền chỉnh migration history. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-135 | Dev/test isolation. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-136 | Không write tests trên dev. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-137 | Không sử dụng migration account thay runtime. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-138 | Không hard-coded secrets. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-139 | Sensitive hashes không xuất hiện trong Entity.toString. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-140 | Không expose Entity qua API. | §15/27:approved test grants,guard runtime identity,no history/DDL/dev writes,safe fields. | PASS |
| TC-141 | JPA auto-configuration được kích hoạt đúng mode. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-142 | EntityManagerFactory tồn tại. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-143 | Repository auto-configuration hoạt động. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-144 | ddl-auto=validate có hiệu lực. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-145 | Hibernate schema validation thành công. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-146 | Không Hibernate schema generation. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-147 | SQL initialization không tạo schema/seed. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-148 | Foundation-only test isolation. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-149 | Explicit migration profile compatibility. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-150 | Normal runtime không tự chạy Flyway. | §16–17:actual EMF hbm2ddl.auto validate;foundation/migration isolation. | PASS |
| TC-151 | Canonical V1 bytes không đổi. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-152 | Flyway checksum không đổi. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-153 | Không migration mới. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-154 | 10 business tables giữ nguyên. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-155 | 70 physical columns giữ nguyên. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-156 | Constraints giữ nguyên. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-157 | Indexes giữ nguyên. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-158 | Không unexpected sequences. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-159 | Existing business rows được bảo toàn. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-160 | Không demo seed. | §22:V1 hash/history/full schema unchanged;0 persistent fixtures/no seed. | PASS |
| TC-161 | Foundation tests PASS. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-162 | Configuration tests PASS. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-163 | Existing connection tests PASS. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-164 | Existing migration regression tests PASS. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-165 | New JPA integration tests thực sự chạy. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-166 | Default clean build. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-167 | PostgreSQL integration clean build. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-168 | Executable JAR. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-169 | Application startup. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-170 | Runtime DataSource verification. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-171 | Runtime schema validation. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-172 | GET /health HTTP 200. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-173 | Health response giữ nguyên. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-174 | Graceful shutdown. | §21/23–24:91 tests/clean builds;JAR10 repositories/EMF/SQL1/HTTP200/shutdown. | PASS |
| TC-175 | Mapping manifest đầy đủ. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-176 | Repository query inventory. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-177 | DML grant matrix. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-178 | README đúng actual implementation. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-179 | Test commands được kiểm chứng. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-180 | Pending decisions ghi rõ. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-181 | Không sửa module khác. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-182 | Không triển khai BE-10/11. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-183 | git diff –check. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-184 | Staged diff đúng scope. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-185 | Không staged secrets. | §26–30:decision/README/matrix,scope,secret/diff/staging gates. | PASS |
| TC-186 | Một commit riêng. | §29:performed after pre-commit snapshot, final response provides actual Git proof. | NOT RUN pre-commit |
| TC-187 | Push feature/backend. | §29:performed after pre-commit snapshot, final response provides actual Git proof. | NOT RUN pre-commit |
| TC-188 | Remote commit verification. | §29:performed after pre-commit snapshot, final response provides actual Git proof. | NOT RUN pre-commit |
| TC-189 | User files preserved. | §02/28–29:preserved2 DOCX/main09007f8, verified again after push. | PASS |
| TC-190 | Main không bị merge. | §02/28–29:preserved2 DOCX/main09007f8, verified again after push. | PASS |

## 26. Technical Review

| Finding | Severity | Evidence/impact | Fix/resolution |
| --- | --- | --- | --- |
| SR09-01 |MEDIUM |JPA initializes DB before old singleton verifier,config negatives reached driver |existing verifier adds early BeanFactory guard+EnvironmentAware/provider;9 negatives pass;RESOLVED |
| SR09-02 |MEDIUM |Early postprocessor constructor injection lacks BPP,no default ctor |EnvironmentAware lifecycle,provider acquired in postProcessBeanFactory;RESOLVED |
| SR09-03 |LOW |AssertJ ambiguity for SQLException Iterable/Throwable |explicit Throwable assertion type;RESOLVED |
| SR09-04 |MEDIUM |Expected Java null rejection,but actual DB23502 |test exact PSQLException/column sku,not broaden catch;all54 pass;RESOLVED |
| SR09-05 |MEDIUM |table UPDATE privilege too broad for tests |Product DynamicUpdate+3 column grants,actual update+catalog proof;RESOLVED |
| SR09-06 |LOW |YAML alone weak validation evidence |assert actual EMF hbm2ddl.auto and metamodel;affected54 rerun;RESOLVED |

No unresolved CRITICAL/HIGH findings. Production has no reflection/custom mapper/generic persistence framework;test-only field introspection compares all70 fields after actual database round-trip against independent canonical metadata. No schema edits/unsafe cascade/extra dependencies to make tests pass.

## 27. Security Review

Actual Repository DataSource always ai_chatbot_test_app,guards check before each write,never admin/migrator. Targeted54 run removes migration secrets;full suite only keeps them for existing Flyway regression API,separate purpose/connection,not absolute process secret isolation claim. Dev no writes granted.

No credentials/new secrets introduced;existing ignored files reused. Known5 admin/runtime/migrator secrets scanned against candidates/logs/staged/committed blobs;no source/log/env dumps,not a full historic security certification. Hash properties JsonIgnore;Object.toString/equals/hashCode default contains no fields/associations;security test confirms3 hashes absent from toString/Jackson. No Entity-exposing API added;raw message/training text not logged by entities. Future business DTO/ACL required.

No DELETE/TRUNCATE/DDL/history rights;no ownership/membership/peer/global changes. Database role least privilege does not implement customer/staff authorization or consent verification.

## 28. Scope Verification

Exact40 allowed files. No Frontend/ML/Data/G1/SRS/root README/historical BE06–08 report edits. No V1/V2/schema/index/constraint changes,no seed,auth/token service/business service/controller,sequence/idempotency/claim/decision/ML/WS/retention logic. No POM/wrapper/dependency upgrades,H2,Testcontainers,infrastructure,global timezone/config changes. Two DOCX preserved untracked;no secret/artifacts staged. No DB reset/drop/truncate/delete cleanup. Stop at BE09.

## 29. Git Result

One commit required: `feat(backend): map PostgreSQL entities and JPA repositories`,ordinary feature/backend push,no amend/force/rebase/main merge/PR. At snapshot commit/push NOT RUN;final SHA/URL/remote result in final response.

Pre-commit gates exact40-file allowlist,protected paths unchanged,canonical source/JAR/index/current hash identical,user DOCX hashes,secret scan,diff/check/cached check. After commit compare committed SQL baseline unchanged,one commit after25c867f;after push HEAD=origin branch=ls-remote. Main remains09007f8;tracked tree clean plus original2 untracked DOCX. No second commit to update this snapshot's Git rows.

## 30. Pending Decisions and Next-task Readiness

| Topic | Status / owner / impact |
| --- | --- |
| Dev INSERT/UPDATE for seed/business services |PENDING Backend Owner;BE10/task-specific,dev stays SELECT-only now |
| Additional test UPDATE/DELETE |PENDING only if actual future test requires,not implied by JpaRepository |
| Full integrity/concurrency/upgrade suite |BE11,not implemented here |
| Business UTC DTO serialization |Future API owners;test-only Instant payload verified,not full REST implementation |
| FAQ matching/hash canonicalization/ML threshold+rounding/retention/tokenTTL |G1 owners Pending unchanged |
| Entity association/equality graph choices |No need now;revisit with actual business consumer,not speculative framework |
| Java21 direct runtime/Linux/macOS/CI |NOT RUN,JDK25 release21 only |
| Isolated Hibernate validation-failure injection |NOT RUN,no ALTER/disposable schema permission used |
| JSON in-place dirty mutation/full JSON edge cases |NOT RUN,explicit replacement verified |
| Broader security/TLS/remote/performance/failover |NOT RUN,local demo scope |

BE10 can review data/import design after approved catalog/FAQ and proper runtime grants;BE11 has mapping/schema/test inputs. No seed/full integrity/BE12+ implementation started. Baseline DML/Java implementation approvals do not settle unrelated G1 business policy.

## 31. Final Conclusion

BE09 persistence foundation is implemented and verified:10 entities/70 columns/10 repositories,actual Hibernate validate,real runtime-role round-trips/queries/updates,91 automated tests,unchanged canonical/schema/history/rows,and normal app startup/health/shutdown. Status **IMPLEMENTATION_READY_FOR_REVIEW** after publication gates;not ACCEPTED on owner's behalf. Final report supplies actual Git evidence resolving pre-commit rows. Stop at BE09.
