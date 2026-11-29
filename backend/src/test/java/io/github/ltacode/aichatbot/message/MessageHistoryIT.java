package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"chatbot.guest.ttl=PT2H", "logging.level.org.hibernate.SQL=DEBUG"})
@ActiveProfiles("test")
class MessageHistoryIT {
    private static final boolean BE27 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be27_it".equals(System.getenv("DB_URL"));
    private static final boolean BE28 = "jdbc:postgresql://127.0.0.1:5432/ai_chatbot_be28_it".equals(System.getenv("DB_URL"));
    private static final String DATABASE = BE28 ? "ai_chatbot_be28_it" : BE27 ? "ai_chatbot_be27_it" : "ai_chatbot_be17_it";
    private static final String ROLE = DATABASE + "_app";
    private static final String TEXT = "  Hỏi về tai nghe 🎧\n";
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-11-29T00:00:00Z");

    @Autowired private Environment environment;
    @Autowired private ObjectMapper mapper;
    @Autowired private MessageHistoryService history;
    @Autowired private GuestTokenService tokens;
    @LocalServerPort private int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private JdbcTemplate db;
    private JdbcTemplate fixtures;

    @BeforeEach
    void guardDisposableFixtureTarget() {
        String url = "jdbc:postgresql://127.0.0.1:5432/" + DATABASE;
        assertThat(environment.getRequiredProperty("DB_URL")).isEqualTo(url);
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo(ROLE);
        db = new JdbcTemplate(new DriverManagerDataSource(url, ROLE, environment.getRequiredProperty("DB_PASSWORD")));
        assertThat(db.queryForObject("""
                SELECT current_database()=? AND current_user=? AND session_user=current_user
                    AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=5432
                    AND has_column_privilege(current_user,'public.messages','id','SELECT')
                    AND NOT has_table_privilege(current_user,'public.messages','UPDATE')
                """, Boolean.class, DATABASE, ROLE)).isTrue();
        fixtures = db;
        if (BE27 || BE28) {
            String fixturePrefix = BE28 ? "BE28_FIXTURE_" : "BE27_FIXTURE_";
            String fixtureRole = environment.getRequiredProperty(fixturePrefix + "USERNAME");
            assertThat(fixtureRole).isEqualTo(DATABASE + "_fixture");
            fixtures = new JdbcTemplate(new DriverManagerDataSource(url, fixtureRole,
                    environment.getRequiredProperty(fixturePrefix + "PASSWORD")));
            assertThat(fixtures.queryForObject("""
                    SELECT current_database()=? AND current_user=? AND session_user=current_user
                        AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=5432
                    """, Boolean.class, DATABASE, fixtureRole)).isTrue();
        }
    }

    @Test
    void guestRestFlowPaginatesExactlyOnceAndRecoversAfterNewCommit() throws Exception {
        Guest guest = createGuest();
        Guest other = createGuest();
        assertThat(page(guest, "")).isEqualTo(mapper.readTree("{\"messages\":[],\"nextSeq\":\"0\",\"hasMore\":false}"));

        UUID firstKey = UUID.randomUUID();
        JsonNode first = send(guest, firstKey, TEXT, 201);
        JsonNode second = send(guest, UUID.randomUUID(), "Tin nhắn thứ hai", 201);
        assertThat(first.path("sequenceNo").asText()).isEqualTo("1");
        assertThat(second.path("sequenceNo").asText()).isEqualTo("2");
        assertThat(send(guest, firstKey, TEXT, 200)).isEqualTo(first);
        assertThat(send(guest, firstKey, TEXT + "x", 409).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        send(other, UUID.randomUUID(), "Conversation khác", 201);

        var initial = page(guest, "?afterSeq=0&pageSize=1");
        assertPage(initial, "1", true, "1");
        assertThat(initial.path("messages").get(0)).isEqualTo(first);
        var next = page(guest, "?afterSeq=" + initial.path("nextSeq").asText() + "&pageSize=1");
        assertPage(next, "2", false, "2");
        assertThat(next.path("messages").get(0)).isEqualTo(second);
        String saved = next.path("nextSeq").asText();
        assertPage(page(guest, "?afterSeq=" + saved), saved, false);
        var third = send(guest, UUID.randomUUID(), "Khôi phục qua cursor", 201);
        assertThat(third.path("sequenceNo").asText()).isEqualTo("3");
        var recovered = page(guest, "?afterSeq=" + saved);
        assertPage(recovered, "3", false, "3");
        assertThat(recovered.path("messages").get(0)).isEqualTo(third);
        assertThat(get(other.conversationId(), guest.token(), "").statusCode()).isEqualTo(404);
        assertThat(get(guest.conversationId(), other.token(), "").statusCode()).isEqualTo(404);
        assertThat(db.queryForObject("SELECT count(*) FROM public.messages WHERE conversation_id=?",
                Long.class, guest.conversationId())).isEqualTo(3);
        System.out.println("BE17 G3 PASS | session 201 | send 201 seq 1,2 | replay 200 | conflict 409 | history 1 then 2 | recovery seq 3 | cross-owner 404");
    }

    @Test
    void cursorUsesBigintAscendingWithGapsEqualTimestampsAndAllSenderTypes() throws Exception {
        var guest = fixture(ConversationStatus.AGENT_ACTIVE, false);
        long big = 9_007_199_254_740_993L;
        UUID staff = db.queryForObject("SELECT assigned_staff_id FROM public.conversations WHERE id=?", UUID.class, guest.conversationId());
        UUID customer = addMessage(guest, 2, SenderType.CUSTOMER, null, null);
        addMessage(guest, Long.MAX_VALUE, SenderType.SYSTEM, null, null);
        addMessage(guest, big + 2, SenderType.STAFF, staff, customer);
        UUID bot = addMessage(guest, big, SenderType.BOT, null, customer);
        setCounter(guest, Long.MAX_VALUE);

        var first = page(guest, "?pageSize=2");
        assertPage(first, Long.toString(big), true, "2", Long.toString(big));
        assertThat(first.path("messages").get(0).path("repliedToMessageId").isNull()).isTrue();
        assertThat(first.path("messages").get(1).path("messageId").asText()).isEqualTo(bot.toString());
        assertThat(first.path("messages").get(1).path("repliedToMessageId").asText()).isEqualTo(customer.toString());
        var last = page(guest, "?afterSeq=" + big + "&pageSize=2");
        assertPage(last, Long.toString(Long.MAX_VALUE), false, Long.toString(big + 2), Long.toString(Long.MAX_VALUE));
        assertThat(last.path("messages").get(0).path("senderType").asText()).isEqualTo("STAFF");
        assertThat(last.path("messages").get(1).path("senderType").asText()).isEqualTo("SYSTEM");
        for (var result : new JsonNode[] {first, last}) {
            for (var item : result.path("messages")) {
                assertThat(item.size()).isEqualTo(8);
                assertThat(item.path("createdAt").asText()).isEqualTo("2026-11-29T00:00:00Z");
                assertThat(item.path("content").asText()).isEqualTo(TEXT);
                assertThat(item.toString()).doesNotContain("requestPayloadHash", "senderStaffUserId", "customerSessionId", guest.token());
            }
        }
        assertPage(page(guest, "?afterSeq=" + Long.MAX_VALUE), Long.toString(Long.MAX_VALUE), false);
        assertThat(counter(guest)).isEqualTo(Long.MAX_VALUE);
        System.out.println("BE17 BIGINT PASS | ascending numeric order with equal timestamps and gaps | exact JS-unsafe decimal cursor | all four sender types");
    }

    @Test
    void enforcesDefaultAndMaximumAndUsesOnlyAnExtraRowForLookahead() throws Exception {
        Guest guest = createGuest();
        assertThat(db.update("""
                INSERT INTO public.messages (conversation_id,client_message_id,sequence_no,sender_type,content)
                SELECT ?,gen_random_uuid(),seq,'SYSTEM','Fixture' FROM generate_series(1,101) AS seq
                """, guest.conversationId())).isEqualTo(101);
        setCounter(guest, 101);
        var defaultPage = page(guest, "");
        assertThat(defaultPage.path("messages").size()).isEqualTo(50);
        assertThat(defaultPage.path("nextSeq").asText()).isEqualTo("50");
        assertThat(defaultPage.path("hasMore").asBoolean()).isTrue();
        var maximum = page(guest, "?pageSize=100");
        assertThat(maximum.path("messages").size()).isEqualTo(100);
        assertThat(maximum.path("hasMore").asBoolean()).isTrue();
        assertThat(maximum.path("nextSeq").asText()).isEqualTo("100");
        assertPage(page(guest, "?afterSeq=100&pageSize=1"), "101", false, "101");
        assertPage(page(guest, "?afterSeq=999"), "999", false);
        for (String query : new String[] {"?pageSize=0", "?pageSize=101", "?pageSize=2147483647", "?afterSeq=9223372036854775808",
                "?afterSeq=0&afterSeq=0", "?pageSize=1&pageSize=1", "?sessionId=forged"}) {
            assertThat(get(guest.conversationId(), guest.token(), query).statusCode()).isEqualTo(400);
        }
        assertThat(counter(guest)).isEqualTo(101);
        System.out.println("BE17 BOUNDS PASS | default 50 | max 100 with next row 101 | empty preserves supplied cursor");
    }

    @ParameterizedTest
    @EnumSource(ConversationStatus.class)
    void readsOwnedConversationInEachStateWithoutMutatingStateCounterOrExpiry(ConversationStatus state) throws Exception {
        var guest = fixture(state, false);
        addMessage(guest, 1, SenderType.SYSTEM, null, null);
        setCounter(guest, 1);
        String before = snapshot(guest);
        assertPage(page(guest, "?pageSize=2"), "1", false, "1");
        assertThat(snapshot(guest)).isEqualTo(before);
        System.out.printf("BE17 STATE PASS | %s | history 200 | conversation and expiry unchanged%n", state);
    }

    @Test
    void unauthorizedAndExpiredRequestsCannotReadExistingHistory() throws Exception {
        var guest = fixture(ConversationStatus.CLOSED, false);
        var other = fixture(ConversationStatus.BOT_ACTIVE, false);
        var expired = fixture(ConversationStatus.CLOSED, true);
        addMessage(guest, 1, SenderType.SYSTEM, null, null);
        addMessage(expired, 1, SenderType.SYSTEM, null, null);
        setCounter(guest, 1);
        setCounter(expired, 1);

        var wrong = get(guest.conversationId(), other.token(), "");
        var missing = get(UUID.randomUUID(), other.token(), "");
        assertThat(wrong.statusCode()).isEqualTo(404);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(mapper.readTree(wrong.body()).path("code")).isEqualTo(mapper.readTree(missing.body()).path("code"));
        assertThat(mapper.readTree(wrong.body()).path("message")).isEqualTo(mapper.readTree(missing.body()).path("message"));
        assertThatThrownBy(() -> history.read(guest.conversationId(), new GuestPrincipal(other.sessionId()), 0, 10))
                .isInstanceOf(MessageHistoryService.ConversationNotFound.class);

        assertUnauthorized(get(guest.conversationId(), null, ""), "UNAUTHENTICATED");
        assertUnauthorized(get(guest.conversationId(), "A".repeat(43), ""), "UNAUTHENTICATED");
        assertUnauthorized(get(expired.conversationId(), expired.token(), ""), "SESSION_EXPIRED");
        assertUnauthorized(exchange("GET", path(guest.conversationId()), null, "Bearer staff-fixture"), "UNAUTHENTICATED");
        JsonNode denial = mapper.readTree(wrong.body());
        assertThat(denial.size()).isEqualTo(4);
        assertThat(denial.toString()).doesNotContain("messages", "nextSeq", guest.token());
        System.out.println("BE17 ACL PASS | cross-owner and missing equivalent 404 | invalid, expired and unsupported staff 401 | scoped direct service");
    }

    @Test
    void readsOnlyCommittedRowsWhileWriteTransactionHoldsTheConversation() throws Exception {
        var guest = createGuest();
        send(guest, UUID.randomUUID(), TEXT, 201);
        String saved = page(guest, "").path("nextSeq").asText();
        try (Connection writer = db.getDataSource().getConnection()) {
            writer.setAutoCommit(false);
            stageMessage(writer, guest, 2);
            assertPage(page(guest, "?afterSeq=" + saved), "1", false);
            writer.commit();
            assertPage(page(guest, "?afterSeq=" + saved), "2", false, "2");
            stageMessage(writer, guest, 3);
            assertPage(page(guest, "?afterSeq=2"), "2", false);
            writer.rollback();
            assertPage(page(guest, "?afterSeq=2"), "2", false);
        }
        assertThat(counter(guest)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT count(*) FROM public.messages WHERE conversation_id=?",
                Long.class, guest.conversationId())).isEqualTo(2);
        System.out.println("BE17 VISIBILITY PASS | reads finish while writer holds row lock | commit recovered | rollback excluded");
    }

    private void stageMessage(Connection writer, Guest guest, long seq) throws SQLException {
        try (var counter = writer.prepareStatement("UPDATE public.conversations SET last_message_seq=? WHERE id=?");
             var insert = writer.prepareStatement("""
                     INSERT INTO public.messages (conversation_id,client_message_id,sequence_no,sender_type,content)
                     VALUES (?,?,?,'SYSTEM','Fixture')
                     """)) {
            counter.setLong(1, seq);
            counter.setObject(2, guest.conversationId());
            assertThat(counter.executeUpdate()).isEqualTo(1);
            insert.setObject(1, guest.conversationId());
            insert.setObject(2, UUID.randomUUID());
            insert.setLong(3, seq);
            assertThat(insert.executeUpdate()).isEqualTo(1);
        }
    }

    private static void assertPage(JsonNode page, String next, boolean more, String... sequences) {
        assertThat(page.size()).isEqualTo(3);
        assertThat(page.path("nextSeq").isTextual()).isTrue();
        assertThat(page.path("nextSeq").asText()).isEqualTo(next);
        assertThat(page.path("hasMore").isBoolean()).isTrue();
        assertThat(page.path("hasMore").asBoolean()).isEqualTo(more);
        assertThat(page.path("messages").isArray()).isTrue();
        assertThat(page.path("messages")).extracting(row -> row.path("sequenceNo").textValue()).containsExactly(sequences);
    }

    private void assertUnauthorized(HttpResponse<byte[]> response, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue(HttpHeaders.WWW_AUTHENTICATE)).contains("Guest");
        assertThat(mapper.readTree(response.body()).path("code").asText()).isEqualTo(code);
    }

    private Guest createGuest() throws Exception {
        var response = exchange("POST", "/api/v1/guest-sessions", Map.of(), null);
        assertThat(response.statusCode()).isEqualTo(201);
        var json = mapper.readTree(response.body());
        return new Guest(UUID.fromString(json.path("conversationId").asText()), null, json.path("sessionToken").asText());
    }

    private Guest fixture(ConversationStatus state, boolean expired) {
        var issued = tokens.issue();
        UUID session = fixtures.queryForObject("""
                INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) VALUES (?,?,?) RETURNING id
                """, UUID.class, issued.tokenHash(), OffsetDateTime.ofInstant(issued.createdAt().minus(3, ChronoUnit.HOURS), CREATED.getOffset()),
                OffsetDateTime.ofInstant(expired ? issued.createdAt().minus(1, ChronoUnit.HOURS) : issued.expiresAt(), CREATED.getOffset()));
        UUID staff = state == ConversationStatus.AGENT_ACTIVE ? fixtures.queryForObject("""
                INSERT INTO public.staff_users(email,password_hash,role) VALUES (?,'fixture','STAFF') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@example.invalid") : null;
        UUID conversation = fixtures.queryForObject("""
                INSERT INTO public.conversations(customer_session_id,assigned_staff_id,status) VALUES (?,?,?) RETURNING id
                """, UUID.class, session, staff, state.name());
        return new Guest(conversation, session, issued.rawToken());
    }

    private UUID addMessage(Guest guest, long seq, SenderType type, UUID staff, UUID reply) {
        return fixtures.queryForObject("""
                INSERT INTO public.messages (conversation_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,
                    replied_to_message_id,content,created_at,request_payload_hash)
                VALUES (?,?,?,?,?,?,?,?,?) RETURNING id
                """, UUID.class, guest.conversationId(), UUID.randomUUID(), seq, type.name(), staff, reply, TEXT, CREATED,
                type == SenderType.CUSTOMER ? "a".repeat(64) : null);
    }

    private void setCounter(Guest guest, long sequence) {
        assertThat(db.update("UPDATE public.conversations SET last_message_seq=? WHERE id=?", sequence, guest.conversationId())).isEqualTo(1);
    }

    private long counter(Guest guest) {
        return db.queryForObject("SELECT last_message_seq FROM public.conversations WHERE id=?", Long.class, guest.conversationId());
    }

    private String snapshot(Guest guest) {
        return db.queryForObject("""
                SELECT to_jsonb(c)::text || s.expires_at::text FROM public.conversations c
                JOIN public.customer_sessions s ON s.id=c.customer_session_id WHERE c.id=?
                """, String.class, guest.conversationId());
    }

    private JsonNode send(Guest guest, UUID key, String content, int expected) throws Exception {
        var response = exchange("POST", path(guest.conversationId()), Map.of("clientMessageId", key, "content", content), "Guest " + guest.token());
        assertThat(response.statusCode()).isEqualTo(expected);
        return mapper.readTree(response.body());
    }

    private JsonNode page(Guest guest, String query) throws Exception {
        var response = get(guest.conversationId(), guest.token(), query);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow()).startsWith("application/json");
        assertThat(response.headers().firstValue("X-Request-ID").map(UUID::fromString)).isPresent();
        return mapper.readTree(response.body());
    }

    private HttpResponse<byte[]> get(UUID conversation, String token, String query) throws Exception {
        return exchange("GET", path(conversation) + query, null, token == null ? null : "Guest " + token);
    }

    private HttpResponse<byte[]> exchange(String method, String path, Map<String, ?> body, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(5));
        if (authorization != null) request.header(HttpHeaders.AUTHORIZATION, authorization);
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header(HttpHeaders.CONTENT_TYPE, "application/json").method(method, HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body)));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String path(UUID id) {
        return "/api/v1/conversations/" + id + "/messages";
    }

    private record Guest(UUID conversationId, UUID sessionId, String token) {
        @Override public String toString() { return "Guest[redacted]"; }
    }
}
