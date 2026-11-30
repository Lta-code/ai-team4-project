package io.github.ltacode.aichatbot.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.message.BotReplyPersistence;
import io.github.ltacode.aichatbot.message.Message;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.Interceptor;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.type.Type;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentCaptor.captor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.flyway.enabled=false", "chatbot.ai-processing.enabled=false", "chatbot.guest.ttl=PT2H",
    "chatbot.websocket.allowed-origins=http://localhost:5173"
})
@ActiveProfiles("test")
@Import(MessageCreatedIT.TestProbes.class)
class MessageCreatedIT {
    private static final String DB = "ai_chatbot_be37_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DB;
    private static final String APP = DB + "_app";
    private static final String FIXTURE = DB + "_fixture";
    private static final long LARGE_SEQUENCE_SEED = 9_007_199_254_740_992L;
    private static final int WAIT_SECONDS = 6;
    private static final String CONTENT = "Synthetic BE-37 evidence – not for WebSocket";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private static final Argon2PasswordEncoder PASSWORDS = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    private static final Map<UUID, Instant> STAFF_TIMESTAMPS = new ConcurrentHashMap<>();

    @LocalServerPort private int port;
    @Autowired private GuestTokenService guestTokens;
    @Autowired private BotReplyPersistence bot;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate app;
    @Autowired private WriteProbes writes;
    @Autowired private SocketEvents events;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired @Qualifier("clientOutboundChannel") private ExecutorSubscribableChannel outbound;
    @MockitoSpyBean private GuestAuthenticationService guests;
    @MockitoSpyBean private SimpMessagingTemplate broker;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void requireDisposable(DynamicPropertyRegistry properties) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE37_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use only the approved BE-37 database and identities");
        }
        properties.add("spring.datasource.url", () -> URL);
        properties.add("spring.datasource.username", () -> APP);
    }

    @BeforeEach
    void checkIdentities() {
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE, System.getenv("BE37_FIXTURE_PASSWORD")));
        assertIdentity(app, APP);
        assertIdentity(fixture, FIXTURE);
        assertThat(app.queryForObject("""
                SELECT position('GREETING' in pg_get_constraintdef(oid))=0 FROM pg_constraint
                WHERE conrelid='public.intent_predictions'::regclass AND conname='ck_intent_predictions_intent'
                """, Boolean.class)).isTrue();
        events.clear();
    }

    @AfterEach
    void releaseWriteProbe() {
        if (writes.pending != null) {
            writes.pending.resume.countDown();
            writes.pending = null;
        }
    }

    @AfterAll
    static void recordExpectedStaffTimestamps() throws Exception {
        var evidence = Path.of("target", "be37-final", "staff-created-at.expected");
        Files.createDirectories(evidence.getParent());
        Files.write(evidence, STAFF_TIMESTAMPS.entrySet().stream().map(entry -> entry.getKey() + "|" + entry.getValue()).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOT_ACTIVE", "WAITING_AGENT", "AGENT_ACTIVE"})
    void notifiesNewCustomerInAllWritableStates(String state) throws Exception {
        var owner = guest();
        UUID chat = conversation(owner.id(), state.equals("AGENT_ACTIVE") ? staff("STAFF").id() : null,
                state, LARGE_SEQUENCE_SEED);
        UUID key = UUID.randomUUID();
        try (var socket = connected(owner.header())) {
            subscribe(socket, chat);
            UUID message = created(customer(owner, chat, key));
            notification(socket, chat, message, LARGE_SEQUENCE_SEED + 1, "CUSTOMER");
            assertThat(customer(owner, chat, key).statusCode()).isEqualTo(200);
            quiet(socket);
            assertRowCount(chat, 1, LARGE_SEQUENCE_SEED + 1);
        }
        System.out.println("BE37 PASS | committed CUSTOMER in " + state + " | decimal BIGINT and silent replay");
    }

    @Test
    void botCommitReplaySuppressionAndRollbackUseExistingWritePath() throws Exception {
        var owner = guest();
        UUID chat = conversation(owner.id(), null, "BOT_ACTIVE", 0);
        try (var socket = connected(owner.header())) {
            subscribe(socket, chat);
            UUID first = created(customer(owner, chat, UUID.randomUUID()));
            notification(socket, chat, first, 1, "CUSTOMER");
            assertThat(bot.persist(chat, first, CONTENT)).isEqualTo(BotReplyPersistence.Outcome.CREATED);
            UUID response = app.queryForObject("SELECT id FROM public.messages WHERE conversation_id=? AND sequence_no=2", UUID.class, chat);
            notification(socket, chat, response, 2, "BOT");
            assertThat(bot.persist(chat, first, CONTENT)).isEqualTo(BotReplyPersistence.Outcome.ALREADY_EXISTS);
            UUID second = created(customer(owner, chat, UUID.randomUUID()));
            notification(socket, chat, second, 3, "CUSTOMER");
            var rollback = writes.arm(chat, SenderType.BOT, WriteMode.ROLLBACK);
            assertThatThrownBy(() -> bot.persist(chat, second, CONTENT)).isInstanceOf(ForcedRollback.class);
            assertThat(rollback.completion).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertThat(rollback.reached.getCount()).isZero();
            assertRowCount(chat, 3, 3);
            fixture.update("UPDATE public.conversations SET status='WAITING_AGENT' WHERE id=?", chat);
            assertThat(bot.persist(chat, second, CONTENT)).isEqualTo(BotReplyPersistence.Outcome.STATE_SUPPRESSED);
            quiet(socket);
        }
        assertRowCount(chat, 3, 3);
        System.out.println("BE37 PASS | committed BOT, silent duplicate/suppression and real rollback after flush");
    }

    @Test
    void staffNotifiesAuthorizedSocketsWithoutCrossConversationLeak() throws Exception {
        var owner = guest();
        var outsider = guest();
        var assignee = staff("STAFF");
        var otherStaff = staff("STAFF");
        var admin = staff("ADMIN");
        UUID chat = conversation(owner.id(), assignee.id(), "AGENT_ACTIVE", 0);
        UUID otherChat = conversation(outsider.id(), null, "BOT_ACTIVE", 0);
        UUID key = UUID.randomUUID();
        try (var first = connected(owner.header()); var second = connected(owner.header());
             var agent = connected(assignee.header()); var stranger = connected(outsider.header());
             var unassigned = connected(otherStaff.header()); var administrator = connected(admin.header())) {
            var firstSub = subscribe(first, chat);
            var secondSub = subscribe(second, chat);
            assertThat(firstSub.user()).isNotEqualTo(secondSub.user());
            subscribe(agent, chat);
            subscribe(stranger, otherChat);
            subscribeTo(unassigned, "/user/queue/staff-events");
            subscribeTo(administrator, "/user/queue/staff-events");

            UUID message = created(staffMessage(assignee, chat, key));
            notification(first, chat, message, 1, "STAFF");
            notification(second, chat, message, 1, "STAFF");
            notification(agent, chat, message, 1, "STAFF");
            quiet(stranger, unassigned, administrator);
            assertThat(staffMessage(assignee, chat, key).statusCode()).isEqualTo(200);
            quiet(first, second, agent);
            unassigned.subscribe(stream(chat));
            administrator.subscribe(stream(chat));
            assertThat(unassigned.frame()).startsWith("ERROR\n");
            assertThat(administrator.frame()).startsWith("ERROR\n");
        }
        assertRowCount(chat, 1, 1);
        System.out.println("BE37 PASS | real STAFF reply, same-credential two sockets, isolation and silent replay");
    }

    @Test
    void waitsForCommitAndDropsRollbackOrCheckFailure() throws Exception {
        var owner = guest();
        UUID chat = conversation(owner.id(), null, "BOT_ACTIVE", 0);
        try (var socket = connected(owner.header()); var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            subscribe(socket, chat);
            var commit = writes.arm(chat, SenderType.CUSTOMER, WriteMode.PAUSE);
            var request = workers.submit(() -> customer(owner, chat, UUID.randomUUID()));
            try {
                await(commit.reached);
                assertRowCount(chat, 0, 0);
                quiet(socket);
            } finally {
                commit.resume.countDown();
            }
            UUID message = created(request.get(WAIT_SECONDS, TimeUnit.SECONDS));
            assertThat(commit.completion).isEqualTo(TransactionSynchronization.STATUS_COMMITTED);
            notification(socket, chat, message, 1, "CUSTOMER");

            var rollback = writes.arm(chat, SenderType.CUSTOMER, WriteMode.ROLLBACK);
            assertThat(customer(owner, chat, UUID.randomUUID()).statusCode()).isEqualTo(500);
            assertThat(rollback.completion).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertThat(rollback.reached.getCount()).isZero();
            var check = writes.arm(chat, SenderType.CUSTOMER, WriteMode.CHECK);
            assertThat(customer(owner, chat, UUID.randomUUID()).statusCode()).isEqualTo(500);
            assertThat(check.sqlState).isEqualTo("23514");
            assertThat(check.completion).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertRowCount(chat, 1, 1);
            quiet(socket);
        }
        System.out.println("BE37 PASS | no pre-commit frame | real commit, explicit rollback and INSERT CHECK 23514");
    }

    @Test
    void publicationFailurePreservesRestAckAndStoredRow() throws Exception {
        var owner = guest();
        UUID chat = conversation(owner.id(), null, "WAITING_AGENT", 0);
        UUID key = UUID.randomUUID();
        try (var socket = connected(owner.header())) {
            subscribe(socket, chat);
            String destination = stream(chat).substring("/user".length());
            doThrow(new IllegalStateException("synthetic publisher failure")).when(broker)
                    .convertAndSendToUser(anyString(), eq(destination), any());
            created(customer(owner, chat, key));
            assertThat(customer(owner, chat, key).statusCode()).isEqualTo(200);
            assertRowCount(chat, 1, 1);
            verify(broker, times(1)).convertAndSendToUser(anyString(), eq(destination), any());
            quiet(socket);
        }
        System.out.println("BE37 PASS | publisher failure isolated from REST ACK, durable row and replay");
    }

    @ParameterizedTest
    @EnumSource(Invalidation.class)
    void queuedRecipientIsRecheckedAndControlSocketStillReceives(Invalidation change) throws Exception {
        var owner = guest();
        var assignee = staff("STAFF");
        UUID successor = change == Invalidation.ASSIGNMENT ? staff("STAFF").id() : null;
        UUID chat = conversation(owner.id(), assignee.id(), "AGENT_ACTIVE", 0);
        boolean guestTarget = switch (change) {
            case GUEST_EXPIRY, UNSUBSCRIBE, DISCONNECT, LOOKUP_FAILURE -> true;
            default -> false;
        };
        try (var target = connected(guestTarget ? owner.header() : assignee.header());
             var control = connected(guestTarget ? assignee.header() : owner.header())) {
            var sub = subscribe(target, chat);
            subscribe(control, chat);
            var gate = new OutboundGate(sub.session());
            var lookupFailed = new AtomicBoolean();
            outbound.addInterceptor(0, gate);
            try {
                UUID id = created(customer(owner, chat, UUID.randomUUID()));
                await(gate.entered);
                switch (change) {
                    case GUEST_EXPIRY -> expire(owner);
                    case LOGOUT -> assertThat(http("POST", "/api/v1/auth/logout", assignee.header(), null).statusCode()).isEqualTo(200);
                    case INACTIVE -> fixture.update("UPDATE public.staff_users SET is_active=false WHERE id=?", assignee.id());
                    case ROLE -> fixture.update("UPDATE public.staff_users SET role='ADMIN' WHERE id=?", assignee.id());
                    case ASSIGNMENT -> fixture.update("UPDATE public.conversations SET assigned_staff_id=? WHERE id=?", successor, chat);
                    case STATE -> fixture.update("UPDATE public.conversations SET status='CLOSED' WHERE id=?", chat);
                    case UNSUBSCRIBE -> {
                        target.send("UNSUBSCRIBE\nid:sub\n\n");
                        assertThat(events.unsubscribed.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(sub.session());
                    }
                    case DISCONNECT -> {
                        target.close();
                        assertThat(events.disconnected.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(sub.session());
                    }
                    case LOOKUP_FAILURE -> doAnswer(call -> {
                        if (inBufferFlush()) {
                            lookupFailed.set(true);
                            throw new DataAccessResourceFailureException("synthetic authorization lookup failure");
                        }
                        return call.callRealMethod();
                    }).when(guests).authenticate(owner.token());
                }
                gate.release.countDown();
                await(gate.handled);
                if (change == Invalidation.LOOKUP_FAILURE) assertThat(lookupFailed).isTrue();
                notification(control, chat, id, 1, "CUSTOMER");
                quiet(target);
                assertRowCount(chat, 1, 1);
            } finally {
                gate.release.countDown();
                outbound.removeInterceptor(gate);
            }
        }
        System.out.println("BE37 PASS | queued frame blocked after " + change + " | authorized control received");
    }

    @Test
    void rechecksAfterSpringBufferDequeuesTheSecondFrame() throws Exception {
        var owner = guest();
        var assignee = staff("STAFF");
        UUID chat = conversation(owner.id(), assignee.id(), "AGENT_ACTIVE", 0);
        try (var target = connected(owner.header()); var control = connected(assignee.header())) {
            var sub = subscribe(target, chat);
            subscribe(control, chat);
            var inFirstDrain = new CountDownLatch(1);
            var allowFirstDrain = new CountDownLatch(1);
            var inSecondDrain = new CountDownLatch(1);
            var firstDrain = new AtomicInteger();
            doAnswer(call -> {
                if (inBufferFlush()) {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                    assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
                    assertThat(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())
                            .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
                    int attempt = firstDrain.incrementAndGet();
                    if (attempt == 1) {
                        inFirstDrain.countDown();
                        await(allowFirstDrain);
                    } else if (attempt == 2) {
                        inSecondDrain.countDown();
                    }
                }
                return call.callRealMethod();
            }).when(guests).authenticate(owner.token());

            var buffered = new OutboundGate(sub.session());
            buffered.release.countDown();
            try {
                UUID first = created(customer(owner, chat, UUID.randomUUID()));
                await(inFirstDrain);
                outbound.addInterceptor(0, buffered);
                UUID second = created(customer(owner, chat, UUID.randomUUID()));
                await(buffered.handled);
                assertThat(firstDrain.get()).as("second frame entered the Spring buffer, with first still draining").isOne();
                expire(owner);
                allowFirstDrain.countDown();
                await(inSecondDrain);
                notification(control, chat, first, 1, "CUSTOMER");
                notification(control, chat, second, 2, "CUSTOMER");
                quiet(target);
            } finally {
                allowFirstDrain.countDown();
                outbound.removeInterceptor(buffered);
            }
        }
        assertRowCount(chat, 2, 2);
        System.out.println("BE37 PASS | guarded on real Spring send-buffer drain | second frame rechecked after buffering and committed expiry");
    }

    @Test
    void invalidServerFramesFailClosedWhileControlFramesPass() throws Exception {
        var authorizer = mock(ChatStompInterceptor.class);
        var handler = mock(WebSocketHandler.class);
        var session = mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(Map.of());
        new ChatMessageDeliveryGuard(authorizer, transactions).decorate(handler).afterConnectionEstablished(session);
        org.mockito.ArgumentCaptor<WebSocketSession> wrapped = captor();
        verify(handler).afterConnectionEstablished(wrapped.capture());
        var socket = wrapped.getValue();
        socket.sendMessage(new TextMessage("MESSAGE\ndestination:/missing\n\nunterminated"));
        socket.sendMessage(new TextMessage("MESSAGE\ndestination:/missing\n\n\0"));
        socket.sendMessage(new TextMessage("UNKNOWN\n\n\0"));
        var heartbeat = new TextMessage("\n");
        var error = new TextMessage("ERROR\nmessage:FORBIDDEN\n\n\0");
        socket.sendMessage(heartbeat);
        socket.sendMessage(error);
        verify(session).isOpen();
        verify(session).getAttributes();
        verify(session).sendMessage(heartbeat);
        verify(session).sendMessage(error);
        verifyNoMoreInteractions(session);
        verifyNoInteractions(authorizer);
        System.out.println("BE37 PASS | malformed, unrecognized and unbound frames fail closed | heartbeat and ERROR pass");
    }

    private static boolean inBufferFlush() {
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                frame.getClassName().equals("org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator")
                        && frame.getMethodName().equals("tryFlushMessageBuffer")));
    }

    private void expire(Guest guest) {
        assertThat(fixture.update("UPDATE public.customer_sessions SET expires_at=? WHERE id=?",
                Instant.now().minusSeconds(10).atOffset(ZoneOffset.UTC), guest.id())).isOne();
    }

    private UUID created(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(json.readTree(response.body()).path("messageId").asText());
    }

    private void notification(Socket socket, UUID conversation, UUID message, long sequence, String sender) throws Exception {
        String wire = socket.frame();
        assertThat(wire).startsWith("MESSAGE\n").contains("destination:" + stream(conversation) + "\n", "subscription:sub\n");
        JsonNode payload = json.readTree(wire.substring(wire.indexOf("\n\n") + 2, wire.lastIndexOf('\0')));
        var fields = new HashSet<String>();
        payload.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).isEqualTo(Set.of("type", "conversationId", "messageId", "sequenceNo", "senderType"));
        assertThat(payload.path("type").asText()).isEqualTo("MESSAGE_CREATED");
        assertThat(payload.path("conversationId").asText()).isEqualTo(conversation.toString());
        assertThat(payload.path("messageId").asText()).isEqualTo(message.toString());
        assertThat(payload.path("sequenceNo").isTextual()).isTrue();
        assertThat(payload.path("sequenceNo").asText()).isEqualTo(Long.toString(sequence));
        assertThat(payload.path("senderType").asText()).isEqualTo(sender);
        assertThat(app.queryForObject("""
                SELECT sender_type || ':' || sequence_no FROM public.messages WHERE id=? AND conversation_id=?
                """, String.class, message, conversation)).isEqualTo(sender + ":" + sequence);
    }

    private void assertRowCount(UUID conversation, int count, long counter) {
        assertThat(app.queryForObject("SELECT count(id) FROM public.messages WHERE conversation_id=?", Integer.class, conversation))
                .isEqualTo(count);
        assertThat(app.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, conversation))
                .isEqualTo(counter);
    }

    private static void quiet(Socket... sockets) throws InterruptedException {
        for (var socket : sockets) {
            assertThat(socket.frames.poll(200, TimeUnit.MILLISECONDS)).isNull();
        }
    }

    private Subscription subscribe(Socket socket, UUID conversation) throws InterruptedException {
        return subscribeTo(socket, stream(conversation));
    }

    private Subscription subscribeTo(Socket socket, String destination) throws InterruptedException {
        socket.subscribe(destination);
        var result = events.subscribed.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(result).as("STOMP subscription accepted").isNotNull();
        assertThat(result.destination()).isEqualTo(destination);
        return result;
    }

    private static String stream(UUID conversation) {
        return "/user/queue/conversations/" + conversation + "/messages";
    }

    private Socket connected(String header) throws InterruptedException {
        var socket = new Socket();
        socket.websocket = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4))
                .subprotocols("v12.stomp").header("Origin", "http://localhost:5173")
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/chat"), socket).join();
        try {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:10000,10000\nAuthorization:" + header + "\n\n");
            assertThat(socket.frame().startsWith("CONNECTED\n")).isTrue();
            return socket;
        } catch (InterruptedException | RuntimeException | AssertionError failure) {
            socket.close();
            throw failure;
        }
    }

    private Guest guest() {
        var token = guestTokens.issue();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        fixture.update("INSERT INTO public.customer_sessions(id,public_token_hash,created_at,expires_at) VALUES (?,?,?,?)",
                id, token.tokenHash(), now.minusSeconds(3600).atOffset(ZoneOffset.UTC), now.plusSeconds(3600).atOffset(ZoneOffset.UTC));
        return new Guest(id, token.rawToken());
    }

    private Staff staff(String role) throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.invalid";
        String password = UUID.randomUUID().toString();
        String hash = PASSWORDS.encode(password);
        try (var connection = fixture.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            Instant createdAt;
            try (var query = connection.createStatement(); var result = query.executeQuery("SELECT CURRENT_TIMESTAMP")) {
                assertThat(result.next()).isTrue();
                createdAt = result.getObject(1, OffsetDateTime.class).toInstant();
            }
            try (var statement = connection.prepareStatement("INSERT INTO public.staff_users(id,email,password_hash,role) VALUES (?,?,?,?)")) {
                statement.setObject(1, id);
                statement.setString(2, email);
                statement.setString(3, hash);
                statement.setString(4, role);
                assertThat(statement.executeUpdate()).isOne();
            }
            connection.commit();
            STAFF_TIMESTAMPS.put(id, createdAt);
        }
        var login = http("POST", "/api/v1/auth/login", null,
                json.createObjectNode().put("email", email).put("password", password).toString());
        assertThat(login.statusCode()).isEqualTo(200);
        var raw = json.readTree(login.body()).path("accessToken").asText();
        return new Staff(id, "Bearer " + raw);
    }

    private UUID conversation(UUID owner, UUID assignee, String state, long counter) {
        UUID id = UUID.randomUUID();
        fixture.update("INSERT INTO public.conversations(id,customer_session_id,assigned_staff_id,status,last_message_seq) VALUES (?,?,?,?,?)",
                id, owner, assignee, state, counter);
        return id;
    }

    private HttpResponse<String> customer(Guest guest, UUID chat, UUID key) throws Exception {
        return http("POST", "/api/v1/conversations/" + chat + "/messages", guest.header(), requestBody(key));
    }

    private HttpResponse<String> staffMessage(Staff staff, UUID chat, UUID key) throws Exception {
        return http("POST", "/api/v1/staff/conversations/" + chat + "/messages", staff.header(), requestBody(key));
    }

    private String requestBody(UUID key) {
        return json.createObjectNode().put("clientMessageId", key.toString()).put("content", CONTENT).toString();
    }

    private HttpResponse<String> http(String method, String path, String auth, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(9));
        if (auth != null) request.header("Authorization", auth);
        if (body != null) request.header("Content-Type", "application/json");
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertIdentity(JdbcTemplate connection, String role) {
        assertThat(connection.queryForObject("""
                SELECT current_database()||'/'||current_user||'/'||session_user||'/'||host(inet_server_addr())||':'||inet_server_port()
                """, String.class)).isEqualTo(DB + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).as("BE-37 checkpoint reached").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Checkpoint interrupted", interrupted);
        }
    }

    private enum Invalidation { GUEST_EXPIRY, LOGOUT, INACTIVE, ROLE, ASSIGNMENT, STATE, UNSUBSCRIBE, DISCONNECT, LOOKUP_FAILURE }
    private enum WriteMode { PAUSE, ROLLBACK, CHECK }
    private record Guest(UUID id, String token) { String header() { return "Guest " + token; } }
    private record Staff(UUID id, String header) { }
    private record Subscription(String session, String user, String destination) { }
    private static final class ForcedRollback extends RuntimeException { }

    private static final class Socket implements WebSocket.Listener, AutoCloseable {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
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

        void send(String frame) { websocket.sendText(frame + '\0', true).orTimeout(WAIT_SECONDS, TimeUnit.SECONDS).join(); }

        void subscribe(String destination) { send("SUBSCRIBE\nid:sub\ndestination:" + destination + "\nack:auto\n\n"); }

        String frame() throws InterruptedException {
            String frame = frames.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertThat(frame != null).as("STOMP frame received").isTrue();
            return frame;
        }

        @Override public void close() { websocket.abort(); }
    }

    private static final class OutboundGate implements ExecutorChannelInterceptor {
        private final String target;
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch handled = new CountDownLatch(1);

        OutboundGate(String target) { this.target = target; }

        private boolean applies(org.springframework.messaging.Message<?> message) {
            return SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.MESSAGE
                    && target.equals(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()));
        }

        @Override
        public org.springframework.messaging.Message<?> beforeHandle(org.springframework.messaging.Message<?> message,
                                                                      MessageChannel channel, MessageHandler handler) {
            if (applies(message)) {
                entered.countDown();
                await(release);
            }
            return message;
        }

        @Override
        public void afterMessageHandled(org.springframework.messaging.Message<?> message, MessageChannel channel,
                                        MessageHandler handler, Exception error) {
            if (applies(message) && error == null) handled.countDown();
        }
    }

    private static final class SocketEvents {
        private final BlockingQueue<Subscription> subscribed = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> unsubscribed = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> disconnected = new LinkedBlockingQueue<>();

        @EventListener
        void subscribed(SessionSubscribeEvent event) {
            var headers = event.getMessage().getHeaders();
            subscribed.add(new Subscription(SimpMessageHeaderAccessor.getSessionId(headers), event.getUser().getName(),
                    SimpMessageHeaderAccessor.getDestination(headers)));
        }

        @EventListener
        void unsubscribed(SessionUnsubscribeEvent event) {
            unsubscribed.add(SimpMessageHeaderAccessor.getSessionId(event.getMessage().getHeaders()));
        }

        @EventListener
        void disconnected(SessionDisconnectEvent event) { disconnected.add(event.getSessionId()); }

        void clear() {
            subscribed.clear();
            unsubscribed.clear();
            disconnected.clear();
        }
    }

    private static final class WriteCheckpoint {
        private final UUID conversation;
        private final SenderType sender;
        private final WriteMode mode;
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch resume = new CountDownLatch(1);
        private volatile int completion = -1;
        private volatile String sqlState;

        WriteCheckpoint(UUID conversation, SenderType sender, WriteMode mode) {
            this.conversation = conversation;
            this.sender = sender;
            this.mode = mode;
        }
    }

    private static final class WriteProbes implements Interceptor {
        private final ObjectProvider<EntityManagerFactory> factories;
        private volatile WriteCheckpoint pending;

        WriteProbes(ObjectProvider<EntityManagerFactory> factories) {
            this.factories = factories;
        }

        WriteCheckpoint arm(UUID conversation, SenderType sender, WriteMode mode) {
            pending = new WriteCheckpoint(conversation, sender, mode);
            return pending;
        }

        @Override
        public boolean onPersist(Object entity, Object id, Object[] state, String[] properties, Type[] types) {
            var checkpoint = pending;
            if (checkpoint == null || !(entity instanceof Message row) || row.getSenderType() != checkpoint.sender
                    || !checkpoint.conversation.equals(row.getConversationId())) {
                return false;
            }
            pending = null;
            boolean breakInsert = checkpoint.mode == WriteMode.CHECK;
            if (breakInsert) {
                int content = Arrays.asList(properties).indexOf("content");
                assertThat(content).isNotNegative();
                state[content] = " ";
                row.setContent(" ");
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    assertThat(readOnly).isFalse();
                    try {
                        var entityManager = EntityManagerFactoryUtils.getTransactionalEntityManager(factories.getObject());
                        assertThat(entityManager).isNotNull();
                        entityManager.flush();
                    } catch (RuntimeException failure) {
                        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                            if (cause instanceof SQLException sql) {
                                checkpoint.sqlState = sql.getSQLState();
                                break;
                            }
                        }
                        throw failure;
                    }
                    checkpoint.reached.countDown();
                    if (checkpoint.mode == WriteMode.PAUSE) await(checkpoint.resume);
                    if (checkpoint.mode == WriteMode.ROLLBACK) throw new ForcedRollback();
                }

                @Override
                public void afterCompletion(int status) { checkpoint.completion = status; }
            });
            return breakInsert;
        }
    }

    @TestConfiguration
    static class TestProbes {
        @Bean SocketEvents socketEvents() { return new SocketEvents(); }
        @Bean WriteProbes writeProbes(ObjectProvider<EntityManagerFactory> factories) { return new WriteProbes(factories); }
        @Bean HibernatePropertiesCustomizer hibernateChecks(WriteProbes writes) {
            return properties -> properties.put(AvailableSettings.INTERCEPTOR, writes);
        }
    }
}
