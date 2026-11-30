package io.github.ltacode.aichatbot.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.user.UserDestinationResolver;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H",
    "chatbot.websocket.allowed-origins=http://localhost:5173"
})
@ActiveProfiles("test")
@Import(ReconnectBackfillIT.Probes.class)
class ReconnectBackfillIT {
    private static final String DB = "ai_chatbot_be38_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final long LARGE_COUNTER = 9_007_199_254_740_992L;
    private static final int WAIT_SECONDS = 6;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private static final Argon2PasswordEncoder PASSWORDS = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

    @LocalServerPort private int port;
    @Autowired private GuestTokenService tokens;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate app;
    @Autowired private SessionEvents events;
    @Autowired private UserDestinationResolver destinations;
    @Autowired private SimpleBrokerMessageHandler broker;
    @Autowired @Qualifier("clientInboundChannel") private ExecutorSubscribableChannel inbound;
    @Autowired @Qualifier("clientOutboundChannel") private ExecutorSubscribableChannel outbound;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void requireDisposableDatabase(DynamicPropertyRegistry properties) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE38_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use only the approved BE-38 disposable database and roles");
        }
        properties.add("spring.datasource.url", () -> URL);
        properties.add("spring.datasource.username", () -> APP);
    }

    @BeforeEach
    void verifyTarget() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE, System.getenv("BE38_FIXTURE_PASSWORD")));
        assertIdentity(app, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(app.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conrelid='public.intent_predictions'::regclass AND conname='ck_intent_predictions_intent'
                """, Boolean.class)).isTrue();
    }

    @Test
    void reconnectRecoversOfflinePagesWithoutAdvancingCursorFromLiveHints() throws Exception {
        var guest = guest();
        UUID conversation = conversation(guest.id(), null, "BOT_ACTIVE", LARGE_COUNTER);
        var recovery = new Recovery(conversation);
        var durable = new ArrayList<JsonNode>();
        JsonNode originalHint;
        try (var first = connected(guest.header())) {
            var old = subscribe(first, conversation, "first");
            var initial = send(guest, conversation, UUID.randomUUID(), "Before disconnect", 201);
            durable.add(initial);
            originalHint = notification(first, conversation, "first", initial);
            recovery.accept(page(guest, conversation, "0", 2), false, initial);
            first.close();
            events.awaitDisconnect(old.sessionId());
        }
        for (int index = 0; index < 5; index++) {
            UUID key = UUID.randomUUID();
            var ack = send(guest, conversation, key, "Offline " + index, 201);
            durable.add(ack);
            if (index == 0) {
                assertThat(send(guest, conversation, key, "Offline " + index, 200)).isEqualTo(ack);
            }
        }

        try (var reconnected = connected(guest.header())) {
            subscribe(reconnected, conversation, "reconnected");
            var firstPage = page(guest, conversation, recovery.cursor, 2);
            recovery.accept(firstPage, true, durable.get(1), durable.get(2));
            String cursorBeforeHints = recovery.cursor;

            var duringFirst = send(guest, conversation, UUID.randomUUID(), "While paging 1", 201);
            var lowHint = notification(reconnected, conversation, "reconnected", duringFirst);
            var duringSecond = send(guest, conversation, UUID.randomUUID(), "While paging 2", 201);
            var highHint = notification(reconnected, conversation, "reconnected", duringSecond);
            durable.add(duringFirst);
            durable.add(duringSecond);
            recovery.remember(duringFirst);
            recovery.hint(highHint);
            recovery.hint(lowHint);
            recovery.hint(highHint);
            recovery.hint(originalHint);
            assertThat(recovery.dirty).isTrue();
            assertThat(recovery.cursor).isEqualTo(cursorBeforeHints);

            recovery.accept(page(guest, conversation, recovery.cursor, 2), true, durable.get(3), durable.get(4));
            recovery.accept(page(guest, conversation, recovery.cursor, 2), true, durable.get(5), duringFirst);
            recovery.accept(page(guest, conversation, recovery.cursor, 2), false, duringSecond);
            recovery.dirty = false;
            recovery.accept(page(guest, conversation, recovery.cursor, 2), false);
            recovery.hint(lowHint);
            assertThat(recovery.dirty).isFalse();
        }
        assertThat(recovery.ordered()).containsExactlyElementsOf(durable);
        assertThat(durable.getFirst().path("sequenceNo").asText()).isEqualTo("9007199254740993");
        assertStored(conversation, durable);
        System.out.println("BE38 PASS | real reconnect, five offline rows, multi-page backfill and empty tail | in-flight real hints, duplicates and precision above JS MAX_SAFE_INTEGER");
    }

    @Test
    void repeatTailReadRecoversCommitBetweenEmptyHistoryAndBrokerRegistration() throws Exception {
        var guest = guest();
        UUID conversation = conversation(guest.id(), null, "BOT_ACTIVE", 0);
        var recovery = new Recovery(conversation);
        try (var original = connected(guest.header()); var control = connected(guest.header())) {
            var old = subscribe(original, conversation, "old");
            subscribe(control, conversation, "control");
            var baseline = send(guest, conversation, UUID.randomUUID(), "Before race", 201);
            notification(original, conversation, "old", baseline);
            notification(control, conversation, "control", baseline);
            recovery.accept(page(guest, conversation, "0", 2), false, baseline);
            original.close();
            events.awaitDisconnect(old.sessionId());

            try (var reconnected = connected(guest.header())) {
                var pause = new RegistrationPause(stream(conversation), "race");
                inbound.addInterceptor(0, pause);
                try {
                    reconnected.subscribe(stream(conversation), "race");
                    await(pause.entered);
                    var pending = resolve(pause.frame);
                    assertThat(brokerHasSubscription(pending, "race")).isFalse();
                    recovery.accept(page(guest, conversation, recovery.cursor, 2), false);

                    var missed = send(guest, conversation, UUID.randomUUID(), "Committed before subscription registration", 201);
                    notification(control, conversation, "control", missed);
                    assertThat(brokerHasSubscription(pending, "race")).isFalse();
                    noFrame(reconnected);
                    pause.release.countDown();
                    awaitSubscription("race");
                    assertThat(brokerHasSubscription(pending, "race")).isTrue();
                    noFrame(reconnected);
                    recovery.accept(page(guest, conversation, recovery.cursor, 2), false, missed);
                    assertThat(recovery.cursor).isEqualTo("2");

                    var live = send(guest, conversation, UUID.randomUUID(), "Committed after subscription registration", 201);
                    var hint = notification(reconnected, conversation, "race", live);
                    notification(control, conversation, "control", live);
                    recovery.hint(hint);
                    assertThat(recovery.cursor).isEqualTo("2");
                    recovery.accept(page(guest, conversation, recovery.cursor, 2), false, live);
                    recovery.accept(page(guest, conversation, recovery.cursor, 2), false);
                    assertStored(conversation, List.of(baseline, missed, live));
                    assertThat(recovery.ordered()).containsExactly(baseline, missed, live);
                } finally {
                    pause.release.countDown();
                    inbound.removeInterceptor(pause);
                }
            }
        }
        System.out.println("BE38 PASS | delayed SUBSCRIBE: actual broker registry absent then present | control saw gap commit, REST recovered it without a hint, reconnect received later real frame");
    }

    @Test
    void guestHistoryAndStaffSubscriptionAuthorizeIndependently() throws Exception {
        var owner = guest();
        var outsider = guest();
        var staff = staff();
        UUID conversation = conversation(owner.id(), staff.id(), "AGENT_ACTIVE", 0);
        var denied = http("GET", historyPath(conversation, "0", 2), outsider.header(), null);
        assertError(denied, 404, "NOT_FOUND");
        try (var foreign = connected(outsider.header()); var assigned = connected(staff.header());
             var own = connected(owner.header())) {
            foreign.subscribe(stream(conversation), "foreign");
            assertStompError(foreign, "FORBIDDEN");
            subscribe(assigned, conversation, "staff");
            subscribe(own, conversation, "guest");
            var stored = send(owner, conversation, UUID.randomUUID(), "Owner message", 201);
            notification(assigned, conversation, "staff", stored);
            notification(own, conversation, "guest", stored);
            assertError(http("GET", historyPath(conversation, "0", 2), staff.header(), null), 401, "UNAUTHENTICATED");
            new Recovery(conversation).accept(page(owner, conversation, "0", 2), false, stored);
            assertStored(conversation, List.of(stored));
        }
        System.out.println("BE38 PASS | foreign Guest denied by both REST and STOMP | assigned STAFF receives actual hint but Guest History rejects Bearer");
    }

    @Test
    void expiredGuestCannotReconnectReadOrReceiveAQueuedFrame() throws Exception {
        var owner = guest();
        var staff = staff();
        UUID conversation = conversation(owner.id(), staff.id(), "AGENT_ACTIVE", 0);
        try (var stale = connected(owner.header()); var control = connected(staff.header())) {
            var target = subscribe(stale, conversation, "stale");
            subscribe(control, conversation, "staff");
            var initial = send(owner, conversation, UUID.randomUUID(), "Before expiry", 201);
            notification(stale, conversation, "stale", initial);
            notification(control, conversation, "staff", initial);
            var pause = new DeliveryPause(target.sessionId());
            outbound.addInterceptor(0, pause);
            try {
                var queued = send(owner, conversation, UUID.randomUUID(), "Queued before expiry", 201);
                await(pause.entered);
                assertThat(fixture.update("UPDATE public.customer_sessions SET expires_at=? WHERE id=?",
                        Instant.now().minusSeconds(10).atOffset(ZoneOffset.UTC), owner.id())).isOne();
                assertError(http("GET", historyPath(conversation, initial.path("sequenceNo").asText(), 2), owner.header(), null),
                        401, "SESSION_EXPIRED");
                try (var rejected = open()) {
                    rejected.connect(owner.header());
                    assertStompError(rejected, "SESSION_EXPIRED");
                }
                pause.release.countDown();
                await(pause.handled);
                notification(control, conversation, "staff", queued);
                noFrame(stale);
                assertStored(conversation, List.of(initial, queued));
            } finally {
                pause.release.countDown();
                outbound.removeInterceptor(pause);
            }
        }
        System.out.println("BE38 PASS | expired Guest REST recovery and CONNECT denied | existing subscription received no queued frame, authorized control received");
    }

    private Guest guest() {
        var token = tokens.issue();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        fixture.update("INSERT INTO public.customer_sessions(id,public_token_hash,created_at,expires_at) VALUES (?,?,?,?)",
                id, token.tokenHash(), now.minusSeconds(3600).atOffset(ZoneOffset.UTC), now.plusSeconds(3600).atOffset(ZoneOffset.UTC));
        return new Guest(id, "Guest " + token.rawToken());
    }

    private Staff staff() throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.invalid";
        String password = UUID.randomUUID().toString();
        fixture.update("INSERT INTO public.staff_users(id,email,password_hash,role) VALUES (?,?,?,'STAFF')",
                id, email, PASSWORDS.encode(password));
        var response = http("POST", "/api/v1/auth/login", null,
                json.createObjectNode().put("email", email).put("password", password).toString());
        assertThat(response.statusCode()).isEqualTo(200);
        return new Staff(id, "Bearer " + json.readTree(response.body()).path("accessToken").asText());
    }

    private UUID conversation(UUID owner, UUID assignee, String status, long counter) {
        UUID id = UUID.randomUUID();
        fixture.update("INSERT INTO public.conversations(id,customer_session_id,assigned_staff_id,status,last_message_seq) VALUES (?,?,?,?,?)",
                id, owner, assignee, status, counter);
        return id;
    }

    private JsonNode send(Guest guest, UUID conversation, UUID key, String content, int status) throws Exception {
        var body = json.createObjectNode().put("clientMessageId", key.toString()).put("content", content);
        var result = http("POST", "/api/v1/conversations/" + conversation + "/messages", guest.header(), body.toString());
        assertThat(result.statusCode()).isEqualTo(status);
        return json.readTree(result.body());
    }

    private JsonNode page(Guest guest, UUID conversation, String cursor, int size) throws Exception {
        var result = http("GET", historyPath(conversation, cursor, size), guest.header(), null);
        assertThat(result.statusCode()).isEqualTo(200);
        return json.readTree(result.body());
    }

    private static String historyPath(UUID conversation, String cursor, int size) {
        return "/api/v1/conversations/" + conversation + "/messages?afterSeq=" + cursor + "&pageSize=" + size;
    }

    private HttpResponse<String> http(String method, String path, String authorization, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(9));
        if (authorization != null) request.header("Authorization", authorization);
        if (body != null) request.header("Content-Type", "application/json");
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asText()).isEqualTo(code);
    }

    private void assertStored(UUID conversation, List<JsonNode> expected) {
        var stored = app.query("""
                SELECT id::text, sequence_no::text, content FROM public.messages WHERE conversation_id=? ORDER BY sequence_no
                """, (row, index) -> List.of(row.getString(1), row.getString(2), row.getString(3)), conversation);
        assertThat(stored).containsExactlyElementsOf(expected.stream().map(row -> List.of(row.path("messageId").asText(),
                row.path("sequenceNo").asText(), row.path("content").asText())).toList());
    }

    private Socket open() {
        var socket = new Socket();
        socket.websocket = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4)).subprotocols("v12.stomp")
                .header("Origin", "http://localhost:5173")
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/chat"), socket).join();
        return socket;
    }

    private Socket connected(String authorization) throws InterruptedException {
        var socket = open();
        try {
            socket.connect(authorization);
            String frame = socket.frame();
            assertThat(frame.startsWith("CONNECTED\n") && frame.contains("version:1.2")).isTrue();
            return socket;
        } catch (InterruptedException | RuntimeException | AssertionError failure) {
            socket.close();
            throw failure;
        }
    }

    private Subscription subscribe(Socket socket, UUID conversation, String id) throws InterruptedException {
        socket.subscribe(stream(conversation), id);
        var subscription = awaitSubscription(id);
        assertThat(brokerHasSubscription(subscription, id)).isTrue();
        return subscription;
    }

    private Subscription awaitSubscription(String id) throws InterruptedException {
        var event = events.subscribed.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(event).as("subscription reached server").isNotNull();
        assertThat(SimpMessageHeaderAccessor.getSubscriptionId(event.getHeaders())).isEqualTo(id);
        return resolve(event);
    }

    private Subscription resolve(Message<?> frame) {
        var route = destinations.resolveDestination(frame);
        assertThat(route).isNotNull();
        assertThat(route.getTargetDestinations()).hasSize(1);
        return new Subscription(SimpMessageHeaderAccessor.getSessionId(frame.getHeaders()), route.getTargetDestinations().iterator().next());
    }

    private boolean brokerHasSubscription(Subscription subscription, String id) {
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setDestination(subscription.physicalDestination());
        var probe = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        var registered = broker.getSubscriptionRegistry().findSubscriptions(probe).get(subscription.sessionId());
        return registered != null && registered.contains(id);
    }

    private JsonNode notification(Socket socket, UUID conversation, String subscription, JsonNode message) throws Exception {
        String frame = socket.frame();
        assertThat(frame.startsWith("MESSAGE\n") && frame.contains("subscription:" + subscription + "\n")
                && frame.contains("destination:" + stream(conversation) + "\n")).isTrue();
        var payload = json.readTree(body(frame));
        var expected = json.createObjectNode().put("type", "MESSAGE_CREATED").put("conversationId", conversation.toString())
                .put("messageId", message.path("messageId").asText()).put("sequenceNo", message.path("sequenceNo").asText())
                .put("senderType", "CUSTOMER");
        assertThat(payload).isEqualTo(expected);
        return payload;
    }

    private void assertStompError(Socket socket, String code) throws Exception {
        String frame = socket.frame();
        assertThat(frame.startsWith("ERROR\n")).isTrue();
        assertThat(json.readTree(body(frame)).path("code").asText()).isEqualTo(code);
        assertThat(socket.closed.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(1002);
    }

    private static String body(String frame) {
        return frame.substring(frame.indexOf("\n\n") + 2, frame.lastIndexOf('\0'));
    }

    private static void noFrame(Socket socket) throws InterruptedException {
        assertThat(socket.frames.poll(220, TimeUnit.MILLISECONDS)).isNull();
    }

    private static String stream(UUID conversation) {
        return "/user/queue/conversations/" + conversation + "/messages";
    }

    private static void assertIdentity(JdbcTemplate connection, String role) {
        assertThat(connection.queryForObject("""
                SELECT current_database()||'/'||current_user||'/'||session_user||'/'||host(inet_server_addr())||':'||inet_server_port()
                """, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).as("BE-38 checkpoint reached").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Checkpoint interrupted", interrupted);
        }
    }

    private record Guest(UUID id, String header) { }
    private record Staff(UUID id, String header) { }
    private record Subscription(String sessionId, String physicalDestination) { }

    private static final class Recovery {
        private final UUID conversation;
        private final Map<String, JsonNode> messages = new LinkedHashMap<>();
        private String cursor = "0";
        private boolean dirty;

        Recovery(UUID conversation) { this.conversation = conversation; }

        void accept(JsonNode page, boolean more, JsonNode... expected) {
            assertThat(page.path("hasMore").isBoolean()).isTrue();
            assertThat(page.path("hasMore").asBoolean()).isEqualTo(more);
            assertThat(page.path("messages").isArray()).isTrue();
            var rows = new ArrayList<JsonNode>();
            page.path("messages").forEach(rows::add);
            assertThat(rows).containsExactly(expected);
            String next = cursor;
            for (JsonNode row : rows) {
                assertThat(sequence(row.path("sequenceNo"))).isGreaterThan(new BigInteger(next));
                remember(row);
                next = row.path("sequenceNo").asText();
            }
            assertThat(page.path("nextSeq").isTextual()).isTrue();
            assertThat(page.path("nextSeq").asText()).isEqualTo(next);
            cursor = next;
        }

        void remember(JsonNode message) {
            assertThat(message.path("conversationId").asText()).isEqualTo(conversation.toString());
            messages.put(message.path("messageId").asText(), message);
        }

        void hint(JsonNode event) {
            assertThat(event.path("conversationId").asText()).isEqualTo(conversation.toString());
            if (sequence(event.path("sequenceNo")).compareTo(new BigInteger(cursor)) > 0) dirty = true;
        }

        List<JsonNode> ordered() {
            return messages.values().stream().sorted(Comparator.comparing(row -> sequence(row.path("sequenceNo")))).toList();
        }

        private static BigInteger sequence(JsonNode value) {
            assertThat(value.isTextual()).isTrue();
            assertThat(value.asText()).matches("[1-9][0-9]*");
            return new BigInteger(value.asText());
        }
    }

    private static final class Socket implements WebSocket.Listener, AutoCloseable {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder partial = new StringBuilder();
        private WebSocket websocket;

        @Override public void onOpen(WebSocket socket) { socket.request(1); }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence fragment, boolean last) {
            partial.append(fragment);
            if (last) {
                if (!partial.toString().isBlank()) frames.add(partial.toString());
                partial.setLength(0);
            }
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int status, String reason) {
            closed.complete(status);
            return null;
        }

        @Override public void onError(WebSocket socket, Throwable failure) { closed.completeExceptionally(failure); }

        void connect(String authorization) {
            send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:10000,10000\nAuthorization:" + authorization + "\n\n");
        }

        void subscribe(String destination, String id) {
            send("SUBSCRIBE\nid:" + id + "\ndestination:" + destination + "\nack:auto\n\n");
        }

        private void send(String frame) { websocket.sendText(frame + '\0', true).orTimeout(WAIT_SECONDS, TimeUnit.SECONDS).join(); }

        String frame() throws InterruptedException {
            String result = frames.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertThat(result != null).as("STOMP frame received").isTrue();
            return result;
        }

        @Override public void close() { websocket.abort(); }
    }

    private static final class RegistrationPause implements ChannelInterceptor {
        private final String destination;
        private final String subscription;
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile Message<?> frame;

        RegistrationPause(String destination, String subscription) {
            this.destination = destination;
            this.subscription = subscription;
        }

        @Override
        public Message<?> preSend(Message<?> message, MessageChannel channel) {
            var headers = message.getHeaders();
            if (SimpMessageHeaderAccessor.getMessageType(headers) == SimpMessageType.SUBSCRIBE
                    && destination.equals(SimpMessageHeaderAccessor.getDestination(headers))
                    && subscription.equals(SimpMessageHeaderAccessor.getSubscriptionId(headers))) {
                frame = message;
                entered.countDown();
                await(release);
            }
            return message;
        }
    }

    private static final class DeliveryPause implements ExecutorChannelInterceptor {
        private final String session;
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch handled = new CountDownLatch(1);

        DeliveryPause(String session) { this.session = session; }

        private boolean applies(Message<?> message) {
            return SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.MESSAGE
                    && session.equals(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()));
        }

        @Override
        public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
            if (applies(message)) {
                entered.countDown();
                await(release);
            }
            return message;
        }

        @Override
        public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception failure) {
            if (applies(message) && failure == null) handled.countDown();
        }
    }

    private static final class SessionEvents {
        private final BlockingQueue<Message<?>> subscribed = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> disconnected = new LinkedBlockingQueue<>();

        @EventListener void subscribed(SessionSubscribeEvent event) { subscribed.add(event.getMessage()); }
        @EventListener void disconnected(SessionDisconnectEvent event) { disconnected.add(event.getSessionId()); }

        void awaitDisconnect(String session) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            String observed;
            do {
                long remaining = Math.max(0, deadline - System.nanoTime());
                observed = disconnected.poll(remaining, TimeUnit.NANOSECONDS);
            } while (observed != null && !session.equals(observed));
            assertThat(observed).isEqualTo(session);
        }
    }

    @TestConfiguration
    static class Probes {
        @Bean SessionEvents sessionEvents() { return new SessionEvents(); }
    }
}
