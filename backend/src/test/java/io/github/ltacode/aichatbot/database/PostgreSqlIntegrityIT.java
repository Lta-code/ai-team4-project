package io.github.ltacode.aichatbot.database;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Savepoint;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostgreSqlIntegrityIT {
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test";
    private static final String ROLE = "ai_chatbot_test_app";
    private static final Instant TIME = Instant.parse("2026-11-25T00:00:00.123456Z");
    private static final List<String> TABLES = List.of("customer_sessions","staff_users","conversations","messages",
            "model_versions","intent_predictions","products","faqs","handoff_events","training_examples");
    private final ObjectMapper mapper = new ObjectMapper();
    private Map<String, Long> baseline;
    private Connection connection;
    private UUID sessionId, staffId, conversationId, messageId, modelId;
    private long nextSequence;

    @BeforeAll
    void verifyCanonicalSourceAndCaptureUnoccupiedBaseline() throws Exception {
        new CanonicalSchemaManifest(); // Existing source SHA assertion; no duplicate schema framework.
        try (Connection c = connect()) {
            guard(c, "ai_chatbot_test", ROLE);
            baseline = counts(c);
            assertThat(baseline.values()).as("Refuse occupied fixture target; never reset").allMatch(n -> n == 0);
            assertThat(scalar(c, "SELECT count(*) FROM model_versions WHERE active", Long.class)).isZero();
        }
    }

    @BeforeEach
    void beginGuardedRuntimeTransaction() throws Exception {
        connection = connect();
        connection.setAutoCommit(false);
        guard(connection, "ai_chatbot_test", ROLE);
        try (Statement s = connection.createStatement()) {
            s.execute("SET LOCAL statement_timeout='5s'");
            s.execute("SET LOCAL lock_timeout='2s'");
        }
        sessionId = staffId = conversationId = messageId = modelId = null;
        nextSequence = 2;
    }

    @AfterEach
    void rollbackAndReadBaselineThroughFreshRuntimeConnection() throws Exception {
        if (connection != null) {
            try { connection.rollback(); }
            finally { connection.close(); }
        }
        try (Connection fresh = connect()) {
            guard(fresh, "ai_chatbot_test", ROLE);
            assertThat(counts(fresh)).isEqualTo(baseline);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"customer_sessions","staff_users","conversations","messages","model_versions",
            "intent_predictions","products","faqs","handoff_events","training_examples"})
    void primaryKeysRejectDuplicateIdsWithOtherUniqueFieldsDistinct(String table) throws Exception {
        Map<String,Object> first = validRow(table);
        insert(table, first);
        Map<String,Object> duplicate = validRow(table);
        duplicate.put("id", first.get("id"));
        if (table.equals("messages")) {
            Map<String,Object> otherConversation = validRow("conversations");
            insert("conversations", otherConversation);
            duplicate.put("conversation_id", otherConversation.get("id"));
        }
        rejected(table, duplicate, "23505", table + "_pkey", null);
    }

    static Stream<Arguments> requiredColumns() {
        return Stream.of(
                Arguments.of("customer_sessions","public_token_hash"),
                Arguments.of("staff_users","password_hash"),
                Arguments.of("conversations","customer_session_id"),
                Arguments.of("messages","client_message_id"),
                Arguments.of("model_versions","version"),
                Arguments.of("intent_predictions","confidence"),
                Arguments.of("products","name"),
                Arguments.of("faqs","answer_template"),
                Arguments.of("handoff_events","event_type"),
                Arguments.of("training_examples","dataset_version"));
    }

    @ParameterizedTest
    @MethodSource("requiredColumns")
    void explicitNullRejectsRepresentativeRequiredColumnInEveryTable(String table, String column) throws Exception {
        insert(table, validRow(table));
        Map<String,Object> invalid = validRow(table);
        invalid.put(column, null);
        rejected(table, invalid, "23502", null, column);
    }

    static Stream<Arguments> foreignKeys() {
        return Stream.of(
                Arguments.of("conversations","customer_session_id","conversations_customer_session_id_fkey"),
                Arguments.of("conversations","assigned_staff_id","conversations_assigned_staff_id_fkey"),
                Arguments.of("messages","conversation_id","messages_conversation_id_fkey"),
                Arguments.of("messages","sender_staff_user_id","messages_sender_staff_user_id_fkey"),
                Arguments.of("intent_predictions","message_id","intent_predictions_message_id_fkey"),
                Arguments.of("intent_predictions","model_version_id","intent_predictions_model_version_id_fkey"),
                Arguments.of("handoff_events","conversation_id","handoff_events_conversation_id_fkey"),
                Arguments.of("handoff_events","staff_user_id","handoff_events_staff_user_id_fkey"));
    }

    @ParameterizedTest
    @MethodSource("foreignKeys")
    void missingParentFailsAtExactForeignKeyUnderRuntimeRole(String table, String column, String constraint) throws Exception {
        Map<String,Object> invalid = validRow(table);
        invalid.put(column, UUID.randomUUID());
        if (column.equals("assigned_staff_id")) invalid.put("status", "AGENT_ACTIVE");
        if (column.equals("sender_staff_user_id")) invalid.put("sender_type", "STAFF");
        rejected(table, invalid, "23503", constraint, null);
    }

    @Test
    void validGraphSatisfiesAllForeignKeysAndAllowsNullableReferences() throws Exception {
        parents();
        Map<String,Object> agentConversation = validRow("conversations");
        agentConversation.put("status", "AGENT_ACTIVE");
        agentConversation.put("assigned_staff_id", staffId);
        insert("conversations", agentConversation);
        Map<String,Object> original = validRow("messages");
        original.put("conversation_id", agentConversation.get("id"));
        original.put("sender_type", "STAFF");
        original.put("sender_staff_user_id", staffId);
        insert("messages", original);
        Map<String,Object> reply = validRow("messages");
        reply.put("conversation_id", agentConversation.get("id"));
        reply.put("replied_to_message_id", original.get("id"));
        insert("messages", reply);
        Map<String,Object> prediction = validRow("intent_predictions");
        prediction.put("message_id", reply.get("id"));
        insert("intent_predictions", prediction);
        Map<String,Object> handoff = validRow("handoff_events");
        handoff.put("conversation_id", agentConversation.get("id"));
        handoff.put("staff_user_id", staffId);
        handoff.put("event_type", "CLAIMED");
        insert("handoff_events", handoff);
        assertThat(scalar(connection, """
                SELECT count(*) FROM messages r JOIN messages m ON
                (r.conversation_id,r.replied_to_message_id)=(m.conversation_id,m.id)
                JOIN conversations c ON c.id=r.conversation_id
                JOIN staff_users s ON s.id=c.assigned_staff_id
                JOIN intent_predictions p ON p.message_id=r.id
                JOIN model_versions v ON v.id=p.model_version_id
                JOIN handoff_events h ON h.conversation_id=c.id AND h.staff_user_id=s.id
                """, Long.class)).isEqualTo(1);
        assertThat(scalar(connection, "SELECT count(*) FROM messages WHERE sender_staff_user_id IS NULL"
                + " AND replied_to_message_id IS NULL", Long.class)).isGreaterThan(0);
    }

    static Stream<Arguments> checks() {
        return Stream.of(
            check("customer_sessions","ck_customer_sessions_token_hash","public_token_hash","G".repeat(64)),
            check("customer_sessions","ck_customer_sessions_expiry","expires_at",at(TIME)),
            check("staff_users","ck_staff_users_email","email"," spaced@example.invalid "),
            check("staff_users","ck_staff_users_password_hash","password_hash"," "),
            check("staff_users","ck_staff_users_role","role","UNKNOWN"),
            // Unsupported status also violates assignee CHECK; do not pretend an isolated status error.
            Arguments.of("conversations","ck_conversations_status","status","UNKNOWN","ck_conversations_assignee"),
            check("conversations","ck_conversations_seq","last_message_seq",-1L),
            check("conversations","ck_conversations_assignee","status","AGENT_ACTIVE"),
            check("conversations","ck_conversations_dates","updated_at",at(TIME.minusSeconds(1))),
            check("messages","ck_messages_seq","sequence_no",0L),
            check("messages","ck_messages_sender","sender_type","UNKNOWN"),
            check("messages","ck_messages_staff_attribution","sender_type","STAFF"),
            check("messages","ck_messages_content","content"," "),
            check("messages","ck_messages_payload_hash","request_payload_hash","g".repeat(64)),
            check("messages","ck_messages_customer_hash","sender_type","CUSTOMER"),
            check("model_versions","ck_model_versions_version","version"," "),
            check("model_versions","ck_model_versions_metrics","metrics_json","[]"),
            // UNKNOWN is outside both the V1 baseline and the V2 stored prediction union.
            check("intent_predictions","ck_intent_predictions_intent","intent_code","UNKNOWN"),
            check("intent_predictions","ck_intent_predictions_confidence","confidence",new BigDecimal("1.00001")),
            check("intent_predictions","ck_intent_predictions_decision","decision","UNKNOWN"),
            check("products","ck_products_sku","sku"," "),
            check("products","ck_products_name","name"," "),
            check("products","ck_products_price","price",new BigDecimal("-0.01")),
            check("products","ck_products_stock","stock_qty",-1),
            // ck_products_attributes already has runtime-role negative coverage in JpaRepositoryIT.
            check("products","ck_products_dates","updated_at",at(TIME.minusSeconds(1))),
            check("faqs","ck_faqs_intent","intent_code","UNKNOWN"),
            check("faqs","ck_faqs_subtopic","subtopic"," "),
            check("faqs","ck_faqs_content","answer_template"," "),
            check("handoff_events","ck_handoff_events_type","event_type","UNKNOWN"),
            check("handoff_events","ck_handoff_events_actor","event_type","CLAIMED"),
            check("training_examples","ck_training_examples_text","text"," "),
            check("training_examples","ck_training_examples_intent","intent_code","UNKNOWN"),
            check("training_examples","ck_training_examples_split","split","UNKNOWN"),
            check("training_examples","ck_training_examples_source","source_type","UNKNOWN"),
            check("training_examples","ck_training_examples_permission","source_type","permitted_real"),
            check("training_examples","ck_training_examples_dataset","dataset_version"," ")
        );
    }

    private static Arguments check(String table, String name, String field, Object value) {
        return Arguments.of(table, name, field, value, name);
    }

    @ParameterizedTest
    @MethodSource("checks")
    void invalidFieldsFailActualChecksWithoutAuthorizationOrCacheSubstitutes(
            String table, String sourceConstraint, String field, Object value, String actualConstraint) throws Exception {
        insert(table, validRow(table));
        Map<String,Object> invalid = validRow(table);
        invalid.put(field, value);
        rejected(table, invalid, "23514", actualConstraint, null);
        System.out.printf("BE11 source=%s observed=%s SQLSTATE=23514%n", sourceConstraint, actualConstraint);
    }

    @ParameterizedTest
    @ValueSource(strings = {"session_hash","model_version","prediction_message","staff_email_ci"})
    void uncoveredUniqueKeysRejectExactOrCaseInsensitiveDuplicates(String kind) throws Exception {
        String table = switch (kind) {
            case "session_hash" -> "customer_sessions";
            case "model_version" -> "model_versions";
            case "prediction_message" -> "intent_predictions";
            default -> "staff_users";
        };
        String field = switch (kind) {
            case "session_hash" -> "public_token_hash";
            case "model_version" -> "version";
            case "prediction_message" -> "message_id";
            default -> "email";
        };
        String constraint = kind.equals("staff_email_ci") ? "uq_staff_users_email_ci" : table + "_" + field + "_key";
        Map<String,Object> first = validRow(table);
        insert(table, first);
        Map<String,Object> duplicate = validRow(table);
        Object key = first.get(field);
        duplicate.put(field, kind.equals("staff_email_ci") ? key.toString().toUpperCase(java.util.Locale.ROOT) : key);
        rejected(table, duplicate, "23505", constraint, null);
    }

    @Test
    void messageKeysAreUniqueWithinConversationButReusableAcrossConversations() throws Exception {
        Map<String,Object> first = validRow("messages");
        insert("messages", first);
        Map<String,Object> otherConversation = validRow("conversations");
        insert("conversations", otherConversation);
        Map<String,Object> crossScope = validRow("messages");
        crossScope.put("conversation_id", otherConversation.get("id"));
        crossScope.put("sequence_no", first.get("sequence_no"));
        crossScope.put("client_message_id", first.get("client_message_id"));
        insert("messages", crossScope);
        Map<String,Object> sameSeq = validRow("messages");
        sameSeq.put("sequence_no", first.get("sequence_no"));
        rejected("messages", sameSeq, "23505", "uq_messages_conversation_seq", null);
        Map<String,Object> sameClient = validRow("messages");
        sameClient.put("client_message_id", first.get("client_message_id"));
        rejected("messages", sameClient, "23505", "uq_messages_conversation_client", null);
    }

    @Test
    void activeModelIndexAllowsZeroAndInactiveVersionsButRejectsSecondActive() throws Exception {
        parents();
        assertThat(scalar(connection, "SELECT count(*) FROM model_versions WHERE active", Long.class)).isZero();
        insert("model_versions", validRow("model_versions"));
        Map<String,Object> active = validRow("model_versions");
        active.put("active", true); insert("model_versions", active);
        Map<String,Object> second = validRow("model_versions");
        second.put("active", true);
        rejected("model_versions", second, "23505", "uq_model_versions_single_active", null);
    }

    @Test
    void faqPartialUniquenessAllowsHistoryAndDifferentPairsWithoutSeedPolicy() throws Exception {
        Map<String,Object> active = validRow("faqs");
        active.put("is_active", true); insert("faqs", active);
        Map<String,Object> differentTopic = validRow("faqs");
        differentTopic.put("is_active", true); insert("faqs", differentTopic);
        Map<String,Object> differentIntent = validRow("faqs");
        differentIntent.put("intent_code", "RETURN_POLICY");
        differentIntent.put("subtopic", active.get("subtopic"));
        differentIntent.put("is_active", true); insert("faqs", differentIntent);
        for (int i = 0; i < 2; i++) {
            Map<String,Object> historical = validRow("faqs");
            historical.put("subtopic", active.get("subtopic"));
            insert("faqs", historical); // is_active=false; physical schema allows multiple inactive rows.
        }
        Map<String,Object> duplicate = validRow("faqs");
        duplicate.put("subtopic", active.get("subtopic")); duplicate.put("is_active", true);
        rejected("faqs", duplicate, "23505", "uq_faqs_active_intent_subtopic", null);
    }

    @Test
    void closedMayRetainAssigneeButBotAndWaitingMayNotAndNonStaffCannotHaveStaffAuthor() throws Exception {
        Map<String,Object> closed = validRow("conversations");
        closed.put("status", "CLOSED"); closed.put("assigned_staff_id", staffId);
        insert("conversations", closed);
        for (String status : List.of("BOT_ACTIVE","WAITING_AGENT")) {
            Map<String,Object> invalid = validRow("conversations");
            invalid.put("status", status); invalid.put("assigned_staff_id", staffId);
            rejected("conversations", invalid, "23514", "ck_conversations_assignee", null);
        }
        Map<String,Object> wrongAuthor = validRow("messages");
        wrongAuthor.put("sender_staff_user_id", staffId);
        rejected("messages", wrongAuthor, "23514", "ck_messages_staff_attribution", null);
    }

    @Test
    void sequenceContentConfidenceAndIntegerBoundariesMatchPhysicalTypes() throws Exception {
        Map<String,Object> maxSeq = validRow("messages");
        maxSeq.put("sequence_no", Long.MAX_VALUE); maxSeq.put("content", "x".repeat(4000)); insert("messages", maxSeq);
        Map<String,Object> longContent = validRow("messages"); longContent.put("content", "x".repeat(4001));
        rejected("messages", longContent, "23514", "ck_messages_content", null);
        Map<String,Object> negativeSeq = validRow("messages"); negativeSeq.put("sequence_no", -1L);
        rejected("messages", negativeSeq, "23514", "ck_messages_seq", null);
        Map<String,Object> lowConfidence = validRow("intent_predictions");
        lowConfidence.put("confidence", new BigDecimal("-0.00001"));
        rejected("intent_predictions", lowConfidence, "23514", "ck_intent_predictions_confidence", null);
        Map<String,Object> maxStock = validRow("products"); maxStock.put("stock_qty", Integer.MAX_VALUE); insert("products", maxStock);
        Map<String,Object> overflowStock = validRow("products"); overflowStock.put("stock_qty", 2147483648L);
        rejected("products", overflowStock, "22003", null, null);
    }

    @Test
    void numericRoundingOverflowAndNanAreDatabaseSemanticsNotBusinessValidation() throws Exception {
        Map<String,Object> rounded = validRow("products");
        rounded.put("price", new BigDecimal("1.001")); insert("products", rounded);
        assertThat(byId("SELECT price FROM products WHERE id=?", rounded.get("id"), BigDecimal.class)).isEqualByComparingTo("1.00");
        Map<String,Object> overflow = validRow("products"); overflow.put("price", new BigDecimal("10000000000.00"));
        rejected("products", overflow, "22003", null, null);
        try (Statement s = connection.createStatement(); ResultSet r = s.executeQuery(
                "INSERT INTO products(sku,name,price) VALUES ('BE11-NAN','Synthetic NaN behavior','NaN'::numeric) RETURNING price::text")) {
            assertThat(r.next()).isTrue(); assertThat(r.getString(1)).isEqualTo("NaN");
        }
        System.out.println("BE11 numeric: DB rounds1.001to1.00, overflow22003, NaN price accepted; finite validation belongs to service");
    }

    @Test
    void malformedJsonAndValidWrongShapeHaveDifferentSqlStates() throws Exception {
        Map<String,Object> malformed = validRow("products"); malformed.put("attributes_json", "{not-json");
        rejected("products", malformed, "22P02", null, null);
        Map<String,Object> wrongShape = validRow("products"); wrongShape.put("attributes_json", "\"text\"");
        rejected("products", wrongShape, "23514", "ck_products_attributes", null);
    }

    @Test
    void validInsertBeforeLateViolationRollsBackToSavepoint() throws Exception {
        parents();
        JsonNode before = messagesSnapshot();
        Savepoint beforeUnit = connection.setSavepoint();
        Map<String,Object> valid = validRow("messages");
        insert("messages", valid);
        assertThat(byId("SELECT id FROM messages WHERE id=?", valid.get("id"), UUID.class)).isEqualTo(valid.get("id"));
        Map<String,Object> duplicate = validRow("messages"); duplicate.put("client_message_id", valid.get("client_message_id"));
        SQLException failure = assertThrows(SQLException.class, () -> insert("messages", duplicate));
        assertError(failure, "messages", "23505", "uq_messages_conversation_client", null);
        connection.rollback(beforeUnit); connection.releaseSavepoint(beforeUnit);
        assertThat(messagesSnapshot()).isEqualTo(before);
        assertThat(scalar(connection, "SELECT last_message_seq FROM conversations WHERE id='" + conversationId + "'", Long.class)).isEqualTo(1L);
        System.out.println("BE11 insert rollback: first INSERT succeeded, late 23505, messages restored");
    }

    @Test
    void counterAndMessageUnitRollBackToSavepointAndRetryAtSameSequence() throws Exception {
        parents();
        JsonNode before = messagesSnapshot();
        assertThat(conversationSequence()).isEqualTo(1L);
        Savepoint beforeAllocation = connection.setSavepoint();

        long allocated = allocateNextSequence();
        assertThat(allocated).isEqualTo(2L);
        insertWithDuplicateClientIdFails(allocated);

        connection.rollback(beforeAllocation);
        connection.releaseSavepoint(beforeAllocation);
        assertThat(conversationSequence()).isEqualTo(1L);
        assertThat(messagesSnapshot()).isEqualTo(before);

        long retried = allocateNextSequence();
        assertThat(retried).isEqualTo(allocated);
        Map<String, Object> message = validRow("messages");
        message.put("sequence_no", retried);
        insert("messages", message);
        assertThat(byId("SELECT sequence_no FROM public.messages WHERE id=?", message.get("id"), Long.class))
                .isEqualTo(retried);
        assertThat(conversationSequence()).isEqualTo(retried);
        System.out.println("BE11 COUNTER SAVEPOINT PASS: 1 -> 2 -> failed INSERT 23505 -> 1, messages unchanged, retry=2");
    }

    @Test
    void failedMessageInsertRollsBackWholeTransactionAndFreshConnectionSeesNoFixtures() throws Exception {
        parents();
        assertThat(conversationSequence()).isEqualTo(1L);
        long allocated = allocateNextSequence();
        assertThat(allocated).isEqualTo(2L);
        insertWithDuplicateClientIdFails(allocated);

        SQLException aborted = assertThrows(SQLException.class, () -> conversationSequence());
        assertThat(aborted.getSQLState()).isEqualTo("25P02");
        connection.rollback();

        try (Connection fresh = connect()) {
            fresh.setReadOnly(true);
            guard(fresh, "ai_chatbot_test", ROLE);
            assertThat(counts(fresh)).isEqualTo(baseline);
        }
        System.out.println("BE11 FULL ROLLBACK PASS: UPDATE and fixtures rolled back after 23505; fresh runtime connection sees baseline");
    }

    @Test
    void expectedTargetAndRoleMismatchesStopBeforeAnyDml() throws Exception {
        assertThat(assertThrows(IllegalStateException.class, () -> guard(connection,"wrong_database",ROLE)))
                .hasMessage("BE11_TARGET_MISMATCH");
        assertThat(assertThrows(IllegalStateException.class, () -> guard(connection,"ai_chatbot_test","wrong_role")))
                .hasMessage("BE11_IDENTITY_MISMATCH");
        assertThat(counts(connection)).isEqualTo(baseline);
    }

    @Test
    void timestampOffsetsPreserveSameMicrosecondInstantWhileSessionDisplayChanges() throws Exception {
        try (Statement s = connection.createStatement()) { s.execute("SET LOCAL TIME ZONE 'Asia/Bangkok'"); }
        Map<String,Object> offset = validRow("products");
        offset.put("created_at", OffsetDateTime.parse("2026-11-25T07:00:00.123456+07:00"));
        offset.put("updated_at", at(TIME)); insert("products", offset);
        assertThat(byId("SELECT created_at FROM products WHERE id=?", offset.get("id"), OffsetDateTime.class).toInstant()).isEqualTo(TIME);
        String bangkok = byId("SELECT created_at::text FROM products WHERE id=?", offset.get("id"), String.class);
        try (Statement s = connection.createStatement()) { s.execute("SET LOCAL TIME ZONE 'UTC'"); }
        assertThat(byId("SELECT created_at FROM products WHERE id=?", offset.get("id"), OffsetDateTime.class).toInstant()).isEqualTo(TIME);
        String utc = byId("SELECT created_at::text FROM products WHERE id=?", offset.get("id"), String.class);
        assertThat(utc).isNotEqualTo(bangkok).contains(".123456");
        System.out.println("BE11 timestamp: equivalent+07/UTC input; fixed Instant2026-11-25T00:00:00.123456Z preserved");
    }

    @Test
    void databaseTimestampDefaultUsesTransactionTimeNotAnApplicationClock() throws Exception {
        Instant before = scalar(connection,"SELECT transaction_timestamp()",OffsetDateTime.class).toInstant();
        try (PreparedStatement s = connection.prepareStatement("INSERT INTO products(sku,name) VALUES (?,?) RETURNING created_at,updated_at")) {
            s.setString(1, "BE11-" + UUID.randomUUID()); s.setString(2,"Database default timestamp fixture");
            try (ResultSet r = s.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getObject(1,OffsetDateTime.class).toInstant()).isEqualTo(before);
                assertThat(r.getObject(2,OffsetDateTime.class).toInstant()).isEqualTo(before);
            }
        }
        assertThat(scalar(connection,"SELECT clock_timestamp()",OffsetDateTime.class).toInstant()).isAfterOrEqualTo(before);
    }

    private void parents() throws SQLException {
        if (sessionId != null) return;
        sessionId=UUID.randomUUID(); staffId=UUID.randomUUID(); conversationId=UUID.randomUUID();
        messageId=UUID.randomUUID(); modelId=UUID.randomUUID();
        insert("customer_sessions",row("id",sessionId,"public_token_hash",hash(),"created_at",at(TIME),"expires_at",at(TIME.plusSeconds(3600))));
        insert("staff_users",row("id",staffId,"email","be11-"+UUID.randomUUID()+"@example.invalid",
                "password_hash","synthetic-non-login-representation","role","STAFF","is_active",false));
        insert("conversations",row("id",conversationId,"customer_session_id",sessionId,"last_message_seq",1L));
        insert("messages",row("id",messageId,"conversation_id",conversationId,"client_message_id",UUID.randomUUID(),
                "sequence_no",1L,"sender_type","BOT","content","BE11 synthetic parent"));
        insert("model_versions",row("id",modelId,"version","b11-"+UUID.randomUUID().toString().replace("-",""),"active",false));
    }

    private Map<String,Object> validRow(String table) throws SQLException {
        parents();
        UUID id=UUID.randomUUID();
        return switch(table) {
            case "customer_sessions" -> row("id",id,"public_token_hash",hash(),"created_at",at(TIME),"expires_at",at(TIME.plusSeconds(3600)));
            case "staff_users" -> row("id",id,"email","be11-"+id+"@example.invalid","password_hash","synthetic-non-login-representation","role","STAFF","is_active",false);
            case "conversations" -> row("id",id,"customer_session_id",sessionId,"assigned_staff_id",null,"status","BOT_ACTIVE","last_message_seq",0L,"created_at",at(TIME),"updated_at",at(TIME));
            case "messages" -> row("id",id,"conversation_id",conversationId,"replied_to_message_id",null,"client_message_id",UUID.randomUUID(),
                    "sequence_no",nextSequence++,"sender_type","BOT","sender_staff_user_id",null,"content","BE11 – mô phỏng","request_payload_hash",null);
            case "model_versions" -> row("id",id,"version","b11-"+id.toString().replace("-",""),"metrics_json","{}","active",false);
            case "intent_predictions" -> {
                Map<String,Object> parent=validRow("messages"); insert("messages",parent);
                yield row("id",id,"message_id",parent.get("id"),"model_version_id",modelId,"intent_code","PRODUCT_SEARCH","confidence",new BigDecimal("0.50000"),"decision","CLARIFY");
            }
            case "products" -> row("id",id,"sku","BE11-"+id,"name","BE11 – sản phẩm mô phỏng","category",null,"price",null,"stock_qty",null,
                    "attributes_json","{\"nested\":{\"text\":\"tiếng Việt\",\"n\":1}}","is_active",false,"created_at",at(TIME),"updated_at",at(TIME));
            case "faqs" -> row("id",id,"intent_code","SHIPPING_POLICY","subtopic","BE11_"+id,"question","Synthetic question?",
                    "answer_template","Synthetic fixture only","is_active",false);
            case "handoff_events" -> row("id",id,"conversation_id",conversationId,"staff_user_id",null,"event_type","REQUESTED");
            case "training_examples" -> row("id",id,"text","Synthetic test representation","intent_code","OTHER","split","train",
                    "source_type","synthetic","consent_verified",false,"dataset_version","be11-v1");
            default -> throw new IllegalArgumentException("Unknown fixture table");
        };
    }

    private SQLException rejected(String table, Map<String,Object> invalid, String state, String constraint, String column) throws Exception {
        Map<String,Long> before=counts(connection);
        Savepoint savepoint=connection.setSavepoint();
        SQLException error;
        try {
            System.out.printf("BE11 negative_fixture table=%s row_id=%s expected_state=%s expected_constraint=%s%n", table, invalid.get("id"), state, constraint);
            error=assertThrows(SQLException.class,()->insert(table,invalid));
            assertError(error,table,state,constraint,column);
        } finally {
            connection.rollback(savepoint); connection.releaseSavepoint(savepoint);
        }
        assertThat(counts(connection)).isEqualTo(before);
        return error;
    }

    private void assertError(SQLException error, String table, String state, String constraint, String column) {
        assertThat(error.getSQLState()).isEqualTo(state);
        assertThat((Throwable)error).isInstanceOf(PSQLException.class);
        var detail=((PSQLException)error).getServerErrorMessage();
        if (constraint!=null) assertThat(detail.getConstraint()).isEqualTo(constraint);
        if (column!=null) { assertThat(detail.getColumn()).isEqualTo(column); assertThat(detail.getTable()).isEqualTo(table); }
        System.out.printf("BE11 table=%s state=%s constraint=%s column=%s%n",table,state,constraint,column);
    }

    private void insert(String table, Map<String,Object> values) throws SQLException {
        if (!TABLES.contains(table)) throw new IllegalArgumentException("Unapproved table");
        List<String> placeholders=new ArrayList<>();
        for(String column:values.keySet()) placeholders.add(column.endsWith("_json") ? "CAST(? AS jsonb)" : "?");
        String sql="INSERT INTO public."+table+"("+String.join(",",values.keySet())+") VALUES ("+String.join(",",placeholders)+")";
        try(PreparedStatement s=connection.prepareStatement(sql)) {
            int i=1; for(Object value:values.values()) s.setObject(i++,value);
            assertThat(s.executeUpdate()).isEqualTo(1);
            System.out.printf("BE11 inserted_fixture table=%s row_id=%s%n",table,values.get("id"));
        }
    }

    private Map<String,Long> counts(Connection c) throws SQLException {
        Map<String,Long> rows=new LinkedHashMap<>();
        for(String table:TABLES) rows.put(table,scalar(c,"SELECT count(*) FROM public."+table,Long.class));
        return rows;
    }

    private JsonNode messagesSnapshot() throws Exception {
        return mapper.readTree(scalar(connection,"SELECT coalesce(jsonb_agg(to_jsonb(m) ORDER BY id),'[]'::jsonb)::text FROM messages m",String.class));
    }

    private long conversationSequence() throws SQLException {
        return byId("SELECT last_message_seq FROM public.conversations WHERE id=?", conversationId, Long.class);
    }

    private long allocateNextSequence() throws SQLException {
        assertThat(scalar(connection, """
                SELECT has_column_privilege(current_user, 'public.conversations', 'last_message_seq', 'UPDATE')
                    AND NOT has_table_privilege(current_user, 'public.conversations', 'UPDATE')
                    AND NOT EXISTS (
                        SELECT FROM pg_attribute a
                        WHERE a.attrelid = 'public.conversations'::regclass AND a.attnum > 0
                          AND NOT a.attisdropped AND a.attname <> 'last_message_seq'
                          AND has_column_privilege(current_user, a.attrelid, a.attnum, 'UPDATE')
                    )
                """, Boolean.class)).as("Requires test-only UPDATE on conversations.last_message_seq").isTrue();
        return byId("""
                UPDATE public.conversations
                SET last_message_seq = last_message_seq + 1
                WHERE id = ?
                RETURNING last_message_seq
                """, conversationId, Long.class);
    }

    private void insertWithDuplicateClientIdFails(long sequence) throws SQLException {
        Map<String, Object> duplicate = validRow("messages");
        duplicate.put("sequence_no", sequence);
        duplicate.put("client_message_id", byId("SELECT client_message_id FROM public.messages WHERE id=?", messageId, UUID.class));
        SQLException failure = assertThrows(SQLException.class, () -> insert("messages", duplicate));
        assertError(failure, "messages", "23505", "uq_messages_conversation_client", null);
    }

    private <T> T byId(String sql,Object id,Class<T> type) throws SQLException {
        try(PreparedStatement s=connection.prepareStatement(sql)) {
            s.setObject(1,id);
            try(ResultSet r=s.executeQuery()) { assertThat(r.next()).isTrue(); return r.getObject(1,type); }
        }
    }

    private <T> T scalar(Connection c,String sql,Class<T> type) throws SQLException {
        try(Statement s=c.createStatement();ResultSet r=s.executeQuery(sql)) {
            assertThat(r.next()).isTrue(); return r.getObject(1,type);
        }
    }

    private Connection connect() throws SQLException {
        assertThat(System.getenv("DB_URL")).isEqualTo(URL);
        assertThat(System.getenv("DB_USERNAME")).isEqualTo(ROLE);
        assertThat(System.getenv("DB_PASSWORD")).isNotBlank();
        Properties properties=new Properties();
        properties.setProperty("user",ROLE); properties.setProperty("password",System.getenv("DB_PASSWORD"));
        properties.setProperty("connectTimeout","3"); properties.setProperty("socketTimeout","10");
        properties.setProperty("ApplicationName","be11-integrity");
        return DriverManager.getConnection(URL,properties);
    }

    private void guard(Connection c,String expectedDatabase,String expectedRole) throws SQLException {
        try(Statement s=c.createStatement();ResultSet r=s.executeQuery(
                "SELECT current_database(),current_user,session_user,inet_server_addr()::text,inet_server_port(),current_schema()")) {
            assertThat(r.next()).isTrue();
            if (!r.getString(1).equals("ai_chatbot_test") || !r.getString(1).equals(expectedDatabase)
                    || !r.getString(4).equals("127.0.0.1/32") && !r.getString(4).equals("127.0.0.1")
                    || r.getInt(5)!=5432 || !r.getString(6).equals("public")) throw new IllegalStateException("BE11_TARGET_MISMATCH");
            if (!r.getString(2).equals(ROLE) || !r.getString(2).equals(expectedRole)
                    || !r.getString(3).equals(ROLE)) throw new IllegalStateException("BE11_IDENTITY_MISMATCH");
        }
    }

    private static Map<String,Object> row(Object... pairs) {
        Map<String,Object> row=new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2) row.put((String)pairs[i],pairs[i+1]);
        return row;
    }

    private static OffsetDateTime at(Instant value) { return value.atOffset(ZoneOffset.UTC); }
    private static String hash() { return UUID.randomUUID().toString().replace("-","").repeat(2); }
}
