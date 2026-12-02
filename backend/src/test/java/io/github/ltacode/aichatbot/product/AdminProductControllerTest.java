package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.AdminProductRepository.Field;
import io.github.ltacode.aichatbot.staff.StaffPrincipal;
import io.github.ltacode.aichatbot.staff.StaffRole;
import java.math.BigDecimal;
import java.util.EnumMap;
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

import static io.github.ltacode.aichatbot.product.AdminProductController.PATH;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminProductController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(AdminProductControllerTest.PrincipalResolver.class)
@ActiveProfiles("test")
class AdminProductControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final StaffPrincipal ADMIN = new StaffPrincipal(ID, "admin@example.invalid", StaffRole.ADMIN);
    private static final String TARGET = PATH + "/" + ID;
    private static final String CREATE = "{\"sku\":\"RT-PK-001\",\"name\":\"Demo\"}";

    @Autowired private MockMvc mvc;
    @MockitoBean private AdminProductService products;

    @BeforeEach
    void setPrincipal() {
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
    @ValueSource(strings = {"{}", "{\"sku\":\"RT-PK-002\"}", "{\"name\":null}", "{\"name\":\"\\u00a0\"}",
            "{\"price\":250}", "{\"price\":\"-1.00\"}", "{\"price\":\"10000000000.00\"}", "{\"price\":\"0.000\"}",
            "{\"stockQty\":0.0}", "{\"stockQty\":-1}", "{\"stockQty\":2147483648}", "{\"category\":\"tai_nghe\"}",
            "{\"isActive\":null}", "{\"role\":\"ADMIN\"}", "{\"id\":\"123\"}", "{\"createdAt\":\"2026-01-01T00:00:00Z\"}",
            "{\"updatedAt\":null}", "{\"name\":\"one\",\"name\":\"two\"}", "{\"name\":\"one\"} {}",
            "{\"attributes\":null}", "{\"attributes\":{\"source\":{}}}", "{\"attributes\":{\"ram_gb\":8.5}}",
            "{\"attributes\":{\"connection\":[\"Bluetooth\"]}}", "{\"attributes\":{\"connection\":\"unknown\"}}",
            "{\"attributes\":{\"ram_gb\":8,\"ram_gb\":16}}"})
    void rejectsInvalidPatchBeforePersistence(String body) throws Exception {
        mvc.perform(patch(TARGET).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(products);
    }

    @Test
    void createNormalizesSkuAndPreservesTypedValues() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                {"sku":"\u00a0rt-pk-999\u3000","name":"  Điện thoại  Demo  ","category":null,
                 "price":"0.00","stockQty":0,"attributes":{"ram_gb":8.0,"connection":"Bluetooth"}}
                """)).andExpect(status().isCreated());
        var expected = new EnumMap<Field, Object>(Field.class);
        expected.put(Field.NAME, "Điện thoại  Demo");
        expected.put(Field.CATEGORY, null);
        expected.put(Field.PRICE, new BigDecimal("0.00"));
        expected.put(Field.STOCK_QTY, 0);
        expected.put(Field.ATTRIBUTES, "{\"ram_gb\":8,\"connection\":\"Bluetooth\"}");
        verify(products).create(ADMIN, "RT-PK-999", expected);
    }

    @Test
    void rejectsBadCreateTransportAndInvalidPathOrQuery() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(CREATE))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(new byte[]{'{', (byte) 0xff, '}'}))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"sku\":\"RT-DT-001\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"sku\":\"GENERIC-1\",\"name\":\"Demo\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).queryParam("role", "ADMIN").contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(PATH + "/bad-id").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Demo\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(products);
    }

    @Test
    void listUsesApprovedDefaultsBoundsAndQueryValidation() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isOk());
        verify(products).list(null, null, null, 0, 50);
        mvc.perform(get(PATH).queryParam("q", "\u00a0ĐIỆN\u00a0thoại").queryParam("category", "\u0085dien_thoai")
                        .queryParam("isActive", "false").queryParam("page", "999").queryParam("pageSize", "100"))
                .andExpect(status().isOk());
        verify(products).list("\u00a0ĐIỆN\u00a0thoại", "dien_thoai", false, 999, 100);
        clearInvocations(products);
        for (String query : new String[]{"page=1000", "pageSize=0", "isActive=FALSE", "isActive=true&isActive=false",
                "isActive=", "minPrice=0.00", "page=1&page=1", "q="}) {
            mvc.perform(get(PATH + "?" + query)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(products);
    }

    @Test
    void databaseErrorsAreSanitized() throws Exception {
        when(products.list(null, null, null, 0, 50))
                .thenThrow(new DataAccessResourceFailureException("synthetic database detail"))
                .thenThrow(new IllegalStateException("synthetic application detail"));
        mvc.perform(get(PATH)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("synthetic"))));
        mvc.perform(get(PATH)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("synthetic"))));
    }

    @Test
    void acceptsFashionCreateWithBasicEditableAttributes() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("""
                {"sku":"FP-031","name":"Demo Shirt","category":"ao_so_mi","price":"299000.00",
                 "stockQty":5,"attributes":{"sizes":["M"],"colors":["Trắng"],"material":"Cotton","description":"Demo"},
                 "isActive":true}
                """))
                .andExpect(status().isCreated());
        verify(products).create(eq(ADMIN), eq("FP-031"), argThat(fields ->
                "ao_so_mi".equals(fields.get(Field.CATEGORY)) && fields.get(Field.ATTRIBUTES).toString().contains("Cotton")));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PrincipalResolver implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }
}
