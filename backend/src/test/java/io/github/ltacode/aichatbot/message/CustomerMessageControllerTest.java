package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.web.GuestConversationMvcConfiguration;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CustomerMessageController.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import(GuestConversationMvcConfiguration.class)
@ActiveProfiles("test")
class CustomerMessageControllerTest {
    private static final UUID CONVERSATION_ID = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID CLIENT_ID = UUID.fromString("00000002-1111-4111-8111-000000000001");
    private static final GuestPrincipal PRINCIPAL = new GuestPrincipal(UUID.fromString("00000003-1111-4111-8111-000000000001"));
    private static final String REQUEST_ID = "00000004-1111-4111-8111-000000000001";
    private static final String TOKEN = "A".repeat(43);
    private static final String BODY = "{\"clientMessageId\":\"" + CLIENT_ID + "\",\"content\":\"Tin nhắn thử nghiệm\"}";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @MockitoBean private CustomerMessageService messages;
    @MockitoBean private GuestAuthenticationService authentication;
    @MockitoBean private ConversationOwnershipService ownership;

    @Test
    void acknowledgesServerOwnedCustomerDtoWithoutChangingDecodedContent() throws Exception {
        ownConversation();
        String content = "  Tiếng Việt \n😀  ";
        UUID messageId = UUID.randomUUID();
        var input = new CustomerMessageRequest(CLIENT_ID, content);
        when(messages.send(CONVERSATION_ID, PRINCIPAL, input)).thenReturn(new CustomerMessageService.SendResult(
                new CustomerMessageResponse(messageId, CONVERSATION_ID, CLIENT_ID, "1", SenderType.CUSTOMER,
                        content, null, Instant.parse("2026-11-29T00:00:00Z")), true));

        var result = mvc.perform(request().content(json(content)))
                .andExpect(status().isCreated())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.sequenceNo").value("1"))
                .andExpect(jsonPath("$.senderType").value("CUSTOMER"))
                .andReturn().getResponse();
        var ack = mapper.readTree(result.getContentAsByteArray());
        assertThat(ack.size()).isEqualTo(8);
        assertThat(ack.path("messageId").asText()).isEqualTo(messageId.toString());
        assertThat(ack.path("content").asText()).isEqualTo(content);
        assertThat(ack.path("repliedToMessageId").isNull()).isTrue();
        assertThat(ack.path("createdAt").asText()).isEqualTo("2026-11-29T00:00:00Z");
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    void malformedBlankInvalidAndMassAssignmentInputsNeverReachTheWriteService(String body) throws Exception {
        ownConversation();
        mvc.perform(request().content(body)).andExpect(status().isBadRequest())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID));
        verifyNoInteractions(messages);
    }

    static Stream<String> invalidInputs() {
        String key = "\"clientMessageId\":\"" + CLIENT_ID + "\"";
        return Stream.of("", "{", "null", "[]", "{}", "{\"content\":\"a\"}", "{" + key + "}",
                "{" + key + ",\"content\":null}", "{" + key + ",\"content\":\"\"}",
                "{" + key + ",\"content\":42}",
                "{" + key + ",\"content\":\" \\n\\t\\u0085\\u00A0\"}", "{\"clientMessageId\":\"abc\",\"content\":\"a\"}",
                "{" + key + ",\"content\":\"\\u0000\"}", "{" + key + ",\"content\":\"\\uD800\"}",
                "{" + key + ",\"content\":\"\\uDC00\"}",
                BODY + " {}", BODY.replace("}", ",\"content\":\"another\"}"),
                BODY.replace("}", ",\"senderType\":\"BOT\",\"sequenceNo\":77,\"sessionId\":\"forged\"}"));
    }

    @ParameterizedTest
    @ValueSource(ints = {3999, 4000})
    void approvedLimitCountsUnicodeScalars(int length) throws Exception {
        ownConversation();
        String content = "😀".repeat(length);
        var accepted = new CustomerMessageRequest(CLIENT_ID, content);
        when(messages.send(CONVERSATION_ID, PRINCIPAL, accepted)).thenReturn(success(content, true));
        mvc.perform(request().content(json(content))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value(content));
        verify(messages).send(CONVERSATION_ID, PRINCIPAL, accepted);
    }

    @Test
    void rejectsMoreThanFourThousandScalarsBeforeWrite() throws Exception {
        ownConversation();
        mvc.perform(request().content(json("😀".repeat(4_001)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(messages);
    }

    @Test
    void rejectsAnOverlongUtf8EncodingBeforeTheWrite() throws Exception {
        ownConversation();
        byte[] malformed = BODY.replace("Tin nhắn thử nghiệm", "\u00C0\u00AF")
                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        mvc.perform(request().content(malformed)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(messages);
    }

    @Test
    void unsupportedTypeOrUnknownQueryIsRejectedBeforeTheWrite() throws Exception {
        ownConversation();
        mvc.perform(request().contentType(MediaType.TEXT_PLAIN).content(BODY)).andExpect(status().isUnsupportedMediaType());
        mvc.perform(request().queryParam("senderType", "BOT").content(BODY)).andExpect(status().isBadRequest());
        verifyNoInteractions(messages);
    }

    @Test
    void protectedProductionPostRejectsMissingCredentialAndCrossOwnerBeforeTheWrite() throws Exception {
        mvc.perform(post(path()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Guest"));
        authenticate();
        when(ownership.findOwned(CONVERSATION_ID, PRINCIPAL)).thenReturn(Optional.empty());
        mvc.perform(request().content(BODY)).andExpect(status().isNotFound())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID));
        verifyNoInteractions(messages);
    }

    @Test
    void closedConflictCorruptMetadataAndLockFailureReturnSanitizedErrors() throws Exception {
        ownConversation();
        var input = mapper.readTree(BODY);
        var command = new CustomerMessageRequest(CLIENT_ID, input.get("content").asText());
        when(messages.send(CONVERSATION_ID, PRINCIPAL, command))
                .thenThrow(new CustomerMessageService.ConversationClosed())
                .thenThrow(new CustomerMessageService.IdempotencyConflict())
                .thenThrow(new CustomerMessageService.InvalidStoredPayload())
                .thenThrow(new PessimisticLockingFailureException("hidden database detail"));

        mvc.perform(request().content(BODY)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONVERSATION_CLOSED"));
        mvc.perform(request().content(BODY)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        mvc.perform(request().content(BODY)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.request_payload_hash").doesNotExist());
        var error = mvc.perform(request().content(BODY)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE")).andReturn().getResponse();
        assertThat(error.getContentAsString()).doesNotContain("hidden", TOKEN);
    }

    @Test
    void normalReplayReturnsOriginalAckWithExistingHeaders() throws Exception {
        ownConversation();
        String content = mapper.readTree(BODY).get("content").asText();
        var command = new CustomerMessageRequest(CLIENT_ID, content);
        var replay = success(content, false);
        when(messages.send(CONVERSATION_ID, PRINCIPAL, command)).thenReturn(replay);

        var result = mvc.perform(request().content(BODY)).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID)).andReturn().getResponse();
        assertThat(mapper.readTree(result.getContentAsByteArray())).isEqualTo(mapper.valueToTree(replay.message()));
        verify(messages).send(CONVERSATION_ID, PRINCIPAL, command);
    }

    @Test
    void reentersTransactionOnceForExactIdempotencyConstraintAndReturnsWinner() throws Exception {
        ownConversation();
        String content = mapper.readTree(BODY).get("content").asText();
        var command = new CustomerMessageRequest(CLIENT_ID, content);
        var replay = success(content, false);
        when(messages.send(CONVERSATION_ID, PRINCIPAL, command))
                .thenThrow(uniqueFailure("uq_messages_conversation_client")).thenReturn(replay);

        mvc.perform(request().content(BODY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.messageId").value(replay.message().messageId().toString()));
        verify(messages, times(2)).send(CONVERSATION_ID, PRINCIPAL, command);
    }

    @Test
    void neverRetriesNonIdempotencyUniqueViolation() throws Exception {
        ownConversation();
        var command = new CustomerMessageRequest(CLIENT_ID, mapper.readTree(BODY).get("content").asText());
        when(messages.send(CONVERSATION_ID, PRINCIPAL, command)).thenThrow(uniqueFailure("uq_messages_conversation_seq"));

        mvc.perform(request().content(BODY)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(messages).send(CONVERSATION_ID, PRINCIPAL, command);
    }

    private static CustomerMessageService.SendResult success(String content, boolean created) {
        return new CustomerMessageService.SendResult(new CustomerMessageResponse(UUID.randomUUID(),
                CONVERSATION_ID, CLIENT_ID, "1", SenderType.CUSTOMER, content, null, Instant.EPOCH), created);
    }

    private static DataIntegrityViolationException uniqueFailure(String constraint) {
        return new DataIntegrityViolationException("hidden detail", new ConstraintViolationException(
                "hidden constraint", new SQLException("hidden database detail", "23505"), constraint));
    }

    private void ownConversation() {
        authenticate();
        when(ownership.findOwned(CONVERSATION_ID, PRINCIPAL)).thenReturn(Optional.of(new Conversation()));
    }

    private void authenticate() {
        when(authentication.authenticate(TOKEN)).thenReturn(new GuestAuthenticationService.Authentication(Optional.of(PRINCIPAL), false));
    }

    private String json(String content) throws Exception {
        return mapper.writeValueAsString(Map.of("clientMessageId", CLIENT_ID, "content", content));
    }

    private static MockHttpServletRequestBuilder request() {
        return post(path()).contentType(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, "Guest " + TOKEN)
                .header("X-Request-ID", REQUEST_ID);
    }

    private static String path() {
        return "/api/v1/conversations/" + CONVERSATION_ID + "/messages";
    }
}
