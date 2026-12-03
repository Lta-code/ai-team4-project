package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StaffLoginController.class)
@Import(StaffSecurityConfiguration.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StaffLoginControllerTest {
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String STAFF_QUEUE = "/api/v1/staff/queue";
    private static final String REQUEST_ID = "00000004-1111-4111-8111-000000000001";
    private static final String EMAIL = "be40-fixture@example.invalid";
    private static final String PASSWORD = "BE40-synthetic-password-marker";
    private static final String CHALLENGE = "Bearer realm=\"staff\"";
    private static final String BEARER = "st_" + "A".repeat(43);
    private static final StaffPrincipal STAFF = new StaffPrincipal(
            UUID.fromString("00000005-1111-4111-8111-000000000001"), EMAIL, StaffRole.STAFF);

    private Instant now = Instant.parse("2026-11-30T00:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @MockitoBean private StaffAuthentication authentication;
    @MockitoBean private Clock clock;

    @BeforeEach
    void setClock() {
        // Expire the previous test's windows in the shared MVC context.
        now = now.plusSeconds(600);
        when(clock.instant()).thenReturn(now);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", " ", "[]", "{\"email\":\"a@example.invalid\"}",
            "{\"email\":null,\"password\":\"x\"}", "{\"email\":3,\"password\":\"x\"}",
            "{\"email\":\"a@example.invalid\",\"password\":false}", "{\"email\":\"a@example.invalid\",\"password\":\"\"}",
            "{\"email\":\"invalid\",\"password\":\"x\"}"})
    void rejectsMissingMalformedOrInvalidFieldsBeforeCredentialVerification(String body) throws Exception {
        expectError(mvc.perform(request(LOGIN).content(body)), 400, "VALIDATION_ERROR");
        verifyNoInteractions(authentication);
    }

    @ParameterizedTest
    @ValueSource(ints = {8191, 8192, 8193})
    void appliesApprovedBodyByteLimit(int bytes) throws Exception {
        String body = credentials(PASSWORD);
        var result = mvc.perform(request(LOGIN).content(body + " ".repeat(bytes - body.length())));
        if (bytes > 8192) {
            expectError(result, 413, "PAYLOAD_TOO_LARGE");
            verifyNoInteractions(authentication);
        } else {
            expectError(result, 401, "AUTHENTICATION_FAILED").andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE));
            verify(authentication).verify(EMAIL, PASSWORD);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1023, 1024, 1025})
    void appliesPasswordLimitInUtf8Bytes(int bytes) throws Exception {
        String password = "é".repeat(bytes / 2) + "a".repeat(bytes % 2);
        var result = mvc.perform(request(LOGIN).content(credentials(password)));
        if (bytes > 1024) {
            expectError(result, 400, "VALIDATION_ERROR");
            verifyNoInteractions(authentication);
        } else {
            expectError(result, 401, "AUTHENTICATION_FAILED");
            verify(authentication).verify(EMAIL, password);
        }
    }

    @Test
    void oversizedAuthenticatedLogoutUsesTheSame413Envelope() throws Exception {
        when(authentication.resolve(BEARER)).thenReturn(STAFF);
        expectError(mvc.perform(request(LOGOUT).header(HttpHeaders.AUTHORIZATION, "Bearer " + BEARER)
                .content("{}" + " ".repeat(8191))), 413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    void guestCredentialIsRejectedByStaffChainWithBearerChallenge() throws Exception {
        var result = mvc.perform(get(STAFF_QUEUE)
                .header("X-Request-ID", REQUEST_ID).header(HttpHeaders.AUTHORIZATION, "Guest " + "A".repeat(43)));
        expectError(result, 401, "UNAUTHENTICATED").andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE));
        verifyNoInteractions(authentication);
    }

    @Test void meReadsTheCurrentServerRoleAndRejectsAnonymousOrCustomer() throws Exception {
        when(authentication.resolve(BEARER)).thenReturn(new StaffPrincipal(STAFF.staffId(), EMAIL, StaffRole.ADMIN));
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + BEARER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.staffId").value(STAFF.staffId().toString()))
                .andExpect(jsonPath("$.role").value("ADMIN")).andExpect(jsonPath("$.accessToken").doesNotExist());
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer cu_" + "A".repeat(43)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginThrottleReturnsRetryAfterAndAdmitsAtTheWindowBoundary() throws Exception {
        String body = credentials(PASSWORD);
        for (int attempt = 0; attempt < 5; attempt++) {
            expectError(mvc.perform(request(LOGIN).content(body)), 401, "AUTHENTICATION_FAILED")
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE));
        }
        expectError(mvc.perform(request(LOGIN).content(body)), 429, "RATE_LIMITED")
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "300"));
        when(clock.instant()).thenReturn(now.plusSeconds(299));
        expectError(mvc.perform(request(LOGIN).content(body)), 429, "RATE_LIMITED")
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"));
        verify(authentication, times(5)).verify(EMAIL, PASSWORD);

        when(clock.instant()).thenReturn(now.plusSeconds(300));
        when(authentication.verify(EMAIL, PASSWORD)).thenReturn(STAFF);
        mvc.perform(request(LOGIN).content(body)).andExpect(status().isOk())
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(jsonPath("$.staffId").value(STAFF.staffId().toString()))
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
        verify(authentication, times(6)).verify(EMAIL, PASSWORD);
    }

    @Test
    void mediaAndDependencyErrorsUseTheApprovedEnvelopeWithoutSensitiveDetails() throws Exception {
        String body = credentials(PASSWORD);
        expectError(mvc.perform(request(LOGIN).contentType(MediaType.TEXT_PLAIN).content(body)),
                415, "UNSUPPORTED_MEDIA_TYPE");
        verifyNoInteractions(authentication);

        String internalMarker = "BE40-synthetic-internal-config-marker";
        when(authentication.verify(EMAIL, PASSWORD)).thenThrow(new StaffAuthentication.StaffUnavailable())
                .thenThrow(new IllegalStateException(internalMarker));
        expectError(mvc.perform(request(LOGIN).content(body)), 503, "SERVICE_UNAVAILABLE");
        var response = expectError(mvc.perform(request(LOGIN).content(body)), 500, "INTERNAL_ERROR").andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain(internalMarker, "IllegalStateException");
    }

    private String credentials(String password) throws Exception {
        return mapper.writeValueAsString(Map.of("email", EMAIL, "password", password));
    }

    private static MockHttpServletRequestBuilder request(String path) {
        return post(path).contentType(MediaType.APPLICATION_JSON).header("X-Request-ID", REQUEST_ID);
    }

    private static ResultActions expectError(ResultActions result, int http, String code) throws Exception {
        return result.andExpect(status().is(http))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().stringValues("X-Request-ID", REQUEST_ID))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.*", hasSize(4)))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.requestId").value(REQUEST_ID))
                .andExpect(jsonPath("$.details").isMap())
                .andExpect(jsonPath("$.details").isEmpty())
                .andExpect(response -> assertThat(response.getResponse().getContentAsString())
                        .doesNotContain(EMAIL, PASSWORD, BEARER, "accessToken", "password_hash"));
    }
}
