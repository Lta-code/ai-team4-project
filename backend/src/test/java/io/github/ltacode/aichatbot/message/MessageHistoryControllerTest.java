package io.github.ltacode.aichatbot.message;

import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.web.GuestConversationMvcConfiguration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MessageHistoryController.class)
@Import(GuestConversationMvcConfiguration.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class MessageHistoryControllerTest {
    private static final UUID ID = UUID.randomUUID();
    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final String TOKEN = "A".repeat(43);
    private static final GuestPrincipal PRINCIPAL = new GuestPrincipal(UUID.randomUUID());

    @Autowired private MockMvc mvc;
    @MockitoBean private MessageHistoryService history;
    @MockitoBean private GuestAuthenticationService authentication;
    @MockitoBean private ConversationOwnershipService ownership;

    @Test
    void defaultQueryReturnsEmptyHistoryWithPrivateResponseHeaders() throws Exception {
        ownConversation();
        when(history.read(ID, PRINCIPAL, 0, 50)).thenReturn(new MessageHistoryResponse(List.of(), "0", false));

        mvc.perform(request()).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID.toString()))
                .andExpect(content().json("{\"messages\":[],\"nextSeq\":\"0\",\"hasMore\":false}", true));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "afterSeq|''", "afterSeq|-1", "afterSeq|1.5", "afterSeq|01", "afterSeq|+1",
            "afterSeq|9223372036854775808", "afterSeq|abc", "pageSize|''", "pageSize|2147483648",
            "pageSize|-1", "pageSize|0", "pageSize|101", "pageSize|1.1", "pageSize|abc",
            "role|STAFF", "sessionId|forged"
    }, delimiter = '|')
    void rejectsMalformedOverflowingOrUnexpectedQueryFields(String name, String value) throws Exception {
        ownConversation();
        mvc.perform(request().queryParam(name, value)).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID.toString()))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID.toString()));
        verifyNoInteractions(history);
    }

    @Test
    void rejectsDuplicateParametersEvenWhenValuesAreEqual() throws Exception {
        ownConversation();
        mvc.perform(request().queryParam("afterSeq", "0", "0")).andExpect(status().isBadRequest());
        mvc.perform(request().queryParam("pageSize", "1", "1")).andExpect(status().isBadRequest());
        verifyNoInteractions(history);
    }

    @Test
    void ownershipGuardAndUuidValidationRunBeforeHistory() throws Exception {
        authenticate();
        when(ownership.findOwned(ID, PRINCIPAL)).thenReturn(Optional.empty());
        mvc.perform(request()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID.toString()))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID.toString()));
        mvc.perform(get("/api/v1/conversations/invalid/messages").header(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get(path()).header(HttpHeaders.AUTHORIZATION, "Bearer fixture"))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Guest"));
        verifyNoInteractions(history);
    }

    @Test
    void serviceOwnershipFailureAndDbFailureUseSanitizedContractErrors() throws Exception {
        ownConversation();
        when(history.read(ID, PRINCIPAL, Long.MAX_VALUE, 100))
                .thenThrow(new MessageHistoryService.ConversationNotFound())
                .thenThrow(new DataAccessResourceFailureException("private details"));

        var query = request().queryParam("afterSeq", Long.toString(Long.MAX_VALUE)).queryParam("pageSize", "100");
        mvc.perform(query).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        var response = mvc.perform(query).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private details", TOKEN);
    }

    @Test
    void unexpectedServiceArgumentErrorIsInternalAndSanitized(CapturedOutput output) throws Exception {
        ownConversation();
        String marker = "BE40-private-SQL-parameter";
        when(history.read(ID, PRINCIPAL, 0, 1)).thenThrow(new IllegalArgumentException(marker));

        var response = mvc.perform(get(path()).queryParam("pageSize", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse();
        String generatedId = response.getHeader("X-Request-ID");
        assertThat(generatedId).isNotNull();
        assertThat(UUID.fromString(generatedId).toString()).isEqualTo(generatedId);
        assertThat(response.getHeaders("X-Request-ID")).containsExactly(generatedId);
        String body = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).contains("\"code\":\"INTERNAL_ERROR\"", "\"requestId\":\"" + generatedId + "\"", "\"details\":{}")
                .doesNotContain(marker, TOKEN, "IllegalArgumentException");
        assertThat(output.getAll()).contains("Message history failed requestId=" + generatedId)
                .doesNotContain(marker, TOKEN);
    }

    private void ownConversation() {
        authenticate();
        when(ownership.findOwned(ID, PRINCIPAL)).thenReturn(Optional.of(new Conversation()));
    }

    private void authenticate() {
        when(authentication.authenticate(TOKEN)).thenReturn(new GuestAuthenticationService.Authentication(Optional.of(PRINCIPAL), false));
    }

    private static MockHttpServletRequestBuilder request() {
        return get(path()).header(HttpHeaders.AUTHORIZATION, "gUeSt " + TOKEN).header("X-Request-ID", REQUEST_ID.toString());
    }

    private static String path() {
        return "/api/v1/conversations/" + ID + "/messages";
    }
}
