package io.github.ltacode.aichatbot.customer;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CustomerAuthController.class)
@AutoConfigureMockMvc(addFilters=false)
@ActiveProfiles("test")
class CustomerAuthControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean CustomerAuthService auth;
    @MockitoBean io.github.ltacode.aichatbot.staff.UnifiedStaffLogin staff;
    private static final CustomerAuthService.Account ACCOUNT=new CustomerAuthService.Account(UUID.randomUUID(),"Nguyễn Văn An","an.qa","an@example.test",true,Instant.EPOCH,Instant.EPOCH);
    private static final String REGISTER="""
            {"fullName":"Nguyễn Văn An","username":"an.qa","email":"an@example.test","password":"Password123","confirmPassword":"Password123"}
            """;

    @Test void unifiedCustomerLoginRotatesPreviousCookieAndStaffToken() throws Exception {
        String oldStaff = "st_" + "A".repeat(43);
        String oldCustomer = "cu_" + "A".repeat(43);
        when(auth.identifierKind("an.qa")).thenReturn(CustomerAuthService.IdentifierKind.CUSTOMER_OR_UNKNOWN);
        when(auth.login("an.qa", " Password123 ", oldCustomer)).thenReturn(new CustomerAuthService.Issued("cu_" + "B".repeat(43),
                new CustomerAuthService.Login(UUID.randomUUID(), ACCOUNT, Instant.now().plusSeconds(7200))));
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1")
                .header("Authorization", "Bearer " + oldStaff).cookie(new jakarta.servlet.http.Cookie(CustomerAuthController.COOKIE, oldCustomer))
                .contentType("application/json").content("{\"identifier\":\" AN.QA \",\"password\":\" Password123 \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("HttpOnly")));
        verify(staff).revoke(oldStaff);
    }

    @ParameterizedTest @ValueSource(strings = {"STAFF", "ADMIN"})
    void unifiedInternalLoginClearsCookieAndReturnsOnlyBearer(String role) throws Exception {
        String email = role.toLowerCase(java.util.Locale.ROOT) + "@example.test";
        String oldCustomer = "cu_" + "A".repeat(43);
        when(auth.identifierKind(email)).thenReturn(CustomerAuthService.IdentifierKind.INTERNAL);
        when(staff.login(anyString(), eq(email), eq("Secret123"), isNull(), any(Runnable.class))).thenAnswer(call -> {
            call.getArgument(4, Runnable.class).run();
            return new io.github.ltacode.aichatbot.staff.UnifiedStaffLogin.LoginResponse(UUID.randomUUID(), email,
                    io.github.ltacode.aichatbot.staff.StaffRole.valueOf(role), "st_" + "B".repeat(43), "Bearer", Instant.now());
        });
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1")
                .cookie(new jakarta.servlet.http.Cookie(CustomerAuthController.COOKIE, oldCustomer)).contentType("application/json")
                .content("{\"identifier\":\"" + email.toUpperCase(java.util.Locale.ROOT) + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.tokenType").value("Bearer")).andExpect(jsonPath("$.customer").doesNotExist())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
        verify(auth).revoke(oldCustomer);
        verify(auth, never()).login(anyString(), anyString(), any());
    }

    @Test void ambiguousIdentifierIsDeniedWithoutTryingEitherPasswordVerifier() throws Exception {
        when(auth.identifierKind("collision@example.test")).thenReturn(CustomerAuthService.IdentifierKind.COLLISION);
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1").contentType("application/json")
                .content("{\"identifier\":\"COLLISION@example.test\",\"password\":\"Secret123\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"))
                .andExpect(jsonPath("$.role").doesNotExist()).andExpect(header().doesNotExist("Set-Cookie"));
        verify(auth, never()).login(anyString(), anyString(), any());
        verifyNoInteractions(staff);
    }

    @Test void unifiedEndpointSharesCustomerThrottleWithLegacyEndpoint() throws Exception {
        String identifier = "shared.throttle";
        when(auth.login(eq(identifier), anyString(), any())).thenThrow(new CustomerAuthService.BadCredentials());
        String body = "{\"identifier\":\"shared.throttle\",\"password\":\"Secret123\"}";
        for (int i = 0; i < 12; i++) {
            mvc.perform(post("/api/v1/customer/auth/login").header("X-Customer-Request", "1").contentType("application/json")
                    .content(body)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1").contentType("application/json")
                .content(body)).andExpect(status().isTooManyRequests());
        verify(auth, never()).identifierKind(anyString());
    }

    @Test void unifiedEndpointKeepsOriginAndStrictBodyChecks() throws Exception {
        String body = "{\"identifier\":\"an.qa\",\"password\":\"Secret123\",\"role\":\"ADMIN\"}";
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1").header("Origin", "https://untrusted.example")
                .contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/unified-login").header("X-Customer-Request", "1").contentType("application/json")
                .content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(auth, staff);
    }

    @Test void registrationReturnsOnlyPublicAccountWithoutLoggingIn() throws Exception {
        when(auth.register(anyString(),anyString(),anyString(),anyString(),anyString())).thenReturn(ACCOUNT);
        mvc.perform(post("/api/v1/customer/auth/register").header("X-Customer-Request","1").contentType("application/json").content(REGISTER))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("an.qa"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist()).andExpect(header().doesNotExist("Set-Cookie"));
    }
    @ParameterizedTest @ValueSource(strings={"ADMIN","STAFF","CUSTOMER"})
    void callerCannotSendAnyRole(String role) throws Exception {
        mvc.perform(post("/api/v1/customer/auth/register").header("X-Customer-Request","1").contentType("application/json")
                .content(REGISTER.strip().replace("}",",\"role\":\""+role+"\"}"))).andExpect(status().isBadRequest());
        verifyNoInteractions(auth);
    }
    @Test void cookieCsrfProtectionIsIndependentOfStaffSecurity() throws Exception {
        mvc.perform(post("/api/v1/customer/auth/login").contentType("application/json").content("{\"identifier\":\"an.qa\",\"password\":\"Password123\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/customer/auth/logout").header("X-Customer-Request","1").header("Origin","https://untrusted.example").content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(auth);
    }
    @Test void loginSetsHttpOnlyCookieAndNeverEchoesTokenInBody() throws Exception {
        when(auth.login(eq("an.qa"),eq(" Password123 "),isNull())).thenReturn(new CustomerAuthService.Issued("cu_"+"A".repeat(43),
                new CustomerAuthService.Login(UUID.randomUUID(),ACCOUNT,Instant.now().plusSeconds(7200))));
        mvc.perform(post("/api/v1/customer/auth/login").header("X-Customer-Request","1").contentType("application/json")
                .content("{\"identifier\":\"an.qa\",\"password\":\" Password123 \"}"))
                .andExpect(status().isOk()).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("HttpOnly")))
                .andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("SameSite=Strict")))
                .andExpect(jsonPath("$.customer.id").value(ACCOUNT.id().toString())).andExpect(jsonPath("$.token").doesNotExist());
    }
    @Test void meUsesOnlyCookieAndRejectsClientSelectedIdentity() throws Exception {
        mvc.perform(get("/api/v1/customer/auth/me").queryParam("customerId",UUID.randomUUID().toString())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/customer/auth/me")).andExpect(status().isUnauthorized());
    }
    @Test void inactiveOrUnknownCredentialHasSamePublicError() throws Exception {
        when(auth.login(anyString(),anyString(),any())).thenThrow(new CustomerAuthService.BadCredentials());
        mvc.perform(post("/api/v1/customer/auth/login").header("X-Customer-Request","1").contentType("application/json")
                .content("{\"identifier\":\"unknown\",\"password\":\"Password123\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Thông tin đăng nhập chưa đúng hoặc tài khoản không khả dụng."));
    }
    @Test void logoutRevokesCookieInsteadOfClientOnlyState() throws Exception {
        mvc.perform(post("/api/v1/customer/auth/logout").header("X-Customer-Request","1")
                .cookie(new jakarta.servlet.http.Cookie(CustomerAuthController.COOKIE,"cu_"+"A".repeat(43))).content("{}"))
                .andExpect(status().isOk()).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("Max-Age=0")));
        verify(auth).revoke("cu_"+"A".repeat(43));
    }

    @Test void repeatedRejectedLoginsAreRateLimitedBeforeHashing() throws Exception {
        when(auth.login(eq("throttle.qa"),anyString(),any())).thenThrow(new CustomerAuthService.BadCredentials());
        for (int i=0;i<12;i++) mvc.perform(post("/api/v1/customer/auth/login").header("X-Customer-Request","1").contentType("application/json")
                .content("{\"identifier\":\"throttle.qa\",\"password\":\"Password123\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/customer/auth/login").header("X-Customer-Request","1").contentType("application/json")
                .content("{\"identifier\":\"throttle.qa\",\"password\":\"Password123\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        verify(auth,times(12)).login(eq("throttle.qa"),anyString(),any());
    }
}
