package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.handoff.HandoffEvent;
import io.github.ltacode.aichatbot.handoff.HandoffEventRepository;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.context.annotation.Bean;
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
        classes = {AiChatbotApplication.class, StaffAuthIT.Fixtures.class, StaffClaimIT.AuditProbe.class},
        properties = {"chatbot.guest.ttl=PT2H", "chatbot.ai-processing.enabled=false", "spring.flyway.enabled=false"})
@ActiveProfiles("test")
class StaffClaimIT {
    private static final String DB = Be43PostgresTarget.database("ai_chatbot_be30_it");
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String QUEUE = StaffQueueController.PATH;
    private static final String ASSIGNED = "/api/v1/staff/_test-be27/conversations/";
    private static final String IDENTITY = """
            SELECT current_database()||'/'||current_user||'/'||session_user||'/'||
                   host(inet_server_addr())||':'||inet_server_port()
            """;
    private static final Argon2PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    private static final AtomicReference<Consumer<HandoffEvent>> BEFORE_AUDIT = new AtomicReference<>();

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private GuestTokenService tokens;
    @Autowired private StaffCredentialPolicyTest.MutableClock clock;
    @Autowired private StaffClaimService claims;
    @Autowired private BotReplyPersistence runtimeBot;
    private JdbcTemplate fixture;
    private DriverManagerDataSource fixtureSource;

    @DynamicPropertySource
    static void exactDisposable(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) {
            Be43PostgresTarget.register(registry);
            return;
        }
        assertThat(URL.equals(System.getenv("DB_URL")) && APP.equals(System.getenv("DB_USERNAME"))
                && FIXTURE.equals(System.getenv(Be43PostgresTarget.fixturePrefix("BE30_FIXTURE_") + "USERNAME"))).as("Exact disposable BE-30 target").isTrue();
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
    }

    @BeforeEach
    void setup() {
        fixtureSource = new DriverManagerDataSource(URL, FIXTURE, System.getenv(Be43PostgresTarget.fixturePrefix("BE30_FIXTURE_") + "PASSWORD"));
        fixture = new JdbcTemplate(fixtureSource);
        checkIdentity(runtime, APP);
        checkIdentity(fixture, FIXTURE);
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
    void clearProbe() {
        BEFORE_AUDIT.set(null);
    }

    @Test
    void commitsExactDtoSingleAuditAndExistingQueueAndObjectAclObserveWinner() throws Exception {
        var staff = account("STAFF");
        var other = account("STAFF");
        var guest = guest();
        UUID id = conversation(guest, "WAITING_AGENT", null, 1);
        customer(id);
        String auth = login(staff);
        String otherAuth = login(other);
        var before = snapshot(id);
        var staffCreatedAt = staffCreatedAt(staff);
        assertThat(queueContains(id, auth)).isTrue();
        var result = claim(id, auth);
        var after = snapshot(id);
        verifyClaim(result, id, staff.id(), after);
        assertThat(after).containsEntry("status", "AGENT_ACTIVE").containsEntry("assigned_staff_id", staff.id())
                .containsEntry("last_message_seq", 1L);
        assertThat(after.get("updated_at")).isNotEqualTo(before.get("updated_at"));
        assertClaimedAudit(id, staff.id());
        error(claim(id, auth), 409, "CLAIM_CONFLICT");
        error(claim(id, otherAuth), 409, "CLAIM_CONFLICT");
        assertThat(snapshot(id)).isEqualTo(after);
        assertClaimedAudit(id, staff.id());
        assertThat(staffCreatedAt(staff)).isEqualTo(staffCreatedAt);
        assertThat(messages(id)).hasSize(1);
        assertThat(queueContains(id, auth)).isFalse();
        assertThat(send(port, "GET", ASSIGNED + id, null, auth).statusCode()).isEqualTo(200);
        error(send(port, "GET", ASSIGNED + id, null, otherAuth), 404, "NOT_FOUND");
        System.out.println("BE30 COMMIT PASS | actual HTTP seven fields | one CLAIMED | replay 409 | queue removed | assigned ACL and staff timestamp preserved");
    }

    @Test
    void stateAndCredentialDenialsDoNotMutateConversation() throws Exception {
        var staff = account("STAFF");
        var admin = account("ADMIN");
        var guest = guest();
        UUID waiting = conversation(guest, "WAITING_AGENT", null, 0);
        var before = snapshot(waiting);
        unauthorized(claim(waiting));
        unauthorized(claim(waiting, "Guest " + guest.token()));
        unauthorized(claim(waiting, "Bearer " + guest.token()));
        unauthorized(claim(waiting, "Bearer st_" + "A".repeat(43)));
        String adminAuth = login(admin);
        assertThat(queueContains(waiting, adminAuth)).isTrue();
        error(claim(waiting, adminAuth), 403, "FORBIDDEN");
        String expired = login(staff);
        unauthorized(claim(waiting, expired, expired));
        clock.now = clock.now.plus(Duration.ofHours(2));
        unauthorized(claim(waiting, expired));
        String revoked = login(staff);
        assertThat(send(port, "POST", "/api/v1/auth/logout", null, revoked).statusCode()).isEqualTo(200);
        unauthorized(claim(waiting, revoked));
        String auth = login(staff);
        for (String state : List.of("BOT_ACTIVE", "AGENT_ACTIVE", "CLOSED")) {
            UUID id = conversation(guest, state, "AGENT_ACTIVE".equals(state) ? staff.id() : null, 0);
            var row = snapshot(id);
            error(claim(id, auth), 409, "CLAIM_CONFLICT");
            assertThat(snapshot(id)).isEqualTo(row);
            assertThat(audits(id)).isEmpty();
        }
        error(claim(UUID.randomUUID(), auth), 404, "NOT_FOUND");
        error(send(port, "POST", path(waiting), "{\"assignedStaffId\":\"" + admin.id() + "\"}", auth),
                400, "VALIDATION_ERROR");
        assertThat(fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", staff.id())).isOne();
        unauthorized(claim(waiting, auth));
        assertThat(snapshot(waiting)).isEqualTo(before);
        assertThat(audits(waiting)).isEmpty();
        System.out.println("BE30 AUTH STATE PASS | Guest, ADMIN, invalid/expired/revoked/inactive, forged identity, missing and conflicts");
    }

    @ParameterizedTest
    @ValueSource(ints = {1023, 1024, 1025})
    void actualChunkedBodyEnforces1024ByteCap(int size) throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "WAITING_AGENT", null, 0);
        String auth = login(staff);
        byte[] body = ("{}" + " ".repeat(size - 2)).getBytes(StandardCharsets.UTF_8);
        var request = HttpRequest.newBuilder(uri(port, path(id))).timeout(Duration.ofSeconds(10))
                .header("Authorization", auth).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))).build();
        var response = exchange(request);
        if (size <= 1024) {
            verifyClaim(response, id, staff.id(), snapshot(id));
            assertClaimedAudit(id, staff.id());
        } else {
            error(response, 400, "VALIDATION_ERROR");
            assertThat(snapshot(id)).containsEntry("status", "WAITING_AGENT");
            assertThat(audits(id)).isEmpty();
        }
        System.out.println("BE30 BODY PASS | chunked actual bytes=" + size + " | HTTP " + response.statusCode());
    }

    @Test
    void independentStaffTransactionsProduceOneSuccessAndOneConflict() throws Exception {
        var a = account("STAFF");
        var b = account("STAFF");
        String aAuth = login(a);
        String bAuth = login(b);
        UUID id = conversation(guest(), "WAITING_AGENT", null, 0);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var holder = fixtureTransaction()) {
            lockConversation(holder, id);
            var left = pool.submit(() -> claim(id, aAuth));
            var right = pool.submit(() -> claim(id, bAuth));
            waitForBlocked(APP, 2);
            holder.commit();
            var aResult = left.get(8, TimeUnit.SECONDS);
            var bResult = right.get(8, TimeUnit.SECONDS);
            assertThat(List.of(aResult.statusCode(), bResult.statusCode())).containsExactlyInAnyOrder(200, 409);
            boolean aWon = aResult.statusCode() == 200;
            UUID winner = aWon ? a.id() : b.id();
            var committed = snapshot(id);
            verifyClaim(aWon ? aResult : bResult, id, winner, committed);
            error(aWon ? bResult : aResult, 409, "CLAIM_CONFLICT");
            error(claim(id, aWon ? bAuth : aAuth), 409, "CLAIM_CONFLICT");
            assertThat(snapshot(id)).isEqualTo(committed).containsEntry("assigned_staff_id", winner);
            assertClaimedAudit(id, winner);
            if (Be43PostgresTarget.enabled()) {
                var beforeReply = messages(id);
                var beforeAudits = audits(id);
                var reply = json.writeValueAsString(Map.of("clientMessageId", UUID.randomUUID(), "content", "Synthetic reply"));
                error(send(port, "POST", "/api/v1/staff/conversations/" + id + "/messages", reply,
                        aWon ? bAuth : aAuth), 403, "FORBIDDEN");
                assertThat(snapshot(id)).isEqualTo(committed);
                assertThat(messages(id)).isEqualTo(beforeReply);
                assertThat(audits(id)).isEqualTo(beforeAudits);
                System.out.println("BE43 CLAIM PASS | PostgreSQL observed two waiters | losing reply 403 | no state change");
            }
        }
        System.out.println("BE30 RACE PASS | two real lock waiters | exactly 200/409 | one assignment and CLAIMED");
    }

    @ParameterizedTest
    @CsvSource({"ROLE,403", "INACTIVE,401"})
    void committedAccountChangeWinsBeforeClaim(String change, int expected) throws Exception {
        var staff = account("STAFF");
        String auth = login(staff);
        UUID id = conversation(guest(), "WAITING_AGENT", null, 0);
        var before = snapshot(id);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var updater = fixtureTransaction()) {
            changeAccount(updater, staff.id(), change);
            var result = pool.submit(() -> claim(id, auth));
            waitForBlocked(APP, 1);
            updater.commit();
            var response = result.get(8, TimeUnit.SECONDS);
            if (expected == 401) unauthorized(response);
            else error(response, expected, "FORBIDDEN");
        }
        assertThat(snapshot(id)).isEqualTo(before);
        assertThat(audits(id)).isEmpty();
        System.out.println("BE30 ACCOUNT FIRST PASS | " + change + " | claim revalidated after wait | HTTP " + expected);
    }

    @ParameterizedTest
    @CsvSource({"ROLE,403", "INACTIVE,401"})
    void claimShareLockHoldsUntilCommitBeforeAccountChange(String change, int expected) throws Exception {
        var staff = account("STAFF");
        String auth = login(staff);
        UUID id = conversation(guest(), "WAITING_AGENT", null, 0);
        var atAudit = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        BEFORE_AUDIT.set(event -> {
            if (id.equals(event.getConversationId())) {
                assertThat(runtime.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("4s");
                assertThat(runtime.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("read committed");
                atAudit.countDown();
                await(release);
            }
        });
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var claim = pool.submit(() -> claim(id, auth));
            try {
                await(atAudit);
                var update = pool.submit(() -> {
                    try (var connection = fixtureTransaction()) {
                        changeAccount(connection, staff.id(), change);
                        connection.commit();
                    }
                    return null;
                });
                waitForBlocked(FIXTURE, 1);
                assertThat(snapshot(id)).containsEntry("status", "WAITING_AGENT");
                release.countDown();
                verifyClaim(claim.get(8, TimeUnit.SECONDS), id, staff.id(), snapshot(id));
                update.get(8, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
        }
        var response = claim(id, auth);
        if (expected == 401) unauthorized(response);
        else error(response, expected, "FORBIDDEN");
        assertClaimedAudit(id, staff.id());
        assertThat(snapshot(id)).containsEntry("assigned_staff_id", staff.id());
        System.out.println("BE30 CLAIM FIRST PASS | " + change + " | account writer waited for commit | later claim HTTP " + expected);
    }

    @Test
    void realAuditCheckRollsBackAssignmentStateAndTimestamp() throws Exception {
        var staff = account("STAFF");
        UUID id = conversation(guest(), "WAITING_AGENT", null, 1);
        customer(id);
        var before = snapshot(id);
        var history = messages(id);
        var calls = new AtomicInteger();
        BEFORE_AUDIT.set(event -> {
            assertThat(runtime.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class, id))
                    .isEqualTo("AGENT_ACTIVE");
            assertThat(snapshot(id)).isEqualTo(before);
            calls.incrementAndGet();
            event.setStaffUserId(null);
        });
        error(claim(id, login(staff)), 500, "INTERNAL_ERROR");
        assertThat(calls).hasValue(1);
        assertThat(snapshot(id)).isEqualTo(before);
        assertThat(audits(id)).isEmpty();
        assertThat(messages(id)).isEqualTo(history);
        assertThatThrownBy(() -> claims.claim(id, new StaffPrincipal(staff.id(), staff.email(), StaffRole.STAFF)))
                .hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("23514");
        assertThat(snapshot(id)).isEqualTo(before);
        assertThat(audits(id)).isEmpty();
        assertThat(messages(id)).isEqualTo(history);
        System.out.println("BE30 ROLLBACK PASS | real V1 audit CHECK 23514 | HTTP 500 | independent snapshot preserved");
    }

    @Test
    void actualLockTimeoutReturns503WhileBlockerIsStillHoldingRow() throws Exception {
        var staff = account("STAFF");
        String auth = login(staff);
        UUID id = conversation(guest(), "WAITING_AGENT", null, 0);
        var before = snapshot(id);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var holder = fixtureTransaction()) {
            lockConversation(holder, id);
            long started = System.nanoTime();
            var response = pool.submit(() -> claim(id, auth));
            waitForBlocked(APP, 1);
            error(response.get(7, TimeUnit.SECONDS), 503, "SERVICE_UNAVAILABLE");
            long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            assertThat(millis).isBetween(3_500L, 7_000L);
            assertThat(snapshot(id)).isEqualTo(before);
            assertThat(audits(id)).isEmpty();
            holder.rollback();
            System.out.println("BE30 TIMEOUT PASS | real lock held across HTTP 503 | elapsedMs=" + millis + " | unchanged row");
        }
    }

    @Test
    void priorBotSurvivesRealHandoffAndClaimWhileLateBotIsSuppressed() throws Exception {
        var staff = account("STAFF");
        var guest = guest();
        String auth = login(staff);
        UUID id = conversation(guest, "BOT_ACTIVE", null, 1);
        UUID source = customer(id);
        if (Be43PostgresTarget.enabled()) {
            verifyBotTakeover(staff, guest, auth, id, source, runtimeBot, port);
        } else {
            try (var context = fixtureApplication().run()) {
                checkIdentity(context.getBean(JdbcTemplate.class), FIXTURE);
                var bot = context.getBean(BotReplyPersistence.class);
                int writerPort = ((WebServerApplicationContext) context).getWebServer().getPort();
                verifyBotTakeover(staff, guest, auth, id, source, bot, writerPort);
            }
        }
        System.out.println("BE30 BOT PASS | real BOT, BE-28 and claim paths | earlier BOT preserved and late BOT suppressed");
    }

    private void verifyBotTakeover(Account staff, Guest guest, String auth, UUID id, UUID source,
                                   BotReplyPersistence bot, int writerPort) throws Exception {
        assertThat(bot.persist(id, source, "Synthetic earlier reply")).isEqualTo(BotReplyPersistence.Outcome.CREATED);
        var history = messages(id);
        assertThat(history).hasSize(2);
        assertThat(send(writerPort, "POST", "/api/v1/conversations/" + id + "/handoff", null,
                "Guest " + guest.token()).statusCode()).isEqualTo(202);
        assertThat(queueContains(id, auth)).isTrue();
        verifyClaim(claim(id, auth), id, staff.id(), snapshot(id));
        assertThat(queueContains(id, auth)).isFalse();
        assertThat(bot.persist(id, source, "Synthetic late reply")).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
        assertThat(messages(id)).isEqualTo(history);
        assertThat(snapshot(id)).containsEntry("last_message_seq", 2L);
        assertThat(audits(id)).extracting(row -> row.get("event_type")).containsExactlyInAnyOrder("REQUESTED", "CLAIMED");
    }

    @Test
    void runtimeCannotWriteStaffIdentityCredentialsOrCounterOrReadAudit() {
        denied(() -> runtime.update("UPDATE public.staff_users SET role='ADMIN' WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET is_active=false WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET email='invalid@example.invalid' WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET password_hash='fixture' WHERE false"));
        denied(() -> runtime.update("UPDATE public.conversations SET last_message_seq=0 WHERE false"));
        denied(() -> runtime.queryForList("SELECT content FROM public.messages"));
        denied(() -> runtime.queryForList("SELECT reason FROM public.handoff_events"));
        denied(() -> runtime.queryForList("SELECT version FROM public.flyway_schema_history"));
        System.out.println("BE30 ACL PASS | runtime unauthorized writes and reads denied with SQLSTATE 42501");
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
        throw new AssertionError("PostgreSQL lock wait not observed for role " + role);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(4, TimeUnit.SECONDS)).as("bounded test synchronization").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Test synchronization interrupted", interrupted);
        }
    }

    private SpringApplication fixtureApplication() {
        var app = new SpringApplication(AiChatbotApplication.class);
        app.setAdditionalProfiles("test");
        app.addInitializers(context -> context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "be30FixtureOnly", Map.of("DB_URL", URL, "DB_USERNAME", FIXTURE,
                        "DB_PASSWORD", System.getenv(Be43PostgresTarget.fixturePrefix("BE30_FIXTURE_") + "PASSWORD"), "spring.flyway.enabled", "false",
                        "chatbot.guest.ttl", "PT2H", "chatbot.ai-processing.enabled", "false",
                        "server.address", "127.0.0.1", "server.port", "0"))));
        return app;
    }

    private static void checkIdentity(JdbcTemplate db, String role) {
        assertThat(db.queryForObject(IDENTITY, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private Account account(String role) {
        String email = UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        UUID id = fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role,is_active) VALUES (?,?,?,true) RETURNING id
                """, UUID.class, email, ENCODER.encode(password), role);
        return new Account(id, email, password);
    }

    private Object staffCreatedAt(Account account) {
        return fixture.queryForMap("SELECT created_at FROM public.staff_users WHERE id=?", account.id()).get("created_at");
    }

    private String login(Account account) throws Exception {
        var result = send(port, "POST", "/api/v1/auth/login",
                json.writeValueAsString(Map.of("email", account.email(), "password", account.password())));
        assertThat(result.statusCode()).isEqualTo(200);
        return "Bearer " + json.readTree(result.body()).path("accessToken").asText();
    }

    private Guest guest() {
        var issued = tokens.issue();
        var now = Instant.now().atOffset(ZoneOffset.UTC);
        UUID session = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?) RETURNING id
                """, UUID.class, issued.tokenHash(), now, now.plusHours(2));
        return new Guest(session, issued.rawToken());
    }

    private UUID conversation(Guest guest, String state, UUID staff, long seq) {
        return fixture.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,status,assigned_staff_id,last_message_seq,created_at,updated_at)
                VALUES (?,?,?,?,CURRENT_TIMESTAMP-interval '1 minute',CURRENT_TIMESTAMP-interval '1 minute') RETURNING id
                """, UUID.class, guest.session(), state, staff, seq);
    }

    private UUID customer(UUID id) {
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                VALUES (?,?,1,'CUSTOMER','Synthetic customer text',repeat('a',64)) RETURNING id
                """, UUID.class, id, UUID.randomUUID());
    }

    private Map<String, Object> snapshot(UUID id) {
        return fixture.queryForMap("""
                SELECT status,assigned_staff_id,last_message_seq,created_at,updated_at FROM public.conversations WHERE id=?
                """, id);
    }

    private List<Map<String, Object>> audits(UUID id) {
        return fixture.queryForList("""
                SELECT id,event_type,staff_user_id,reason,created_at FROM public.handoff_events WHERE conversation_id=?
                """, id);
    }

    private void assertClaimedAudit(UUID id, UUID staff) {
        assertThat(audits(id)).singleElement().satisfies(event -> {
            assertThat(event).containsEntry("event_type", "CLAIMED").containsEntry("staff_user_id", staff)
                    .containsEntry("reason", "STAFF_CLAIM");
            assertThat(event.get("id")).isNotNull();
            assertThat(event.get("created_at")).isNotNull();
        });
    }

    private List<Map<String, Object>> messages(UUID id) {
        return fixture.queryForList("""
                SELECT id, sequence_no, sender_type, replied_to_message_id, content, created_at
                FROM public.messages WHERE conversation_id=? ORDER BY sequence_no
                """, id);
    }

    private boolean queueContains(UUID id, String auth) throws Exception {
        var response = send(port, "GET", QUEUE + "?pageSize=100", null, auth);
        assertThat(response.statusCode()).isEqualTo(200);
        for (JsonNode row : json.readTree(response.body()).path("conversations")) {
            if (id.toString().equals(row.path("conversationId").asText())) return true;
        }
        return false;
    }

    private void verifyClaim(HttpResponse<String> response, UUID id, UUID staff, Map<String, Object> row) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.headers().firstValue("X-Request-ID")).isPresent();
        var expected = Map.of("conversationId", id.toString(), "status", "AGENT_ACTIVE",
                "lastMessageSeq", row.get("last_message_seq").toString(), "assignedToMe", true,
                "createdAt", ((java.sql.Timestamp) row.get("created_at")).toInstant().toString(),
                "updatedAt", ((java.sql.Timestamp) row.get("updated_at")).toInstant().toString(),
                "assignedStaffId", staff.toString());
        assertThat(json.readTree(response.body())).isEqualTo(json.valueToTree(expected));
    }

    private static void denied(org.assertj.core.api.ThrowableAssert.ThrowingCallable sql) {
        assertThatThrownBy(sql).hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("42501");
    }

    private static String path(UUID id) {
        return "/api/v1/staff/conversations/" + id + "/claim";
    }

    private HttpResponse<String> claim(UUID id, String... authorization) throws Exception {
        return send(port, "POST", path(id), null, authorization);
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
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
    }

    private record Account(UUID id, String email, String password) {
        @Override public String toString() { return "Account[id=" + id + "]"; }
    }

    private record Guest(UUID session, String token) {
        @Override public String toString() { return "Guest[session=" + session + "]"; }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class AuditProbe {
        @Bean
        static BeanPostProcessor interceptClaimAudit() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof HandoffEventRepository)) return bean;
                    var proxy = new ProxyFactory(bean);
                    proxy.addAdvice((MethodInterceptor) invocation -> {
                        var probe = BEFORE_AUDIT.get();
                        if (probe != null && invocation.getMethod().getName().equals("saveAndFlush")) {
                            probe.accept((HandoffEvent) invocation.getArguments()[0]);
                        }
                        return invocation.proceed();
                    });
                    return proxy.getProxy();
                }
            };
        }
    }
}
