package io.github.ltacode.aichatbot.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.realtime.ChatWebSocketIT.Socket;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.simp.user.UserDestinationResolver;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.StompSubProtocolHandler;
import org.springframework.web.socket.messaging.SubProtocolWebSocketHandler;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H",
    "chatbot.websocket.allowed-origins=http://localhost:5173"
})
@ActiveProfiles("test")
@Import(RealtimeSecurityLoadIT.Probes.class)
@ExtendWith(OutputCaptureExtension.class)
class RealtimeSecurityLoadIT {
    private static final RealtimeTestTarget TARGET = RealtimeTestTarget.forSuite("BE39");
    private static final int MESSAGE_LIMIT = 64 * 1024;
    private static final String SENTINEL = "BE39-SYNTHETIC-FRAME-BODY";
    private static final int WRITERS = 5;
    private static final int POSTS_PER_WRITER = 10;
    private static final Path CSV = Path.of("target", "be39-final", "load-samples.csv");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private static final Argon2PasswordEncoder PASSWORDS = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

    @LocalServerPort private int port;
    @Autowired private JdbcTemplate app;
    @Autowired private ObjectMapper json;
    @Autowired private GuestTokenService tokens;
    @Autowired private SimpleBrokerMessageHandler broker;
    @Autowired private SimpUserRegistry users;
    @Autowired private UserDestinationResolver destinations;
    @Autowired private SubProtocolWebSocketHandler transport;
    @Autowired private SessionEvents events;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void requireDisposableTarget(DynamicPropertyRegistry properties) {
        TARGET.register(properties);
    }

    @BeforeEach
    void verifyIdentitiesAndV1() {
        fixture = TARGET.verifiedFixture(app);
        assertThat(app.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conrelid='public.intent_predictions'::regclass AND conname='ck_intent_predictions_intent'
                """, Boolean.class)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {65_535, 65_536, 65_537})
    void fragmentedStompMessageChecksByteBoundary(int bytes, CapturedOutput output) throws Exception {
        var protocol = (StompSubProtocolHandler) transport.getProtocolHandlerMap().get("v12.stomp");
        assertThat(protocol.getMessageSizeLimit()).isEqualTo(MESSAGE_LIMIT);
        assertThat(transport.getTimeToFirstMessage()).isEqualTo(10_000);
        assertThat(transport.getSendTimeLimit()).isEqualTo(10_000);
        assertThat(transport.getSendBufferSizeLimit()).isEqualTo(1024 * 1024);
        String authorization = guest().header();
        String header = "SEND\ndestination:/queue/staff-events\ncontent-type:text/plain\n\n";
        String frame = header + SENTINEL + "x".repeat(bytes - header.length() - SENTINEL.length() - 1) + '\0';
        assertThat(frame.getBytes(StandardCharsets.UTF_8)).hasSize(bytes);
        String code = bytes > MESSAGE_LIMIT ? "VALIDATION_ERROR" : "FORBIDDEN";
        try (var socket = connected(authorization)) {
            for (int offset = 0; offset < frame.length(); offset += 8192) {
                socket.sendChunk(frame.substring(offset, Math.min(offset + 8192, frame.length())));
            }
            assertSanitized(socket.error(code), code, authorization, output);
        }
        awaitUsersEmpty();
        System.out.printf("BE39 BOUNDARY PASS | STOMP bytes=%d | code=%s | close=1002 | cleanup PASS%n", bytes, code);
    }

    @Test
    void rejectsUnsupportedAckAndCleansUpSocket(CapturedOutput output) throws Exception {
        String authorization = guest().header();
        try (var socket = connected(authorization)) {
            socket.send("ACK\nid:be39-unsupported\n\n");
            assertSanitized(socket.error("FORBIDDEN"), "FORBIDDEN", authorization, output);
        }
        awaitUsersEmpty();
        System.out.println("BE39 ACK PASS | unsupported ACK denied | sanitized ERROR | close=1002 | cleanup PASS");
    }

    @Test
    @Timeout(120)
    void verifiesThreeMeasuredDemoRuns() throws Exception {
        Files.createDirectories(CSV.getParent());
        Files.writeString(CSV, "run,operation,actor,conversation_id,message_id,elapsed_ns\n");
        var warmup = new ArrayList<Subscriber>();
        var owner = guest();
        UUID chat = conversation(owner.id(), null);
        try {
            warmup.add(subscribe(owner.header(), chat, "warmup-guest-1"));
            warmup.add(subscribe(owner.header(), chat, "warmup-guest-2"));
        } finally {
            closeAndVerify(warmup);
        }
        System.out.println("BE39 WARMUP PASS | connected=2/2 | cleanup=2/2 | measured POSTs=0");
        for (int round = 1; round <= 3; round++) runDemo(round);
    }

    private void runDemo(int round) throws Exception {
        var subscribers = new ArrayList<Subscriber>();
        var chats = new ArrayList<Chat>();
        try {
            for (int index = 0; index < WRITERS; index++) {
                var guest = guest();
                var staff = staff();
                UUID id = conversation(guest.id(), staff.id());
                chats.add(new Chat(id, guest.header()));
                subscribers.add(subscribe(guest.header(), id, "guest-" + index));
                subscribers.add(subscribe(staff.header(), id, "staff-" + index));
            }

            List<Ack> attempts = submitConcurrently(chats);
            List<Ack> committed = attempts.stream().filter(Ack::committed).toList();
            List<Delivery> observed = collectNotifications(subscribers);
            var byId = committed.stream().collect(Collectors.toMap(Ack::messageId, Function.identity()));
            var seen = new HashSet<Pair>();
            int crossConversation = 0;
            int duplicates = 0;
            int unexpected = 0;
            var valid = new ArrayList<Delivery>();
            for (var delivery : observed) {
                Ack ack = byId.get(delivery.messageId());
                if (!delivery.conversation().equals(delivery.subscriber().conversation)
                        || (ack != null && !ack.conversation().equals(delivery.subscriber().conversation))) {
                    crossConversation++;
                } else if (ack == null || !Long.toString(ack.sequence()).equals(delivery.sequence())) {
                    unexpected++;
                } else if (!seen.add(new Pair(delivery.subscriber().session(), delivery.messageId()))) {
                    duplicates++;
                } else {
                    valid.add(delivery);
                }
            }
            long firstPost = attempts.stream().mapToLong(Ack::sentAt).min().orElseThrow();
            double ackWindow = millis(attempts.stream().mapToLong(Ack::receivedAt).max().orElseThrow() - firstPost);
            double deliveryWindow = valid.stream().mapToLong(Delivery::receivedAt).max().stream()
                    .mapToDouble(last -> millis(last - firstPost)).findFirst().orElse(Double.NaN);
            double ackRate = committed.size() * 1000.0 / ackWindow;
            long[] ackDurations = committed.stream().mapToLong(a -> a.receivedAt() - a.sentAt()).sorted().toArray();
            long[] eventDurations = valid.stream().mapToLong(e -> e.receivedAt() - byId.get(e.messageId()).sentAt()).sorted().toArray();
            System.out.printf(Locale.ROOT,
                    "BE39 LOAD | run=%d | connected=%d/10 | conversations=%d | writers=%d | posts=%d/50 | failedPosts=%d | pairs=%d/100 | missing=%d | duplicates=%d | cross=%d | unexpected=%d | ackWindowMs=%.3f | notifyWindowMs=%.3f | postsPerSecond=%.3f | ackMedianMs=%.3f | ackP95Ms=%.3f | notifyMedianMs=%.3f | notifyP95Ms=%.3f%n",
                    round, subscribers.size(), chats.size(), WRITERS, committed.size(), attempts.size() - committed.size(),
                    valid.size(), 100 - valid.size(), duplicates, crossConversation, unexpected, ackWindow, deliveryWindow, ackRate,
                    median(ackDurations), p95(ackDurations), median(eventDurations), p95(eventDurations));
            writeSamples(round, committed, valid, byId);
            assertThat(attempts).hasSize(50).allMatch(Ack::committed);
            assertThat(subscribers).hasSize(10);
            assertThat(valid).hasSize(100);
            assertThat(duplicates).isZero();
            assertThat(crossConversation).isZero();
            assertThat(unexpected).isZero();
            assertThat(eventDurations[0]).isNotNegative();
            int recovered = verifyRestHistory(chats, committed);
            assertThat(recovered).isEqualTo(50);
            System.out.printf("BE39 RECOVERY PASS | run=%d | REST recovered=50/50 | sequences ordered and no extra rows%n", round);
        } finally {
            closeAndVerify(subscribers);
            System.out.printf("BE39 CLEANUP PASS | run=%d | sockets=%d | broker and user registries clear%n", round, subscribers.size());
        }
    }

    private List<Ack> submitConcurrently(List<Chat> chats) throws Exception {
        var ready = new CountDownLatch(WRITERS);
        var start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(WRITERS);
        try {
            var jobs = new ArrayList<Future<List<Ack>>>();
            for (Chat chat : chats) {
                jobs.add(workers.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    var replies = new ArrayList<Ack>();
                    for (int sequence = 1; sequence <= POSTS_PER_WRITER; sequence++) replies.add(post(chat, sequence));
                    return replies;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var results = new ArrayList<Ack>();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            for (var job : jobs) results.addAll(job.get(Math.max(0, end - System.nanoTime()), TimeUnit.NANOSECONDS));
            return results;
        } finally {
            start.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Ack post(Chat chat, int sequence) {
        String payload = json.createObjectNode().put("clientMessageId", UUID.randomUUID().toString())
                .put("content", "Synthetic demo " + sequence).toString();
        var request = request("/api/v1/conversations/" + chat.id() + "/messages", chat.authorization())
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        long sent = System.nanoTime();
        try {
            var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            long received = System.nanoTime();
            if (response.statusCode() != 201) return new Ack(chat.id(), null, sequence, sent, received, response.statusCode());
            var body = json.readTree(response.body());
            assertThat(body.path("conversationId").asText()).isEqualTo(chat.id().toString());
            assertThat(body.path("sequenceNo").isTextual()).isTrue();
            assertThat(body.path("sequenceNo").asText()).isEqualTo(Integer.toString(sequence));
            return new Ack(chat.id(), UUID.fromString(body.path("messageId").asText()), sequence, sent, received, 201);
        } catch (java.io.IOException failure) {
            System.out.println("BE39 POST ERROR | " + failure.getClass().getSimpleName());
            return new Ack(chat.id(), null, sequence, sent, System.nanoTime(), 0);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("BE-39 sender interrupted", failure);
        }
    }

    private List<Delivery> collectNotifications(List<Subscriber> subscribers) throws Exception {
        var deliveries = new ArrayList<Delivery>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (var subscriber : subscribers) {
            for (int index = 0; index < POSTS_PER_WRITER; index++) {
                var frame = subscriber.socket.receive(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (frame == null) break;
                deliveries.add(delivery(subscriber, frame));
            }
        }
        for (var subscriber : subscribers) {
            var extra = subscriber.socket.receive(150, TimeUnit.MILLISECONDS);
            if (extra != null) deliveries.add(delivery(subscriber, extra));
            while ((extra = subscriber.socket.receive(0, TimeUnit.MILLISECONDS)) != null) deliveries.add(delivery(subscriber, extra));
        }
        return deliveries;
    }

    private Delivery delivery(Subscriber subscriber, ChatWebSocketIT.ReceivedFrame frame) throws Exception {
        assertThat(frame.text().startsWith("MESSAGE\n")).isTrue();
        var body = json.readTree(body(frame.text()));
        assertThat(body.size()).isEqualTo(5);
        assertThat(body.path("type").asText()).isEqualTo("MESSAGE_CREATED");
        assertThat(body.path("senderType").asText()).isEqualTo("CUSTOMER");
        assertThat(body.path("sequenceNo").isTextual()).isTrue();
        UUID conversation = UUID.fromString(body.path("conversationId").asText());
        assertThat(frame.text().contains("destination:" + stream(conversation) + "\n")
                && frame.text().contains("subscription:" + subscriber.id + "\n")).isTrue();
        return new Delivery(subscriber, conversation, UUID.fromString(body.path("messageId").asText()),
                body.path("sequenceNo").asText(), frame.receivedAt());
    }

    private int verifyRestHistory(List<Chat> chats, List<Ack> committed) throws Exception {
        int recovered = 0;
        for (var chat : chats) {
            String path = "/api/v1/conversations/" + chat.id() + "/messages?afterSeq=0&pageSize=20";
            var result = HTTP.send(request(path, chat.authorization()).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(result.statusCode()).isEqualTo(200);
            var body = json.readTree(result.body());
            var history = new ArrayList<UUID>();
            for (var row : body.path("messages")) {
                assertThat(row.path("sequenceNo").asText()).isEqualTo(Integer.toString(history.size() + 1));
                history.add(UUID.fromString(row.path("messageId").asText()));
            }
            assertThat(history).containsExactlyElementsOf(committed.stream().filter(ack -> chat.id().equals(ack.conversation()))
                    .map(Ack::messageId).toList());
            assertThat(history).hasSize(POSTS_PER_WRITER);
            assertThat(body.path("nextSeq").asText()).isEqualTo("10");
            assertThat(body.path("hasMore").asBoolean()).isFalse();
            recovered += history.size();
        }
        return recovered;
    }

    private void writeSamples(int round, List<Ack> committed, List<Delivery> delivered, Map<UUID, Ack> byId) throws Exception {
        var rows = new ArrayList<String>();
        for (Ack ack : committed) {
            rows.add(round + ",ack,guest," + ack.conversation() + "," + ack.messageId() + "," + (ack.receivedAt() - ack.sentAt()));
        }
        for (var delivery : delivered) {
            rows.add(round + ",notification," + delivery.subscriber().id + "," + delivery.conversation() + ","
                    + delivery.messageId() + "," + (delivery.receivedAt() - byId.get(delivery.messageId()).sentAt()));
        }
        Files.write(CSV, rows, StandardOpenOption.APPEND);
    }

    private Subscriber subscribe(String authorization, UUID conversation, String id) throws Exception {
        var socket = connected(authorization);
        try {
            socket.subscribe(id, stream(conversation));
            var event = events.subscribed.poll(5, TimeUnit.SECONDS);
            assertThat(event).as("subscribe observed").isNotNull();
            assertThat(SimpMessageHeaderAccessor.getSubscriptionId(event.getHeaders())).isEqualTo(id);
            var resolution = destinations.resolveDestination(event);
            assertThat(resolution).isNotNull();
            assertThat(resolution.getTargetDestinations()).hasSize(1);
            var subscriber = new Subscriber(socket, id, conversation, SimpMessageHeaderAccessor.getSessionId(event.getHeaders()),
                    resolution.getTargetDestinations().iterator().next());
            assertThat(registered(subscriber)).isTrue();
            return subscriber;
        } catch (Exception | AssertionError failure) {
            socket.close();
            throw failure;
        }
    }

    private boolean registered(Subscriber subscriber) {
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setDestination(subscriber.physical);
        var found = broker.getSubscriptionRegistry().findSubscriptions(MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders()));
        var ids = found.get(subscriber.session);
        return ids != null && ids.contains(subscriber.id);
    }

    private void closeAndVerify(List<Subscriber> subscribers) throws InterruptedException {
        var pending = subscribers.stream().map(s -> s.session).collect(Collectors.toSet());
        subscribers.forEach(s -> s.socket.close());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!pending.isEmpty()) {
            String session = events.disconnected.poll(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (session == null) break;
            pending.remove(session);
        }
        assertThat(pending).as("all workload sockets disconnected").isEmpty();
        while (subscribers.stream().anyMatch(this::registered) && System.nanoTime() < deadline) Thread.sleep(15);
        assertThat(subscribers).noneMatch(this::registered);
        awaitUsersEmpty();
    }

    private void awaitUsersEmpty() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (users.getUserCount() != 0 && System.nanoTime() < deadline) Thread.sleep(15);
        assertThat(users.getUserCount()).isZero();
    }

    private Socket connected(String credential) throws Exception {
        var socket = Socket.open(HTTP, URI.create("ws://127.0.0.1:" + port + "/ws/chat"), "http://localhost:5173", "v12.stomp");
        try {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:10000,10000\nAuthorization:" + credential + "\n\n");
            String response = socket.frame();
            assertThat(response.startsWith("CONNECTED\n") && response.contains("version:1.2")
                    && response.contains("heart-beat:10000,10000")).isTrue();
            return socket;
        } catch (Exception | AssertionError failure) {
            socket.close();
            throw failure;
        }
    }

    private Account guest() {
        var token = tokens.issue();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        fixture.update("INSERT INTO public.customer_sessions(id,public_token_hash,created_at,expires_at) VALUES (?,?,?,?)",
                id, token.tokenHash(), now.minusSeconds(60).atOffset(ZoneOffset.UTC), now.plusSeconds(3600).atOffset(ZoneOffset.UTC));
        return new Account(id, "Guest " + token.rawToken());
    }

    private Account staff() throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.invalid";
        String password = UUID.randomUUID().toString();
        fixture.update("INSERT INTO public.staff_users(id,email,password_hash,role) VALUES (?,?,?,'STAFF')", id, email,
                PASSWORDS.encode(password));
        var request = request("/api/v1/auth/login", null).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.createObjectNode().put("email", email).put("password", password).toString()))
                .build();
        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return new Account(id, "Bearer " + json.readTree(response.body()).path("accessToken").asText());
    }

    private UUID conversation(UUID owner, UUID staff) {
        UUID id = UUID.randomUUID();
        fixture.update("INSERT INTO public.conversations(id,customer_session_id,assigned_staff_id,status) VALUES (?,?,?,?)",
                id, owner, staff, staff == null ? "BOT_ACTIVE" : "AGENT_ACTIVE");
        return id;
    }

    private HttpRequest.Builder request(String path, String authorization) {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(8));
        return authorization == null ? builder : builder.header("Authorization", authorization);
    }

    private void assertSanitized(String frame, String code, String credential, CapturedOutput output) throws Exception {
        JsonNode response = json.readTree(body(frame));
        var fields = new HashSet<String>();
        response.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("code", "message", "requestId", "details");
        assertThat(response.path("code").asText()).isEqualTo(code);
        assertThat(response.path("message").asText()).isEqualTo("STOMP request rejected");
        assertThat(response.path("details").isObject() && response.path("details").isEmpty()).isTrue();
        assertThat(UUID.fromString(response.path("requestId").asText())).isNotNull();
        assertThat(frame.contains(credential) || frame.contains(SENTINEL) || output.getAll().contains(credential)
                || output.getAll().contains(SENTINEL)).isFalse();
    }

    private static String body(String text) { return text.substring(text.indexOf("\n\n") + 2, text.lastIndexOf('\0')); }
    private static String stream(UUID conversation) { return "/user/queue/conversations/" + conversation + "/messages"; }
    private static double millis(long nanos) { return nanos / 1_000_000.0; }
    private static double median(long[] sorted) {
        if (sorted.length == 0) return Double.NaN;
        return (millis(sorted[(sorted.length - 1) / 2]) + millis(sorted[sorted.length / 2])) / 2;
    }
    private static double p95(long[] sorted) {
        return sorted.length == 0 ? Double.NaN : millis(sorted[(int) Math.ceil(0.95 * sorted.length) - 1]);
    }

    private record Account(UUID id, String header) { }
    private record Chat(UUID id, String authorization) { }
    private record Subscriber(Socket socket, String id, UUID conversation, String session, String physical) { }
    private record Pair(String socket, UUID message) { }
    private record Delivery(Subscriber subscriber, UUID conversation, UUID messageId, String sequence, long receivedAt) { }
    private record Ack(UUID conversation, UUID messageId, int sequence, long sentAt, long receivedAt, int status) {
        boolean committed() { return status == 201 && messageId != null; }
    }

    private static final class SessionEvents {
        private final BlockingQueue<Message<?>> subscribed = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> disconnected = new LinkedBlockingQueue<>();

        @EventListener void subscribed(SessionSubscribeEvent event) { subscribed.add(event.getMessage()); }
        @EventListener void disconnected(SessionDisconnectEvent event) { disconnected.add(event.getSessionId()); }
    }

    @TestConfiguration
    static class Probes {
        @Bean SessionEvents loadSessionEvents() { return new SessionEvents(); }
    }
}
