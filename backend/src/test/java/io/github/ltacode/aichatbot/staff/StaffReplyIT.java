package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.CustomerMessageCommitted;
import io.github.ltacode.aichatbot.message.Message;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.message.StaffMessageCommitted;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {AiChatbotApplication.class, StaffAuthIT.Fixtures.class, StaffReplyIT.Probes.class},
        properties = {"chatbot.guest.ttl=PT2H", "chatbot.ai-processing.enabled=false", "spring.flyway.enabled=false"})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StaffReplyIT {
    private static final String DB = Be43PostgresTarget.database("ai_chatbot_be31_it");
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String IDENTITY = """
            SELECT current_database()||'/'||current_user||'/'||session_user||'/'||
                   host(inet_server_addr())||':'||inet_server_port()
            """;
    private static final Argon2PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    private static final String CONTENT = "  Xin chào 🎧\n  ";
    private static final AtomicReference<Consumer<Message>> BEFORE_INSERT = new AtomicReference<>();
    private static final AtomicReference<Predicate<UUID>> OMIT_LOOKUP = new AtomicReference<>();
    private static final AtomicReference<String> INSERT_STATE = new AtomicReference<>();

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private GuestTokenService tokens;
    @Autowired private StaffCredentialPolicyTest.MutableClock clock;
    @Autowired private Events events;
    @Autowired private StaffClaimService runtimeClaim;
    private JdbcTemplate fixture;
    private DriverManagerDataSource fixtureSource;
    private ConfigurableApplicationContext writer;
    private int writerPort;

    @DynamicPropertySource
    static void exactDisposable(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.register(registry);
            return;
        }
        assertThat(URL.equals(System.getenv("DB_URL")) && APP.equals(System.getenv("DB_USERNAME"))
                && FIXTURE.equals(System.getenv(Be43PostgresTarget.fixturePrefix("BE31_FIXTURE_") + "USERNAME"))).as("Exact BE-31 disposable target").isTrue();
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeAll
    void openFixtureContext() {
        fixtureSource = new DriverManagerDataSource(URL, FIXTURE, System.getenv(Be43PostgresTarget.fixturePrefix("BE31_FIXTURE_") + "PASSWORD"));
        fixture = new JdbcTemplate(fixtureSource);
        checkIdentity(runtime, APP);
        checkIdentity(fixture, FIXTURE);
        if (Be43PostgresTarget.enabled()) {
            writerPort = port;
            return;
        }
        var app = new SpringApplication(AiChatbotApplication.class);
        app.setAdditionalProfiles("test");
        app.addInitializers(context -> context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "be31FixtureOnly", Map.of("DB_URL", URL, "DB_USERNAME", FIXTURE,
                        "DB_PASSWORD", System.getenv(Be43PostgresTarget.fixturePrefix("BE31_FIXTURE_") + "PASSWORD"), "spring.flyway.enabled", "false",
                        "chatbot.guest.ttl", "PT2H", "chatbot.ai-processing.enabled", "false",
                        "server.address", "127.0.0.1", "server.port", "0"))));
        writer = app.run();
        checkIdentity(writer.getBean(JdbcTemplate.class), FIXTURE);
        writerPort = ((WebServerApplicationContext) writer).getWebServer().getPort();
    }

    @BeforeEach
    void resetAuthClock() {
        clock.now = clock.now.plus(Duration.ofHours(3));
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.requireV2(runtime);
        } else {
            assertThat(runtime.queryForObject("""
                    SELECT position('GREETING' in pg_get_constraintdef(oid))=0
                    FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                      AND conrelid='public.intent_predictions'::regclass
                    """, Boolean.class)).isTrue();
        }
    }

    @AfterEach
    void clearProbes() {
        BEFORE_INSERT.set(null);
        OMIT_LOOKUP.set(null);
        INSERT_STATE.set(null);
        events.observed.clear();
        events.customerEvents.clear();
        events.onStaff = ignored -> { };
    }

    @AfterAll
    void closeFixtureContext() {
        if (writer != null) writer.close();
    }

    @Test
    void actualClaimThenReplyAndGuestHistoryExposeOnlyAuthorizedCommittedMessage() throws Exception {
        var staff = account("STAFF");
        var owner = guest();
        var otherGuest = guest();
        UUID id = conversation(owner, "WAITING_AGENT", null, 0);
        var claim = Be43PostgresTarget.enabled() ? runtimeClaim : writer.getBean(StaffClaimService.class);
        assertThat(claim.claim(id, staff.principal()).outcome())
                .isEqualTo(StaffClaimService.Outcome.CLAIMED);
        assertThat(fixture.queryForObject("""
                SELECT count(id) FROM public.handoff_events
                WHERE conversation_id=? AND event_type='CLAIMED' AND staff_user_id=?
                """, Integer.class, id, staff.id())).isOne();
        String auth = login(staff);
        var before = snapshot(id);
        var accountTimestamp = fixture.queryForMap("SELECT created_at FROM public.staff_users WHERE id=?", staff.id());
        UUID key = UUID.randomUUID();
        events.onStaff = event -> assertThat(fixture.queryForObject("SELECT count(id) FROM public.messages WHERE id=?",
                Integer.class, event.messageId())).isOne();
        var first = postReply(id, key, CONTENT, auth);
        JsonNode ack = checkAck(first, 201, id, key, staff.id(), CONTENT, 1);
        var replay = postReply(id, key, CONTENT, auth);
        assertThat(checkAck(replay, 200, id, key, staff.id(), CONTENT, 1)).isEqualTo(ack);
        error(postReply(id, key, CONTENT + " ", auth), 409, "IDEMPOTENCY_CONFLICT");
        assertThat(snapshot(id)).containsEntry("last_message_seq", 1L)
                .containsEntry("assigned_staff_id", staff.id()).containsEntry("status", "AGENT_ACTIVE")
                .containsEntry("updated_at", before.get("updated_at"));
        assertThat(fixture.queryForMap("SELECT created_at FROM public.staff_users WHERE id=?", staff.id()))
                .isEqualTo(accountTimestamp);
        assertThat(events.observed).containsExactly(new StaffMessageCommitted(
                UUID.fromString(ack.path("messageId").asText()), id, 1));
        assertThat(events.customerEvents).isEmpty();
        assertThat(history(id, owner).path("messages").get(0)).isEqualTo(ack);
        error(send(writerPort, "GET", guestPath(id), null, "Guest " + otherGuest.token()), 404, "NOT_FOUND");
        System.out.println("BE31 COMMIT PASS | real claim/reply/history | exact ACK | raw content | one post-commit event | no Customer event");
    }

    @Test
    void authorizationRunsBeforeLookupAndReplayStopsAfterLossOfAssignmentOrState() throws Exception {
        var staff = account("STAFF");
        var other = account("STAFF");
        var admin = account("ADMIN");
        var guest = guest();
        UUID id = conversation(guest, "AGENT_ACTIVE", staff.id(), 0);
        UUID key = UUID.randomUUID();
        String auth = login(staff);
        String otherAuth = login(other);
        String adminAuth = login(admin);
        error(postReply(id, key, CONTENT, otherAuth), 403, "FORBIDDEN");
        error(postReply(id, key, CONTENT, adminAuth), 403, "FORBIDDEN");
        unauthorized(postReply(id, key, CONTENT, "Guest " + guest.token()));
        unauthorized(postReply(id, key, CONTENT, "Bearer st_" + "A".repeat(43)));
        unauthorized(postReply(id, key, CONTENT));
        unauthorized(send(port, "POST", staffPath(id), payload(key, CONTENT), auth, auth));
        error(postReply(UUID.randomUUID(), key, CONTENT, auth), 404, "NOT_FOUND");
        for (String state : List.of("BOT_ACTIVE", "WAITING_AGENT", "CLOSED")) {
            UUID unassigned = conversation(guest, state, null, 0);
            error(postReply(unassigned, key, CONTENT, auth), 403, "FORBIDDEN");
        }
        assertThat(postReply(id, key, CONTENT, auth).statusCode()).isEqualTo(201);
        assertThat(fixture.update("UPDATE public.conversations SET assigned_staff_id=? WHERE id=?", other.id(), id)).isOne();
        error(postReply(id, key, CONTENT, auth), 403, "FORBIDDEN");
        error(postReply(id, key, CONTENT, otherAuth), 409, "IDEMPOTENCY_CONFLICT");
        assertThat(fixture.update("UPDATE public.conversations SET status='CLOSED',assigned_staff_id=? WHERE id=?",
                staff.id(), id)).isOne();
        error(postReply(id, key, CONTENT, auth), 409, "CONVERSATION_CLOSED");
        error(postReply(id, key, CONTENT, otherAuth), 403, "FORBIDDEN");
        clock.now = clock.now.plus(Duration.ofHours(2));
        unauthorized(postReply(id, key, CONTENT, auth));
        String revoked = login(staff);
        assertThat(send(port, "POST", "/api/v1/auth/logout", null, revoked).statusCode()).isEqualTo(200);
        unauthorized(postReply(id, key, CONTENT, revoked));
        String inactive = login(staff);
        fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", staff.id());
        unauthorized(postReply(id, key, CONTENT, inactive));
        assertThat(countMessages(id)).isOne();
        assertThat(snapshot(id)).containsEntry("last_message_seq", 1L);
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 AUTH PASS | Staff, ADMIN/Guest, missing, expiry/revoke, inactive and replay after ACL/state loss");
    }

    @Test
    void crossSenderKeysAndCorruptOwnHashDoNotExposePriorAckOrAllocateSequence() throws Exception {
        var staff = account("STAFF");
        var other = account("STAFF");
        var guest = guest();
        UUID id = conversation(guest, "AGENT_ACTIVE", staff.id(), 4);
        String auth = login(staff);
        UUID customer = seedMessage(id, 1, "CUSTOMER", null, "a".repeat(64));
        UUID bot = seedMessage(id, 2, "BOT", null, null);
        UUID priorStaff = seedMessage(id, 3, "STAFF", other.id(), null);
        UUID invalidHash = seedMessage(id, 4, "STAFF", staff.id(), null);
        for (UUID key : List.of(customer, bot, priorStaff)) {
            error(postReply(id, key, CONTENT, auth), 409, "IDEMPOTENCY_CONFLICT");
        }
        error(postReply(id, invalidHash, CONTENT, auth), 500, "INTERNAL_ERROR");
        assertThat(countMessages(id)).isEqualTo(4);
        assertThat(snapshot(id)).containsEntry("last_message_seq", 4L);
        assertThat(events.observed).isEmpty();
        System.out.println("BE31 CROSS SENDER PASS | CUSTOMER/BOT/other STAFF conflicts | invalid same-sender metadata fails closed");
    }

    @Test
    void sameKeyConcurrentRequestsWaitOnSharedRowAndOnlyOneInsertsAndEmits() throws Exception {
        var staff = account("STAFF");
        String auth = login(staff);
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        UUID key = UUID.randomUUID();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var blocker = fixtureTransaction()) {
            lockConversation(blocker, id);
            var a = pool.submit(() -> postReply(id, key, CONTENT, auth));
            var b = pool.submit(() -> postReply(id, key, CONTENT, auth));
            waitForBlocked(APP, 2);
            blocker.commit();
            var first = a.get(8, TimeUnit.SECONDS);
            var second = b.get(8, TimeUnit.SECONDS);
            assertThat(List.of(first.statusCode(), second.statusCode())).containsExactlyInAnyOrder(201, 200);
            assertThat(json.readTree(first.body())).isEqualTo(json.readTree(second.body()));
        }
        assertThat(countMessages(id)).isOne();
        assertThat(snapshot(id)).containsEntry("last_message_seq", 1L);
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 DUPLICATE RACE PASS | two PostgreSQL waiters | one 201, one replay 200, one sequence and event");
    }

    @Test
    void customerAndStaffAllocateFromSameCounterAndBotRemainsSuppressed() throws Exception {
        var staff = account("STAFF");
        var guest = guest();
        String auth = login(staff);
        UUID id = conversation(guest, "AGENT_ACTIVE", staff.id(), 0);
        UUID staffKey = UUID.randomUUID();
        UUID customerKey = UUID.randomUUID();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var blocker = fixtureTransaction()) {
            lockConversation(blocker, id);
            var reply = pool.submit(() -> postReply(id, staffKey, CONTENT, auth));
            var customer = pool.submit(() -> send(writerPort, "POST", guestPath(id), payload(customerKey, "Synthetic customer"),
                    "Guest " + guest.token()));
            waitForBlocked(APP, 1);
            waitForBlocked(FIXTURE, 1);
            blocker.commit();
            var staffResponse = reply.get(8, TimeUnit.SECONDS);
            var customerResponse = customer.get(8, TimeUnit.SECONDS);
            assertThat(staffResponse.statusCode()).isEqualTo(201);
            assertThat(customerResponse.statusCode()).isEqualTo(201);
            var staffAck = json.readTree(staffResponse.body());
            var customerAck = json.readTree(customerResponse.body());
            assertThat(List.of(staffAck.path("sequenceNo").asText(), customerAck.path("sequenceNo").asText()))
                    .containsExactlyInAnyOrder("1", "2");
            var bot = writer.getBean(BotReplyPersistence.class);
            assertThat(bot.persist(id, UUID.fromString(customerAck.path("messageId").asText()), "Synthetic late BOT"))
                    .isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
        }
        assertThat(snapshot(id)).containsEntry("last_message_seq", 2L);
        assertThat(history(id, guest).path("messages")).hasSize(2);
        assertThat(countMessages(id)).isEqualTo(2);
        error(send(writerPort, "POST", guestPath(id), payload(staffKey, CONTENT), "Guest " + guest.token()),
                409, "IDEMPOTENCY_CONFLICT");
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 SHARED SEQUENCE PASS | real Guest and Staff HTTP waited on same row | seq 1/2 | late BOT suppressed");
    }

    @Test
    void realCheckRollbackPreservesCounterHistoryAndEvents() throws Exception {
        var staff = account("STAFF");
        var guest = guest();
        UUID id = conversation(guest, "AGENT_ACTIVE", staff.id(), 1);
        seedMessage(id, 1, "CUSTOMER", null, "a".repeat(64));
        var before = snapshot(id);
        var history = history(id, guest);
        BEFORE_INSERT.set(message -> {
            assertThat(runtime.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, id))
                    .isEqualTo(2L);
            assertThat(snapshot(id)).isEqualTo(before);
            message.setSenderStaffUserId(null);
        });
        error(postReply(id, UUID.randomUUID(), CONTENT, login(staff)), 500, "INTERNAL_ERROR");
        assertThat(INSERT_STATE).hasValue("23514");
        assertThat(snapshot(id)).isEqualTo(before);
        assertThat(history(id, guest)).isEqualTo(history);
        assertThat(events.observed).isEmpty();
        System.out.println("BE31 ROLLBACK PASS | actual attribution CHECK 23514 | counter and prior history preserved | no event");
    }

    @Test
    void namedDatabaseDuplicateRollsBackThenRecoversExistingAckOnly() throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        UUID key = UUID.randomUUID();
        String auth = login(staff);
        var first = postReply(id, key, CONTENT, auth);
        assertThat(first.statusCode()).isEqualTo(201);
        var hidden = new AtomicBoolean();
        // Model a stale first lookup and let the canonical unique constraint reject the attempted insert.
        OMIT_LOOKUP.set(candidate -> key.equals(candidate) && hidden.compareAndSet(false, true));
        var replay = postReply(id, key, CONTENT, auth);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(json.readTree(replay.body())).isEqualTo(json.readTree(first.body()));
        assertThat(INSERT_STATE).hasValue("23505");
        assertThat(snapshot(id)).containsEntry("last_message_seq", 1L);
        assertThat(countMessages(id)).isOne();
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 UNIQUE RECOVERY PASS | actual named 23505 | rolled back and returned existing ACK in fresh transaction");
    }

    @Test
    void postCommitListenerFailureKeepsSuccessfulAckAndDurableRow() throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        String auth = login(staff);
        UUID key = UUID.randomUUID();
        events.onStaff = event -> { throw new IllegalStateException("synthetic listener failure"); };
        var first = postReply(id, key, CONTENT, auth);
        var replay = postReply(id, key, CONTENT, auth);
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(json.readTree(first.body())).isEqualTo(json.readTree(replay.body()));
        assertThat(countMessages(id)).isOne();
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 LISTENER FAILURE PASS | committed ACK retained | replay and listener failure did not duplicate row");
    }

    @ParameterizedTest
    @CsvSource({"ROLE,403", "INACTIVE,401"})
    void accountChangeWinningBeforeReplyIsRecheckedUnderLock(String change, int expected) throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        String auth = login(staff);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var updater = fixtureTransaction()) {
            changeAccount(updater, staff.id(), change);
            var response = pool.submit(() -> postReply(id, UUID.randomUUID(), CONTENT, auth));
            waitForBlocked(APP, 1);
            updater.commit();
            error(response.get(8, TimeUnit.SECONDS), expected, expected == 401 ? "UNAUTHENTICATED" : "FORBIDDEN");
        }
        assertThat(countMessages(id)).isZero();
        assertThat(snapshot(id)).containsEntry("last_message_seq", 0L);
        assertThat(events.observed).isEmpty();
        System.out.println("BE31 ACCOUNT FIRST PASS | " + change + " | " + expected + " | no message");
    }

    @ParameterizedTest
    @CsvSource({"ROLE,403", "INACTIVE,401"})
    void replyAccountLockSerializesAgainstConcurrentRoleAndActiveWrite(String change, int expected) throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        UUID key = UUID.randomUUID();
        String auth = login(staff);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        BEFORE_INSERT.set(message -> {
            assertThat(runtime.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("4s");
            assertThat(runtime.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("read committed");
            locked.countDown();
            await(release);
        });
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var reply = pool.submit(() -> postReply(id, key, CONTENT, auth));
            try {
                await(locked);
                var update = pool.submit(() -> {
                    try (var updater = fixtureTransaction()) {
                        changeAccount(updater, staff.id(), change);
                        updater.commit();
                    }
                    return null;
                });
                waitForBlocked(FIXTURE, 1);
                assertThat(countMessages(id)).isZero();
                release.countDown();
                assertThat(reply.get(8, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
                update.get(8, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
        }
        error(postReply(id, key, CONTENT, auth), expected, expected == 401 ? "UNAUTHENTICATED" : "FORBIDDEN");
        assertThat(countMessages(id)).isOne();
        assertThat(events.observed).hasSize(1);
        System.out.println("BE31 REPLY FIRST PASS | " + change + " | writer waited for commit | replay denied");
    }

    @ParameterizedTest
    @ValueSource(ints = {65536, 65537})
    void actualChunkedByteLimit(int size) throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "AGENT_ACTIVE", staff.id(), 0);
        UUID key = UUID.randomUUID();
        String text = payload(key, "x");
        byte[] body = (text + " ".repeat(size - text.length())).getBytes(StandardCharsets.UTF_8);
        var request = HttpRequest.newBuilder(uri(port, staffPath(id))).timeout(Duration.ofSeconds(10))
                .header("Authorization", login(staff)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))).build();
        var result = exchange(request);
        if (size == 65536) {
            checkAck(result, 201, id, key, staff.id(), "x", 1);
        } else {
            error(result, 400, "VALIDATION_ERROR");
            assertThat(countMessages(id)).isZero();
        }
        System.out.println("BE31 BYTE CAP PASS | chunked " + size + " | HTTP " + result.statusCode());
    }

    @Test
    void runtimeDeniedOperationsUseApprovedColumnBoundary() {
        denied(() -> runtime.update("UPDATE public.staff_users SET role='ADMIN' WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET is_active=false WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET password_hash='fixture' WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET email='fixture@example.invalid' WHERE false"));
        denied(() -> runtime.update("UPDATE public.conversations SET status='CLOSED' WHERE false"));
        denied(() -> runtime.update("UPDATE public.conversations SET assigned_staff_id=NULL WHERE false"));
        denied(() -> runtime.queryForList("SELECT reason FROM public.handoff_events"));
        denied(() -> runtime.update("""
                INSERT INTO public.handoff_events(conversation_id,event_type)
                SELECT id,'REQUESTED' FROM public.conversations WHERE false
                """));
        denied(() -> runtime.queryForList("SELECT public_token_hash FROM public.customer_sessions"));
        denied(() -> runtime.update("UPDATE public.messages SET content='fixture' WHERE false"));
        System.out.println("BE31 ACL PASS | unauthorized role/credential/state/assignment/message writes and audit access rejected");
    }

    private void checkIdentity(JdbcTemplate db, String role) {
        assertThat(db.queryForObject(IDENTITY, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private Connection fixtureTransaction() throws SQLException {
        var connection = fixtureSource.getConnection();
        connection.setAutoCommit(false);
        return connection;
    }

    private void lockConversation(Connection connection, UUID id) throws SQLException {
        try (var sql = connection.prepareStatement("SELECT id FROM public.conversations WHERE id=? FOR NO KEY UPDATE")) {
            sql.setObject(1, id);
            sql.setQueryTimeout(5);
            try (var rows = sql.executeQuery()) {
                assertThat(rows.next()).isTrue();
            }
        }
    }

    private void changeAccount(Connection connection, UUID id, String change) throws SQLException {
        String command = "ROLE".equals(change) ? "UPDATE public.staff_users SET role='ADMIN' WHERE id=?"
                : "UPDATE public.staff_users SET is_active=false WHERE id=?";
        try (var sql = connection.prepareStatement(command)) {
            sql.setObject(1, id);
            sql.setQueryTimeout(5);
            assertThat(sql.executeUpdate()).isOne();
        }
    }

    private void waitForBlocked(String role, int count) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < end) {
            Integer blocked = fixture.queryForObject("""
                    SELECT count(pid) FROM pg_stat_activity WHERE datname=current_database() AND usename=?
                      AND cardinality(pg_blocking_pids(pid))>0
                    """, Integer.class, role);
            if (blocked != null && blocked >= count) return;
            Thread.sleep(20);
        }
        throw new AssertionError("PostgreSQL lock wait not observed for " + role);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(4, TimeUnit.SECONDS)).as("bounded test synchronization").isTrue();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Test synchronization interrupted", failure);
        }
    }

    private Account account(String role) {
        String email = UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        UUID id = fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role,is_active) VALUES (?,?,?,true) RETURNING id
                """, UUID.class, email, ENCODER.encode(password), role);
        return new Account(id, email, password, role);
    }

    private String login(Account account) throws Exception {
        var response = send(port, "POST", "/api/v1/auth/login",
                json.writeValueAsString(Map.of("email", account.email(), "password", account.password())));
        assertThat(response.statusCode()).isEqualTo(200);
        return "Bearer " + json.readTree(response.body()).path("accessToken").asText();
    }

    private Guest guest() {
        var token = tokens.issue();
        var now = Instant.now().atOffset(ZoneOffset.UTC);
        UUID id = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?) RETURNING id
                """, UUID.class, token.tokenHash(), now, now.plusHours(2));
        return new Guest(id, token.rawToken());
    }

    private UUID conversation(Guest guest, String state, UUID staff, long seq) {
        return fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,status,assigned_staff_id,last_message_seq,created_at,updated_at)
                VALUES (?,?,?,?,CURRENT_TIMESTAMP-interval '1 minute',CURRENT_TIMESTAMP-interval '1 minute') RETURNING id
                """, UUID.class, guest.session(), state, staff, seq);
    }

    private UUID seedMessage(UUID conversation, int sequence, String sender, UUID staff, String hash) {
        UUID key = UUID.randomUUID();
        assertThat(fixture.update("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,
                    content,request_payload_hash) VALUES (?,?,?,?,?,?,?)
                """, conversation, key, sequence, sender, staff, "Synthetic prior message", hash)).isOne();
        return key;
    }

    private Map<String, Object> snapshot(UUID id) {
        return fixture.queryForMap("""
                SELECT status,assigned_staff_id,last_message_seq,updated_at FROM public.conversations WHERE id=?
                """, id);
    }

    private int countMessages(UUID id) {
        return fixture.queryForObject("SELECT count(id) FROM public.messages WHERE conversation_id=?", Integer.class, id);
    }

    private JsonNode history(UUID id, Guest guest) throws Exception {
        var response = send(writerPort, "GET", guestPath(id), null, "Guest " + guest.token());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private JsonNode checkAck(HttpResponse<String> response, int status, UUID id, UUID key, UUID staff, String content,
                              long sequence) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.headers().firstValue("X-Request-ID")).isPresent();
        var row = fixture.queryForMap("""
                SELECT id,sequence_no,sender_type,sender_staff_user_id,content,created_at,request_payload_hash
                FROM public.messages WHERE conversation_id=? AND client_message_id=?
                """, id, key);
        assertThat(row).containsEntry("sequence_no", sequence).containsEntry("sender_staff_user_id", staff)
                .containsEntry("sender_type", "STAFF").containsEntry("content", content);
        assertThat(row.get("request_payload_hash").toString()).matches("[0-9a-f]{64}");
        var expected = json.createObjectNode().put("messageId", row.get("id").toString()).put("conversationId", id.toString())
                .put("clientMessageId", key.toString()).put("sequenceNo", Long.toString(sequence)).put("senderType", "STAFF")
                .put("content", content).putNull("repliedToMessageId")
                .put("createdAt", ((Timestamp) row.get("created_at")).toInstant().toString());
        var ack = json.readTree(response.body());
        assertThat(ack).isEqualTo(expected);
        return ack;
    }

    private static void denied(org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatThrownBy(operation).hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(failure -> ((SQLException) failure).getSQLState()).isEqualTo("42501");
    }

    private String payload(UUID key, String content) throws Exception {
        return json.writeValueAsString(Map.of("clientMessageId", key, "content", content));
    }

    private HttpResponse<String> postReply(UUID id, UUID key, String content, String... authorization) throws Exception {
        return send(port, "POST", staffPath(id), payload(key, content), authorization);
    }

    private static String staffPath(UUID id) {
        return "/api/v1/staff/conversations/" + id + "/messages";
    }

    private static String guestPath(UUID id) {
        return "/api/v1/conversations/" + id + "/messages";
    }

    private static URI uri(int port, String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static HttpResponse<String> send(int port, String method, String path, String body, String... authorization)
            throws Exception {
        var request = HttpRequest.newBuilder(uri(port, path)).timeout(Duration.ofSeconds(10))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) request.header("Content-Type", "application/json");
        for (String value : authorization) request.header("Authorization", value);
        return exchange(request.build());
    }

    private static HttpResponse<String> exchange(HttpRequest request) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private void unauthorized(HttpResponse<String> response) throws Exception {
        error(response, 401, "UNAUTHENTICATED");
        assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer realm=\"staff\"");
    }

    private void error(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var body = json.readTree(response.body());
        assertThat(body.path("code").asText()).isEqualTo(code);
        assertThat(body.path("details").isEmpty()).isTrue();
    }

    private record Account(UUID id, String email, String password, String role) {
        StaffPrincipal principal() { return new StaffPrincipal(id, email, StaffRole.valueOf(role)); }
        @Override public String toString() { return "Account[id=" + id + "]"; }
    }

    private record Guest(UUID session, String token) {
        @Override public String toString() { return "Guest[session=" + session + "]"; }
    }

    static class Events {
        final List<StaffMessageCommitted> observed = new CopyOnWriteArrayList<>();
        final List<CustomerMessageCommitted> customerEvents = new CopyOnWriteArrayList<>();
        volatile Consumer<StaffMessageCommitted> onStaff = ignored -> { };

        @EventListener
        void staff(StaffMessageCommitted event) {
            observed.add(event);
            onStaff.accept(event);
        }

        @EventListener
        void customer(CustomerMessageCommitted event) {
            customerEvents.add(event);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Probes {
        @Bean
        Events replyEvents() { return new Events(); }

        @Bean
        static BeanPostProcessor observeStaffWrite() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof MessageRepository)) return bean;
                    var proxy = new ProxyFactory(bean);
                    proxy.addAdvice((MethodInterceptor) invocation -> {
                        String method = invocation.getMethod().getName();
                        var lookup = OMIT_LOOKUP.get();
                        if (lookup != null && method.equals("findByConversationIdAndClientMessageId")
                                && lookup.test((UUID) invocation.getArguments()[1])) return Optional.empty();
                        if (!method.equals("saveAndFlush")) return invocation.proceed();
                        var before = BEFORE_INSERT.get();
                        if (before != null) before.accept((Message) invocation.getArguments()[0]);
                        try {
                            return invocation.proceed();
                        } catch (Throwable failure) {
                            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                                if (cause instanceof SQLException sql) INSERT_STATE.set(sql.getSQLState());
                            }
                            throw failure;
                        }
                    });
                    return proxy.getProxy();
                }
            };
        }
    }
}
