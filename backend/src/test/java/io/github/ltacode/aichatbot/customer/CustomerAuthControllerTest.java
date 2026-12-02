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
    private static final CustomerAuthService.Account ACCOUNT=new CustomerAuthService.Account(UUID.randomUUID(),"Nguyễn Văn An","an.qa","an@example.test",true,Instant.EPOCH,Instant.EPOCH);
    private static final String REGISTER="""
            {"fullName":"Nguyễn Văn An","username":"an.qa","email":"an@example.test","password":"Password123","confirmPassword":"Password123"}
            """;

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
