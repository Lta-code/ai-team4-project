package io.github.ltacode.aichatbot.staff;

import io.github.ltacode.aichatbot.message.MessageHistoryService;
import io.github.ltacode.aichatbot.message.MessageHistoryResponse;
import io.github.ltacode.aichatbot.message.StaffHistoryController;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StaffHistoryController.class)
@Import(StaffSecurityConfiguration.class)
@ActiveProfiles("test")
class StaffHistoryControllerTest {
    private static final UUID ID = UUID.randomUUID();
    private static final String PATH = "/api/v1/staff/conversations/" + ID + "/messages";
    private static final String TOKEN = "st_" + "A".repeat(43);
    private static final StaffPrincipal PRINCIPAL = new StaffPrincipal(UUID.randomUUID(), "staff@example.test", StaffRole.STAFF);
    @Autowired private MockMvc mvc;
    @MockitoBean private StaffAuthentication authentication;
    @MockitoBean private MessageHistoryService history;

    @Test
    void returnsHistoryAndStateWithPrivateHeaders() throws Exception {
        authorize();
        when(history.readStaff(ID, PRINCIPAL, 0, 50)).thenReturn(new MessageHistoryResponse(List.of(), "0", false, "AGENT_ACTIVE"));
        mvc.perform(get(PATH).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("AGENT_ACTIVE"))
                .andExpect(jsonPath("$.nextSeq").value("0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"limit=50", "afterSeq=-1", "afterSeq=01", "afterSeq=9223372036854775808",
            "pageSize=0", "pageSize=101", "pageSize=", "pageSize=1&pageSize=2"})
    void rejectsInvalidPagination(String query) throws Exception {
        authorize();
        mvc.perform(get(PATH + "?" + query).header("Authorization", "Bearer " + TOKEN)).andExpect(status().isBadRequest());
        verifyNoInteractions(history);
    }

    @Test
    void deniesMissingCredentialsAndAdmin() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        when(authentication.resolve(TOKEN)).thenReturn(new StaffPrincipal(PRINCIPAL.staffId(), "admin@example.test", StaffRole.ADMIN));
        mvc.perform(get(PATH).header("Authorization", "Bearer " + TOKEN)).andExpect(status().isForbidden());
        verifyNoInteractions(history);
    }

    @Test
    void sanitizesUnavailableHistory() throws Exception {
        authorize();
        when(history.readStaff(ID, PRINCIPAL, 0, 50)).thenThrow(new DataAccessResourceFailureException("private SQL"));
        mvc.perform(get(PATH).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    private void authorize() {
        when(authentication.resolve(TOKEN)).thenReturn(PRINCIPAL);
    }
}
