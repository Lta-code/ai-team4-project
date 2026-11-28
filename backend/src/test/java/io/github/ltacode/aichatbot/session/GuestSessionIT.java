package io.github.ltacode.aichatbot.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@SpringBootTest(properties = {"chatbot.guest.ttl=PT2H", "logging.level.org.hibernate.SQL=DEBUG"})
@ActiveProfiles("test")
class GuestSessionIT {
    private static final String PATH = "/api/v1/guest-sessions";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Environment environment;
    @Autowired private CustomerSessionRepository sessions;
    @Autowired private GuestTokenService tokens;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoSpyBean private ConversationRepository conversations;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void confirmAuthorizedEmptyFixtureTarget() {
        assertThat(environment.getRequiredProperty("DB_URL")).isEqualTo("jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test");
        assertThat(jdbc.queryForObject("""
                SELECT current_database()='ai_chatbot_test' AND current_user='ai_chatbot_test_app'
                    AND session_user=current_user AND inet_server_addr()='127.0.0.1'::inet
                    AND inet_server_port()=5432 AND current_schema()='public'
                """, Boolean.class)).isTrue();
        assertNoFixtures();
    }

    @Test
    @Transactional
    void anonymousCreationReturns201AndPersistsOnlyDigestAndLinkedConversation() throws Exception {
        var response = mvc.perform(post(PATH)).andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().exists("X-Request-ID"))
                .andReturn().getResponse();
        JsonNode json = mapper.readTree(response.getContentAsByteArray());
        assertThat(json.size()).isEqualTo(5);
        String token = json.path("sessionToken").asText();
        UUID conversationId = UUID.fromString(json.path("conversationId").asText());
        Instant createdAt = Instant.parse(json.path("createdAt").asText());
        Instant expiresAt = Instant.parse(json.path("expiresAt").asText());
        assertThat(json.path("status").asText()).isEqualTo("BOT_ACTIVE");
        assertThat(token.matches("[A-Za-z0-9_-]{43}")).isTrue();
        assertThat(Duration.between(createdAt, expiresAt)).isEqualTo(Duration.ofHours(2));

        entityManager.flush();
        entityManager.clear();
        Conversation conversation = conversations.findById(conversationId).orElseThrow();
        CustomerSession session = sessions.findById(conversation.getCustomerSessionId()).orElseThrow();
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
        assertThat(session.getPublicTokenHash().equals(digest)).isTrue();
        assertThat(session.getPublicTokenHash().equals(token)).isFalse();
        assertThat(session.getCreatedAt()).isEqualTo(createdAt);
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(tokens.validate(token)).contains(session.getId());
        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.BOT_ACTIVE);
        assertThat(conversation.getLastMessageSeq()).isZero();
        assertThat(conversation.getAssignedStaffId()).isNull();
        assertThat(conversation.getCreatedAt()).isEqualTo(createdAt);
        assertThat(conversations.count()).isEqualTo(1);
        assertThat(sessions.count()).isEqualTo(1);

        ObjectNode sanitized = json.deepCopy();
        sanitized.put("sessionToken", "[redacted]");
        System.out.printf("BE13 HTTP %d | response=%s | digest, FK, status and TTL PASS | rollback-scoped fixture%n",
                response.getStatus(), sanitized);
    }

    @Test
    @Transactional
    void independentRequestsProduceDistinctTokensSessionsAndConversations() throws Exception {
        JsonNode first = createFromEmptyJson();
        JsonNode second = createFromEmptyJson();
        entityManager.flush();
        entityManager.clear();

        String firstToken = first.path("sessionToken").asText();
        String secondToken = second.path("sessionToken").asText();
        UUID firstId = UUID.fromString(first.path("conversationId").asText());
        UUID secondId = UUID.fromString(second.path("conversationId").asText());
        UUID firstSession = tokens.validate(firstToken).orElseThrow();
        UUID secondSession = tokens.validate(secondToken).orElseThrow();
        assertThat(firstToken.equals(secondToken)).isFalse();
        assertThat(firstId).isNotEqualTo(secondId);
        assertThat(firstSession).isNotEqualTo(secondSession);
        assertThat(conversations.findById(firstId).orElseThrow().getCustomerSessionId()).isEqualTo(firstSession);
        assertThat(conversations.findById(secondId).orElseThrow().getCustomerSessionId()).isEqualTo(secondSession);
        assertThat(conversations.count()).isEqualTo(2);
        assertThat(sessions.count()).isEqualTo(2);
    }

    @Test
    void postgresConversationCheckFailureRollsBackTheFlushedSessionAndReturnsSanitized500() throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        doAnswer(invocation -> {
            Conversation row = invocation.getArgument(0);
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM public.customer_sessions WHERE id=?",
                    Long.class, row.getCustomerSessionId())).isEqualTo(1L);
            row.setLastMessageSeq(-1L);
            try {
                // Fault injection belongs to the test. The failure comes from PostgreSQL, not a mocked exception.
                entityManager.persist(row);
                entityManager.flush();
            } catch (RuntimeException failure) {
                assertThat(NestedExceptionUtils.getMostSpecificCause(failure)).isInstanceOfSatisfying(
                        PSQLException.class, postgres -> {
                            assertThat(postgres.getSQLState()).isEqualTo("23514");
                            assertThat(postgres.getServerErrorMessage().getConstraint()).isEqualTo("ck_conversations_seq");
                        });
                System.out.println("BE13 PostgreSQL 23514 ck_conversations_seq after session INSERT in the same transaction");
                throw failure;
            }
            throw new AssertionError("Expected PostgreSQL to reject the conversation");
        }).when(conversations).save(any(Conversation.class));

        var response = mvc.perform(post(PATH)).andExpect(status().isInternalServerError())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.sessionToken").doesNotExist())
                .andExpect(jsonPath("$.conversationId").doesNotExist())
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("23514", "ck_conversations_seq", "INSERT", "stackTrace");
        assertCommittedBaseline();
        System.out.printf("BE13 HTTP %d | INTERNAL_ERROR | separate read transaction found 0 sessions and 0 conversations%n",
                response.getStatus());
    }

    @AfterTransaction
    void successfulFixturesAlsoLeaveTheCommittedBaselineEmpty() {
        assertCommittedBaseline();
    }

    private JsonNode createFromEmptyJson() throws Exception {
        return mapper.readTree(mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
    }

    private void assertCommittedBaseline() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        var readback = new TransactionTemplate(transactions);
        readback.setReadOnly(true);
        readback.executeWithoutResult(status -> assertNoFixtures());
    }

    private void assertNoFixtures() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.customer_sessions", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.conversations", Long.class)).isZero();
    }
}
