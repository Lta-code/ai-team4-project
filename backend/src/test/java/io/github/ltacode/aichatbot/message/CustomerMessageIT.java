package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.CustomerSession;
import io.github.ltacode.aichatbot.session.CustomerSessionRepository;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import io.github.ltacode.aichatbot.database.Be43PostgresTarget;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.temporal.ChronoUnit;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"chatbot.guest.ttl=PT2H", "logging.level.org.hibernate.SQL=DEBUG"})
@ActiveProfiles("test")
@Import(Be43PostgresTarget.Events.class)
class CustomerMessageIT {
    private static final boolean BE27 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be27_it".equals(System.getenv("DB_URL"));
    private static final boolean BE28 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be28_it".equals(System.getenv("DB_URL"));
    private static final String DATABASE = Be43PostgresTarget.database(
            BE28 ? "ai_chatbot_be28_it" : BE27 ? "ai_chatbot_be27_it" : "ai_chatbot_be17_it");
    private static final String ROLE = DATABASE + "_app";
    private static final String CONTENT = "  Tiếng Việt 😀\n";
    private static final String CONTENT_HASH = "621947e598bf02969482e7fd1afd5b7175c5d2ac1f77ff9215a4361dc8a8ea77";
    private static final String INSERT_FIXTURE = """
            INSERT INTO public.messages (conversation_id, client_message_id, sequence_no, sender_type, content, request_payload_hash)
            VALUES (?, ?, ?, ?, ?, ?) RETURNING id
            """;

    @Autowired private Environment environment;
    @LocalServerPort private int port;
    @Autowired private ObjectMapper mapper;
    @Autowired private GuestTokenService tokens;
    @Autowired private CustomerSessionRepository sessions;
    @Autowired private ConversationRepository conversations;
    @Autowired private CustomerMessageService service;
    @Autowired private Be43PostgresTarget.Events events;
    private JdbcTemplate independent;
    private JdbcTemplate fixtures;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @DynamicPropertySource
    static void be43Target(DynamicPropertyRegistry registry) {
        if (Be43PostgresTarget.enabled()) Be43PostgresTarget.register(registry);
    }

    @BeforeEach
    void refuseAnyTargetOtherThanTheApprovedDisposableDatabase() {
        String url = environment.getRequiredProperty("DB_URL");
        assertThat(url).isEqualTo("jdbc:postgresql://127.0.0.1:5432/" + DATABASE);
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo(ROLE);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        // Use physical connections separate from the application's pooled connections.
        independent = new JdbcTemplate(new DriverManagerDataSource(url, ROLE, environment.getRequiredProperty("DB_PASSWORD")));
        assertThat(independent.queryForObject("""
                SELECT current_database()=? AND current_user=? AND session_user=current_user
                    AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=5432
                    AND has_column_privilege(current_user,'public.conversations','last_message_seq','UPDATE')
                    AND NOT has_table_privilege(current_user,'public.conversations','UPDATE')
                """, Boolean.class, DATABASE, ROLE)).isTrue();
        fixtures = independent;
        if (BE27 || BE28 || Be43PostgresTarget.enabled()) {
            String fixturePrefix = Be43PostgresTarget.fixturePrefix(BE28 ? "BE28_FIXTURE_" : "BE27_FIXTURE_");
            String fixtureRole = environment.getRequiredProperty(fixturePrefix + "USERNAME");
            assertThat(fixtureRole).isEqualTo(DATABASE + "_fixture");
            fixtures = new JdbcTemplate(new DriverManagerDataSource(url, fixtureRole,
                    environment.getRequiredProperty(fixturePrefix + "PASSWORD")));
            assertThat(fixtures.queryForObject("""
                    SELECT current_database()=? AND current_user=? AND session_user=current_user
                        AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=5432
                    """, Boolean.class, DATABASE, fixtureRole)).isTrue();
        }
        if (Be43PostgresTarget.enabled()) Be43PostgresTarget.requireV2(independent);
    }

    @ParameterizedTest
    @EnumSource(value = ConversationStatus.class, names = {"BOT_ACTIVE", "WAITING_AGENT", "AGENT_ACTIVE"})
    void returns201OnlyWithDurableSequencesAndCustomerFields(ConversationStatus state) throws Exception {
        Fixture fixture = fixture(state);
        UUID clientId = UUID.randomUUID();
        var first = send(fixture, clientId, CONTENT, 201);
        var second = send(fixture, UUID.randomUUID(), "Ca thứ hai", 201);
        assertThat(first.path("sequenceNo").asText()).isEqualTo("1");
        assertThat(second.path("sequenceNo").asText()).isEqualTo("2");
        assertThat(first.path("senderType").asText()).isEqualTo("CUSTOMER");
        assertThat(first.path("repliedToMessageId").isNull()).isTrue();
        UUID id = UUID.fromString(first.path("messageId").asText());
        Map<String, Object> row = independent.queryForMap("""
                SELECT m.conversation_id,c.customer_session_id,m.client_message_id,m.sequence_no,m.sender_type,m.content,m.request_payload_hash,
                       m.sender_staff_user_id,m.replied_to_message_id,m.created_at
                FROM public.messages m JOIN public.conversations c ON c.id=m.conversation_id WHERE m.id=?
                """, id);
        assertThat(row.get("conversation_id")).isEqualTo(fixture.conversationId());
        assertThat(row.get("customer_session_id")).isEqualTo(fixture.sessionId());
        assertThat(row.get("client_message_id")).isEqualTo(clientId);
        assertThat(row.get("sequence_no")).isEqualTo(1L);
        assertThat(row.get("sender_type")).isEqualTo("CUSTOMER");
        assertThat(row.get("content")).isEqualTo(CONTENT);
        assertThat(row.get("sender_staff_user_id")).isNull();
        assertThat(row.get("replied_to_message_id")).isNull();
        assertThat(row.get("request_payload_hash")).isEqualTo(CONTENT_HASH);
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).isEqualTo(Instant.parse(first.path("createdAt").asText()));
        assertThat(counter(fixture)).isEqualTo(2);
        assertCustomerOnly(fixture, 2);
        assertThat(send(fixture, clientId, CONTENT, 200)).isEqualTo(first);
        assertThat(counter(fixture)).isEqualTo(2);
        assertCustomerOnly(fixture, 2);
        System.out.printf("BE16 DURABLE ACK PASS | state=%s | 201 then identical 200 | counter 2 with next key | independent connections%n", state);
    }

    @Test
    void exactRetryAndConflictNeverAdvanceTheCounter() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID duplicate = UUID.randomUUID();
        var first = send(fixture, duplicate, "Fixture A", 201);
        for (int attempt = 0; attempt < 100; attempt++) {
            assertThat(send(fixture, duplicate, "Fixture A", 200)).isEqualTo(first);
        }
        assertThat(send(fixture, duplicate, "Fixture changed", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        assertThat(send(fixture, UUID.randomUUID(), "Fixture B", 201).path("sequenceNo").asText()).isEqualTo("2");
        assertThat(sequences(fixture)).containsExactly(1L, 2L);
        System.out.println("BE16 IDEMPOTENCY PASS | 201 then 100 identical 200s then changed 409 | counter=1 and one message | next=2");
    }

    @Test
    void crossOwnerAndClosedRequestsCannotMutateEvenWhenServiceIsCalledDirectly() throws Exception {
        Fixture a = fixture(ConversationStatus.CLOSED);
        Fixture b = fixture(ConversationStatus.BOT_ACTIVE);
        var command = new CustomerMessageRequest(UUID.randomUUID(), "Fixture");
        assertThat(send(a, command.clientMessageId(), command.content(), 409).path("code").asText()).isEqualTo("CONVERSATION_CLOSED");
        assertThatThrownBy(() -> service.send(b.conversationId(), new GuestPrincipal(a.sessionId()), command))
                .isInstanceOf(CustomerMessageService.ConversationNotFound.class);
        var cross = http(b.conversationId(), a.token(), command.clientMessageId(), command.content(), 404);
        var absent = http(UUID.randomUUID(), a.token(), command.clientMessageId(), command.content(), 404);
        assertThat(cross.path("code")).isEqualTo(absent.path("code"));
        assertThat(cross.path("message")).isEqualTo(absent.path("message"));
        var missing = post(b.conversationId(), null, Map.of("clientMessageId", command.clientMessageId(), "content", "Fixture"));
        assertThat(missing.statusCode()).isEqualTo(401);
        assertThat(missing.headers().firstValue(HttpHeaders.WWW_AUTHENTICATE)).contains("Guest");
        for (var forged : Map.of("senderType", "BOT", "sequenceNo", "99").entrySet()) {
            var rejected = post(b.conversationId(), b.token(),
                    Map.of("clientMessageId", command.clientMessageId(), "content", "Fixture", forged.getKey(), forged.getValue()));
            assertThat(rejected.statusCode()).isEqualTo(400);
        }
        assertThat(counter(a)).isZero();
        assertThat(counter(b)).isZero();
        assertThat(sequences(a)).isEmpty();
        assertThat(sequences(b)).isEmpty();
        System.out.println("BE16 DENIAL PASS | CLOSED new 409, cross-owner 404, missing auth 401, forged sender/sequence 400 | no mutations");
    }

    @Test
    void verifiesSupplementaryUnicodeAtThePostgresBoundary() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        String atLimit = "😀".repeat(4000);
        var ack = send(fixture, UUID.randomUUID(), atLimit, 201);
        assertThat(ack.path("content").asText()).isEqualTo(atLimit);
        send(fixture, UUID.randomUUID(), atLimit + "😀", 400);
        assertThat(independent.queryForObject("SELECT char_length(content) FROM public.messages WHERE conversation_id=?",
                Integer.class, fixture.conversationId())).isEqualTo(4000);
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        System.out.println("BE16 UNICODE PASS | 4000 supplementary scalars saved unchanged | 4001 rejected with no mutation");
    }

    @Test
    void equivalentJsonEscapesReplayButWhitespaceAndNormalizationChangesConflict() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID key = UUID.randomUUID();
        var first = send(fixture, key, CONTENT, 201);
        String escaped = "{\"clientMessageId\":\"" + key + "\",\"content\":\"  Ti\\u1ebfng Vi\\u1ec7t \\uD83D\\uDE00\\n\"}";
        var replay = post(fixture.conversationId(), fixture.token(), escaped.getBytes(StandardCharsets.UTF_8));
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(replay.body())).isEqualTo(first);
        assertThat(send(fixture, key, CONTENT + " ", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(send(fixture, key, Normalizer.normalize(CONTENT, Normalizer.Form.NFD), 409).path("code").asText())
                .isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(independent.queryForObject("SELECT request_payload_hash FROM public.messages WHERE conversation_id=?",
                String.class, fixture.conversationId())).isEqualTo(CONTENT_HASH);
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        System.out.println("BE16 HASH PASS | equivalent JSON escapes replay | whitespace and Unicode normalization changes conflict");
    }

    @Test
    void closedOwnerCanReplayOnlyAPreviouslyCommittedMatchingCustomerMessage() throws Exception {
        Fixture fixture = fixture(ConversationStatus.CLOSED);
        UUID key = UUID.randomUUID();
        UUID id = insertFixture(fixture, key, 1, SenderType.CUSTOMER, CONTENT_HASH);
        setFixtureCounter(fixture, 1);

        var replay = send(fixture, key, CONTENT, 200);
        assertThat(replay.path("messageId").asText()).isEqualTo(id.toString());
        assertThat(replay.path("sequenceNo").asText()).isEqualTo("1");
        assertThat(replay.path("content").asText()).isEqualTo(CONTENT);
        assertThat(send(fixture, key, CONTENT + " ", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(send(fixture, UUID.randomUUID(), CONTENT, 409).path("code").asText()).isEqualTo("CONVERSATION_CLOSED");
        assertThat(independent.queryForObject("SELECT status FROM public.conversations WHERE id=?",
                String.class, fixture.conversationId())).isEqualTo("CLOSED");
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        System.out.println("BE16 CLOSED PASS | existing identical 200 | incompatible key 409 | new key CLOSED 409 | state unchanged");
    }

    @Test
    void anotherSenderAndAnInconsistentStoredCustomerHashFailWithoutMutation() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID wrongSender = UUID.randomUUID();
        UUID corrupt = UUID.randomUUID();
        insertFixture(fixture, wrongSender, 1, SenderType.SYSTEM, null);
        String falseHash = "f".repeat(64);
        insertFixture(fixture, corrupt, 2, SenderType.CUSTOMER, falseHash);
        setFixtureCounter(fixture, 2);

        assertThat(send(fixture, wrongSender, CONTENT, 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        var error = send(fixture, corrupt, CONTENT, 500);
        assertThat(error.path("code").asText()).isEqualTo("INTERNAL_ERROR");
        assertThat(error.toString()).doesNotContain(falseHash, fixture.token(), "messageId");
        assertThat(counter(fixture)).isEqualTo(2);
        assertThat(sequences(fixture)).containsExactly(1L, 2L);
        assertThat(independent.queryForObject("SELECT request_payload_hash FROM public.messages WHERE client_message_id=?",
                String.class, corrupt)).isEqualTo(falseHash);
        System.out.println("BE16 DATA INTEGRITY PASS | wrong sender 409 | inconsistent stored hash sanitized 500 | no mutation");
    }

    @Test
    void replayDoesNotRevealExistingMessagesToCrossOwnerMissingInvalidOrExpiredCredentials() throws Exception {
        Fixture owner = fixture(ConversationStatus.BOT_ACTIVE);
        Fixture other = fixture(ConversationStatus.BOT_ACTIVE);
        Fixture expired = fixture(ConversationStatus.CLOSED, true);
        UUID key = UUID.randomUUID();
        var created = send(owner, key, CONTENT, 201);
        insertFixture(expired, key, 1, SenderType.CUSTOMER, CONTENT_HASH);
        setFixtureCounter(expired, 1);
        Map<String, ?> request = Map.of("clientMessageId", key, "content", CONTENT);

        var cross = post(owner.conversationId(), other.token(), request);
        var absent = post(UUID.randomUUID(), other.token(), request);
        assertThat(cross.statusCode()).isEqualTo(404);
        assertThat(absent.statusCode()).isEqualTo(404);
        assertThat(mapper.readTree(cross.body()).path("code")).isEqualTo(mapper.readTree(absent.body()).path("code"));
        assertThat(mapper.readTree(cross.body()).path("message")).isEqualTo(mapper.readTree(absent.body()).path("message"));
        var missing = post(owner.conversationId(), null, request);
        var invalid = post(owner.conversationId(), "A".repeat(43), request);
        var expiredReplay = post(expired.conversationId(), expired.token(), request);
        for (var response : List.of(missing, invalid, expiredReplay)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.headers().firstValue(HttpHeaders.WWW_AUTHENTICATE)).contains("Guest");
        }
        assertThat(mapper.readTree(missing.body()).path("code").asText()).isEqualTo("UNAUTHENTICATED");
        assertThat(mapper.readTree(invalid.body()).path("code").asText()).isEqualTo("UNAUTHENTICATED");
        assertThat(mapper.readTree(expiredReplay.body()).path("code").asText()).isEqualTo("SESSION_EXPIRED");
        for (var response : List.of(cross, absent, missing, invalid, expiredReplay)) {
            var error = mapper.readTree(response.body());
            assertThat(error.size()).isEqualTo(4);
            assertThat(error.toString()).doesNotContain(created.path("messageId").asText(), CONTENT_HASH,
                    owner.token(), other.token(), expired.token(), "sequenceNo", "senderType", "\"content\"");
        }
        assertThat(counter(owner)).isEqualTo(1);
        assertThat(sequences(owner)).containsExactly(1L);
        assertThat(counter(expired)).isEqualTo(1);
        assertThat(sequences(expired)).containsExactly(1L);
        assertThat(counter(other)).isZero();
        System.out.println("BE16 REPLAY ACL PASS | cross-owner 404 | no or invalid token 401 | expired token 401 | no data or mutation");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sameKeyRaceCreatesOneWinner(boolean varyPayload) throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID key = UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3);
             var holder = Be43PostgresTarget.enabled() ? fixtures.getDataSource().getConnection() : null) {
            int holderPid = holder == null ? -1 : holdConversation(holder, fixture.conversationId());
            List<Future<HttpResponse<byte[]>>> requests = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                String content = varyPayload && i % 2 == 0 ? "Competing payload" : CONTENT;
                requests.add(pool.submit(concurrent(ready, start,
                        () -> post(fixture.conversationId(), fixture.token(), Map.of("clientMessageId", key, "content", content)))));
            }
            boolean allWorkersReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(allWorkersReady).isTrue();
            if (holder != null) {
                try {
                    awaitBlockedRequests(holderPid, 2);
                } finally {
                    holder.rollback();
                }
            }
            List<HttpResponse<byte[]>> responses = new ArrayList<>();
            for (var request : requests) responses.add(request.get(15, TimeUnit.SECONDS));
            var statuses = responses.stream().map(HttpResponse::statusCode).toList();
            assertThat(statuses).containsOnly(201, 200, varyPayload ? 409 : 200);
            assertThat(statuses.stream().filter(code -> code == 201)).hasSize(1);
            assertThat(statuses.stream().filter(code -> code == 200)).hasSize(varyPayload ? 4 : 9);
            assertThat(statuses.stream().filter(code -> code == 409)).hasSize(varyPayload ? 5 : 0);
            var created = responses.stream().filter(response -> response.statusCode() == 201).findFirst().orElseThrow();
            var winningAck = mapper.readTree(created.body());
            for (var response : responses) {
                var body = mapper.readTree(response.body());
                if (response.statusCode() == 409) {
                    assertThat(body.path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
                } else {
                    assertThat(body).isEqualTo(winningAck);
                }
            }
            assertThat(winningAck.path("sequenceNo").asText()).isEqualTo("1");
            assertThat(independent.queryForObject("SELECT id FROM public.messages WHERE conversation_id=? AND client_message_id=?",
                    UUID.class, fixture.conversationId(), key).toString()).isEqualTo(winningAck.path("messageId").asText());
            if (Be43PostgresTarget.enabled()) {
                assertThat(events.customers(fixture.conversationId())).singleElement().satisfies(event -> {
                    assertThat(event.messageId().toString()).isEqualTo(winningAck.path("messageId").asText());
                    assertThat(event.sequenceNo()).isEqualTo(1);
                });
                System.out.println("BE43 KEY RACE PASS | observable PostgreSQL contention | exactly one stored event");
            }
        }
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        System.out.printf("BE16 KEY RACE PASS | %s | one committed CUSTOMER row and counter 1%n",
                varyPayload ? "201x1 200x4 409x5" : "201x1 200x9");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = Be43PostgresTarget.OPT_IN, matches = "true")
    void boundedGuestRequestsPreserveCommittedStateAndRequestId() throws Exception {
        String sessionsPath = "/api/v1/guest-sessions";
        long previousSessions = rowCount("SELECT count(id) FROM public.customer_sessions");
        long previousConversations = rowCount("SELECT count(id) FROM public.conversations");
        var opened = chunkedPost(sessionsPath, null, "{}", 1_024);
        assertThat(opened.statusCode()).isEqualTo(201);
        var session = mapper.readTree(opened.body());
        var conversation = UUID.fromString(session.path("conversationId").asText());
        String auth = "Guest " + session.path("sessionToken").asText();
        assertThat(fixtures.queryForMap("""
                SELECT c.status, c.last_message_seq, s.created_at AS session_created_at, s.expires_at
                FROM public.conversations c JOIN public.customer_sessions s ON s.id=c.customer_session_id
                WHERE c.id=?
                """, conversation)).containsEntry("status", "BOT_ACTIVE").containsEntry("last_message_seq", 0L)
                .containsEntry("session_created_at", java.sql.Timestamp.from(java.time.Instant.parse(session.path("createdAt").asText())))
                .containsEntry("expires_at", java.sql.Timestamp.from(java.time.Instant.parse(session.path("expiresAt").asText())));

        assertOversized(chunkedPost(sessionsPath, null, "{}", 1_025));
        assertThat(rowCount("SELECT count(id) FROM public.customer_sessions")).isEqualTo(previousSessions + 1);
        assertThat(rowCount("SELECT count(id) FROM public.conversations")).isEqualTo(previousConversations + 1);

        String messagesPath = "/api/v1/conversations/" + conversation + "/messages";
        UUID key = UUID.randomUUID();
        var created = chunkedPost(messagesPath, auth,
                mapper.writeValueAsString(Map.of("clientMessageId", key, "content", "Synthetic chunked fixture")), 65_536);
        assertThat(created.statusCode()).isEqualTo(201);
        var ack = mapper.readTree(created.body());
        assertThat(ack.path("sequenceNo").asText()).isEqualTo("1");
        assertOversized(chunkedPost(messagesPath, auth, mapper.writeValueAsString(Map.of(
                "clientMessageId", UUID.randomUUID(), "content", "Synthetic oversized fixture")), 65_537));
        assertThat(fixtures.queryForList("""
                SELECT id,client_message_id,sequence_no,sender_type,content
                FROM public.messages WHERE conversation_id=?
                """, conversation)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("id", UUID.fromString(ack.path("messageId").asText()))
                .containsEntry("client_message_id", key).containsEntry("sequence_no", 1L)
                .containsEntry("sender_type", "CUSTOMER").containsEntry("content", "Synthetic chunked fixture"));
        assertThat(fixtures.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?",
                Long.class, conversation)).isEqualTo(1);
        assertThat(events.customers(conversation)).hasSize(1);

        var history = client.send(HttpRequest.newBuilder(uri(messagesPath + "?afterSeq=0&pageSize=1"))
                .timeout(Duration.ofSeconds(12)).header(HttpHeaders.AUTHORIZATION, auth).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(history.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(history.body()).path("messages").get(0)).isEqualTo(ack);
        System.out.println("BE43 HTTP PASS | chunked 1024/1025 and 65536/65537 | one request ID | committed history unchanged");
    }

    private long rowCount(String query) {
        return fixtures.queryForObject(query, Long.class);
    }

    private HttpResponse<byte[]> chunkedPost(String path, String auth, String json, int size) throws Exception {
        int jsonSize = json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        var bytes = (json + " ".repeat(size - jsonSize)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var body = HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes));
        assertThat(body.contentLength()).isEqualTo(-1);
        var request = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(12))
                .version(HttpClient.Version.HTTP_1_1).header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header("X-Request-ID", UUID.randomUUID().toString()).POST(body);
        if (auth != null) request.header(HttpHeaders.AUTHORIZATION, auth);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private void assertOversized(HttpResponse<byte[]> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(400);
        var error = mapper.readTree(response.body());
        assertThat(error.path("code").asText()).isEqualTo("VALIDATION_ERROR");
        var requestId = response.request().headers().firstValue("X-Request-ID").orElseThrow();
        assertThat(response.headers().allValues("X-Request-ID")).containsExactly(requestId);
        assertThat(error.path("requestId").asText()).isEqualTo(requestId);
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    @Test
    void realSequenceInsertFailureRollsBackAndDoesNotBecomeAnIdempotencyConflict() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        insertFixture(fixture, UUID.randomUUID(), 1, SenderType.SYSTEM, null);
        UUID key = UUID.randomUUID();
        assertThat(send(fixture, key, CONTENT, 500).path("code").asText()).isEqualTo("INTERNAL_ERROR");
        assertThat(counter(fixture)).isZero();
        assertThat(sequences(fixture)).containsExactly(1L);
        assertThat(independent.queryForObject("SELECT count(*) FROM public.messages WHERE client_message_id=?",
                Long.class, key)).isZero();

        // Restore consistency of the deliberately malformed disposable fixture before retrying.
        setFixtureCounter(fixture, 1);
        assertThat(send(fixture, key, CONTENT, 201).path("sequenceNo").asText()).isEqualTo("2");
        assertThat(counter(fixture)).isEqualTo(2);
        assertThat(sequences(fixture)).containsExactly(1L, 2L);
        System.out.println("BE16 ROLLBACK PASS | real non-key INSERT failure | counter restored to 0 | no partial row | retry succeeds after fixture repair");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aWaitingRetrySeesOnlyTheOutcomeOfTheFirstTransaction(boolean commit) throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID key = UUID.randomUUID();
        try (var executor = Executors.newSingleThreadExecutor();
             var holder = independent.getDataSource().getConnection()) {
            holder.setAutoCommit(false);
            int holderPid;
            try (var statement = holder.createStatement(); var result = statement.executeQuery("SELECT pg_backend_pid()")) {
                assertThat(result.next()).isTrue();
                holderPid = result.getInt(1);
            }
            try (var update = holder.prepareStatement("UPDATE public.conversations SET last_message_seq=1 WHERE id=?")) {
                update.setObject(1, fixture.conversationId());
                assertThat(update.executeUpdate()).isEqualTo(1);
            }
            UUID uncommittedId = insertCustomer(holder, fixture, key, 1);
            var retry = executor.submit(() -> send(fixture, key, CONTENT, commit ? 200 : 201));
            awaitBlockedBy(holderPid);
            if (commit) {
                holder.commit();
            } else {
                assertThatThrownBy(() -> insertCustomer(holder, fixture, key, 2))
                        .isInstanceOfSatisfying(SQLException.class, error -> assertThat(error.getSQLState()).isEqualTo("23505"));
                holder.rollback();
            }
            var ack = retry.get(10, TimeUnit.SECONDS);
            UUID id = UUID.fromString(ack.path("messageId").asText());
            assertThat(id.equals(uncommittedId)).isEqualTo(commit);
            assertThat(ack.path("sequenceNo").asText()).isEqualTo("1");
            assertThat(independent.queryForObject("SELECT id FROM public.messages WHERE conversation_id=? AND client_message_id=?",
                    UUID.class, fixture.conversationId(), key)).isEqualTo(id);
        }
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        System.out.printf("BE16 WAITING RETRY PASS | first transaction %s | waiting request %s seq=1 | committed counter=1%n",
                commit ? "committed" : "rolled back after 23505", commit ? "replayed 200" : "created 201");
    }

    private static int holdConversation(Connection holder, UUID conversationId) throws SQLException {
        holder.setAutoCommit(false);
        try (var statement = holder.prepareStatement("SELECT pg_backend_pid() FROM public.conversations WHERE id=? FOR NO KEY UPDATE")) {
            statement.setObject(1, conversationId);
            try (var result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getInt(1);
            }
        }
    }

    private void awaitBlockedBy(int holderPid) {
        awaitBlockedRequests(holderPid, 1);
    }

    private void awaitBlockedRequests(int holderPid, int minimumWaiters) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(independent.queryForObject("""
                    SELECT count(*) >= ? AND coalesce(bool_or(?=ANY(blockers)),false)
                    FROM (
                        SELECT pg_blocking_pids(pid) AS blockers
                        FROM pg_stat_activity WHERE datname=current_database() AND usename=current_user
                    ) waiting WHERE cardinality(blockers)>0
                    """, Boolean.class, minimumWaiters, holderPid))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("HTTP retry never reached the held PostgreSQL row lock");
    }

    private UUID insertCustomer(Connection connection, Fixture fixture, UUID key, long sequence) throws SQLException {
        try (var insert = connection.prepareStatement(INSERT_FIXTURE)) {
            insert.setObject(1, fixture.conversationId());
            insert.setObject(2, key);
            insert.setLong(3, sequence);
            insert.setString(4, SenderType.CUSTOMER.name());
            insert.setString(5, CONTENT);
            insert.setString(6, CONTENT_HASH);
            try (var result = insert.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getObject(1, UUID.class);
            }
        }
    }

    @Test
    void concurrentSendsKeepContiguousAndIndependentSequences() throws Exception {
        Fixture a = fixture(ConversationStatus.BOT_ACTIVE);
        Fixture b = fixture(ConversationStatus.BOT_ACTIVE);
        UUID firstId = UUID.randomUUID();
        CountDownLatch firstCommitted = new CountDownLatch(1);
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3)) {
            List<Future<JsonNode>> results = new ArrayList<>();
            results.add(pool.submit(concurrent(ready, start, () -> {
                var ack = send(a, firstId, "Concurrent A", 201);
                firstCommitted.countDown();
                return ack;
            })));
            results.add(pool.submit(concurrent(ready, start, () -> send(a, UUID.randomUUID(), "Concurrent A", 201))));
            var firstB = pool.submit(concurrent(ready, start, () -> send(b, firstId, "Concurrent B", 201)));
            var duplicate = pool.submit(concurrent(ready, start, () -> {
                if (!firstCommitted.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("First message did not commit");
                return send(a, firstId, "Concurrent A", 200);
            }));
            for (int i = 2; i < 10; i++) {
                results.add(pool.submit(concurrent(ready, start, () -> send(a, UUID.randomUUID(), "Concurrent A", 201))));
            }
            var conflict = pool.submit(concurrent(ready, start, () -> {
                if (!firstCommitted.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("First message did not commit");
                return send(a, firstId, "Different content", 409);
            }));
            var secondB = pool.submit(concurrent(ready, start, () -> send(b, UUID.randomUUID(), "Concurrent B", 201)));
            boolean allWorkersReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(allWorkersReady).isTrue();
            List<Long> aAcks = new ArrayList<>();
            for (Future<JsonNode> result : results) {
                aAcks.add(Long.parseLong(result.get(15, TimeUnit.SECONDS).path("sequenceNo").asText()));
            }
            assertThat(duplicate.get(15, TimeUnit.SECONDS)).isEqualTo(results.getFirst().get(15, TimeUnit.SECONDS));
            assertThat(conflict.get(15, TimeUnit.SECONDS).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
            assertThat(aAcks).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
            assertThat(List.of(firstB.get(15, TimeUnit.SECONDS).path("sequenceNo").asText(),
                    secondB.get(15, TimeUnit.SECONDS).path("sequenceNo").asText())).containsExactlyInAnyOrder("1", "2");
        }
        assertThat(sequences(a)).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
        assertThat(sequences(b)).containsExactly(1L, 2L);
        assertThat(counter(a)).isEqualTo(10);
        assertThat(counter(b)).isEqualTo(2);
        assertCustomerOnly(a, 10);
        assertCustomerOnly(b, 2);
        System.out.println("BE16 MIXED PASS | 10 new keys, identical 200, incompatible 409 | sequences 1..10 counter=10 | same key in independent conversation 1..2 counter=2");
    }

    private static <T> Callable<T> concurrent(CountDownLatch ready, CountDownLatch start, Callable<T> send) {
        return () -> {
            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent fixture did not start");
            return send.call();
        };
    }

    private JsonNode send(Fixture fixture, UUID clientId, String content, int expectedStatus) throws Exception {
        return http(fixture.conversationId(), fixture.token(), clientId, content, expectedStatus);
    }

    private JsonNode http(UUID id, String token, UUID clientId, String content, int expectedStatus) throws Exception {
        var response = post(id, token, Map.of("clientMessageId", clientId, "content", content));
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        var json = mapper.readTree(response.body());
        if (expectedStatus == 201 || expectedStatus == 200) {
            assertThat(json.path("senderType").asText()).isEqualTo("CUSTOMER");
            assertThat(json.size()).isEqualTo(8);
            assertThat(json.toString()).doesNotContain(token, CONTENT_HASH, "requestPayloadHash");
        }
        return json;
    }

    private HttpResponse<byte[]> post(UUID id, String token, Map<String, ?> input) throws Exception {
        return post(id, token, mapper.writeValueAsBytes(input));
    }

    private HttpResponse<byte[]> post(UUID id, String token, byte[] input) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations/" + id + "/messages"))
                .timeout(Duration.ofSeconds(12))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(input));
        if (token != null) request.header(HttpHeaders.AUTHORIZATION, "Guest " + token);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private Fixture fixture(ConversationStatus status) {
        return fixture(status, false);
    }

    private Fixture fixture(ConversationStatus status, boolean expired) {
        var issued = tokens.issue();
        CustomerSession session = new CustomerSession();
        session.setPublicTokenHash(issued.tokenHash());
        session.setCreatedAt(expired ? issued.createdAt().minus(3, ChronoUnit.HOURS) : issued.createdAt());
        session.setExpiresAt(expired ? issued.createdAt().minus(1, ChronoUnit.HOURS) : issued.expiresAt());
        sessions.saveAndFlush(session);
        Conversation conversation = new Conversation();
        conversation.setCustomerSessionId(session.getId());
        conversation.setStatus(status);
        if (status == ConversationStatus.AGENT_ACTIVE) {
            UUID staffId = fixtures.queryForObject("""
                    INSERT INTO public.staff_users (email,password_hash,role) VALUES (?, 'test-fixture', 'STAFF') RETURNING id
                    """, UUID.class, UUID.randomUUID() + "@example.invalid");
            conversation.setAssignedStaffId(staffId);
        }
        conversations.saveAndFlush(conversation);
        return new Fixture(issued.rawToken(), session.getId(), conversation.getId());
    }

    private UUID insertFixture(Fixture fixture, UUID key, long sequence, SenderType sender, String hash) {
        return independent.queryForObject(INSERT_FIXTURE, UUID.class, fixture.conversationId(), key, sequence,
                sender.name(), CONTENT, hash);
    }

    private void setFixtureCounter(Fixture fixture, long sequence) {
        assertThat(independent.update("UPDATE public.conversations SET last_message_seq=? WHERE id=?",
                sequence, fixture.conversationId())).isEqualTo(1);
    }

    private long counter(Fixture fixture) {
        return independent.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, fixture.conversationId());
    }

    private List<Long> sequences(Fixture fixture) {
        return independent.queryForList("SELECT sequence_no FROM public.messages WHERE conversation_id=? ORDER BY sequence_no",
                Long.class, fixture.conversationId());
    }

    private void assertCustomerOnly(Fixture fixture, int expectedCount) {
        assertThat(independent.queryForList("SELECT sender_type FROM public.messages WHERE conversation_id=?", String.class, fixture.conversationId()))
                .hasSize(expectedCount).containsOnly("CUSTOMER");
    }

    private record Fixture(String token, UUID sessionId, UUID conversationId) {
        @Override public String toString() { return "Fixture[redacted]"; }
    }
}
