package io.github.ltacode.aichatbot.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.ai.AiProcessingService.Outcome;
import io.github.ltacode.aichatbot.handoff.HandoffEventType;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.await;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.awaitOutcome;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.AFTER_LOCK;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.AFTER_BOT_COMMIT;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.BEFORE_AUDIT;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.BEFORE_INSERT;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.ON_EVENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {AiChatbotApplication.class, BotReplyIT.Probes.class},
        properties = {"chatbot.ai-processing.enabled=true", "chatbot.guest.ttl=PT2H",
                "spring.flyway.enabled=false", "chatbot.ml.connect-timeout=200ms", "chatbot.ml.read-timeout=750ms"})
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MlFallbackIT {
    private static final boolean BE28 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be28_it".equals(System.getenv("DB_URL"));
    private static final String DB = BE28 ? "ai_chatbot_be28_it" : "ai_chatbot_be26_it";
    private static final String FIXTURE_PREFIX = BE28 ? "BE28_FIXTURE_" : "BE26_FIXTURE_";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String MODEL = "synthetic-be26";
    private static final String TEXT = "Xin chào";
    private static final String CLARIFICATION = "Bạn có thể mô tả rõ hơn nội dung cần hỗ trợ không?";
    private static final String REPLY = "Phản hồi tổng hợp";
    private static final AtomicInteger CALLS = new AtomicInteger();
    private static final AtomicReference<HttpPlan> PLAN = new AtomicReference<>();
    private static final FaultServer SERVER = new FaultServer();

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private AiProcessingService processing;
    @Autowired private InternalHandoffService handoffs;
    @Autowired private BotReplyPersistence bot;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry props) throws IOException {
        assertThat(URL.equals(System.getenv("DB_URL")) && (DB + "_app").equals(System.getenv("DB_USERNAME"))
                && (DB + "_fixture").equals(System.getenv(FIXTURE_PREFIX + "USERNAME")))
                .as("Exact disposable BE-26 or BE-28 database and roles required").isTrue();
        SERVER.start();
        props.add("chatbot.ml.base-url", () -> "http://127.0.0.1:" + SERVER.port());
    }

    @AfterAll
    static void stopHttp() {
        SERVER.close();
    }

    @BeforeEach
    void proofTarget() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, DB + "_fixture", System.getenv(FIXTURE_PREFIX + "PASSWORD")));
        String identity = "SELECT current_database() || '/' || current_user || '/' || session_user || '/' || host(inet_server_addr()) || ':' || inet_server_port()";
        assertThat(runtime.queryForObject(identity, String.class)).isEqualTo(DB + "/" + DB + "_app/" + DB + "_app/127.0.0.1:5432");
        assertThat(fixture.queryForObject(identity, String.class))
                .isEqualTo(DB + "/" + DB + "_fixture/" + DB + "_fixture/127.0.0.1:5432");
        assertThat(fixture.queryForObject("""
                SELECT position('FALLBACK' in pg_get_constraintdef(oid)) > 0 FROM pg_constraint
                WHERE conname='ck_intent_predictions_intent' AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
        fixture.update("INSERT INTO public.model_versions(version) VALUES (?) ON CONFLICT DO NOTHING", MODEL);
        CALLS.set(0);
        response(200, analysis("GREETING", "0.95", MODEL));
    }

    @AfterEach
    void clearProbes() {
        AFTER_LOCK.set(null);
        BEFORE_AUDIT.set(null);
        BEFORE_INSERT.set(null);
        AFTER_BOT_COMMIT.set(null);
        ON_EVENT.set(null);
    }

    @ParameterizedTest
    @CsvSource({"500,ML_HTTP_SERVER_ERROR_500", "200,ML_MALFORMED_JSON_200"})
    void terminalHttpFailureHasOneAttemptAndNoPrediction(int status, String audit) throws Exception {
        response(status, "{");
        Guest guest = guest();
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertThat(CALLS).hasValue(1);
        assertHistory(guest, id, TEXT, 1);
        assertFacts(guest, id, null, "WAITING_AGENT", 0, audit);
        System.out.println("BE26 HTTP TERMINAL PASS | " + audit + " | attempts=1 | CUSTOMER via REST | prediction=0");
    }

    @ParameterizedTest
    @CsvSource({"UNKNOWN_INTENT,0.95,synthetic-be26", "GREETING,1.1,synthetic-be26", "GREETING,0.95,"})
    void rejectsInvalidIntentConfidenceOrMissingVersion(String intent, String confidence, String version) throws Exception {
        String body = version == null ? "{\"intent\":\"GREETING\",\"confidence\":0.95,\"entities\":[]}"
                : analysis(intent, confidence, version);
        response(200, body);
        Guest guest = guest();
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertThat(CALLS).hasValue(1);
        assertHistory(guest, id, TEXT, 1);
        assertFacts(guest, id, null, "WAITING_AGENT", 0, "ML_INVALID_PREDICTION_200");
    }

    @Test
    void timeoutKeepsAckIndependentAndRetriesExactlyTwice() throws Exception {
        var received = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        PLAN.set(attempt -> {
            received.countDown();
            await(release);
            return new WireReply(200, analysis("GREETING", "0.95", MODEL));
        });
        Guest guest = guest();
        UUID id;
        try {
            id = send(guest, TEXT);
            assertThat(release.getCount()).isOne();
            assertHistory(guest, id, TEXT, 1);
            await(received);
            awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
            assertFacts(guest, id, null, "WAITING_AGENT", 0, "ML_RESPONSE_TIMEOUT");
            assertThat(CALLS).hasValue(2);
        } finally {
            release.countDown();
        }
        System.out.println("BE26 TIMEOUT PASS | configured 750ms | attempts=2 | ACK and CUSTOMER visible while both ML responses blocked");
    }

    @Test
    void retryable503ThenSuccessDoesNotRequestHandoff() throws Exception {
        PLAN.set(attempt -> attempt == 1 ? new WireReply(503, "{}")
                : new WireReply(200, analysis("GREETING", "0.95", MODEL)));
        Guest guest = guest();
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.BOT_CREATED);
        assertFacts(guest, id, "AUTO_REPLY", "BOT_ACTIVE", 1, null);
        assertHistory(guest, id, TEXT, 2);
        assertThat(CALLS).hasValue(2);
        System.out.println("BE26 TRANSIENT RECOVERY PASS | 503 then valid response | one BOT | no audit");
    }

    @ParameterizedTest
    @CsvSource({"FALLBACK,0.97", "GREETING,0.79"})
    void validFallbackOrLowConfidenceCreatesClarificationWithExactProvenance(String intent, String confidence) throws Exception {
        response(200, analysis(intent, confidence, MODEL));
        Guest guest = guest();
        AtomicInteger events = new AtomicInteger();
        ON_EVENT.set(event -> {
            assertThat(fixture.queryForObject("SELECT count(*) FROM public.messages WHERE id=?", Integer.class,
                    event.messageId())).isOne();
            events.incrementAndGet();
        });
        UUID key = UUID.randomUUID();
        UUID id = send(guest, TEXT, key, 201);
        awaitOutcome(processing, id, Outcome.CLARIFICATION_CREATED);
        assertFacts(guest, id, "CLARIFY", "BOT_ACTIVE", 1, null);
        assertThat(fixture.queryForMap("""
                SELECT p.intent_code,p.confidence,v.version
                FROM public.intent_predictions p JOIN public.model_versions v ON v.id=p.model_version_id
                WHERE p.message_id=?
                """, id)).containsEntry("intent_code", intent).containsEntry("version", MODEL);
        assertThat(fixture.queryForObject("SELECT confidence FROM public.intent_predictions WHERE message_id=?",
                java.math.BigDecimal.class, id)).isEqualByComparingTo(confidence);
        var history = assertHistory(guest, id, TEXT, 2);
        assertThat(history.get(1).path("content").asText()).isEqualTo(CLARIFICATION);
        assertThat(history.get(1).path("sequenceNo").asText()).isEqualTo("2");
        assertThat(history.get(1).path("repliedToMessageId").asText()).isEqualTo(id.toString());
        assertThat(send(guest, TEXT, key, 200)).isEqualTo(id);
        processing.submit(id);
        assertThat(bot.persist(guest.id(), id, CLARIFICATION)).isEqualTo(BotReplyPersistence.Outcome.ALREADY_EXISTS);
        assertThat(bot.persist(guest.id(), id, REPLY)).isEqualTo(BotReplyPersistence.Outcome.CONFLICT);
        assertThat(events).hasValue(1);
        assertThat(CALLS).hasValue(1);
        assertThat(counter(fixture, guest)).isEqualTo(2);
        System.out.println("BE26 CLARIFICATION PASS | real model provenance | correct reply target and sequence | duplicate is a no-op");
    }

    @Test
    void explicitHumanBypassesMlButNegationAndQuotationDoNot() throws Exception {
        Guest first = guest();
        String text = "Tôi muốn gặp nhân viên";
        UUID id = send(first, text);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertFacts(first, id, null, "WAITING_AGENT", 0, "PRE_ML_HUMAN_SUPPORT_REQUESTED");
        assertHistory(first, id, text, 1);
        assertThat(CALLS).hasValue(0);
        for (String ordinary : new String[]{"Tôi không muốn gặp nhân viên", "Cụm từ “muốn gặp nhân viên” nghĩa là gì?"}) {
            Guest guest = guest();
            UUID target = send(guest, ordinary);
            awaitOutcome(processing, target, Outcome.BOT_CREATED);
            assertFacts(guest, target, "AUTO_REPLY", "BOT_ACTIVE", 1, null);
        }
        assertThat(CALLS).hasValue(2);
        System.out.println("BE26 PRE ML PASS | explicit handoff bypassed ML | negation and quotes kept inference");
    }

    @ParameterizedTest
    @CsvSource({"Tôi muốn gửi khiếu nại,COMPLAINT_DETECTED", "Đơn hàng của tôi đang ở đâu?,PERSONAL_CASE"})
    void complaintAndPersonalCasesKeepPostMlDecision(String text, String reason) throws Exception {
        Guest guest = guest();
        UUID id = send(guest, text);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertThat(CALLS).hasValue(1);
        assertFacts(guest, id, "HANDOFF", "WAITING_AGENT", 0, "DECISION_" + reason);
        assertHistory(guest, id, text, 1);
    }

    @Test
    void refusedProvenanceAndFailedRenderingTakeSafeHandoff() throws Exception {
        response(200, analysis("GREETING", "0.95", "unknown-be26"));
        Guest guest = guest();
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertFacts(guest, id, null, "WAITING_AGENT", 0, "PREDICTION_UNKNOWN_MODEL_VERSION");

        fixture.update("""
                INSERT INTO public.products(sku,name,category,price,stock_qty,attributes_json)
                VALUES ('RT-PK-926','Tên {marker}','phu_kien',150000,NULL,'{}'::jsonb)
                """);
        response(200, "{\"intent\":\"PRODUCT_INFO\",\"confidence\":0.95,\"modelVersion\":\"" + MODEL
                + "\",\"entities\":[{\"type\":\"PRODUCT\",\"text\":\"RT-PK-926\"}]}");
        Guest another = guest();
        String text = "Giá RT-PK-926 bao nhiêu?";
        UUID rejected = send(another, text);
        awaitOutcome(processing, rejected, Outcome.HANDOFF_COMMITTED);
        assertFacts(another, rejected, "AUTO_REPLY", "WAITING_AGENT", 0, "BOT_INVALID_EVIDENCE");
        assertHistory(another, rejected, text, 1);
        System.out.println("BE26 PROVENANCE AND RENDER PASS | unknown model no prediction | invalid literal no BOT and keeps prediction");
    }

    @Test
    void realBotRejectionRollsBackBeforeSingleHandoff() throws Exception {
        Guest guest = guest();
        UUID staff = staff();
        AtomicInteger attempts = new AtomicInteger();
        BEFORE_INSERT.set(message -> {
            assertThat(counter(runtime, guest)).isEqualTo(2);
            message.setSenderStaffUserId(staff);
            attempts.incrementAndGet();
        });
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertThat(attempts).hasValue(1);
        assertThat(counter(fixture, guest)).isOne();
        assertFacts(guest, id, "AUTO_REPLY", "WAITING_AGENT", 0, "BOT_WRITE_ROLLED_BACK");
        assertHistory(guest, id, TEXT, 1);
        System.out.println("BE26 BOT ROLLBACK PASS | counter restored | valid prediction retained | one audit");
    }

    @Test
    void unknownBotCommitDoesNotTriggerAnotherWrite() throws Exception {
        Guest guest = guest();
        AFTER_BOT_COMMIT.set(() -> {
            throw new org.springframework.transaction.TransactionSystemException("Synthetic lost completion acknowledgement",
                    new SQLException("Synthetic connection loss", "08007"));
        });
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.BOT_COMMIT_UNKNOWN);
        assertFacts(guest, id, "AUTO_REPLY", "BOT_ACTIVE", 1, null);
        assertHistory(guest, id, TEXT, 2);
        assertThat(CALLS).hasValue(1);
        System.out.println("BE26 UNKNOWN COMMIT PASS | synthetic lost acknowledgement after real BOT commit | no extra write");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void auditCheckFailureRollsBackStateAndTimestampWithoutRetry(boolean preMl) throws Exception {
        Guest guest = guest();
        OffsetDateTime before = updated(fixture, guest);
        AtomicInteger attempts = new AtomicInteger();
        BEFORE_AUDIT.set(event -> {
            assertThat(status(runtime, guest)).isEqualTo("WAITING_AGENT");
            assertThat(status(fixture, guest)).isEqualTo("BOT_ACTIVE");
            event.setEventType(HandoffEventType.CLAIMED); // Existing CHECK rejects CLAIMED with null staff.
            attempts.incrementAndGet();
        });
        String text = preMl ? "Tôi muốn gặp nhân viên" : "Tôi muốn gửi khiếu nại";
        UUID id = send(guest, text);
        awaitOutcome(processing, id, Outcome.HANDOFF_FAILED);
        assertThat(attempts).hasValue(1);
        assertThat(CALLS).hasValue(preMl ? 0 : 1);
        assertFacts(guest, id, preMl ? null : "HANDOFF", "BOT_ACTIVE", 0, null);
        assertThat(updated(fixture, guest)).isEqualTo(before);
        assertHistory(guest, id, text, 1);
        assertThatThrownBy(() -> handoffs.request(guest.id(), id, "TEST_AUDIT_CHECK"))
                .hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("23514");
        System.out.println("BE26 AUDIT ROLLBACK PASS | V1 CHECK SQLSTATE 23514 | no status or timestamp change");
    }

    @ParameterizedTest
    @CsvSource({"HANDOFF_FIRST", "BOT_FIRST", "DUPLICATE_HANDOFF"})
    void actualHandoffAndBotSerializeOnConversation(String mode) throws Exception {
        Guest guest = guest();
        UUID target = source(guest);
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var holderPid = new AtomicInteger();
        AFTER_LOCK.set(id -> {
            if (id.equals(guest.id()) && held.getCount() != 0) {
                holderPid.set(runtime.queryForObject("SELECT pg_backend_pid()", Integer.class));
                held.countDown();
                try {
                    await(release);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted test lock probe");
                }
            }
        });
        boolean botFirst = mode.equals("BOT_FIRST");
        boolean duplicate = mode.equals("DUPLICATE_HANDOFF");
        try (var execution = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = execution.submit(() -> botFirst ? bot.persist(guest.id(), target, REPLY)
                    : handoffs.request(guest.id(), target, "TEST_RACE"));
            try {
                await(held);
                var second = execution.submit(() -> botFirst || duplicate ? handoffs.request(guest.id(), target, "TEST_RACE")
                        : bot.persist(guest.id(), target, REPLY));
                waitForLock(holderPid.get());
                release.countDown();
                assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(botFirst
                        ? BotReplyPersistence.Outcome.CREATED : InternalHandoffService.Outcome.COMMITTED);
                assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(botFirst ? InternalHandoffService.Outcome.COMMITTED
                        : duplicate ? InternalHandoffService.Outcome.ALREADY_WAITING : BotReplyPersistence.Outcome.STATE_SUPPRESSED);
            } finally {
                release.countDown();
            }
        }
        assertFacts(guest, target, null, "WAITING_AGENT", botFirst ? 1 : 0, "TEST_RACE");
        assertThat(counter(fixture, guest)).isEqualTo(botFirst ? 2 : 1);
        System.out.println("BE26 RACE PASS | " + mode + " | pg_blocking_pids verified actual lock wait | one REQUESTED audit");
    }

    @ParameterizedTest
    @CsvSource({"AGENT_ACTIVE", "CLOSED"})
    void protectsExistingAssignmentAndRejectsCrossConversation(String status) throws Exception {
        Guest guest = guest();
        UUID target = source(guest);
        Guest other = guest();
        UUID outsider = source(other);
        UUID assignee = staff();
        fixture.update("UPDATE public.conversations SET status=?,assigned_staff_id=? WHERE id=?", status, assignee, guest.id());
        assertThat(handoffs.request(guest.id(), outsider, "TEST_CROSS")).isEqualTo(InternalHandoffService.Outcome.INVALID_SOURCE);
        assertThat(handoffs.request(guest.id(), target, "TEST_STATE")).isEqualTo(InternalHandoffService.Outcome.STATE_SUPPRESSED);
        assertThat(bot.persist(guest.id(), target, REPLY)).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
        assertThat(fixture.queryForObject("SELECT assigned_staff_id FROM public.conversations WHERE id=?", UUID.class,
                guest.id())).isEqualTo(assignee);
        assertFacts(guest, target, null, status, 0, null);
    }

    @Test
    @Order(Integer.MAX_VALUE) // Closing only our loopback listener yields a real connection refusal.
    void unavailableLoopbackEndpointTakesTerminalHandoff() throws Exception {
        SERVER.close();
        Guest guest = guest();
        UUID id = send(guest, TEXT);
        awaitOutcome(processing, id, Outcome.HANDOFF_COMMITTED);
        assertThat(CALLS).hasValue(0);
        assertFacts(guest, id, null, "WAITING_AGENT", 0, "ML_CONNECTION_FAILURE");
        assertHistory(guest, id, TEXT, 1);
        System.out.println("BE26 UNAVAILABLE PASS | isolated loopback listener closed | preserve CUSTOMER, no prediction, one audit");
    }

    private Guest guest() throws Exception {
        var response = http(HttpRequest.newBuilder(uri("/api/v1/guest-sessions")).POST(HttpRequest.BodyPublishers.noBody()).build());
        assertThat(response.statusCode()).isEqualTo(201);
        var body = json.readTree(response.body());
        return new Guest(UUID.fromString(body.path("conversationId").asText()), body.path("sessionToken").asText());
    }

    private UUID send(Guest guest, String text) throws Exception {
        return send(guest, text, UUID.randomUUID(), 201);
    }

    private UUID send(Guest guest, String text, UUID key, int expected) throws Exception {
        var response = http(HttpRequest.newBuilder(uri(guest.path())).header("Authorization", "Guest " + guest.token())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("clientMessageId", key, "content", text)))).build());
        assertThat(response.statusCode()).isEqualTo(expected);
        return UUID.fromString(json.readTree(response.body()).path("messageId").asText());
    }

    private JsonNode assertHistory(Guest guest, UUID id, String text, int size) throws Exception {
        var response = http(HttpRequest.newBuilder(uri(guest.path() + "?afterSeq=0&pageSize=20"))
                .header("Authorization", "Guest " + guest.token()).GET().build());
        assertThat(response.statusCode()).isEqualTo(200);
        var messages = json.readTree(response.body()).path("messages");
        assertThat(messages.size()).isEqualTo(size);
        assertThat(messages.get(0).path("messageId").asText()).isEqualTo(id.toString());
        assertThat(messages.get(0).path("senderType").asText()).isEqualTo("CUSTOMER");
        assertThat(messages.get(0).path("content").asText()).isEqualTo(text);
        return messages;
    }

    private void assertFacts(Guest guest, UUID id, String decision, String state, int botCount, String reason) {
        assertThat(status(fixture, guest)).isEqualTo(state);
        assertThat(fixture.queryForList("SELECT decision FROM public.intent_predictions WHERE message_id=?", String.class, id))
                .containsExactlyElementsOf(decision == null ? java.util.List.of() : java.util.List.of(decision));
        assertThat(fixture.queryForObject("SELECT count(*) FROM public.messages WHERE conversation_id=? AND sender_type='BOT'",
                Integer.class, guest.id())).isEqualTo(botCount);
        var audit = fixture.queryForList("SELECT event_type,reason,staff_user_id FROM public.handoff_events WHERE conversation_id=?",
                guest.id());
        if (reason == null) {
            assertThat(audit).isEmpty();
        } else {
            assertThat(audit).hasSize(1);
            assertThat(audit.getFirst()).containsEntry("event_type", "REQUESTED").containsEntry("reason", reason)
                    .containsEntry("staff_user_id", null);
        }
    }

    private UUID source(Guest guest) {
        // The runtime role's approved counter grant keeps the synthetic committed source consistent.
        runtime.update("UPDATE public.conversations SET last_message_seq=1 WHERE id=?", guest.id());
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                VALUES (?,?,1,'CUSTOMER','Synthetic race source',repeat('f',64)) RETURNING id
                """, UUID.class, guest.id(), UUID.randomUUID());
    }

    private UUID staff() {
        return fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,'synthetic-invalid-credential','STAFF') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@example.invalid");
    }

    private void waitForLock(int holderPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(fixture.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE ?=ANY(pg_blocking_pids(pid)))
                    """, Boolean.class, holderPid))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(15));
        }
        throw new AssertionError("Expected PostgreSQL lock wait was not observed");
    }

    private static long counter(JdbcTemplate db, Guest guest) {
        return db.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, guest.id());
    }

    private static String status(JdbcTemplate db, Guest guest) {
        return db.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class, guest.id());
    }

    private static OffsetDateTime updated(JdbcTemplate db, Guest guest) {
        return db.queryForObject("SELECT updated_at FROM public.conversations WHERE id=?", OffsetDateTime.class, guest.id());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static HttpResponse<String> http(HttpRequest request) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String analysis(String intent, String confidence, String version) {
        return "{\"intent\":\"" + intent + "\",\"confidence\":" + confidence + ",\"modelVersion\":\"" + version + "\",\"entities\":[]}";
    }

    private static void response(int status, String body) {
        PLAN.set(attempt -> new WireReply(status, body));
    }

    private record Guest(UUID id, String token) {
        String path() {
            return "/api/v1/conversations/" + id + "/messages";
        }

        @Override
        public String toString() {
            return "Guest[id=" + id + "]";
        }
    }

    private record WireReply(int status, String body) { }

    @FunctionalInterface
    private interface HttpPlan {
        WireReply respond(int attempt) throws InterruptedException;
    }

    private static final class FaultServer {
        private final java.util.concurrent.ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        private HttpServer server;
        private int port;

        void start() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            port = server.getAddress().getPort();
            server.setExecutor(executor);
            server.createContext("/v1/analyze", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    var reply = PLAN.get().respond(CALLS.incrementAndGet());
                    byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(reply.status(), body.length);
                    exchange.getResponseBody().write(body);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
        }

        int port() {
            return port;
        }

        void close() {
            if (server != null) {
                server.stop(0);
                server = null;
            }
            executor.shutdownNow();
        }
    }
}
