package io.github.ltacode.aichatbot.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GuestConversationInterceptorTest {
    private static final String TOKEN = "A".repeat(43);
    private static final UUID CONVERSATION_ID = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID SESSION_ID = UUID.fromString("00000002-1111-4111-8111-000000000001");

    @Mock private GuestTokenService tokens;
    @Mock private ConversationOwnershipService ownership;
    private final ObjectMapper mapper = new ObjectMapper();
    private GuestConversationInterceptor interceptor;
    private HandlerMethod handler;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setup() throws Exception {
        interceptor = new GuestConversationInterceptor(new GuestAuthenticationService(tokens), ownership, mapper);
        handler = new HandlerMethod(this, getClass().getDeclaredMethod("setup"));
        request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("conversationId", CONVERSATION_ID.toString()));
        response = new MockHttpServletResponse();
    }

    @ParameterizedTest
    @MethodSource("invalidHeaders")
    void malformedEmptyOrCombinedHeaderDoesNotBeginTokenValidation(String headerValue) throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, headerValue);
        assertThat(interceptor.preHandle(request, response, handler)).isFalse();
        assertError(401, "UNAUTHENTICATED");
        verifyNoInteractions(tokens, ownership);
    }

    static Stream<String> invalidHeaders() {
        return Stream.of("", "Guest ", "Bearer " + TOKEN, "Guest short", "Guest " + TOKEN + ", Guest " + TOKEN);
    }

    @Test
    void duplicateAuthorizationHeaderIsRejectedEvenIfBothValuesMatch() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN);
        request.addHeader(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN);
        assertThat(interceptor.preHandle(request, response, handler)).isFalse();
        assertError(401, "UNAUTHENTICATED");
        verifyNoInteractions(tokens, ownership);
    }

    @Test
    void tokenLookupFailureIsSanitizedAndDoesNotStartAnOwnershipLookup() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN);
        when(tokens.validateWithStatus(TOKEN)).thenThrow(new IllegalStateException("simulated SQL " + TOKEN));
        assertThat(interceptor.preHandle(request, response, handler)).isFalse();
        assertError(503, "SERVICE_UNAVAILABLE");
        verifyNoInteractions(ownership);
        System.out.println("BE14 FAIL-CLOSED PASS | simulated token DB lookup failure -> 503; ownership skipped");
    }

    @Test
    void ownershipLookupFailureClearsAnyRequestPrincipalAndSanitizesTheResponse() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, "guest " + TOKEN);
        request.setAttribute(GuestPrincipal.REQUEST_ATTRIBUTE, new GuestPrincipal(UUID.randomUUID()));
        when(tokens.validateWithStatus(TOKEN)).thenReturn(new GuestTokenService.Validation(Optional.of(SESSION_ID), false));
        when(ownership.findOwned(eq(CONVERSATION_ID), any(GuestPrincipal.class)))
                .thenThrow(new DataAccessResourceFailureException("simulated SQL for " + SESSION_ID));
        assertThat(interceptor.preHandle(request, response, handler)).isFalse();
        assertError(503, "SERVICE_UNAVAILABLE");
    }

    private void assertError(int status, String code) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        if (status == 401) {
            assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Guest");
        }
        var body = mapper.readTree(response.getContentAsByteArray());
        assertThat(body.path("code").asText()).isEqualTo(code);
        assertThat(body.path("requestId").asText()).isEqualTo(response.getHeader("X-Request-ID"));
        assertThat(body.path("details").size()).isZero();
        assertThat(response.getContentAsString()).doesNotContain("simulated SQL", TOKEN, SESSION_ID.toString());
        assertThat(request.getAttribute(GuestPrincipal.REQUEST_ATTRIBUTE)).isNull();
    }
}
