package io.github.ltacode.aichatbot.staff;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StaffQueueController.class)
@Import({StaffSecurityConfiguration.class, StaffQueueService.class})
@ActiveProfiles("test")
class StaffQueueControllerTest {
    private static final String TOKEN = "st_" + "A".repeat(43);
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant CREATED = Instant.parse("2026-11-30T00:00:01Z");

    @Autowired private MockMvc mvc;
    @MockitoBean private StaffAuthentication authentication;
    @MockitoBean private StaffQueueRepository repository;

    @Test
    void staffRequestReturnsExactDefaultEnvelopeWithRequestId() throws Exception {
        authorize(StaffRole.STAFF);
        when(repository.list(51, 0L)).thenReturn(List.of(item()));

        mvc.perform(get(StaffQueueController.PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .header("X-Request-ID", ID))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Request-ID", ID.toString()))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.pageSize").value(50))
                .andExpect(jsonPath("$.conversations[0].conversationId").value(ID.toString()))
                .andExpect(jsonPath("$.conversations[0].status").value("WAITING_AGENT"))
                .andExpect(jsonPath("$.conversations[0].createdAt").value(CREATED.toString()))
                .andExpect(jsonPath("$.conversations[0].updatedAt").doesNotExist())
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void capUsesLongOffsetAndSuppressesUnreachableContinuation() throws Exception {
        authorize(StaffRole.ADMIN);
        when(repository.list(101, 99_900L)).thenReturn(java.util.Collections.nCopies(101, item()));
        mvc.perform(get(StaffQueueController.PATH).queryParam("page", "999").queryParam("pageSize", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.conversations.length()").value(100))
                .andExpect(jsonPath("$.page").value(999)).andExpect(jsonPath("$.hasMore").value(false));
        verify(repository).list(101, 99_900L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "page=1000", "page=2147483648", "page=", "page=1&page=2",
            "pageSize=0", "pageSize=101", "pageSize=2.0", "pageSize=1&pageSize=1", "role=ADMIN",
            "pageSize=1&staffId=1"})
    void rejectsInvalidPaginationBeforeReadingQueue(String query) throws Exception {
        authorize(StaffRole.STAFF);
        mvc.perform(get(StaffQueueController.PATH + "?" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(repository);
    }

    @Test
    void authenticationPrecedesValidationAndMissingCredentialKeepsChallenge() throws Exception {
        mvc.perform(get(StaffQueueController.PATH).queryParam("page", "-1"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"staff\""));
        verifyNoInteractions(repository);
    }

    @Test
    void databaseAndUnexpectedErrorsUseSanitizedEnvelopes() throws Exception {
        authorize(StaffRole.STAFF);
        when(repository.list(51, 0L)).thenThrow(new DataAccessResourceFailureException("synthetic internal details"))
                .thenThrow(new IllegalStateException("synthetic internal details"));
        var request = get(StaffQueueController.PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        mvc.perform(request).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.details").isEmpty());
        mvc.perform(request).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.details").isEmpty());
    }

    private void authorize(StaffRole role) {
        when(authentication.resolve(TOKEN)).thenReturn(new StaffPrincipal(ID, "staff@example.invalid", role));
    }

    private StaffQueueService.QueueItem item() {
        return new StaffQueueService.QueueItem(ID, "WAITING_AGENT", CREATED);
    }
}
