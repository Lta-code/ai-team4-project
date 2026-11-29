package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import io.github.ltacode.aichatbot.web.ApiResponses;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {AiChatbotApplication.class, StaffAuthIT.Fixtures.class},
        properties = {"chatbot.guest.ttl=PT2H", "chatbot.staff-auth.sessions-per-account=3"})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class StaffAuthIT {
    private static final String DB = "ai_chatbot_be27_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String STAFF = "/api/v1/staff/_test-be27/identity";
    private static final String ADMIN = "/api/v1/admin/_test-be27/identity";
    private static final Argon2PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate runtime;
    @Autowired private StaffCredentialPolicyTest.MutableClock clock;
    @MockitoSpyBean private JdbcClient jdbc;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void exactTarget(DynamicPropertyRegistry registry) {
        assertThat(URL.equals(System.getenv("DB_URL")) && (DB + "_app").equals(System.getenv("DB_USERNAME"))
                && (DB + "_fixture").equals(System.getenv("BE27_FIXTURE_USERNAME")))
                .as("Only the isolated BE-27 database and recognized roles").isTrue();
    }

    @BeforeEach
    void guard() {
        clock.now = clock.now.plus(Duration.ofHours(3));
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, DB + "_fixture", System.getenv("BE27_FIXTURE_PASSWORD")));
        String identity = """
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """;
        assertThat(runtime.queryForObject(identity, String.class)).isEqualTo(DB + "/" + DB + "_app/" + DB + "_app/127.0.0.1:5432");
        assertThat(fixture.queryForObject(identity, String.class))
                .isEqualTo(DB + "/" + DB + "_fixture/" + DB + "_fixture/127.0.0.1:5432");
        assertThat(runtime.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0
                FROM pg_constraint WHERE conname='ck_intent_predictions_intent'
                  AND conrelid='public.intent_predictions'::regclass
                """, Boolean.class)).isTrue();
    }

    @Test
    void staffAndAdminLoginReturnsOnlyDtoAndRolesAreEnforced(CapturedOutput output) throws Exception {
        Account staff = account("STAFF", true);
        Account admin = account("ADMIN", true);
        Session staffSession = login(staff, " " + staff.email().toUpperCase(Locale.ROOT) + " ");
        Session adminSession = login(admin, admin.email());

        error(get(STAFF), 401, "UNAUTHENTICATED", true);
        error(get(ADMIN), 401, "UNAUTHENTICATED", true);
        var staffResponse = get(STAFF, staffSession.bearer());
        response(staffResponse, 200);
        assertThat(tree(staffResponse).path("staffId").asText()).isEqualTo(staff.id().toString());
        error(get(ADMIN, staffSession.bearer()), 403, "FORBIDDEN", false);
        var adminResponse = get(ADMIN, adminSession.bearer());
        response(adminResponse, 200);
        assertThat(tree(adminResponse).path("role").asText()).isEqualTo("ADMIN");
        error(get(STAFF, adminSession.bearer()), 403, "FORBIDDEN", false);
        error(get(STAFF), 401, "UNAUTHENTICATED", true);
        for (String secret : List.of(staff.password(), admin.password(), staffSession.token(), adminSession.token())) {
            assertThat(output.getAll().contains(secret)).isFalse();
        }
        assertThat(output.getAll().contains("$argon2id$")).isFalse();
        System.out.println("BE27 RBAC PASS | actual Argon2id STAFF/ADMIN login | 401/403/allowed | request context isolated");
    }

    @Test
    void wrongUnknownInactiveAndUnsupportedHashShareOnePublicFailure() throws Exception {
        Account staff = account("STAFF", true);
        Account inactive = account("STAFF", false);
        Account malformed = insert("STAFF", true, "unsupported-format");
        Account unsafeCost = insert("STAFF", true, ENCODER.encode(randomPassword()).replace("m=19456", "m=999999999"));
        String password = randomPassword();
        var wrong = postLogin(staff.email(), password);
        var unknown = postLogin(UUID.randomUUID() + "@example.invalid", password);
        var suspended = postLogin(inactive.email(), inactive.password());
        var badHash = postLogin(malformed.email(), password);
        var unboundedHash = postLogin(unsafeCost.email(), password);
        for (var failure : List.of(wrong, unknown, suspended, badHash, unboundedHash)) {
            error(failure, 401, "AUTHENTICATION_FAILED", true);
            assertThat(tree(failure).path("message").asText()).isEqualTo(tree(wrong).path("message").asText());
            assertThat(tree(failure).path("details").isEmpty()).isTrue();
        }
        System.out.println("BE27 PASSWORD FAIL CLOSED PASS | same public result for invalid credential classes");
    }

    @Test
    void unicodePasswordIsNotTrimmedAndBoundedRequestRejectsMalformedInput() throws Exception {
        Account staff = account("STAFF", true);
        login(staff, staff.email());
        error(postLogin(staff.email(), staff.password().strip()), 401, "AUTHENTICATION_FAILED", true);
        error(postLogin(staff.email(), "🔑".repeat(257)), 400, "VALIDATION_ERROR", false);
        error(postLogin(staff.email(), ""), 400, "VALIDATION_ERROR", false);
        error(send("POST", LOGIN, "{\"email\":\"a@example.invalid\",\"email\":\"b@example.invalid\",\"password\":\"x\"}",
                Map.of()), 400, "VALIDATION_ERROR", false);
        error(send("POST", LOGIN, "{\"email\":\"a@example.invalid\",\"password\":\"x\",\"role\":\"ADMIN\"}", Map.of()),
                400, "VALIDATION_ERROR", false);
        error(send("POST", LOGIN, "{\"email\":\"a@example.invalid\",\"password\":\"x\"}{}", Map.of()),
                400, "VALIDATION_ERROR", false);
        error(send("POST", LOGIN, "x".repeat(8193), Map.of()), 413, "PAYLOAD_TOO_LARGE", false);
        error(send("POST", LOGIN, "{}", Map.of("Content-Type", "text/plain")), 415, "UNSUPPORTED_MEDIA_TYPE", false);
        var chunked = HttpRequest.newBuilder(uri(LOGIN)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(new byte[8200]))).build();
        error(exchange(chunked), 413, "PAYLOAD_TOO_LARGE", false);
    }

    @Test
    void logoutRevokesOnlyCurrentTokenAndExpiryIsInclusive() throws Exception {
        Account staff = account("STAFF", true);
        Session first = login(staff, staff.email());
        Session second = login(staff, staff.email());
        assertThat(first.token().equals(second.token())).isFalse();
        var logout = send("POST", LOGOUT, null, Map.of("Authorization", first.bearer()));
        response(logout, 200);
        assertThat(tree(logout)).isEqualTo(json.readTree("{\"loggedOut\":true}"));
        error(get(STAFF, first.bearer()), 401, "UNAUTHENTICATED", true);
        clock.now = second.expiry().minusNanos(1);
        response(get(STAFF, second.bearer()), 200);
        clock.now = second.expiry();
        error(get(STAFF, second.bearer()), 401, "UNAUTHENTICATED", true);
        System.out.println("BE27 SESSION PASS | independent tokens | current logout only | exact expiry is unauthorized");
    }

    @Test
    void inactiveAndDowngradedAccountsAreRecheckedForEveryRequest() throws Exception {
        Account account = account("ADMIN", true);
        Session one = login(account, account.email());
        Session two = login(account, account.email());
        response(get(ADMIN, one.bearer()), 200);
        assertThat(fixture.update("UPDATE public.staff_users SET role='STAFF' WHERE id=?", account.id())).isOne();
        error(get(ADMIN, one.bearer()), 403, "FORBIDDEN", false);
        response(get(STAFF, one.bearer()), 200);
        assertThat(fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", account.id())).isOne();
        error(get(STAFF, one.bearer()), 401, "UNAUTHENTICATED", true);
        assertThat(fixture.update("UPDATE public.staff_users SET is_active=true WHERE id=?", account.id())).isOne();
        error(get(STAFF, two.bearer()), 401, "UNAUTHENTICATED", true);
        System.out.println("BE27 CURRENT ACCOUNT PASS | immediate role downgrade | observed inactive invalidates all sessions");
    }

    @Test
    void assignmentGuardRejectsCrossStaffUnassignedAndIneligibleWhileGuestStillOwnsHistory() throws Exception {
        Account a = account("STAFF", true);
        Account b = account("STAFF", true);
        Account admin = account("ADMIN", true);
        Session staff = login(a, a.email());
        Session other = login(b, b.email());
        Session elevated = login(admin, admin.email());
        Guest mine = guest();
        Guest theirs = guest();
        Guest unassigned = guest();
        Guest closed = guest();
        assign(mine, a, "AGENT_ACTIVE");
        assign(theirs, b, "AGENT_ACTIVE");
        assign(closed, a, "CLOSED");

        response(get(chat("staff", mine.id()), staff.bearer()), 200);
        response(get(chat("staff", theirs.id()), other.bearer()), 200);
        error(get(chat("staff", mine.id()), other.bearer()), 404, "NOT_FOUND", false);
        error(send("GET", chat("staff", theirs.id()), null, Map.of("Authorization", staff.bearer(),
                "X-Staff-Id", b.id().toString(), "X-Role", "ADMIN")), 404, "NOT_FOUND", false);
        error(get(chat("staff", unassigned.id()), staff.bearer()), 404, "NOT_FOUND", false);
        error(get(chat("staff", closed.id()), staff.bearer()), 404, "NOT_FOUND", false);
        error(get(chat("staff", UUID.randomUUID()), staff.bearer()), 404, "NOT_FOUND", false);
        error(get(chat("admin", theirs.id()), elevated.bearer()), 404, "NOT_FOUND", false);
        error(get(chat("staff", mine.id()), "Guest " + mine.token()), 401, "UNAUTHENTICATED", true);

        var first = guestSend(mine, UUID.randomUUID(), "Synthetic durable history");
        assertThat(first.statusCode()).isEqualTo(201);
        var history = get(mine.path(), "gUeSt " + mine.token());
        response(history, 200);
        assertThat(tree(history).path("messages").size()).isOne();
        var wrongGuest = get(mine.path(), "Guest " + theirs.token());
        response(wrongGuest, 404);
        assertThat(tree(wrongGuest).path("code").asText()).isEqualTo("NOT_FOUND");
        var wrongScheme = get(mine.path(), staff.bearer());
        response(wrongScheme, 401);
        assertThat(wrongScheme.headers().firstValue("WWW-Authenticate")).contains("Guest");
        System.out.println("BE27 ASSIGNMENT AND GUEST PASS | same-scope only | safe 404 | Guest owned history unchanged");
    }

    @Test
    void rejectsSwappedAmbiguousMalformedCredentialsAndAlternatePaths() throws Exception {
        Account staff = account("STAFF", true);
        Session current = login(staff, staff.email());
        Guest guest = guest();
        for (String header : List.of("Guest " + guest.token(), "Bearer " + guest.token(),
                "Basic " + current.token(), "Bearer", "Bearer " + "x".repeat(160),
                current.bearer() + ", Guest " + guest.token())) {
            error(get(STAFF, header), 401, "UNAUTHENTICATED", true);
        }
        error(get(STAFF, current.bearer(), current.bearer()), 401, "UNAUTHENTICATED", true);
        error(get(STAFF, current.bearer(), "Guest " + guest.token()), 401, "UNAUTHENTICATED", true);
        error(get(STAFF + "?access_token=" + current.token()), 401, "UNAUTHENTICATED", true);
        error(send("GET", STAFF, null, Map.of("Cookie", "chatSession=" + current.token())), 401, "UNAUTHENTICATED", true);
        var staffAsGuest = get(guest.path(), "Guest " + current.token());
        response(staffAsGuest, 401);
        assertThat(staffAsGuest.headers().firstValue("WWW-Authenticate")).contains("Guest");
        error(get(STAFF + "/"), 401, "UNAUTHENTICATED", true);
        error(get("/api/v1/staff//_test-be27/identity"), 400, "VALIDATION_ERROR", false);
        var encoded = get(STAFF.replace("/staff/", "/s%74aff/"));
        assertThat(encoded.statusCode()).isIn(400, 401);
        error(encoded, encoded.statusCode(), encoded.statusCode() == 400 ? "VALIDATION_ERROR" : "UNAUTHENTICATED",
                encoded.statusCode() == 401);
        error(get(LOGIN), 401, "UNAUTHENTICATED", true);
        assertThat(send("DELETE", STAFF, null, Map.of()).statusCode()).isEqualTo(401);
        var preflight = send("OPTIONS", STAFF, null, Map.of("Origin", "https://unapproved.example.invalid",
                "Access-Control-Request-Method", "GET", "Access-Control-Request-Headers", "Authorization"));
        assertThat(preflight.statusCode()).isIn(401, 403);
        assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(preflight.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();
        response(get(STAFF, current.bearer().replace("Bearer", "bEaReR")), 200);
        System.out.println("BE27 CREDENTIAL ISOLATION PASS | mixed/duplicate/malformed/header domains | framework routing and preflight");
    }

    @Test
    void accountAndIpLimitsApplyToUnknownIdentifiersAndIgnoreForwardedHeaders() throws Exception {
        String missing = UUID.randomUUID() + "@example.invalid";
        String password = randomPassword();
        for (int index = 0; index < 5; index++) {
            error(postLogin(missing, password), 401, "AUTHENTICATION_FAILED", true);
        }
        var deniedAccount = postLogin(" " + missing.toUpperCase(Locale.ROOT) + " ", password);
        error(deniedAccount, 429, "RATE_LIMITED", false);
        assertThat(deniedAccount.headers().firstValue("Retry-After")).contains("300");

        clock.now = clock.now.plusSeconds(300);
        for (int index = 1; index <= 21; index++) {
            var response = send("POST", LOGIN,
                    json.writeValueAsString(Map.of("email", UUID.randomUUID() + "@example.invalid", "password", password)),
                    Map.of("X-Forwarded-For", "192.0.2." + index));
            if (index <= 20) {
                error(response, 401, "AUTHENTICATION_FAILED", true);
            } else {
                error(response, 429, "RATE_LIMITED", false);
                assertThat(response.headers().firstValue("Retry-After")).contains("300");
            }
        }
        clock.now = clock.now.plusSeconds(300);
        error(postLogin(missing, password), 401, "AUTHENTICATION_FAILED", true);
        System.out.println("BE27 THROTTLE PASS | 5 failed/account and 20/IP per 5m | forwarded header ignored | recovery at boundary");
    }

    @Test
    void runtimeWriteDenialsAndAuthenticationDatabaseFailureFailClosed() throws Exception {
        Account staff = account("STAFF", true);
        Session session = login(staff, staff.email());
        Guest guest = guest();
        deniedUpdate("UPDATE public.staff_users SET role='ADMIN' WHERE id=?", staff.id());
        deniedUpdate("UPDATE public.staff_users SET password_hash='disallowed' WHERE id=?", staff.id());
        deniedUpdate("UPDATE public.staff_users SET is_active=false WHERE id=?", staff.id());
        deniedUpdate("UPDATE public.conversations SET assigned_staff_id=? WHERE id=?", staff.id(), guest.id());
        deniedUpdate("UPDATE public.conversations SET status='CLOSED' WHERE id=?", guest.id());
        assertThat(fixture.queryForObject("SELECT role FROM public.staff_users WHERE id=?", String.class, staff.id())).isEqualTo("STAFF");
        assertThat(fixture.queryForObject("SELECT status FROM public.conversations WHERE id=?", String.class, guest.id()))
                .isEqualTo("BOT_ACTIVE");
        assertThat(fixture.queryForObject("SELECT assigned_staff_id FROM public.conversations WHERE id=?", UUID.class,
                guest.id())).isNull();
        assertThatThrownBy(() -> jdbc.sql("SELECT created_at FROM public.staff_users WHERE id=:id")
                .param("id", staff.id()).query(Instant.class).optional())
                .hasRootCauseInstanceOf(SQLException.class).rootCause()
                .extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("42501");

        doThrow(new DataAccessResourceFailureException("Synthetic database availability fault"))
                .when(jdbc).sql(contains("FROM public.staff_users WHERE id = :id"));
        error(get(STAFF, session.bearer()), 503, "SERVICE_UNAVAILABLE", false);
        System.out.println("BE27 ACL AND FAIL CLOSED PASS | denied SQLSTATE 42501 on runtime | controlled auth repository fault gave 503");
    }

    private void deniedUpdate(String sql, Object... args) {
        assertThatThrownBy(() -> runtime.update(sql, args)).hasRootCauseInstanceOf(SQLException.class)
                .rootCause().extracting(error -> ((SQLException) error).getSQLState()).isEqualTo("42501");
    }

    private Account account(String role, boolean active) {
        String password = randomPassword();
        String email = "User-" + UUID.randomUUID() + "@example.invalid";
        return new Account(insert(email, ENCODER.encode(password), role, active), email, password, role);
    }

    private Account insert(String role, boolean active, String hash) {
        String email = UUID.randomUUID() + "@example.invalid";
        return new Account(insert(email, hash, role, active), email, null, role);
    }

    private UUID insert(String email, String hash, String role, boolean active) {
        return fixture.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role,is_active) VALUES (?,?,?,?) RETURNING id
                """, UUID.class, email, hash, role, active);
    }

    private static String randomPassword() {
        return "  Việt 🔑-" + UUID.randomUUID() + "  ";
    }

    private void assign(Guest guest, Account account, String state) {
        assertThat(fixture.update("UPDATE public.conversations SET assigned_staff_id=?,status=? WHERE id=?",
                account.id(), state, guest.id())).isOne();
    }

    private Session login(Account account, String email) throws Exception {
        var response = postLogin(email, account.password());
        response(response, 200);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
        var payload = tree(response);
        assertThat(payload.size()).isEqualTo(6);
        assertThat(payload.path("staffId").asText()).isEqualTo(account.id().toString());
        assertThat(payload.path("email").asText()).isEqualTo(account.email());
        assertThat(payload.path("role").asText()).isEqualTo(account.role());
        assertThat(payload.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(payload.path("accessToken").asText().matches("st_[A-Za-z0-9_-]{43}")).isTrue();
        assertThat(response.body().contains(account.password())).isFalse();
        assertThat(response.body().contains("$argon2id$")).isFalse();
        return new Session(payload.path("accessToken").asText(), Instant.parse(payload.path("expiresAt").asText()));
    }

    private HttpResponse<String> postLogin(String email, String password) throws Exception {
        return send("POST", LOGIN, json.writeValueAsString(Map.of("email", email, "password", password)), Map.of());
    }

    private Guest guest() throws Exception {
        var response = send("POST", "/api/v1/guest-sessions", null, Map.of());
        response(response, 201);
        var payload = tree(response);
        return new Guest(UUID.fromString(payload.path("conversationId").asText()), payload.path("sessionToken").asText());
    }

    private HttpResponse<String> guestSend(Guest guest, UUID key, String text) throws Exception {
        return send("POST", guest.path(), json.writeValueAsString(Map.of("clientMessageId", key, "content", text)),
                Map.of("Authorization", "Guest " + guest.token()));
    }

    private HttpResponse<String> get(String path, String... auth) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).GET();
        for (String credential : auth) request.header("Authorization", credential);
        return exchange(request.build());
    }

    private HttpResponse<String> send(String method, String path, String body, Map<String, String> headers) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).method(method, body == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(request::header);
        if (body != null && !headers.containsKey("Content-Type")) request.header("Content-Type", "application/json");
        return exchange(request.build());
    }

    private static HttpResponse<String> exchange(HttpRequest request) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static String chat(String namespace, UUID id) {
        return "/api/v1/" + namespace + "/_test-be27/conversations/" + id;
    }

    private JsonNode tree(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body());
    }

    private static void response(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }

    private void error(HttpResponse<String> response, int status, String code, boolean challenge) throws Exception {
        response(response, status);
        assertThat(tree(response).path("code").asText()).isEqualTo(code);
        if (challenge) assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer realm=\"staff\"");
        else assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
    }

    private record Account(UUID id, String email, String password, String role) {
        @Override
        public String toString() { return "Account[id=" + id + ", role=" + role + "]"; }
    }

    private record Session(String token, Instant expiry) {
        String bearer() { return "Bearer " + token; }
        @Override
        public String toString() { return "Session[expiry=" + expiry + "]"; }
    }

    private record Guest(UUID id, String token) {
        String path() { return "/api/v1/conversations/" + id + "/messages"; }
        @Override
        public String toString() { return "Guest[id=" + id + "]"; }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        @Bean
        StaffCredentialPolicyTest.MutableClock fixtureClock() { return new StaffCredentialPolicyTest.MutableClock(); }

        @Bean
        ProtectedTestRoutes protectedTestRoutes(StaffConversationAccess access) { return new ProtectedTestRoutes(access); }
    }

    @RestController
    @TestComponent
    static class ProtectedTestRoutes {
        private final StaffConversationAccess access;

        ProtectedTestRoutes(StaffConversationAccess access) { this.access = access; }

        @GetMapping({STAFF, ADMIN})
        ResponseEntity<?> identity(@AuthenticationPrincipal StaffPrincipal principal) {
            return ApiResponses.response(HttpStatus.OK, UUID.randomUUID())
                    .body(Map.of("staffId", principal.staffId(), "role", principal.role()));
        }

        @GetMapping({"/api/v1/staff/_test-be27/conversations/{id}", "/api/v1/admin/_test-be27/conversations/{id}"})
        ResponseEntity<?> assigned(@PathVariable UUID id, @AuthenticationPrincipal StaffPrincipal principal) {
            UUID requestId = UUID.randomUUID();
            if (!access.canAccessAssignedActive(id, principal)) {
                return ApiResponses.error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy hội thoại", requestId);
            }
            return ApiResponses.response(HttpStatus.OK, requestId).body(Map.of("conversationId", id));
        }
    }
}
