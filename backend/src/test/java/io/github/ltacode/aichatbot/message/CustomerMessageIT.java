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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"chatbot.guest.ttl=PT2H", "logging.level.org.hibernate.SQL=DEBUG"})
@ActiveProfiles("test")
class CustomerMessageIT {
    private static final String DATABASE = "ai_chatbot_be15_it";
    private static final String ROLE = "ai_chatbot_be15_it_app";
    private static final String CONTENT = "  Tiếng Việt 😀\n";

    @Autowired private Environment environment;
    @LocalServerPort private int port;
    @Autowired private ObjectMapper mapper;
    @Autowired private GuestTokenService tokens;
    @Autowired private CustomerSessionRepository sessions;
    @Autowired private ConversationRepository conversations;
    @Autowired private CustomerMessageService service;
    private JdbcTemplate independent;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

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
        assertThat(row.get("request_payload_hash")).isEqualTo("621947e598bf02969482e7fd1afd5b7175c5d2ac1f77ff9215a4361dc8a8ea77");
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).isEqualTo(Instant.parse(first.path("createdAt").asText()));
        assertThat(counter(fixture)).isEqualTo(2);
        assertCustomerOnly(fixture, 2);
        System.out.printf("BE15 DURABLE ACK PASS | state=%s | HTTP 201 | sequences 1,2 | separate physical DB connections%n", state);
    }

    @Test
    void duplicateInsertFailsAtCommitAndDoesNotLeaveAGap() throws Exception {
        Fixture fixture = fixture(ConversationStatus.BOT_ACTIVE);
        UUID duplicate = UUID.randomUUID();
        send(fixture, duplicate, "Fixture A", 201);
        assertThat(send(fixture, duplicate, "Fixture A", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(send(fixture, duplicate, "Fixture changed", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(counter(fixture)).isEqualTo(1);
        assertThat(sequences(fixture)).containsExactly(1L);
        assertThat(send(fixture, UUID.randomUUID(), "Fixture B", 201).path("sequenceNo").asText()).isEqualTo("2");
        assertThat(sequences(fixture)).containsExactly(1L, 2L);
        System.out.println("BE15 ROLLBACK PASS | same/changed duplicate 409 | separate readback counter=1 and one message | next=2");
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
        System.out.println("BE15 DENIAL PASS | CLOSED 409, cross-owner 404, missing auth 401, forged sender/sequence 400 | no mutations");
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
        System.out.println("BE15 UNICODE PASS | 4000 supplementary scalars saved unchanged | 4001 rejected with no mutation");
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
            var firstB = pool.submit(concurrent(ready, start, () -> send(b, UUID.randomUUID(), "Concurrent B", 201)));
            var duplicate = pool.submit(concurrent(ready, start, () -> {
                if (!firstCommitted.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("First message did not commit");
                return send(a, firstId, "Concurrent A", 409);
            }));
            for (int i = 2; i < 10; i++) {
                results.add(pool.submit(concurrent(ready, start, () -> send(a, UUID.randomUUID(), "Concurrent A", 201))));
            }
            var secondB = pool.submit(concurrent(ready, start, () -> send(b, UUID.randomUUID(), "Concurrent B", 201)));
            boolean allWorkersReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(allWorkersReady).isTrue();
            List<Long> aAcks = new ArrayList<>();
            for (Future<JsonNode> result : results) {
                aAcks.add(Long.parseLong(result.get(15, TimeUnit.SECONDS).path("sequenceNo").asText()));
            }
            assertThat(duplicate.get(15, TimeUnit.SECONDS).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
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
        System.out.println("BE15 CONCURRENCY PASS | 10 same-conversation 201s and one duplicate 409 | sequences 1..10 counter=10 | other conversation 1..2 counter=2");
    }

    private static Callable<JsonNode> concurrent(CountDownLatch ready, CountDownLatch start, Callable<JsonNode> send) {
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
        if (expectedStatus == 201) assertThat(json.path("senderType").asText()).isEqualTo("CUSTOMER");
        return json;
    }

    private HttpResponse<byte[]> post(UUID id, String token, Map<String, ?> input) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations/" + id + "/messages"))
                .timeout(Duration.ofSeconds(12))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(input)));
        if (token != null) request.header(HttpHeaders.AUTHORIZATION, "Guest " + token);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private Fixture fixture(ConversationStatus status) {
        var issued = tokens.issue();
        CustomerSession session = new CustomerSession();
        session.setPublicTokenHash(issued.tokenHash());
        session.setCreatedAt(issued.createdAt());
        session.setExpiresAt(issued.expiresAt());
        sessions.saveAndFlush(session);
        Conversation conversation = new Conversation();
        conversation.setCustomerSessionId(session.getId());
        conversation.setStatus(status);
        if (status == ConversationStatus.AGENT_ACTIVE) {
            UUID staffId = independent.queryForObject("""
                    INSERT INTO public.staff_users (email,password_hash,role) VALUES (?, 'test-fixture', 'STAFF') RETURNING id
                    """, UUID.class, UUID.randomUUID() + "@example.invalid");
            conversation.setAssignedStaffId(staffId);
        }
        conversations.saveAndFlush(conversation);
        return new Fixture(issued.rawToken(), session.getId(), conversation.getId());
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
