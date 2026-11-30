package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionSystemException;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StaffReplyControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID KEY = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String URL = "/api/v1/staff/conversations/" + ID + "/messages";
    private static final StaffPrincipal STAFF = new StaffPrincipal(ID, "staff@example.invalid", StaffRole.STAFF);
    private static final Instant CREATED = Instant.parse("2026-11-30T01:00:00Z");
    private static final CustomerMessageRequest REQUEST = new CustomerMessageRequest(KEY, "  hẹn gặp lại 🎧 ");
    private static final String VALID = "{\"clientMessageId\":\"" + KEY + "\",\"content\":\"  hẹn gặp lại 🎧 \"}";

    private final StaffReplyService replies = mock(StaffReplyService.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var mapper = Jackson2ObjectMapperBuilder.json().featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        mvc = MockMvcBuilders.standaloneSetup(new StaffReplyController(replies, mapper))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(STAFF, null, java.util.List.of()));
    }

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsExactEightFieldsForNewAndReplay() throws Exception {
        var ack = ack(REQUEST);
        when(replies.send(ID, STAFF, REQUEST)).thenReturn(new StaffReplyService.Result(ack, true),
                new StaffReplyService.Result(ack, false));
        String json = """
                {"messageId":"%s","conversationId":"%s","clientMessageId":"%s","sequenceNo":"9007199254740993",
                 "senderType":"STAFF","content":"  hẹn gặp lại 🎧 ","repliedToMessageId":null,"createdAt":"%s"}
                """.formatted(ID, ID, KEY, CREATED);
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID).header("X-Request-ID", ID.toString()))
                .andExpect(status().isCreated()).andExpect(header().string("X-Request-ID", ID.toString()))
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(content().json(json, JsonCompareMode.STRICT));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isOk()).andExpect(content().json(json, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "null", "{\"content\":\"x\"}", "{\"clientMessageId\":7,\"content\":\"x\"}"})
    void rejectsMissingOrInvalidJson(String input) throws Exception {
        rejected(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {",\"senderType\":\"STAFF\"", ",\"senderStaffUserId\":null", ",\"assignedStaffId\":null",
            ",\"sequenceNo\":1", ",\"content\":\"duplicate\"" })
    void rejectsForgedAndDuplicateFields(String inject) throws Exception {
        rejected(VALID.substring(0, VALID.length() - 1) + inject + "}");
    }

    @Test
    void enforcesScalarAndUtf8RulesWithoutNormalizingAcceptedText() throws Exception {
        String supplementary = "🎧".repeat(4000);
        for (String accepted : new String[]{"🎧".repeat(3999), supplementary}) {
            var request = new CustomerMessageRequest(KEY, accepted);
            when(replies.send(ID, STAFF, request)).thenReturn(new StaffReplyService.Result(ack(request), true));
            mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"clientMessageId\":\"" + KEY + "\",\"content\":\"" + accepted + "\"}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.content").value(accepted));
            verify(replies).send(ID, STAFF, request);
        }
        for (String value : new String[]{supplementary + "a", "", "　\t", "\\u0000", "\\uD800"}) {
            mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"clientMessageId\":\"" + KEY + "\",\"content\":\"" + value + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        var invalidUtf8 = new byte[]{'{', '"', (byte) 0xC3, '"', '}'};
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(invalidUtf8)).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(replies);
    }

    @Test
    void rejectsTrailingTokensInvalidQueryAndMediaType() throws Exception {
        rejected(VALID + "{}");
        mvc.perform(post(URL + "?staffId=forged").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isBadRequest());
        mvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(VALID))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        verifyNoInteractions(replies);
    }

    @Test
    void confirmedNamedConstraintRecoversOnlyOnceAndRechecksAccess() throws Exception {
        when(replies.send(ID, STAFF, REQUEST)).thenThrow(duplicate("uq_messages_conversation_client"));
        when(replies.recoverReplay(ID, STAFF, REQUEST)).thenThrow(new StaffReplyService.Rejected(StaffReplyService.Reason.FORBIDDEN));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verify(replies).send(ID, STAFF, REQUEST);
        verify(replies).recoverReplay(ID, STAFF, REQUEST);
        verifyNoMoreInteractions(replies);
    }

    @Test
    void sequenceConstraintAndUnknownCommitNeverRecover() throws Exception {
        when(replies.send(ID, STAFF, REQUEST)).thenThrow(duplicate("uq_messages_conversation_seq"))
                .thenThrow(new TransactionSystemException("synthetic unknown commit", new SQLException("private", "08007")));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        verify(replies, org.mockito.Mockito.times(2)).send(ID, STAFF, REQUEST);
        verifyNoMoreInteractions(replies);
    }

    private void rejected(String body) throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(replies);
    }

    private static CustomerMessageResponse ack(CustomerMessageRequest request) {
        return new CustomerMessageResponse(ID, ID, request.clientMessageId(), "9007199254740993",
                SenderType.STAFF, request.content(), null, CREATED);
    }

    private static RuntimeException duplicate(String name) {
        return new DataIntegrityViolationException("synthetic unique violation",
                new ConstraintViolationException("synthetic unique violation", new SQLException("private", "23505"), name));
    }
}
