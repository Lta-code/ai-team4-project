package io.github.ltacode.aichatbot.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H",
    "chatbot.websocket.allowed-origins=http://localhost:5173"
})
@ActiveProfiles("test")
@Import(ChatWebSocketIT.Probes.class)
@ExtendWith(OutputCaptureExtension.class)
class ChatWebSocketIT {
    private static final String DATABASE = "ai_chatbot_be36_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DATABASE;
    private static final String APP = DATABASE + "_app";
    private static final String FIXTURE = DATABASE + "_fixture";
    private static final String ORIGIN = "http://localhost:5173";
    private static final String QUEUE = "/user/queue/staff-events";
    private static final String PREFIX = "/user/queue/conversations/";
    private static final Argon2PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    @LocalServerPort private int port;
    @Autowired private GuestTokenService tokens;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate app;
    @Autowired private SimpMessagingTemplate broker;
    @Autowired private ProbeEvents events;
    @Autowired private StaffClock clock;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void requireDisposableTarget(DynamicPropertyRegistry properties) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE36_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the approved dedicated BE-36 database and identities");
        }
        properties.add("spring.datasource.url", () -> URL);
        properties.add("spring.datasource.username", () -> APP);
    }

    @BeforeEach
    void verifyTarget() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE, System.getenv("BE36_FIXTURE_PASSWORD")));
        assertIdentity(app, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(app.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conrelid='public.intent_predictions'::regclass AND conname='ck_intent_predictions_intent'
                """, Boolean.class)).isTrue();
        events.subscriptions.clear();
        events.disconnects.clear();
    }

    @Test
    void authenticatesGuestAndRoutesOnlyToTheTargetSocket() throws Exception {
        var guest = guest(false);
        UUID chat = conversation(guest.id(), null, "CLOSED");
        String path = PREFIX + chat + "/messages";
        try (var first = connected(guest.header()); var second = connected(guest.header())) {
            first.subscribe("first", path);
            var firstSub = events.nextSubscription();
            second.subscribe("second", path);
            var secondSub = events.nextSubscription();
            assertThat(firstSub.user()).isNotEqualTo(secondSub.user());
            broker.convertAndSendToUser(firstSub.user(), path.substring("/user".length()), "synthetic-be36");
            String message = first.frame();
            assertThat(message).startsWith("MESSAGE\n").contains("subscription:first", "synthetic-be36");
            assertThat(second.frames.poll(350, TimeUnit.MILLISECONDS)).isNull();
            first.send("UNSUBSCRIBE\nid:first\n\n");
            first.subscribe("state", PREFIX + chat + "/state");
            assertThat(events.nextSubscription().destination()).endsWith("/state");
            first.send("DISCONNECT\n\n");
            assertThat(events.disconnects.poll(4, TimeUnit.SECONDS)).isEqualTo(firstSub.session());
        }
        System.out.println("BE36 PASS | real Guest CONNECT, CLOSED owner ACL, isolated same-identity sockets, unsubscribe and disconnect");
    }

    @Test
    void checksGuestOtherOwnerMissingAndMalformedDestinations() throws Exception {
        var caller = guest(false);
        UUID other = conversation(guest(false).id(), null, "WAITING_AGENT");
        for (String path : new String[]{PREFIX + other + "/messages", PREFIX + UUID.randomUUID() + "/messages",
                PREFIX + "invalid/messages", PREFIX + "*/messages", "/queue/staff-events", QUEUE}) {
            try (var socket = connected(caller.header())) {
                socket.subscribe("s", path);
                socket.error("FORBIDDEN");
            }
        }
        assertThat(events.subscriptions).isEmpty();
        System.out.println("BE36 PASS | foreign Guest, missing chat, malformed UUID, wildcard and physical destination denied");
    }

    @Test
    void checksStaffAssignmentAndAdminQueueOnly() throws Exception {
        var assigned = staff("STAFF");
        var other = staff("STAFF");
        var admin = staff("ADMIN");
        UUID owner = guest(false).id();
        UUID chat = conversation(owner, assigned.id(), "AGENT_ACTIVE");
        UUID waiting = conversation(owner, null, "WAITING_AGENT");
        UUID closed = conversation(owner, assigned.id(), "CLOSED");
        String stream = PREFIX + chat + "/state";
        try (var allowed = connected(assigned.header())) {
            allowed.subscribe("chat", stream);
            assertThat(events.nextSubscription().destination()).isEqualTo(stream);
        }
        try (var denied = connected(other.header())) {
            denied.subscribe("queue", QUEUE);
            assertThat(events.nextSubscription().destination()).isEqualTo(QUEUE);
            denied.subscribe("chat", stream);
            denied.error("FORBIDDEN");
        }
        for (UUID outside : new UUID[]{waiting, closed}) {
            try (var denied = connected(assigned.header())) {
                denied.subscribe("s", PREFIX + outside + "/messages");
                denied.error("FORBIDDEN");
            }
        }
        try (var socket = connected(admin.header())) {
            socket.subscribe("queue", QUEUE);
            assertThat(events.nextSubscription().destination()).isEqualTo(QUEUE);
            socket.subscribe("chat", stream);
            socket.error("FORBIDDEN");
        }
        System.out.println("BE36 PASS | real login for STAFF and ADMIN, current assignment/state and queue-only ADMIN");
    }

    @Test
    void rejectsInvalidAmbiguousExpiredAndInactiveConnect(CapturedOutput output) throws Exception {
        var guest = guest(false);
        var inactive = staff("STAFF");
        fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", inactive.id());
        String sentinel = "Guest " + "A".repeat(42) + "E";
        rejectedConnect("", "UNAUTHENTICATED");
        rejectedConnect("Authorization:" + sentinel + "\n", "UNAUTHENTICATED");
        rejectedConnect("Authorization:" + guest.header() + "\nauthorization:" + sentinel + "\n", "UNAUTHENTICATED");
        rejectedConnect(("Authorization:" + guest.header() + "\n").repeat(2), "UNAUTHENTICATED");
        rejectedConnect("Authorization:" + guest(true).header() + "\n", "SESSION_EXPIRED");
        rejectedConnect("Authorization:" + inactive.header() + "\n", "UNAUTHENTICATED");
        try (var malformed = open(ORIGIN, "/ws/chat")) {
            malformed.send("INVALID-" + sentinel + "\n\n");
            malformed.error("VALIDATION_ERROR");
        }
        assertThat(output.getAll().contains(sentinel) || output.getAll().contains(guest.header())).isFalse();
        System.out.println("BE36 PASS | CONNECT denial matrix and credential sentinel absent from captured logs");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SEND", "MESSAGE"})
    void rejectsClientPublicationAndSpoofedSender(String command) throws Exception {
        var guest = guest(false);
        UUID chat = conversation(guest.id(), null, "BOT_ACTIVE");
        try (var socket = connected(guest.header())) {
            socket.send(command + "\ndestination:/queue/conversations/" + chat
                    + "/messages\ncontent-type:application/json\n\n{\"senderType\":\"STAFF\"}");
            socket.error("FORBIDDEN");
        }
    }

    @Test
    void rejectsIdentityHeadersSubscribeBeforeConnectAndSubscriptionOverflow() throws Exception {
        var guest = guest(false);
        String path = PREFIX + conversation(guest.id(), null, "BOT_ACTIVE") + "/messages";
        try (var socket = open(ORIGIN, "/ws/chat")) {
            socket.subscribe("early", path);
            socket.error("UNAUTHENTICATED");
        }
        try (var socket = connected(guest.header())) {
            socket.send("SUBSCRIBE\nid:s\ndestination:" + path + "\nstaffId:" + UUID.randomUUID() + "\nrole:ADMIN\n\n");
            socket.error("FORBIDDEN");
        }
        try (var socket = connected(guest.header())) {
            for (int index = 0; index < 8; index++) {
                socket.subscribe("s" + index, path);
                events.nextSubscription();
            }
            socket.subscribe("extra", path);
            socket.error("RATE_LIMITED");
        }
        System.out.println("BE36 PASS | pre-CONNECT and forged identity rejected | eight subscription limit enforced");
    }

    @Test
    void rechecksGuestExpiryAndStaffLogoutExpiryRoleAndAssignment() throws Exception {
        var guest = guest(false);
        UUID chat = conversation(guest.id(), null, "BOT_ACTIVE");
        try (var socket = connected(guest.header())) {
            socket.subscribe("before", PREFIX + chat + "/messages");
            events.nextSubscription();
            fixture.update("UPDATE public.customer_sessions SET expires_at=? WHERE id=?", time(Instant.now().minusSeconds(10)), guest.id());
            socket.subscribe("after", PREFIX + chat + "/state");
            socket.error("SESSION_EXPIRED");
        }
        var revoked = staff("STAFF");
        try (var socket = connected(revoked.header())) {
            assertThat(http("POST", "/api/v1/auth/logout", revoked.header(), null).statusCode()).isEqualTo(200);
            socket.subscribe("s", QUEUE);
            socket.error("UNAUTHENTICATED");
        }
        rejectedConnect("Authorization:" + revoked.header() + "\n", "UNAUTHENTICATED");

        var expires = staff("STAFF");
        try (var socket = connected(expires.header())) {
            Instant original = clock.now;
            try {
                clock.now = expires.expiresAt();
                socket.subscribe("s", QUEUE);
                socket.error("UNAUTHENTICATED");
                rejectedConnect("Authorization:" + expires.header() + "\n", "UNAUTHENTICATED");
            } finally {
                clock.now = original;
            }
        }

        for (boolean demote : new boolean[]{true, false}) {
            var changed = staff("ADMIN");
            try (var socket = connected(changed.header())) {
                fixture.update("UPDATE public.staff_users SET role=?,is_active=? WHERE id=?",
                        demote ? "STAFF" : "ADMIN", demote, changed.id());
                socket.subscribe("s", QUEUE);
                socket.error("UNAUTHENTICATED");
            }
        }

        var assigned = staff("STAFF");
        var successor = staff("STAFF");
        UUID assignedChat = conversation(guest.id(), assigned.id(), "AGENT_ACTIVE");
        try (var socket = connected(assigned.header())) {
            socket.subscribe("before", PREFIX + assignedChat + "/messages");
            events.nextSubscription();
            fixture.update("UPDATE public.conversations SET assigned_staff_id=? WHERE id=?", successor.id(), assignedChat);
            socket.subscribe("after", PREFIX + assignedChat + "/state");
            socket.error("FORBIDDEN");
        }
        System.out.println("BE36 PASS | rechecked Guest expiry, Staff logout/expiry/demotion/inactivity and changed assignment");
    }

    @Test
    void checksOriginBeforeUpgradeAndPreservesRestEntryPoints() throws Exception {
        for (String origin : new String[]{null, "null", "http://localhost:5174"}) {
            rejectUpgrade(origin, "/ws/chat", 403);
        }
        rejectUpgrade(ORIGIN, "/ws/chat?source=test", 400);
        rejectProtocol("v11.stomp");
        rejectProtocol(null);
        try (var socket = connected(guest(false).header())) {
            assertThat(socket.websocket.getSubprotocol()).isEqualTo("v12.stomp");
        }
        assertThat(http("GET", "/health", null, null).statusCode()).isEqualTo(200);
        assertThat(http("GET", "/api/v1/admin/products", null, null).statusCode()).isEqualTo(401);
        assertThat(http("GET", "/api/v1/conversations/" + UUID.randomUUID() + "/messages", null, null).statusCode())
                .isEqualTo(401);
        System.out.println("BE36 PASS | exact allowed Origin and invalid handshake rejection | existing REST health/auth");
    }

    private void rejectUpgrade(String origin, String path, int status) {
        var failure = catchThrowableOfType(() -> open(origin, path), CompletionException.class);
        assertThat(failure.getCause()).isInstanceOfSatisfying(WebSocketHandshakeException.class,
                error -> assertThat(error.getResponse().statusCode()).isEqualTo(status));
    }

    private void rejectProtocol(String protocol) {
        var failure = catchThrowableOfType(() -> open(ORIGIN, "/ws/chat", protocol), CompletionException.class);
        assertThat(failure.getCause()).isInstanceOfSatisfying(WebSocketHandshakeException.class,
                error -> assertThat(error.getResponse().statusCode()).isEqualTo(400));
    }

    private void rejectedConnect(String headers, String code) throws Exception {
        try (var socket = open(ORIGIN, "/ws/chat")) {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\n" + headers + "\n");
            socket.error(code);
        }
    }

    private Socket connected(String header) throws Exception {
        var socket = open(ORIGIN, "/ws/chat");
        try {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:10000,10000\nAuthorization:" + header + "\n\n");
            String response = socket.frame();
            assertThat(response.startsWith("CONNECTED\n") && response.contains("version:1.2")
                    && response.contains("heart-beat:10000,10000")).isTrue();
            return socket;
        } catch (Exception | AssertionError failure) {
            socket.close();
            throw failure;
        }
    }

    private Socket open(String origin, String path) {
        return open(origin, path, "v12.stomp");
    }

    private Socket open(String origin, String path, String protocol) {
        var socket = new Socket();
        var builder = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4));
        if (protocol != null) {
            builder.subprotocols(protocol);
        }
        if (origin != null) {
            builder.header("Origin", origin);
        }
        socket.websocket = builder.buildAsync(URI.create("ws://127.0.0.1:" + port + path), socket).join();
        return socket;
    }

    private Guest guest(boolean expired) {
        var token = tokens.issue();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        fixture.update("INSERT INTO public.customer_sessions(id,public_token_hash,created_at,expires_at) VALUES (?,?,?,?)",
                id, token.tokenHash(), time(now.minusSeconds(3600)), time(now.plusSeconds(expired ? -20 : 3600)));
        return new Guest(id, "gUeSt " + token.rawToken());
    }

    private Staff staff(String role) throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.invalid";
        String password = UUID.randomUUID().toString();
        fixture.update("INSERT INTO public.staff_users(id,email,password_hash,role) VALUES (?,?,?,?)",
                id, email, ENCODER.encode(password), role);
        var login = http("POST", "/api/v1/auth/login", null,
                json.createObjectNode().put("email", email).put("password", password).toString());
        assertThat(login.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(login.body());
        return new Staff(id, "bEaReR " + body.path("accessToken").asText(), Instant.parse(body.path("expiresAt").asText()));
    }

    private UUID conversation(UUID session, UUID assigned, String status) {
        UUID id = UUID.randomUUID();
        fixture.update("INSERT INTO public.conversations(id,customer_session_id,assigned_staff_id,status) VALUES (?,?,?,?)",
                id, session, assigned, status);
        return id;
    }

    private HttpResponse<String> http(String method, String path, String auth, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(4));
        if (auth != null) request.header("Authorization", auth);
        if (body != null) request.header("Content-Type", "application/json");
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static OffsetDateTime time(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }

    private static void assertIdentity(JdbcTemplate connection, String role) {
        assertThat(connection.queryForObject("""
                SELECT current_database()||'/'||current_user||'/'||session_user||'/'||host(inet_server_addr())||':'||inet_server_port()
                """, String.class)).isEqualTo(DATABASE + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private record Guest(UUID id, String header) { }
    private record Staff(UUID id, String header, Instant expiresAt) { }
    private record Subscription(String user, String session, String destination) { }

    @TestConfiguration
    static class Probes {
        @Bean ProbeEvents probeEvents() { return new ProbeEvents(); }
        @Bean StaffClock staffClock() { return new StaffClock(); }
    }

    static final class StaffClock extends Clock {
        private volatile Instant now = Instant.now();
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    static final class ProbeEvents {
        private final BlockingQueue<Subscription> subscriptions = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> disconnects = new LinkedBlockingQueue<>();

        @EventListener
        void subscribed(SessionSubscribeEvent event) {
            var headers = StompHeaderAccessor.wrap(event.getMessage());
            subscriptions.add(new Subscription(event.getUser().getName(), headers.getSessionId(), headers.getDestination()));
        }

        @EventListener
        void disconnected(SessionDisconnectEvent event) {
            disconnects.add(event.getSessionId());
        }

        Subscription nextSubscription() throws InterruptedException {
            var subscription = subscriptions.poll(4, TimeUnit.SECONDS);
            assertThat(subscription).as("authorized subscription reached the broker").isNotNull();
            return subscription;
        }
    }

    private static final class Socket implements WebSocket.Listener, AutoCloseable {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder partial = new StringBuilder();
        private WebSocket websocket;

        @Override public void onOpen(WebSocket socket) { socket.request(1); }

        @Override
        public java.util.concurrent.CompletionStage<?> onText(WebSocket socket, CharSequence fragment, boolean last) {
            partial.append(fragment);
            if (last) {
                if (!partial.toString().isBlank()) frames.add(partial.toString());
                partial.setLength(0);
            }
            socket.request(1);
            return null;
        }

        @Override
        public java.util.concurrent.CompletionStage<?> onClose(WebSocket socket, int status, String reason) {
            closed.complete(status);
            return null;
        }

        @Override public void onError(WebSocket socket, Throwable error) { closed.completeExceptionally(error); }

        void send(String frame) { websocket.sendText(frame + '\0', true).orTimeout(4, TimeUnit.SECONDS).join(); }

        void subscribe(String id, String path) { send("SUBSCRIBE\nid:" + id + "\ndestination:" + path + "\nack:auto\n\n"); }

        String frame() throws InterruptedException {
            String frame = frames.poll(4, TimeUnit.SECONDS);
            assertThat(frame != null).as("STOMP response received").isTrue();
            return frame;
        }

        void error(String code) throws Exception {
            String error = frame();
            assertThat(error.startsWith("ERROR\n")).isTrue();
            assertThat(error.contains("\"code\":\"" + code + "\"")).as("safe ERROR code %s", code).isTrue();
            assertThat(error.contains("Authorization:") || error.contains("senderType") || error.contains("INVALID-")).isFalse();
            assertThat(closed.get(4, TimeUnit.SECONDS)).isEqualTo(1002);
        }

        @Override public void close() { websocket.abort(); }
    }
}
