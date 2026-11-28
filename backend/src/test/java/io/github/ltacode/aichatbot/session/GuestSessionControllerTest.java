package io.github.ltacode.aichatbot.session;

import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(GuestSessionController.class)
@ActiveProfiles("local")
class GuestSessionControllerTest {
    private static final String PATH = "/api/v1/guest-sessions";
    private static final String REQUEST_ID = "00000001-1111-4111-8111-000000000001";
    private static final String TEST_TOKEN = "example-only-not-a-valid-guest-token";

    @Autowired private MockMvc mvc;
    @MockitoBean private GuestSessionService sessions;

    @Test
    void acceptsAnEmptyObjectAndReturnsOnlyTheContractFields() throws Exception {
        UUID conversationId = UUID.fromString("00000002-1111-4111-8111-000000000001");
        Instant issuedAt = Instant.parse("2026-11-28T08:00:00Z");
        var response = new GuestSessionResponse(TEST_TOKEN, conversationId, ConversationStatus.BOT_ACTIVE,
                issuedAt, issuedAt.plusSeconds(7200));
        when(sessions.create()).thenReturn(response);

        mvc.perform(post(PATH).header("X-Request-ID", REQUEST_ID).contentType(MediaType.APPLICATION_JSON).content(" { } "))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.sessionToken").value(TEST_TOKEN))
                .andExpect(jsonPath("$.conversationId").value(conversationId.toString()))
                .andExpect(jsonPath("$.status").value("BOT_ACTIVE"))
                .andExpect(jsonPath("$.createdAt").value("2026-11-28T08:00:00Z"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-28T10:00:00Z"));
        assertThat(response.toString()).doesNotContain(TEST_TOKEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{", " ", "{} {}", "{\"conversationId\":null}", "{\"role\":1,\"role\":2}"})
    void rejectsInvalidOrNonemptyJsonBeforeCallingTheService(String body) throws Exception {
        mvc.perform(post(PATH).header("X-Request-ID", REQUEST_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID))
                .andExpect(jsonPath("$.details").isMap());
        verifyNoInteractions(sessions);
    }

    @Test
    void rejectsUnexpectedQueryParametersBeforeCallingTheService() throws Exception {
        mvc.perform(post(PATH + "?sessionToken=not-a-credential"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(sessions);
    }

    @Test
    void rejectsNonJsonBodyWithContractErrorAndNoStore() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        verifyNoInteractions(sessions);
    }

    @Test
    void rejectsInvalidRequestIdAndReturnsAFreshCorrelationId() throws Exception {
        var result = mvc.perform(post(PATH).header("X-Request-ID", "1-1-1-1-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn().getResponse();
        String requestId = result.getHeader("X-Request-ID");
        assertThat(UUID.fromString(requestId).toString()).isEqualTo(requestId);
        assertThat(result.getContentAsString()).contains(requestId).doesNotContain("1-1-1-1-1");
        verifyNoInteractions(sessions);
    }

    @Test
    void infrastructureFailureReturnsSanitized503WithoutIssuanceFields() throws Exception {
        when(sessions.create()).thenThrow(new CannotCreateTransactionException("sensitive simulated database details"));
        var response = mvc.perform(post(PATH))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.sessionToken").doesNotExist())
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("sensitive simulated database details", "stackTrace");
    }
}
