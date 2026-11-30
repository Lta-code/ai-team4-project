package io.github.ltacode.aichatbot.handoff;

import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.web.GuestConversationMvcConfiguration;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.TransactionSystemException;

import static io.github.ltacode.aichatbot.handoff.InternalHandoffService.GuestOutcome.ACCEPTED;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(GuestHandoffController.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import(GuestConversationMvcConfiguration.class)
@ActiveProfiles("test")
class GuestHandoffControllerTest {
    private static final UUID CONVERSATION = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final GuestPrincipal OWNER = new GuestPrincipal(UUID.fromString("00000002-1111-4111-8111-000000000002"));
    private static final String REQUEST_ID = "00000003-1111-4111-8111-000000000003";
    private static final String TOKEN = "A".repeat(43);
    private static final String PATH = "/api/v1/conversations/" + CONVERSATION + "/handoff";

    @Autowired private MockMvc mvc;
    @MockitoBean private GuestAuthenticationService authentication;
    @MockitoBean private ConversationOwnershipService ownership;
    @MockitoBean private InternalHandoffService handoffs;

    @Test
    void acceptsAbsentBodyAndUsesOnlyAuthenticatedOwner() throws Exception {
        ownConversation();
        when(handoffs.requestGuest(CONVERSATION, OWNER)).thenReturn(ACCEPTED);
        success(mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, "gUeSt " + TOKEN)
                .header("X-Request-ID", REQUEST_ID)));
        verify(handoffs).requestGuest(CONVERSATION, OWNER);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 1023, 1024})
    void acceptsOnlyAnEmptyObjectWithinActualByteLimit(int bytes) throws Exception {
        ownConversation();
        when(handoffs.requestGuest(CONVERSATION, OWNER)).thenReturn(ACCEPTED);
        success(mvc.perform(request().content("{}" + " ".repeat(bytes - 2))));
        verify(handoffs).requestGuest(CONVERSATION, OWNER);
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidPayloadCannotReachWriteService(String body) throws Exception {
        ownConversation();
        mvc.perform(request().content(body)).andExpect(status().isBadRequest())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID));
        verifyNoInteractions(handoffs);
    }

    static Stream<String> invalidBodies() {
        return Stream.of(" ".repeat(1023) + "{}", "{", "null", "[]", "true", " ", "{}{}",
                "{\"reason\":\"GUEST_REQUEST\"}", "{\"status\":\"WAITING_AGENT\",\"assignedStaffId\":\"forged\"}",
                "{\"role\":\"ADMIN\",\"customerSessionId\":\"forged\"}", "{\"actor\":\"GUEST\",\"actor\":\"ADMIN\"}");
    }

    @Test
    void rejectsUnsupportedMediaAndQueryBeforeWrite() throws Exception {
        ownConversation();
        mvc.perform(request().contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        mvc.perform(request().queryParam("reason", "forged")).andExpect(status().isBadRequest());
        verifyNoInteractions(handoffs);
    }

    @ParameterizedTest
    @CsvSource({"NOT_FOUND,404,NOT_FOUND", "INVALID_TRANSITION,409,INVALID_TRANSITION", "CLOSED,409,CONVERSATION_CLOSED"})
    void mapsLockedServiceResult(InternalHandoffService.GuestOutcome outcome, int http, String code) throws Exception {
        ownConversation();
        when(handoffs.requestGuest(CONVERSATION, OWNER)).thenReturn(outcome);
        mvc.perform(request()).andExpect(status().is(http)).andExpect(jsonPath("$.code").value(code));
        verify(handoffs).requestGuest(CONVERSATION, OWNER);
    }

    @Test
    void mapsConfirmedConstraintRollbackWithoutRetry() throws Exception {
        ownConversation();
        when(handoffs.requestGuest(CONVERSATION, OWNER))
                .thenThrow(new DataIntegrityViolationException("Synthetic constraint", new SQLException("Synthetic", "23514")));
        mvc.perform(request()).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(handoffs).requestGuest(CONVERSATION, OWNER);
    }

    @Test
    void connectionLossAtCommitHasNeutralUnavailableResponseAndNoRetry() throws Exception {
        ownConversation();
        when(handoffs.requestGuest(CONVERSATION, OWNER))
                .thenThrow(new TransactionSystemException("Synthetic", new SQLException("Synthetic", "08007")));
        mvc.perform(request()).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        verify(handoffs).requestGuest(CONVERSATION, OWNER);
    }

    @Test
    void authAndOwnershipAreRequiredBeforeAnIdempotentResult() throws Exception {
        mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer fixture"))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Guest"));
        when(authentication.authenticate(TOKEN)).thenReturn(new GuestAuthenticationService.Authentication(Optional.empty(), true));
        mvc.perform(request()).andExpect(status().isUnauthorized())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID));
        when(authentication.authenticate(TOKEN)).thenReturn(new GuestAuthenticationService.Authentication(Optional.of(OWNER), false));
        when(ownership.findOwned(CONVERSATION, OWNER)).thenReturn(Optional.empty());
        mvc.perform(request()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        verifyNoInteractions(handoffs);
    }

    private void ownConversation() {
        when(authentication.authenticate(TOKEN)).thenReturn(new GuestAuthenticationService.Authentication(Optional.of(OWNER), false));
        when(ownership.findOwned(CONVERSATION, OWNER)).thenReturn(Optional.of(new Conversation()));
    }

    private static MockHttpServletRequestBuilder request() {
        return post(PATH).header(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN).header("X-Request-ID", REQUEST_ID)
                .contentType(MediaType.APPLICATION_JSON);
    }

    private static void success(ResultActions response) throws Exception {
        response.andExpect(status().isAccepted())
                .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(content().json("{\"status\":\"WAITING_AGENT\"}", org.springframework.test.json.JsonCompareMode.STRICT));
    }
}
