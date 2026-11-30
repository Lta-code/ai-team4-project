package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.faq.AdminFaqRepository.Fields;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static io.github.ltacode.aichatbot.faq.AdminFaqController.PATH;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminFaqController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(AdminFaqControllerTest.PrincipalResolver.class)
@ActiveProfiles("test")
class AdminFaqControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final StaffPrincipal ADMIN = new StaffPrincipal(ID, "admin@example.invalid", StaffRole.ADMIN);
    private static final String TARGET = PATH + "/" + ID;
    @Autowired private MockMvc mvc;
    @MockitoBean private AdminFaqService faqs;

    @BeforeEach
    void principal() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(ADMIN, null,
                AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"intentCode\":\"SHIPPING_INFO\"}", "{\"intentCode\":\"OTHER\",\"intentCode\":\"PRODUCT_INFO\"}",
            "{\"intentCode\":\"other\"}", "{\"subtopic\":\"a__b\"}", "{\"subtopic\":\"é\"}", "{\"subtopic\":\"a/b\"}",
            "{\"question\":null}", "{\"question\":\"\\t \"}", "{\"question\":\"a\\nb\"}", "{\"question\":\"\\ud800\"}",
            "{\"answerTemplate\":null}", "{\"answerTemplate\":\"x {{price}}\"}", "{\"answerTemplate\":\"<% print %>\"}",
            "{\"answerTemplate\":\"a\\u0000b\"}", "{\"answerTemplate\":\"\\u00a0\"}",
            "{\"isActive\":\"false\"}", "{\"isActive\":null}", "{\"id\":\"x\"}", "{\"createdAt\":true}",
            "{\"updatedAt\":true}", "{\"role\":\"ADMIN\"}", "{\"question\":\"Demo\"} {}"})
    void rejectsInvalidPatchBeforeService(String body) throws Exception {
        mvc.perform(patch(TARGET).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(faqs);
    }

    @Test
    void normalizesOnlyApprovedFieldsAndPreservesLiteralAnswer() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                {"intentCode":"OTHER","subtopic":"\u00a0demo_1\u3000","question":"  Điện thoại?  ",
                 "answerTemplate":"  Mẫu tĩnh. \\n"}
                """)).andExpect(status().isCreated());
        verify(faqs).create(ADMIN, new Fields(IntentCode.OTHER, "DEMO_1", "Điện thoại?", "  Mẫu tĩnh. \n", true));
        mvc.perform(patch(TARGET).contentType(MediaType.APPLICATION_JSON).content("{\"isActive\":false}"))
                .andExpect(status().isOk());
        verify(faqs).patch(ADMIN, ID, new Fields(null, null, null, null, false));
    }

    @Test
    void appliesFiltersAndRejectsOutOfContractQueryAndContent() throws Exception {
        mvc.perform(get(PATH).queryParam("q", "\u00a0Fees ").queryParam("subtopic", " test_x ")
                        .queryParam("intentCode", "SHIPPING_POLICY").queryParam("isActive", "false")
                        .queryParam("page", "999").queryParam("pageSize", "100"))
                .andExpect(status().isOk());
        verify(faqs).list("Fees", IntentCode.SHIPPING_POLICY, "TEST_X", false, 999, 100);
        clearInvocations(faqs);
        for (String query : List.of("page=1000", "pageSize=0", "q=", "q=a&q=b", "isActive=FALSE", "sort=q")) {
            mvc.perform(get(PATH + "?" + query)).andExpect(status().isBadRequest());
        }
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(new byte[]{'{', (byte) 0xff, '}'}))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).queryParam("role", "ADMIN").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(faqs);
    }

    @Test
    void scalarAndByteCapsAreIndependent() throws Exception {
        String question = "🖥".repeat(1000);
        String answer = "🖥".repeat(4000);
        String payload = "{\"intentCode\":\"OTHER\",\"subtopic\":\"MAX\",\"question\":\"%s\",\"answerTemplate\":\"%s\"}";
        var accepted = payload.formatted(question, answer);
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(accepted.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated());
        verify(faqs).create(ADMIN, new Fields(IntentCode.OTHER, "MAX", question, answer, true));
        clearInvocations(faqs);
        for (String rejected : List.of(payload.formatted(question + "a", answer), payload.formatted(question, answer + "a"),
                payload.formatted(question, "\\uD83D\\uDDA5".repeat(4000)))) {
            mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(rejected.getBytes(StandardCharsets.UTF_8)))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(faqs);
    }

    @Test
    void unavailableFailureIsSanitized() throws Exception {
        when(faqs.list(null, null, null, null, 0, 50))
                .thenThrow(new DataAccessResourceFailureException("synthetic database detail"));
        mvc.perform(get(PATH)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("synthetic"))));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PrincipalResolver implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }
}
