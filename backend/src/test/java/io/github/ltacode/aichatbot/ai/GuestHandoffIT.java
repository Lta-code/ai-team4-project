package io.github.ltacode.aichatbot.ai;

import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.handoff.HandoffEventType;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlHttpClient;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.await;
import static io.github.ltacode.aichatbot.ai.AiProcessingServiceTest.awaitOutcome;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.AFTER_GUEST_LOCK;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.AFTER_LOCK;
import static io.github.ltacode.aichatbot.ai.BotReplyIT.BEFORE_AUDIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {AiChatbotApplication.class, BotReplyIT.Probes.class},
        properties = {"chatbot.guest.ttl=PT2H", "chatbot.ai-processing.enabled=true", "spring.flyway.enabled=false"})
@ActiveProfiles("test")
@Import(Be43PostgresTarget.Events.class)
class GuestHandoffIT {
    private static final String DB = Be43PostgresTarget.database("ai_chatbot_be28_it");
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String CUSTOMER = "Xin chào";
    private static final String REPLY = "Phản hồi tổng hợp BE-28";

    @LocalServerPort private int port;
    @Autowired private JdbcTemplate runtime;
    @Autowired private GuestTokenService tokens;
    @Autowired private InternalHandoffService handoffs;
    @Autowired private BotReplyPersistence bot;
    @Autowired private AiProcessingService processing;
    @Autowired private ObjectMapper json;
    @Autowired private Be43PostgresTarget.Events events;
    @MockitoBean private MlHttpClient ml;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void onlyExactDisposable(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.register(registry);
            return;
        }
        assertThat(URL.equals(System.getenv("DB_URL")) && (DB + "_app").equals(System.getenv("DB_USERNAME"))
                && (DB + "_fixture").equals(System.getenv(Be43PostgresTarget.fixturePrefix("BE28_FIXTURE_") + "USERNAME")))
                .as("Exact BE-28 disposable database and roles").isTrue();
    }

    @BeforeEach
    void setup() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, DB + "_fixture", System.getenv(Be43PostgresTarget.fixturePrefix("BE28_FIXTURE_") + "PASSWORD")));
        String id = "SELECT current_database() || '/' || current_user || '/' || session_user || '/' || host(inet_server_addr()) || ':' || inet_server_port()";
        assertThat(runtime.queryForObject(id, String.class)).isEqualTo(identity("_app"));
        assertThat(fixture.queryForObject(id, String.class)).isEqualTo(identity("_fixture"));
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))>0
                FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                  AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
    }

    @AfterEach
    void clearProbes() {
        AFTER_GUEST_LOCK.set(null);
        AFTER_LOCK.set(null);
        BEFORE_AUDIT.set(null);
    }

    @Test
    void noCustomerSourceRequiredAndRepeatPreservesCommittedStateAndTimestamp() throws Exception {
        Guest guest = guestFromHttp();
        var before = snapshot(guest);
        var first = handoff(guest, null);
        accepted(first);
        var committed = snapshot(guest);
        assertThat(committed).containsEntry("status", "WAITING_AGENT").containsEntry("last_message_seq", 0L)
                .containsEntry("assigned_staff_id", null);
        assertThat(committed.get("updated_at")).isNotEqualTo(before.get("updated_at"));
        accepted(handoff(guest, "{}"));
        assertThat(snapshot(guest)).isEqualTo(committed);
        assertAudit(guest, "GUEST_REQUEST");
        assertThat(messages(guest)).isZero();
        verifyNoInteractions(ml);
        System.out.println("BE28 COMMIT AND REPLAY PASS | real HTTP 202 | one audit | no messages and no timestamp mutation on repeat");
    }

    @ParameterizedTest
    @CsvSource({"AGENT_ACTIVE,INVALID_TRANSITION", "CLOSED,CONVERSATION_CLOSED"})
    void incompatibleStatesPreserveAssignmentAndCounters(String state, String code) throws Exception {
        Guest guest = guestFromHttp();
        UUID staff = staff();
        fixture.update("UPDATE public.conversations SET status=?,assigned_staff_id=? WHERE id=?", state, staff, guest.id());
        var before = snapshot(guest);
        error(handoff(guest, null), 409, code);
        assertThat(snapshot(guest)).isEqualTo(before).containsEntry("assigned_staff_id", staff);
        assertThat(audit(guest)).isEmpty();
        assertThat(messages(guest)).isZero();
        verifyNoInteractions(ml);
        System.out.println("BE28 STATE PASS | " + state + " | HTTP 409 " + code + " | state and assignment unchanged");
    }

    @Test
    void guestHeaderExpiryAndOwnershipAreRequiredBeforeReplay() throws Exception {
        Guest owner = guestFromHttp();
        Guest away = guestFromHttp();
        Guest expired = fixtureGuest(0, true);
        accepted(handoff(owner, null));
        var before = snapshot(owner);
        for (String auth : List.of("Bearer st_" + "A".repeat(43), "Guest " + "A".repeat(43), "Guest", "Basic fake")) {
            unauthorized(post(owner.path(), null, auth), "UNAUTHENTICATED");
        }
        unauthorized(post(owner.path(), null), "UNAUTHENTICATED");
        unauthorized(post(owner.path(), null, owner.auth(), owner.auth()), "UNAUTHENTICATED");
        unauthorized(post(expired.path(), null, expired.auth()), "SESSION_EXPIRED");
        error(post(owner.path(), null, away.auth()), 404, "NOT_FOUND");
        error(post(new Guest(UUID.randomUUID(), owner.session(), null).path(), null, owner.auth()), 404, "NOT_FOUND");
        error(post("/api/v1/conversations/invalid-id/handoff", null, owner.auth()), 400, "VALIDATION_ERROR");
        assertThat(snapshot(owner)).isEqualTo(before);
        assertThat(audit(expired)).isEmpty();
        assertAudit(owner, "GUEST_REQUEST");
        System.out.println("BE28 ACL PASS | real Guest auth, expiry 401, same 404, Staff Bearer denied before replay");
    }

    @ParameterizedTest
    @CsvSource({"1023,false", "1024,false", "1025,false", "1023,true", "1024,true", "1025,true"})
    void capsActualBodyBytesIncludingChunked(int size, boolean chunked) throws Exception {
        Guest guest = guestFromHttp();
        byte[] bytes = ("{}" + " ".repeat(size - 2)).getBytes(StandardCharsets.UTF_8);
        var publisher = chunked ? HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes))
                : HttpRequest.BodyPublishers.ofByteArray(bytes);
        var response = exchange(HttpRequest.newBuilder(uri(guest.path())).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json").header("Authorization", guest.auth()).POST(publisher).build());
        if (size <= 1024) {
            accepted(response);
            assertAudit(guest, "GUEST_REQUEST");
        } else {
            error(response, 400, "VALIDATION_ERROR");
            assertThat(audit(guest)).isEmpty();
            assertThat(snapshot(guest)).containsEntry("status", "BOT_ACTIVE");
        }
        System.out.println("BE28 BODY PASS | actual bytes=" + size + " | chunked=" + chunked + " | HTTP " + response.statusCode());
    }

    @Test
    void invalidPayloadsDoNotMutateConversation() throws Exception {
        Guest guest = guestFromHttp();
        var before = snapshot(guest);
        error(post(guest.path(), "{", guest.auth()), 400, "VALIDATION_ERROR");
        error(post(guest.path(), "{\"reason\":\"FORGED\",\"assignedStaffId\":\"x\"}", guest.auth()), 400, "VALIDATION_ERROR");
        error(post(guest.path() + "?status=WAITING_AGENT", null, guest.auth()), 400, "VALIDATION_ERROR");
        var media = HttpRequest.newBuilder(uri(guest.path())).header("Content-Type", "text/plain")
                .header("Authorization", guest.auth()).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        error(exchange(media), 415, "UNSUPPORTED_MEDIA_TYPE");
        assertThat(snapshot(guest)).isEqualTo(before);
        assertThat(audit(guest)).isEmpty();
    }

    @Test
    void realAuditCheckRollsBackStatusAndUpdatedAtBeforeReturning500() throws Exception {
        Guest guest = fixtureGuest(1, false);
        source(guest);
        var before = snapshot(guest);
        AtomicInteger attempts = new AtomicInteger();
        BEFORE_AUDIT.set(event -> {
            assertThat(runtime.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class, guest.id()))
                    .isEqualTo("WAITING_AGENT");
            assertThat(snapshot(guest)).isEqualTo(before);
            event.setEventType(HandoffEventType.CLAIMED); // V1 requires a staff actor for CLAIMED.
            attempts.incrementAndGet();
        });
        error(handoff(guest, null), 500, "INTERNAL_ERROR");
        assertThat(attempts).hasValue(1);
        assertThat(snapshot(guest)).isEqualTo(before);
        assertThat(audit(guest)).isEmpty();
        assertThat(messages(guest)).isOne();
        assertThatThrownBy(() -> handoffs.requestGuest(guest.id(), new GuestPrincipal(guest.session())))
                .hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(failure -> ((SQLException) failure).getSQLState()).isEqualTo("23514");
        assertThat(snapshot(guest)).isEqualTo(before);
        assertThat(audit(guest)).isEmpty();
        assertThat(messages(guest)).isOne();
        System.out.println("BE28 ROLLBACK PASS | existing audit CHECK SQLSTATE 23514 | HTTP 500 | state, timestamp, counter and messages preserved");
    }

    @Test
    void concurrentManualRequestsSerializeAndReturnSame202() throws Exception {
        Guest guest = fixtureGuest(0, false);
        serialize(guest, () -> handoff(guest, null), () -> handoff(guest, "{}"), this::accepted, this::accepted);
        assertAudit(guest, "GUEST_REQUEST");
        assertThat(snapshot(guest)).containsEntry("last_message_seq", 0L);
        assertThat(messages(guest)).isZero();
        System.out.println("BE28 MANUAL RACE PASS | two 202 responses | PostgreSQL lock wait observed | one REQUESTED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void manualAndInternalHandoffShareSameTransition(boolean manualFirst) throws Exception {
        Guest guest = fixtureGuest(1, false);
        UUID source = source(guest);
        String internal = "DECISION_COMPLAINT_DETECTED";
        if (manualFirst) {
            serialize(guest, () -> handoff(guest, null), () -> handoffs.request(guest.id(), source, internal),
                    this::accepted, result -> assertThat(result).isEqualTo(InternalHandoffService.Outcome.ALREADY_WAITING));
        } else {
            serialize(guest, () -> handoffs.request(guest.id(), source, internal), () -> handoff(guest, null),
                    result -> assertThat(result).isEqualTo(InternalHandoffService.Outcome.COMMITTED), this::accepted);
        }
        assertAudit(guest, manualFirst ? "GUEST_REQUEST" : internal);
        assertThat(snapshot(guest)).containsEntry("status", "WAITING_AGENT").containsEntry("last_message_seq", 1L);
        assertThat(messages(guest)).isOne();
        System.out.println("BE28 INTERNAL RACE PASS | manualFirst=" + manualFirst + " | one audit with winner reason");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void manualAndBotSerializeOnTheSameRow(boolean manualFirst) throws Exception {
        Guest guest = fixtureGuest(1, false);
        UUID source = source(guest);
        if (manualFirst) {
            serialize(guest, () -> handoff(guest, null), () -> bot.persist(guest.id(), source, REPLY),
                    this::accepted, result -> assertThat(result).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED));
        } else {
            serialize(guest, () -> bot.persist(guest.id(), source, REPLY), () -> handoff(guest, null),
                    result -> assertThat(result).isEqualTo(BotReplyPersistence.Outcome.CREATED), this::accepted);
        }
        assertAudit(guest, "GUEST_REQUEST");
        assertThat(snapshot(guest)).containsEntry("status", "WAITING_AGENT")
                .containsEntry("last_message_seq", manualFirst ? 1L : 2L);
        assertThat(messages(guest)).isEqualTo(manualFirst ? 1 : 2);
        System.out.println("BE28 BOT RACE PASS | manualFirst=" + manualFirst + " | actual waiter observed | earlier BOT preserved if it won");
    }

    @Test
    void manualHandoffDuringDelayedInferenceSuppressesLateAiResult() throws Exception {
        Guest guest = guestFromHttp();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(ml.analyze(CUSTOMER)).thenAnswer(call -> {
            entered.countDown();
            await(release);
            return new MlAnalysis(MlAnalysis.Intent.GREETING, new BigDecimal("0.95"), "synthetic-be28", List.of());
        });
        UUID id;
        try {
            String path = guest.path().replace("/handoff", "/messages");
            var response = post(path, json.writeValueAsString(Map.of(
                    "clientMessageId", UUID.randomUUID(), "content", CUSTOMER)), guest.auth());
            assertThat(response.statusCode()).isEqualTo(201);
            id = UUID.fromString(json.readTree(response.body()).path("messageId").asText());
            await(entered);
            accepted(handoff(guest, null));
        } finally {
            release.countDown();
        }
        awaitOutcome(processing, id, AiProcessingService.Outcome.INELIGIBLE);
        assertAudit(guest, "GUEST_REQUEST");
        assertThat(snapshot(guest)).containsEntry("last_message_seq", 1L).containsEntry("status", "WAITING_AGENT");
        assertThat(messages(guest)).isOne();
        assertThat(fixture.queryForObject("SELECT count(message_id) FROM public.intent_predictions WHERE message_id=?",
                Integer.class, id)).isZero();
        System.out.println("BE28 DELAYED AI PASS | CUSTOMER committed before handoff | resumed ML result suppressed");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = Be43PostgresTarget.OPT_IN, matches = "true")
    void delayedInferenceAfterStaffClaimPreservesHumanTakeover() throws Exception {
        Guest guest = guestFromHttp();
        String email = "be43-" + UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        var encoder = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
        UUID assignee = fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,?,'STAFF') RETURNING id
                """, UUID.class, email, encoder.encode(password));
        String model = "be43-" + UUID.randomUUID().toString().substring(0, 30);
        assertThat(fixture.update("INSERT INTO public.model_versions(version) VALUES (?)", model)).isOne();
        var login = post("/api/v1/auth/login", json.writeValueAsString(Map.of("email", email, "password", password)));
        assertThat(login.statusCode()).isEqualTo(200);
        String bearer = "Bearer " + json.readTree(login.body()).path("accessToken").asText();

        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(ml.analyze(CUSTOMER)).thenAnswer(call -> {
            entered.countDown();
            await(release);
            return new MlAnalysis(MlAnalysis.Intent.GREETING, new BigDecimal("0.95"), model, List.of());
        });

        UUID messageId;
        Map<String, Object> takeover;
        try {
            var response = post(guest.path().replace("/handoff", "/messages"), json.writeValueAsString(Map.of(
                    "clientMessageId", UUID.randomUUID(), "content", CUSTOMER)), guest.auth());
            assertThat(response.statusCode()).isEqualTo(201);
            messageId = UUID.fromString(json.readTree(response.body()).path("messageId").asText());
            await(entered);
            assertThat(fixture.queryForObject("""
                    SELECT sender_type FROM public.messages WHERE id=? AND conversation_id=?
                    """, String.class, messageId, guest.id())).isEqualTo("CUSTOMER");
            accepted(handoff(guest, null));
            var claim = post("/api/v1/staff/conversations/" + guest.id() + "/claim", null, bearer);
            assertThat(claim.statusCode()).isEqualTo(200);
            takeover = snapshot(guest);
            assertThat(takeover).containsEntry("status", "AGENT_ACTIVE").containsEntry("assigned_staff_id", assignee)
                    .containsEntry("last_message_seq", 1L);
            var audits = audit(guest);
            assertThat(audits).extracting(row -> row.get("event_type")).containsExactlyInAnyOrder("REQUESTED", "CLAIMED");
            assertThat(audits).anySatisfy(row -> assertThat(row).containsEntry("event_type", "REQUESTED")
                    .containsEntry("reason", "GUEST_REQUEST").containsEntry("staff_user_id", null));
            assertThat(audits).anySatisfy(row -> assertThat(row).containsEntry("event_type", "CLAIMED")
                    .containsEntry("reason", "STAFF_CLAIM").containsEntry("staff_user_id", assignee));
        } finally {
            release.countDown();
        }

        awaitOutcome(processing, messageId, AiProcessingService.Outcome.INELIGIBLE);
        assertThat(snapshot(guest)).isEqualTo(takeover);
        assertThat(fixture.queryForList("""
                SELECT id FROM public.messages WHERE conversation_id=?
                """, UUID.class, guest.id())).containsExactly(messageId);
        assertThat(audit(guest)).hasSize(2);
        assertThat(fixture.queryForObject("SELECT count(message_id) FROM public.intent_predictions WHERE message_id=?",
                Integer.class, messageId)).isZero();
        assertThat(events.bots(guest.id())).isEmpty();
        System.out.println("BE43 ML PASS | CUSTOMER committed | inference held until CLAIMED commit | INELIGIBLE | no prediction, BOT or BOT event");
    }

    @Test
    void runtimeCannotReadAuditOrChangeStaffOrAssignment() {
        Guest guest = fixtureGuest(0, false);
        UUID staff = staff();
        denied(() -> runtime.queryForObject("SELECT reason FROM public.handoff_events WHERE conversation_id=?", String.class, guest.id()));
        denied(() -> runtime.update("UPDATE public.conversations SET assigned_staff_id=? WHERE id=?", staff, guest.id()));
        denied(() -> runtime.update("UPDATE public.staff_users SET role='ADMIN' WHERE id=?", staff));
        denied(() -> runtime.update("UPDATE public.staff_users SET password_hash='disallowed' WHERE id=?", staff));
        denied(() -> runtime.queryForObject("SELECT version FROM public.flyway_schema_history LIMIT 1", String.class));
        assertThat(snapshot(guest)).containsEntry("assigned_staff_id", null).containsEntry("status", "BOT_ACTIVE");
        System.out.println("BE28 DENIED PASS | SQLSTATE 42501 | assignment, Staff role and credential writes, audit and Flyway reads");
    }

    private <A, B> void serialize(Guest guest, Callable<A> first, Callable<B> second,
                                   Check<A> checkFirst, Check<B> checkSecond) throws Exception {
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pid = new AtomicInteger();
        Consumer<UUID> holdFirstLock = id -> {
            if (id.equals(guest.id()) && held.getCount() != 0) {
                pid.set(runtime.queryForObject("SELECT pg_backend_pid()", Integer.class));
                held.countDown();
                try {
                    await(release);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted test lock probe", interrupted);
                }
            }
        };
        AFTER_LOCK.set(holdFirstLock);
        AFTER_GUEST_LOCK.set(holdFirstLock);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = workers.submit(first);
            try {
                await(held);
                var b = workers.submit(second);
                waitForLock(pid.get());
                release.countDown();
                checkFirst.check(a.get(8, TimeUnit.SECONDS));
                checkSecond.check(b.get(8, TimeUnit.SECONDS));
            } finally {
                release.countDown();
            }
        }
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

    private Guest guestFromHttp() throws Exception {
        var response = post("/api/v1/guest-sessions", null);
        assertThat(response.statusCode()).isEqualTo(201);
        var body = json.readTree(response.body());
        assertThat(body.path("status").asText()).isEqualTo("BOT_ACTIVE");
        UUID id = UUID.fromString(body.path("conversationId").asText());
        UUID session = fixture.queryForObject("SELECT customer_session_id FROM public.conversations WHERE id=?", UUID.class, id);
        var guest = new Guest(id, session, body.path("sessionToken").asText());
        assertThat(snapshot(guest)).containsEntry("status", "BOT_ACTIVE").containsEntry("assigned_staff_id", null)
                .containsEntry("last_message_seq", 0L);
        return guest;
    }

    private Guest fixtureGuest(long sequence, boolean expired) {
        var token = tokens.issue();
        UUID session = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?) RETURNING id
                """, UUID.class, token.tokenHash(), OffsetDateTime.ofInstant(token.createdAt().minus(Duration.ofHours(3)), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(expired ? token.createdAt().minus(Duration.ofHours(1)) : token.expiresAt(), ZoneOffset.UTC));
        UUID id = fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,last_message_seq) VALUES (?,?) RETURNING id
                """, UUID.class, session, sequence);
        return new Guest(id, session, token.rawToken());
    }

    private UUID source(Guest guest) {
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                VALUES (?,?,1,'CUSTOMER','Synthetic BE-28 source',repeat('f',64)) RETURNING id
                """, UUID.class, guest.id(), UUID.randomUUID());
    }

    private UUID staff() {
        return fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role)
                VALUES (?,'synthetic-invalid-credential','STAFF') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@example.invalid");
    }

    private Map<String, Object> snapshot(Guest guest) {
        return fixture.queryForMap("SELECT status,assigned_staff_id,last_message_seq,updated_at FROM public.conversations WHERE id=?",
                guest.id());
    }

    private int messages(Guest guest) {
        return fixture.queryForObject("SELECT count(id) FROM public.messages WHERE conversation_id=?", Integer.class, guest.id());
    }

    private List<Map<String, Object>> audit(Guest guest) {
        return fixture.queryForList("SELECT event_type,reason,staff_user_id FROM public.handoff_events WHERE conversation_id=?",
                guest.id());
    }

    private void assertAudit(Guest guest, String reason) {
        var events = audit(guest);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst()).containsEntry("event_type", "REQUESTED").containsEntry("reason", reason)
                .containsEntry("staff_user_id", null);
    }

    private static void denied(org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatThrownBy(operation).hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(failure -> ((SQLException) failure).getSQLState()).isEqualTo("42501");
    }

    private HttpResponse<String> handoff(Guest guest, String body) throws Exception {
        return post(guest.path(), body, guest.auth());
    }

    private HttpResponse<String> post(String path, String body, String... authorization) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(8))
                .POST(body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) request.header("Content-Type", "application/json");
        for (String value : authorization) request.header("Authorization", value);
        return exchange(request.build());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static HttpResponse<String> exchange(HttpRequest request) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private void accepted(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(json.readTree(response.body())).isEqualTo(json.readTree("{\"status\":\"WAITING_AGENT\"}"));
    }

    private void unauthorized(HttpResponse<String> response, String code) throws Exception {
        error(response, 401, code);
        assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Guest");
    }

    private void error(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }

    private static String identity(String suffix) {
        return DB + "/" + DB + suffix + "/" + DB + suffix + "/127.0.0.1:5432";
    }

    private record Guest(UUID id, UUID session, String token) {
        String path() { return "/api/v1/conversations/" + id + "/handoff"; }
        String auth() { return "Guest " + token; }
        @Override public String toString() { return "Guest[id=" + id + "]"; }
    }

    @FunctionalInterface
    private interface Check<T> {
        void check(T value) throws Exception;
    }
}
