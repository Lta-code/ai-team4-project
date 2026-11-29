package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.TransactionSystemException;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StaffClaimController.class)
@Import(StaffSecurityConfiguration.class)
@ActiveProfiles("test")
class StaffClaimControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String PATH = "/api/v1/staff/conversations/" + ID + "/claim";
    private static final String TOKEN = "st_" + "A".repeat(43);
    private static final StaffPrincipal STAFF = new StaffPrincipal(ID, "staff@example.invalid", StaffRole.STAFF);
    private static final Instant CREATED = Instant.parse("2026-11-20T08:00:00Z");

    @Autowired private MockMvc mvc;
    @MockitoBean private StaffAuthentication auth;
    @MockitoBean private StaffClaimService claims;

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 1023, 1024})
    void validEmptyBodiesReturnExactApprovedClaimDto(int bytes) throws Exception {
        when(auth.resolve(TOKEN)).thenReturn(STAFF);
        when(claims.claim(ID, STAFF)).thenReturn(new StaffClaimService.Result(StaffClaimService.Outcome.CLAIMED,
                new StaffClaimService.Claim(ID, ConversationStatus.AGENT_ACTIVE, "9007199254740993", true,
                        CREATED, CREATED.plusSeconds(1), ID)));
        var request = post(PATH).header("Authorization", "Bearer " + TOKEN).header("X-Request-ID", ID.toString());
        if (bytes != 0) request.contentType(MediaType.APPLICATION_JSON).content("{}" + " ".repeat(bytes - 2));
        mvc.perform(request).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Request-ID", ID.toString()))
                .andExpect(content().json("""
                        {"conversationId":"%s","status":"AGENT_ACTIVE","lastMessageSeq":"9007199254740993",
                         "assignedToMe":true,"createdAt":"%s","updatedAt":"%s","assignedStaffId":"%s"}
                        """.formatted(ID, CREATED, CREATED.plusSeconds(1), ID), org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "null", "{}{}", "{\"assignedStaffId\":null}", "{\"staffUserId\":1,\"role\":\"STAFF\"}",
            "{\"state\":\"AGENT_ACTIVE\"}", "{\"a\":1,\"a\":2}"})
    void rejectsInvalidOrForgedInput(String body) throws Exception {
        when(auth.resolve(TOKEN)).thenReturn(STAFF);
        mvc.perform(post(PATH).header("Authorization", "Bearer " + TOKEN).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(claims);
    }

    @Test
    void sizeMediaTypeQueryAndUuidUseApprovedErrors() throws Exception {
        when(auth.resolve(TOKEN)).thenReturn(STAFF);
        mvc.perform(post(PATH).header("Authorization", "Bearer " + TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{}" + " ".repeat(1023)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(post(PATH).header("Authorization", "Bearer " + TOKEN).contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        mvc.perform(post(PATH + "?staffId=forged").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH.replace(ID.toString(), "1-1-1-1-1")).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(claims);
    }

    @Test
    void confirmedConstraintErrorAndUnknownCommitHaveDistinctResponsesAndDoNotRetry() throws Exception {
        when(auth.resolve(TOKEN)).thenReturn(STAFF);
        when(claims.claim(ID, STAFF))
                .thenThrow(new DataIntegrityViolationException("synthetic audit", new SQLException("private", "23514")))
                .thenThrow(new TransactionSystemException("synthetic commit", new SQLException("private", "08007")));
        mvc.perform(post(PATH).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        mvc.perform(post(PATH).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.details").isEmpty());
        verify(claims, times(2)).claim(ID, STAFF);
    }
}
