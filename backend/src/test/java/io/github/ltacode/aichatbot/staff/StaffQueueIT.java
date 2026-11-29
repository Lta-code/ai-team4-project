package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.handoff.InternalHandoffService;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {AiChatbotApplication.class, StaffAuthIT.Fixtures.class},
        properties = {"chatbot.guest.ttl=PT2H", "chatbot.ai-processing.enabled=false", "spring.flyway.enabled=false"})
@ActiveProfiles("test")
class StaffQueueIT {
    private static final String DB = "ai_chatbot_be29_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final String QUEUE = StaffQueueController.PATH;
    private static final String ASSIGNED = "/api/v1/staff/_test-be27/conversations/";
    private static final String IDENTITY = """
            SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                   host(inet_server_addr()) || ':' || inet_server_port()
            """;
    private static final Instant CREATED = Instant.parse("2026-11-20T00:00:00Z");
    private static final Argon2PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private GuestTokenService tokens;
    @Autowired private StaffCredentialPolicyTest.MutableClock clock;
    @MockitoSpyBean private JdbcClient jdbc;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void exactTarget(DynamicPropertyRegistry properties) {
        assertThat(URL.equals(System.getenv("DB_URL")) && APP.equals(System.getenv("DB_USERNAME"))
                && FIXTURE.equals(System.getenv("BE29_FIXTURE_USERNAME"))).as("Exact BE-29 disposable target").isTrue();
        properties.add("spring.datasource.url", () -> URL);
        properties.add("spring.datasource.username", () -> APP);
    }

    @BeforeEach
    void guardIdentities() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE, System.getenv("BE29_FIXTURE_PASSWORD")));
        checkIdentity(runtime, APP);
        checkIdentity(fixture, FIXTURE);
        clock.now = clock.now.plus(Duration.ofHours(3));
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0
                FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                  AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
        assertThat(queueSize()).isZero();
    }

    @AfterEach
    void clearWaitingFixtures() {
        if (fixture != null) {
            checkIdentity(fixture, FIXTURE);
            fixture.update("UPDATE public.conversations SET status='CLOSED' WHERE status='WAITING_AGENT'");
        }
    }

    @Test
    void approvedRolesSeeOnlyWaitingRowsAndAssignedGuardRemainsSeparate() throws Exception {
        Account staff = account(StaffRole.STAFF);
        Account admin = account(StaffRole.ADMIN);
        Account other = account(StaffRole.STAFF);
        Guest guest = guest();
        UUID waiting = seedConversation(guest, "WAITING_AGENT", null, CREATED);
        seedConversation(guest, "BOT_ACTIVE", null, CREATED);
        seedConversation(guest, "CLOSED", staff.id(), CREATED);
        UUID assigned = seedConversation(guest, "AGENT_ACTIVE", staff.id(), CREATED);
        customer(waiting);
        String staffAuth = login(staff);
        String adminAuth = login(admin);
        String otherAuth = login(other);
        var before = snapshot(waiting);

        for (String auth : new String[]{staffAuth, adminAuth}) {
            JsonNode page = page(get(QUEUE, auth), 0, 50, false);
            assertThat(page).hasSize(1);
            assertThat(page.get(0)).isEqualTo(json.readTree("""
                    {"conversationId":"%s","status":"WAITING_AGENT","createdAt":"%s"}
                    """.formatted(waiting, CREATED)));
        }
        assertThat(get(ASSIGNED + assigned, staffAuth).statusCode()).isEqualTo(200);
        error(get(ASSIGNED + assigned, otherAuth), 404, "NOT_FOUND");
        error(get(ASSIGNED + waiting, staffAuth), 404, "NOT_FOUND");
        error(get(ASSIGNED + assigned, adminAuth), 403, "FORBIDDEN");
        error(send(port, "POST", QUEUE, null, adminAuth), 403, "FORBIDDEN");
        assertThat(snapshot(waiting)).isEqualTo(before);
        assertThat(audits(waiting)).isZero();
        assertThat(messages(waiting)).isOne();
        System.out.println("BE29 ACCESS PASS | real STAFF/ADMIN HTTP | exact DTO | assigned guard and unrelated routes preserved");
    }

    @Test
    void invalidExpiredRevokedAndInactiveCredentialsAreRejected() throws Exception {
        Guest guest = guest();
        unauthorized(get(QUEUE));
        unauthorized(get(QUEUE, "Guest " + guest.token()));
        unauthorized(get(QUEUE, "Bearer " + guest.token()));
        unauthorized(get(QUEUE, "Bearer st_" + "A".repeat(43)));
        unauthorized(get(QUEUE, "Bearer"));

        String expired = login(account(StaffRole.STAFF));
        unauthorized(get(QUEUE, expired, expired));
        clock.now = clock.now.plus(Duration.ofHours(2));
        unauthorized(get(QUEUE, expired));

        String revoked = login(account(StaffRole.ADMIN));
        assertThat(send(port, "POST", "/api/v1/auth/logout", null, revoked).statusCode()).isEqualTo(200);
        unauthorized(get(QUEUE, revoked));
        System.out.println("BE29 AUTH PASS | missing, Guest, invalid, duplicate, exact expiry and logout revoked");
    }

    @Test
    void requestUsesCurrentRoleAndActiveState() throws Exception {
        Account account = account(StaffRole.ADMIN);
        Guest guest = guest();
        UUID assigned = seedConversation(guest, "AGENT_ACTIVE", account.id(), CREATED);
        String auth = login(account);
        page(get(QUEUE, auth), 0, 50, false);
        error(get(ASSIGNED + assigned, auth), 403, "FORBIDDEN");
        assertThat(fixture.update("UPDATE public.staff_users SET role='STAFF' WHERE id=?", account.id())).isOne();
        assertThat(get(ASSIGNED + assigned, auth).statusCode()).isEqualTo(200);
        page(get(QUEUE, auth), 0, 50, false);
        assertThat(fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", account.id())).isOne();
        unauthorized(get(QUEUE, auth));
        assertThat(fixture.update("UPDATE public.staff_users SET is_active=true WHERE id=?", account.id())).isOne();
        unauthorized(get(QUEUE, auth));
        System.out.println("BE29 ROLE PASS | DB role honored per request | inactive revoked existing token");
    }

    @Test
    void boundedPagesOrderByCreationAndUuidWithLiveRefresh() throws Exception {
        String auth = login(account(StaffRole.STAFF));
        assertThat(page(get(QUEUE, auth), 0, 50, false)).isEmpty();
        Guest guest = guest();
        UUID older = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        UUID low = UUID.fromString("10000000-0000-0000-0000-000000000000");
        UUID high = UUID.fromString("90000000-0000-0000-0000-000000000000");
        fixtureConversation(high, guest, "WAITING_AGENT", null, CREATED);
        fixtureConversation(low, guest, "WAITING_AGENT", null, CREATED);
        fixtureConversation(older, guest, "WAITING_AGENT", null, CREATED.minusSeconds(1));
        for (int i = 0; i < 2; i++) {
            var first = page(get(QUEUE + "?pageSize=1", auth), 0, 1, true);
            assertThat(first).hasSize(1);
            assertThat(first.get(0).path("conversationId").asText()).isEqualTo(older.toString());
            var tie = page(get(QUEUE + "?page=1&pageSize=2", auth), 1, 2, false);
            assertThat(tie.get(0).path("conversationId").asText()).isEqualTo(high.toString());
            assertThat(page(get(QUEUE + "?page=2&pageSize=2", auth), 2, 2, false)).isEmpty();
        }
        var full = page(get(QUEUE + "?pageSize=100", auth), 0, 100, false);
        assertThat(full.get(1).path("conversationId").asText()).isEqualTo(low.toString());
        assertThat(full.get(2).path("conversationId").asText()).isEqualTo(high.toString());
        assertThat(page(get(QUEUE + "?page=999&pageSize=100", auth), 999, 100, false)).isEmpty();
        for (String invalid : new String[]{"?page=1000", "?pageSize=101", "?page=2&page=2", "?staffId=x"}) {
            error(get(QUEUE + invalid, auth), 400, "VALIDATION_ERROR");
        }
        UUID replacement = seedConversation(guest, "WAITING_AGENT", null, CREATED.minusSeconds(2));
        assertThat(fixture.update("UPDATE public.conversations SET status='CLOSED' WHERE id=?", older)).isOne();
        var refreshed = page(get(QUEUE + "?pageSize=1", auth), 0, 1, true);
        assertThat(refreshed.get(0).path("conversationId").asText()).isEqualTo(replacement.toString());
        System.out.println("BE29 PAGINATION PASS | empty, default, 1/100, 0/999, validation, stable UUID ties, live refresh");
    }

    @Test
    void committedManualAndInternalHandoffBecomeVisibleAndFixtureAssignmentRemovesItem() throws Exception {
        Account staff = account(StaffRole.STAFF);
        String auth = login(staff);
        Guest guest = guest();
        UUID manual = seedConversation(guest, "BOT_ACTIVE", null, CREATED);
        UUID internal = seedConversation(guest, "BOT_ACTIVE", null, CREATED.plusSeconds(1));
        UUID source = customer(internal);
        assertThat(page(get(QUEUE, auth), 0, 50, false)).isEmpty();

        // The writer context is only for the existing handoff paths. The queue continues using the app role.
        try (var context = fixtureApplication().run()) {
            checkIdentity(context.getBean(JdbcTemplate.class), FIXTURE);
            int writerPort = ((WebServerApplicationContext) context).getWebServer().getPort();
            var response = send(writerPort, "POST", "/api/v1/conversations/" + manual + "/handoff", null,
                    "Guest " + guest.token());
            assertThat(response.statusCode()).isEqualTo(202);
            assertThat(json.readTree(response.body())).isEqualTo(json.readTree("{\"status\":\"WAITING_AGENT\"}"));
            assertThat(page(get(QUEUE, auth), 0, 50, false).get(0).path("conversationId").asText()).isEqualTo(manual.toString());
            assertThat(context.getBean(InternalHandoffService.class).request(internal, source, "EXPLICIT_HUMAN_REQUEST"))
                    .isEqualTo(InternalHandoffService.Outcome.COMMITTED);
        }

        var before = snapshot(internal);
        assertThat(page(get(QUEUE, auth), 0, 50, false)).hasSize(2);
        assertThat(snapshot(internal)).isEqualTo(before);
        assertThat(audits(manual)).isOne();
        assertThat(audits(internal)).isOne();
        assertThat(messages(internal)).isOne();
        assertThat(fixture.update("UPDATE public.conversations SET status='AGENT_ACTIVE', assigned_staff_id=? WHERE id=?",
                staff.id(), manual)).isOne();
        var after = page(get(QUEUE, auth), 0, 50, false);
        assertThat(after).hasSize(1);
        assertThat(after.get(0).path("conversationId").asText()).isEqualTo(internal.toString());
        System.out.println("BE29 HANDOFF PASS | manual HTTP and internal service commits visible | fixture assignment removes item");
    }

    @Test
    void databaseFailuresAtAuthAndQueueFailClosed() throws Exception {
        String auth = login(account(StaffRole.STAFF));
        doThrow(new DataAccessResourceFailureException("synthetic queue database fault"))
                .when(jdbc).sql(StaffQueueRepository.QUERY);
        error(get(QUEUE, auth), 503, "SERVICE_UNAVAILABLE");
        doThrow(new DataAccessResourceFailureException("synthetic auth database fault"))
                .when(jdbc).sql(contains("FROM public.staff_users WHERE id = :id"));
        error(get(QUEUE, auth), 503, "SERVICE_UNAVAILABLE");
        System.out.println("BE29 FAIL CLOSED PASS | queue and authentication DB faults return sanitized 503");
    }

    @Test
    void runtimeCannotMutateOrReadOutsideProjectionAndExplainUsesActualQuery() throws Exception {
        String auth = login(account(StaffRole.STAFF));
        Guest guest = guest();
        assertThat(fixture.update("""
                INSERT INTO public.conversations(customer_session_id,status,created_at,updated_at)
                SELECT ?, 'WAITING_AGENT', ?::timestamptz + n * interval '1 second', CURRENT_TIMESTAMP
                FROM generate_series(1,1001) n
                """, guest.session(), at(CREATED))).isEqualTo(1001);
        var plan = jdbc.sql("EXPLAIN (ANALYZE, BUFFERS, TIMING OFF) " + StaffQueueRepository.QUERY)
                .param("limit", 51).param("offset", 50L).query(String.class).list();
        assertThat(plan).anyMatch(row -> row.contains("Limit")).anyMatch(row -> row.contains("Planning Time:"));
        plan.forEach(row -> System.out.println("BE29 EXPLAIN | " + row));
        assertThat(page(get(QUEUE + "?page=998&pageSize=1", auth), 998, 1, true)).hasSize(1);
        assertThat(page(get(QUEUE + "?page=999&pageSize=1", auth), 999, 1, false)).hasSize(1);
        denied(() -> runtime.update("UPDATE public.conversations SET status='CLOSED' WHERE false"));
        denied(() -> runtime.update("UPDATE public.staff_users SET role='ADMIN' WHERE false"));
        denied(() -> runtime.update("UPDATE public.conversations SET assigned_staff_id=NULL WHERE false"));
        denied(() -> runtime.queryForList("SELECT content FROM public.messages"));
        denied(() -> runtime.queryForList("SELECT public_token_hash FROM public.customer_sessions"));
        denied(() -> runtime.queryForList("SELECT reason FROM public.handoff_events"));
        denied(() -> runtime.queryForList("SELECT version FROM public.flyway_schema_history"));
        assertThat(queueSize()).isEqualTo(1001);
        System.out.println("BE29 SELECT ONLY PASS | SQLSTATE 42501 for runtime writes and sensitive reads | cap enforced");
    }

    private SpringApplication fixtureApplication() {
        var app = new SpringApplication(AiChatbotApplication.class);
        app.setAdditionalProfiles("test");
        app.addInitializers(context -> context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "be29FixtureOnly", Map.of("DB_URL", URL, "DB_USERNAME", FIXTURE,
                        "DB_PASSWORD", System.getenv("BE29_FIXTURE_PASSWORD"), "spring.flyway.enabled", "false",
                        "chatbot.guest.ttl", "PT2H", "chatbot.ai-processing.enabled", "false",
                        "server.address", "127.0.0.1", "server.port", "0"))));
        return app;
    }

    private void checkIdentity(JdbcTemplate connection, String role) {
        assertThat(connection.queryForObject(IDENTITY, String.class))
                .isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private Account account(StaffRole role) {
        String email = UUID.randomUUID() + "@example.invalid";
        String password = UUID.randomUUID().toString();
        UUID id = fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role,is_active) VALUES (?,?,?,true) RETURNING id
                """, UUID.class, email, ENCODER.encode(password), role.name());
        return new Account(id, email, password);
    }

    private String login(Account account) throws Exception {
        var response = send(port, "POST", "/api/v1/auth/login",
                json.writeValueAsString(Map.of("email", account.email(), "password", account.password())));
        assertThat(response.statusCode()).isEqualTo(200);
        return "Bearer " + json.readTree(response.body()).path("accessToken").asText();
    }

    private Guest guest() {
        var issued = tokens.issue();
        Instant issuedAt = Instant.now();
        UUID session = fixture.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?) RETURNING id
                """, UUID.class, issued.tokenHash(), at(issuedAt), at(issuedAt.plus(Duration.ofHours(2))));
        return new Guest(session, issued.rawToken());
    }

    private UUID seedConversation(Guest guest, String status, UUID assignee, Instant created) {
        return fixtureConversation(UUID.randomUUID(), guest, status, assignee, created);
    }

    private UUID fixtureConversation(UUID id, Guest guest, String status, UUID assignee, Instant created) {
        assertThat(fixture.update("""
                INSERT INTO public.conversations(id,customer_session_id,assigned_staff_id,status,last_message_seq,created_at,updated_at)
                VALUES (?,?,?,?,1,?,CURRENT_TIMESTAMP)
                """, id, guest.session(), assignee, status, at(created))).isOne();
        return id;
    }

    private UUID customer(UUID conversationId) {
        return fixture.queryForObject("""
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                VALUES (?,?,1,'CUSTOMER','Synthetic private fixture message',repeat('a',64)) RETURNING id
                """, UUID.class, conversationId, UUID.randomUUID());
    }

    private Map<String, Object> snapshot(UUID id) {
        return fixture.queryForMap("""
                SELECT status,assigned_staff_id,last_message_seq,updated_at FROM public.conversations WHERE id=?
                """, id);
    }

    private int audits(UUID id) {
        return fixture.queryForObject("SELECT count(id) FROM public.handoff_events WHERE conversation_id=?", Integer.class, id);
    }

    private int messages(UUID id) {
        return fixture.queryForObject("SELECT count(id) FROM public.messages WHERE conversation_id=?", Integer.class, id);
    }

    private int queueSize() {
        return runtime.queryForObject("SELECT count(id) FROM public.conversations WHERE status='WAITING_AGENT'", Integer.class);
    }

    private static OffsetDateTime at(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }

    private static void denied(org.assertj.core.api.ThrowableAssert.ThrowingCallable sql) {
        assertThatThrownBy(sql).hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(failure -> ((SQLException) failure).getSQLState()).isEqualTo("42501");
    }

    private HttpResponse<String> get(String path, String... authorization) throws Exception {
        return send(port, "GET", path, null, authorization);
    }

    private static HttpResponse<String> send(int port, String method, String path, String body, String... authorization)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) request.header("Content-Type", "application/json");
        for (String value : authorization) request.header("Authorization", value);
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private JsonNode page(HttpResponse<String> response, int page, int size, boolean more) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.headers().firstValue("X-Request-ID")).isPresent();
        JsonNode body = json.readTree(response.body());
        assertThat(body.properties()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("conversations", "page", "pageSize", "hasMore");
        assertThat(body.path("page").asInt()).isEqualTo(page);
        assertThat(body.path("pageSize").asInt()).isEqualTo(size);
        assertThat(body.path("hasMore").asBoolean()).isEqualTo(more);
        return body.path("conversations");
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

    private record Account(UUID id, String email, String password) {
        @Override public String toString() { return "Account[id=" + id + "]"; }
    }

    private record Guest(UUID session, String token) {
        @Override public String toString() { return "Guest[session=" + session + "]"; }
    }
}
