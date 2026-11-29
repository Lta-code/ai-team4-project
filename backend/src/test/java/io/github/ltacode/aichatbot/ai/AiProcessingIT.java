package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.decision.DecisionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ai.AiProcessingService.Outcome;
import io.github.ltacode.aichatbot.message.CustomerMessageRequest;
import io.github.ltacode.aichatbot.message.CustomerMessageService;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceException;
import io.github.ltacode.aichatbot.prediction.PredictionPersistenceService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.FALLBACK;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.TEXT;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.await;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.awaitOutcome;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "chatbot.ai-processing.enabled=true", "chatbot.ai-processing.queue-capacity=1",
        "chatbot.guest.ttl=PT2H", "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=validate"
})
@ActiveProfiles("test")
class AiProcessingIT {
    private static final boolean BE28 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be28_it".equals(System.getenv("DB_URL"));
    private static final String DB = BE28 ? "ai_chatbot_be28_it" : "ai_chatbot_be26_it";
    private static final String FIXTURE_PREFIX = BE28 ? "BE28_FIXTURE_" : "BE26_FIXTURE_";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String MODEL = FALLBACK.modelVersion();
    private static final String OTHER_TEXT = "Synthetic BE20 alternate query";

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private GuestTokenService tokens;
    @Autowired private CustomerMessageService messages;
    @Autowired private PredictionPersistenceService persistence;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private AiProcessingService processing;
    @MockitoBean private MlHttpClient ml;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void protectTarget(DynamicPropertyRegistry registry) {
        assertThat(URL.equals(System.getenv("DB_URL")) && (DB + "_app").equals(System.getenv("DB_USERNAME"))
                && (DB + "_fixture").equals(System.getenv(FIXTURE_PREFIX + "USERNAME")))
                .as("Use only the isolated BE-26 or BE-28 PostgreSQL database and its matching runtime/fixture roles").isTrue();
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> DB + "_app");
        registry.add("spring.datasource.password", () -> System.getenv("DB_PASSWORD"));
    }

    @BeforeEach
    void verifyDatabaseAndRoles() {
        var source = new DriverManagerDataSource(URL, DB + "_fixture", System.getenv(FIXTURE_PREFIX + "PASSWORD"));
        fixture = new JdbcTemplate(source);
        String identity = """
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """;
        assertThat(runtime.queryForObject(identity, String.class)).isEqualTo(DB + "/" + DB + "_app/" + DB + "_app/127.0.0.1:5432");
        assertThat(fixture.queryForObject(identity, String.class))
                .isEqualTo(DB + "/" + DB + "_fixture/" + DB + "_fixture/127.0.0.1:5432");
        assertThat(fixture.queryForObject("""
                SELECT position('FALLBACK' in pg_get_constraintdef(oid)) > 0
                FROM pg_constraint WHERE conname = 'ck_intent_predictions_intent'
                  AND conrelid = 'public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
        fixture.update("INSERT INTO public.model_versions(version) VALUES (?) ON CONFLICT (version) DO NOTHING", MODEL);
    }

    @Test
    void committedHttpAckReturnsBeforeMlAndDuplicateSubmissionsOnlyPersistOnePrediction() throws Exception {
        Guest guest = guest("BOT_ACTIVE");
        Guest outsider = guest("BOT_ACTIVE");
        UUID key = UUID.randomUUID();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            assertThat(Thread.currentThread().getName()).startsWith("ai-worker-");
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(messageCount(guest)).isEqualTo(1);
            started.countDown();
            await(release);
            return FALLBACK;
        });

        UUID id;
        try {
            var ack = post(guest, guest, key, TEXT);
            assertThat(ack.statusCode()).isEqualTo(201);
            id = messageId(ack);
            await(started);
            assertThat(release.getCount()).isEqualTo(1);
            assertThat(predictionCount(id)).isZero();
            assertMessage(guest, id, TEXT);
            processing.submit(id);
            assertThat(post(guest, guest, key, TEXT).statusCode()).isEqualTo(200);
            assertThat(post(guest, guest, key, OTHER_TEXT).statusCode()).isEqualTo(409);
            assertThat(post(guest, outsider, UUID.randomUUID(), TEXT).statusCode()).isEqualTo(404);
            assertThat(post(guest, null, UUID.randomUUID(), TEXT).statusCode()).isEqualTo(401);
            verify(ml).analyze(TEXT);
            System.out.println("BE20 POST-COMMIT ACK PASS | HTTP 201 and independent committed row while ML blocked | replay 200 | conflict 409 | owner 404 | missing token 401");
        } finally {
            release.countDown();
        }
        awaitOutcome(processing, id, Outcome.CLARIFICATION_CREATED);
        assertThat(predictionCount(id)).isEqualTo(1);
        UUID modelId = fixture.queryForObject("SELECT id FROM public.model_versions WHERE version=?", UUID.class, MODEL);
        assertThat(fixture.queryForMap("""
                SELECT p.message_id, p.model_version_id, p.intent_code, p.confidence, p.decision
                FROM public.intent_predictions p JOIN public.messages m ON m.id=p.message_id
                JOIN public.model_versions v ON v.id=p.model_version_id
                WHERE m.id=? AND v.active=false
                """, id)).containsAllEntriesOf(Map.of("message_id", id, "model_version_id", modelId,
                "intent_code", "FALLBACK", "confidence", new BigDecimal("0.62500"), "decision", "CLARIFY"));
        verify(ml, times(1)).analyze(TEXT);
        verify(ml, times(1)).analyze(anyString());
        System.out.println("BE20 PREDICTION PASS | one real BE-19 row | exact confidence | inactive model FK | valid FALLBACK | synthetic CLARIFY");
    }

    @Test
    void uncommittedRollbackAndDeferredInsertFailureNeverDispatch() throws Exception {
        Guest rolledBack = guest("BOT_ACTIVE");
        var transaction = new TransactionTemplate(transactionManager);
        UUID id = transaction.execute(status -> {
            var sent = messages.send(rolledBack.conversation, new GuestPrincipal(rolledBack.session),
                    new CustomerMessageRequest(UUID.randomUUID(), TEXT));
            assertThat(sent.created()).isTrue();
            assertThat(messageCount(rolledBack)).isZero();
            verify(ml, after(200).never()).analyze(anyString());
            status.setRollbackOnly();
            return sent.message().messageId();
        });
        assertThat(messageCount(rolledBack)).isZero();
        assertThat(sequence(rolledBack)).isZero();
        assertThat(processing.outcome(id)).isNull();

        Guest violated = guest("BOT_ACTIVE");
        fixtureMessage(violated, "CUSTOMER");
        var failed = post(violated, violated, UUID.randomUUID(), TEXT);
        assertThat(failed.statusCode()).isEqualTo(500);
        assertThat(messageCount(violated)).isEqualTo(1);
        assertThat(sequence(violated)).isZero();
        verify(ml, after(300).never()).analyze(anyString());
        System.out.println("BE20 TRANSACTION ROLLBACK PASS | no inference before commit or after explicit rollback and failed message insert | counter restored");
    }

    @Test
    void nonBotStateNewSendAndClosedReplayDoNotDispatch() throws Exception {
        Guest waiting = guest("WAITING_AGENT");
        UUID key = UUID.randomUUID();
        var sent = post(waiting, waiting, key, TEXT);
        assertThat(sent.statusCode()).isEqualTo(201);
        UUID id = messageId(sent);
        setState(waiting, "CLOSED");
        assertThat(messageId(post(waiting, waiting, key, TEXT))).isEqualTo(id);
        assertThat(post(waiting, waiting, key, TEXT).statusCode()).isEqualTo(200);
        assertThat(post(waiting, waiting, UUID.randomUUID(), TEXT).statusCode()).isEqualTo(409);
        assertThat(predictionCount(id)).isZero();
        assertMessage(waiting, id, TEXT);
        verify(ml, after(200).never()).analyze(anyString());
        System.out.println("BE20 STATE AT SEND PASS | WAITING_AGENT commits CUSTOMER | CLOSED identical replay and new-message conflict");
    }

    @Test
    void lateStateChangeSkipsValidatedResultAndRetainsCommittedMessage() throws Exception {
        Guest guest = guest("BOT_ACTIVE");
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            started.countDown();
            await(release);
            return FALLBACK;
        });
        UUID id;
        try {
            var sent = post(guest, guest, UUID.randomUUID(), TEXT);
            assertThat(sent.statusCode()).isEqualTo(201);
            id = messageId(sent);
            await(started);
            // This independent UPDATE completes while inference is blocked.
            setState(guest, "WAITING_AGENT");
        } finally {
            release.countDown();
        }
        awaitOutcome(processing, id, Outcome.INELIGIBLE);
        assertThat(predictionCount(id)).isZero();
        assertMessage(guest, id, TEXT);
        assertThat(fixture.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class,
                guest.conversation)).isEqualTo("WAITING_AGENT");
        System.out.println("BE20 LATE RESULT PASS | independent state update during blocked ML | no prediction | CUSTOMER unchanged");
    }

    @Test
    void fullQueueDoesNotInvalidateAckAndQueuedStateChangesAreRecheckedBeforeMl() throws Exception {
        Guest first = guest("BOT_ACTIVE");
        Guest second = guest("BOT_ACTIVE");
        Guest queued = guest("BOT_ACTIVE");
        Guest saturated = guest("BOT_ACTIVE");
        var blockedWorkers = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        when(ml.analyze(TEXT)).thenAnswer(call -> {
            blockedWorkers.countDown();
            await(release);
            return FALLBACK;
        });
        UUID firstId;
        UUID secondId;
        UUID queuedId;
        UUID saturatedId;
        try {
            firstId = messageId(post(first, first, UUID.randomUUID(), TEXT));
            secondId = messageId(post(second, second, UUID.randomUUID(), TEXT));
            await(blockedWorkers);
            queuedId = messageId(post(queued, queued, UUID.randomUUID(), OTHER_TEXT));
            var rejected = post(saturated, saturated, UUID.randomUUID(), OTHER_TEXT);
            assertThat(rejected.statusCode()).isEqualTo(201);
            saturatedId = messageId(rejected);
            assertThat(processing.outcome(saturatedId)).isEqualTo(Outcome.SATURATED);
            setState(queued, "CLOSED");
        } finally {
            release.countDown();
        }
        awaitOutcome(processing, queuedId, Outcome.INELIGIBLE);
        awaitOutcome(processing, firstId, Outcome.CLARIFICATION_CREATED);
        awaitOutcome(processing, secondId, Outcome.CLARIFICATION_CREATED);
        assertMessage(saturated, saturatedId, OTHER_TEXT);
        assertMessage(queued, queuedId, OTHER_TEXT);
        assertThat(predictionCount(saturatedId)).isZero();
        assertThat(predictionCount(queuedId)).isZero();
        verify(ml, times(2)).analyze(anyString());
        System.out.println("BE20 SATURATION PASS | two occupied workers and one queued | excess HTTP 201 retained | stale queued state before inference");
    }

    @Test
    void durableCompletionPreventsInferenceAndBe19ReplayAndConflictKeepOriginalRow() throws Exception {
        Guest guest = guest("BOT_ACTIVE");
        UUID id = fixtureMessage(guest, "CUSTOMER");
        var first = persistence.persist(id, FALLBACK, PredictionDecision.CLARIFY);
        var replay = persistence.persist(id, FALLBACK, PredictionDecision.CLARIFY);
        assertThat(first.created()).isTrue();
        assertThat(replay.created()).isFalse();
        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(replay.createdAt()).isEqualTo(first.createdAt());
        assertThatThrownBy(() -> persistence.persist(id, FALLBACK, PredictionDecision.HANDOFF))
                .isInstanceOfSatisfying(PredictionPersistenceException.class,
                        failure -> assertThat(failure.kind()).isEqualTo(PredictionPersistenceException.Kind.CONFLICTING_PREDICTION));
        processing.submit(id);
        awaitOutcome(processing, id, Outcome.ALREADY_PERSISTED);
        assertThat(predictionCount(id)).isEqualTo(1);
        assertThat(fixture.queryForObject("SELECT decision FROM public.intent_predictions WHERE id=?", String.class,
                first.id())).isEqualTo("CLARIFY");
        verify(ml, times(0)).analyze(anyString());
        System.out.println("BE20 DURABLE GUARD PASS | existing BE-19 prediction suppresses inference | replay retains ID/time | conflict preserves decision");
    }

    @Test
    void unknownModelAndOverprecisionFailWithoutRetryAndLeaveCustomerMessagesIntact() throws Exception {
        Guest unknown = guest("BOT_ACTIVE");
        Guest overprecision = guest("BOT_ACTIVE");
        when(ml.analyze(TEXT)).thenReturn(new MlAnalysis(MlAnalysis.Intent.FALLBACK, FALLBACK.confidence(),
                "synthetic-unregistered-be20", List.of()));
        when(ml.analyze(OTHER_TEXT)).thenReturn(new MlAnalysis(MlAnalysis.Intent.FALLBACK,
                new BigDecimal("0.912345"), MODEL, List.of()));
        UUID missing = messageId(post(unknown, unknown, UUID.randomUUID(), TEXT));
        UUID precise = messageId(post(overprecision, overprecision, UUID.randomUUID(), OTHER_TEXT));
        awaitOutcome(processing, missing, Outcome.HANDOFF_COMMITTED);
        awaitOutcome(processing, precise, Outcome.HANDOFF_COMMITTED);
        assertThat(predictionCount(missing)).isZero();
        assertThat(predictionCount(precise)).isZero();
        assertMessage(unknown, missing, TEXT);
        assertMessage(overprecision, precise, OTHER_TEXT);
        verify(ml, times(2)).analyze(anyString());
        System.out.println("BE20 PROCESSING FAILURE ISOLATION PASS | unknown model and exact-confidence rejection | neither writes prediction or changes CUSTOMER/counter");
    }

    @Test
    void internalEventForNonCustomerIsIgnored() {
        Guest guest = guest("BOT_ACTIVE");
        UUID id = fixtureMessage(guest, "SYSTEM");
        processing.submit(id);
        awaitOutcome(processing, id, Outcome.INELIGIBLE);
        assertThat(predictionCount(id)).isZero();
        verify(ml, times(0)).analyze(anyString());
    }

    private Guest guest(String state) {
        var token = tokens.issue();
        UUID session = fixture.queryForObject(
                "INSERT INTO public.customer_sessions(public_token_hash,expires_at) VALUES (?,?) RETURNING id",
                UUID.class, token.tokenHash(), OffsetDateTime.ofInstant(token.expiresAt(), ZoneOffset.UTC));
        UUID conversation = fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,status) VALUES (?,?) RETURNING id
                """, UUID.class, session, state);
        return new Guest(session, conversation, token);
    }

    private UUID fixtureMessage(Guest guest, String sender) {
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                VALUES (?,?,1,?,?,?) RETURNING id
                """, UUID.class, guest.conversation, UUID.randomUUID(), sender, TEXT, "f".repeat(64));
    }

    private void setState(Guest guest, String state) {
        assertThat(fixture.update("UPDATE public.conversations SET status=? WHERE id=?", state, guest.conversation)).isEqualTo(1);
    }

    private HttpResponse<String> post(Guest target, Guest credential, UUID key, String content) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                        + "/api/v1/conversations/" + target.conversation + "/messages"))
                .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("clientMessageId", key, "content", content))));
        if (credential != null) {
            request.header("Authorization", "Guest " + credential.token.rawToken());
        }
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private UUID messageId(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isIn(200, 201);
        JsonNode data = json.readTree(response.body());
        return UUID.fromString(data.path("messageId").asText());
    }

    private int messageCount(Guest guest) {
        return fixture.queryForObject("SELECT count(*) FROM public.messages WHERE conversation_id=?", Integer.class,
                guest.conversation);
    }

    private long sequence(Guest guest) {
        return fixture.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class,
                guest.conversation);
    }

    private int predictionCount(UUID id) {
        return fixture.queryForObject("SELECT count(*) FROM public.intent_predictions WHERE message_id=?", Integer.class, id);
    }

    private void assertMessage(Guest guest, UUID id, String expectedContent) {
        assertThat(sequence(guest)).isEqualTo(1);
        assertThat(messageCount(guest)).isEqualTo(1);
        assertThat(fixture.queryForMap("SELECT sender_type,content,sequence_no FROM public.messages WHERE id=?", id))
                .containsAllEntriesOf(Map.of("sender_type", "CUSTOMER", "content", expectedContent, "sequence_no", 1L));
    }

    private record Guest(UUID session, UUID conversation, GuestTokenService.IssuedToken token) { }

    @TestConfiguration(proxyBeanMethods = false)
    static class SyntheticDecisions {
        @Bean
        @Primary
        AiDecisionProvider testOnlyDecisionProvider() {
            return (customerText, analysis) -> new DecisionResult(PredictionDecision.CLARIFY,
                    DecisionResult.ReasonCode.MODEL_FALLBACK, analysis.intent(), null);
        }
    }
}
