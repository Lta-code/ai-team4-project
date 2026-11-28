package io.github.ltacode.aichatbot.session;

import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@SpringBootTest(properties = {"chatbot.guest.ttl=PT2H", "logging.level.org.hibernate.SQL=DEBUG"})
@Import({GuestConversationIT.FixedTime.class, GuestConversationIT.Probe.class})
@ActiveProfiles("test")
@Transactional
class GuestConversationIT {
    private static final String ROUTE = "/api/v1/conversations/";
    private static final String PROBE = "/__be14-probe";
    private static final Instant NOW = Instant.parse("2026-11-29T01:02:03.123456Z");
    private static final String REQUEST_ID = "00000001-1111-4111-8111-000000000001";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Environment environment;
    @Autowired private CustomerSessionRepository sessions;
    @Autowired private ConversationRepository conversations;
    @Autowired private GuestTokenService tokens;
    @Autowired private Probe probe;

    private Fixture a;
    private Fixture b;

    @BeforeEach
    void establishTwoIndependentOwnersOnTheAuthorizedTestDatabase() {
        assertThat(environment.getRequiredProperty("DB_URL")).isEqualTo("jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test");
        assertThat(jdbc.queryForObject("""
                SELECT current_database()='ai_chatbot_test' AND current_user='ai_chatbot_test_app'
                    AND session_user=current_user AND inet_server_addr()='127.0.0.1'::inet
                    AND inet_server_port()=5432 AND current_schema()='public'
                """, Boolean.class)).isTrue();
        assertEmptyFixtureTables();
        probe.calls = 0;
        probe.lastSessionId = null;
        a = fixture();
        b = fixture();
    }

    @AfterTransaction
    void fixturesWereRolledBack() {
        assertEmptyFixtureTables();
    }

    @Test
    void persistedOwnersCanAccessOnlyTheirOwnMappedResources() throws Exception {
        var first = mvc.perform(get(path(a)).header(HttpHeaders.AUTHORIZATION, "gUeSt " + a.token()))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
        assertThat(probe.lastSessionId).isEqualTo(a.sessionId());
        assertThat(first.getRequest().getAttribute(GuestPrincipal.REQUEST_ATTRIBUTE)).isNull();

        mvc.perform(get(ROUTE + b.conversationId()).header(HttpHeaders.AUTHORIZATION, "GUEST " + b.token()))
                .andExpect(status().isNoContent());
        assertThat(probe.lastSessionId).isEqualTo(b.sessionId());
        assertThat(probe.calls).isEqualTo(2);
        System.out.println("BE14 OWNERSHIP PASS | gUeSt/GUEST accepted; PostgreSQL scoped lookup allowed both owners; principal cleared");
    }

    @Test
    void crossOwnerReadAndWriteAreDeniedInBothDirectionsBeforeTheHandler() throws Exception {
        denied(mvc.perform(auth(get(path(b)), a)), 404, "NOT_FOUND");
        denied(mvc.perform(auth(get(path(a)), b)), 404, "NOT_FOUND");
        denied(mvc.perform(auth(post(path(b)), a)), 404, "NOT_FOUND");
        denied(mvc.perform(auth(post(path(a)), b)), 404, "NOT_FOUND");
        denied(mvc.perform(auth(patch(path(b)), a)), 404, "NOT_FOUND");
        assertThat(probe.calls).isZero();
        assertThat(conversations.count()).isEqualTo(2);
        System.out.println("BE14 CROSS-OWNER PASS | GET and POST denied both directions; PATCH denied; handler calls=0");
    }

    @Test
    void crossOwnerAndAbsentConversationReturnTheSameErrorWithoutLeakingIdentity() throws Exception {
        var cross = denied(mvc.perform(auth(get(path(b)), a)), 404, "NOT_FOUND").andReturn().getResponse();
        var absent = denied(mvc.perform(auth(get(ROUTE + UUID.randomUUID() + PROBE), a)), 404, "NOT_FOUND")
                .andReturn().getResponse();
        assertThat(cross.getContentAsString().equals(absent.getContentAsString())).isTrue();
        assertThat(cross.getContentAsString().contains(b.sessionId().toString())).isFalse();
        assertThat(cross.getContentAsString().contains(a.token())).isFalse();
        assertThat(cross.getContentAsString().contains(GuestTokenService.hashToken(a.token()))).isFalse();
        assertThat(probe.calls).isZero();
    }

    @Test
    void clientSuppliedIdentityCannotOverrideAuthenticatedOwnership() throws Exception {
        denied(mvc.perform(auth(post(path(b)), a).param("sessionId", b.sessionId().toString())
                .header("X-Guest-Session-Id", b.sessionId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ADMIN\",\"sessionId\":\"" + b.sessionId() + "\"}")), 404, "NOT_FOUND");
        assertThat(probe.calls).isZero();
    }

    @Test
    void authenticatedInvalidConversationIdFailsValidationBeforeTheHandler() throws Exception {
        denied(mvc.perform(auth(get(ROUTE + "1-1-1-1-1" + PROBE), a)), 400, "VALIDATION_ERROR");
        assertThat(probe.calls).isZero();
    }

    @Test
    void missingAndUnknownCredentialsFailWithoutInheritingThePreviousRequestIdentity() throws Exception {
        mvc.perform(auth(get(path(a)), a)).andExpect(status().isNoContent());
        denied(mvc.perform(post(path(a)).header("X-Request-ID", REQUEST_ID)), 401, "UNAUTHENTICATED")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Guest"));
        denied(mvc.perform(get(path(a)).header("X-Request-ID", REQUEST_ID)
                .header(HttpHeaders.AUTHORIZATION, "Guest " + "A".repeat(43))), 401, "UNAUTHENTICATED");
        assertThat(probe.calls).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0})
    void rejectsExpiredCredentialsIncludingTheExactStoredExpiryBoundary(long secondsFromNow) throws Exception {
        var issued = tokens.issue();
        persistSession(issued.tokenHash(), NOW.minusSeconds(60), NOW.plusSeconds(secondsFromNow));
        denied(mvc.perform(get(path(a)).header("X-Request-ID", REQUEST_ID)
                .header(HttpHeaders.AUTHORIZATION, "Guest " + issued.rawToken())), 401, "SESSION_EXPIRED")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Guest"));
        assertThat(probe.calls).isZero();
        if (secondsFromNow == 0) {
            System.out.println("BE14 EXPIRY PASS | persisted expiresAt equals fixed clock; 401 SESSION_EXPIRED; handler calls=0");
        }
    }

    @Test
    void alternateCredentialTransportsDoNotAuthenticate() throws Exception {
        denied(mvc.perform(get(path(a)).header("X-Request-ID", REQUEST_ID).param("sessionToken", a.token())), 401, "UNAUTHENTICATED");
        denied(mvc.perform(get(path(a)).header("X-Request-ID", REQUEST_ID).cookie(new Cookie("guestToken", a.token()))), 401, "UNAUTHENTICATED");
        denied(mvc.perform(get(path(a)).header("X-Request-ID", REQUEST_ID).header("X-Guest-Token", a.token())), 401, "UNAUTHENTICATED");
        denied(mvc.perform(post(path(a)).header("X-Request-ID", REQUEST_ID).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionToken\":\"" + a.token() + "\"}")), 401, "UNAUTHENTICATED");
        assertThat(probe.calls).isZero();
    }

    @Test
    void healthAndAnonymousIssuanceStayReachableAndPreflightCannotRunAProtectedHandler() throws Exception {
        mvc.perform(get("/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(post("/api/v1/guest-sessions")).andExpect(status().isCreated());
        var preflight = mvc.perform(options(path(a)).header(HttpHeaders.ORIGIN, "https://example.invalid")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")).andReturn().getResponse();
        assertThat(preflight.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
        assertThat(probe.calls).isZero();
    }

    private static ResultActions denied(ResultActions request, int statusCode, String errorCode) throws Exception {
        return request.andExpect(status().is(statusCode))
                .andExpect(header().string("X-Request-ID", REQUEST_ID))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID))
                .andExpect(jsonPath("$.code").value(errorCode))
                .andExpect(jsonPath("$.details").isMap());
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, Fixture fixture) {
        return request.header("X-Request-ID", REQUEST_ID).header(HttpHeaders.AUTHORIZATION, "Guest " + fixture.token());
    }

    private static String path(Fixture fixture) {
        return ROUTE + fixture.conversationId() + PROBE;
    }

    private Fixture fixture() {
        var issued = tokens.issue();
        CustomerSession session = persistSession(issued.tokenHash(), issued.createdAt(), issued.expiresAt());
        Conversation conversation = new Conversation();
        conversation.setCustomerSessionId(session.getId());
        conversations.saveAndFlush(conversation);
        return new Fixture(issued.rawToken(), session.getId(), conversation.getId());
    }

    private CustomerSession persistSession(String digest, Instant createdAt, Instant expiresAt) {
        CustomerSession session = new CustomerSession();
        session.setPublicTokenHash(digest);
        session.setCreatedAt(createdAt);
        session.setExpiresAt(expiresAt);
        return sessions.saveAndFlush(session);
    }

    private void assertEmptyFixtureTables() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.customer_sessions", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.conversations", Long.class)).isZero();
    }

    private record Fixture(String token, UUID sessionId, UUID conversationId) {
        @Override
        public String toString() {
            return "Fixture[redacted]";
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedTime {
        @Bean
        @Primary
        GuestTokenService tokenServiceWithFixedClock(CustomerSessionRepository sessions) {
            return new GuestTokenService(sessions, Clock.fixed(NOW, ZoneOffset.UTC), "PT2H");
        }
    }

    @TestComponent
    @RestController
    static class Probe {
        private int calls;
        private UUID lastSessionId;

        @RequestMapping(path = {"/api/v1/conversations/{conversationId}", "/api/v1/conversations/{conversationId}/__be14-probe"},
                method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PATCH})
        ResponseEntity<Void> protectedOperation(@RequestAttribute(GuestPrincipal.REQUEST_ATTRIBUTE) GuestPrincipal principal) {
            calls++;
            lastSessionId = principal.sessionId();
            return ResponseEntity.noContent().build();
        }
    }
}
