package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.ProductCatalogService.Filters;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static io.github.ltacode.aichatbot.product.ProductCatalogController.PATH;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductCatalogController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(ProductCatalogService.class)
@ActiveProfiles("test")
class ProductCatalogControllerTest {
    private static final Filters NO_FILTERS = new Filters(null, null, null, null);
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired private MockMvc mvc;
    @MockitoBean private ProductCatalogQuery query;

    @ParameterizedTest
    @CsvSource({"page, -1", "page, 1000", "page, 2147483648", "pageSize, 0", "pageSize, 101", "pageSize, 1.0",
            "category, LAPTOP", "category, tai_nghe", "minPrice, -1.00", "minPrice, 00.00", "minPrice, 1",
            "maxPrice, 10000000000.00", "maxPrice, 1.000", "maxPrice, 1e2", "isActive, false", "sort, name"})
    void invalidParametersAreRejectedBeforeQuery(String name, String value) throws Exception {
        mvc.perform(get(PATH).queryParam(name, value)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(query);
    }

    @Test
    void invalidSearchRangeAndRepeatedParametersAreRejectedBeforeQuery() throws Exception {
        for (String q : new String[]{"", "\u0085\u00a0\u3000", "🖥".repeat(256), "abc\0def", "\ud800"}) {
            mvc.perform(get(PATH).param("q", q)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(PATH).queryParam("q", "x", "x")).andExpect(status().isBadRequest());
        mvc.perform(get(PATH).queryParam("minPrice", "0.02").queryParam("maxPrice", "0.01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).header("X-Request-ID", "invalid")).andExpect(status().isBadRequest());
        verifyNoInteractions(query);
    }

    @Test
    void fashionCategoryIncludesSourceVariantsAndImagesWithoutChangingStoredNullStock() throws Exception {
        var filters = new Filters(null, "ao_so_mi", null, null);
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {"source":{"product":{"product_id":"P004","image_url":"https://example.test/shirt.jpg"},
                 "variants":[{"sku":"P004-W-M","color":"Trắng","size":"M","stock_quantity":5,"price":299000}],
                 "aliases":[{"alias":"shirt"}]}}
                """);
        var product = new ProductFacts(ID, "FP-004", "Shirt", "ao_so_mi", new java.math.BigDecimal("299000"), null,
                new ProductFacts.Attributes(null, null, null, null), null, data);
        when(query.browse(filters, 51, 0L)).thenReturn(java.util.List.of(product));
        mvc.perform(get(PATH).queryParam("category", "ao_so_mi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].attributes.source.product.product_id").value("P004"))
                .andExpect(jsonPath("$.products[0].attributes.source.variants[0].stock_quantity").value(5))
                .andExpect(jsonPath("$.products[0].attributes.source.product.image_url").value("https://example.test/shirt.jpg"));
    }

    @Test
    void maximumUnicodeLengthAndLastPageAreBounded() throws Exception {
        String q = "🖥".repeat(255);
        var filters = new Filters(q, "laptop", null, null);
        var product = new ProductFacts(ID, "DEMO-001", "Demo", "laptop", null, null,
                new ProductFacts.Attributes(null, null, null, null));
        when(query.browse(filters, 101, 99_900L)).thenReturn(Collections.nCopies(101, product));

        mvc.perform(get(PATH).queryParam("q", q).queryParam("category", "\u00a0laptop\u0085")
                        .queryParam("page", "999").queryParam("pageSize", "100").header("X-Request-ID", ID))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(999))
                .andExpect(jsonPath("$.pageSize").value(100)).andExpect(jsonPath("$.products.length()").value(100))
                .andExpect(jsonPath("$.hasMore").value(false)).andExpect(header().string("X-Request-ID", ID.toString()))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(query).browse(filters, 101, 99_900L);
    }

    @Test
    void databaseAndUnexpectedFailuresUseSanitizedErrorResponses() throws Exception {
        when(query.browse(NO_FILTERS, 51, 0L)).thenThrow(new DataAccessResourceFailureException("synthetic JDBC detail"))
                .thenThrow(new IllegalArgumentException("synthetic internal detail"));
        mvc.perform(get(PATH)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE")).andExpect(jsonPath("$.details").isEmpty())
                .andExpect(content().string(not(containsString("synthetic"))));
        mvc.perform(get(PATH)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR")).andExpect(jsonPath("$.details").isEmpty())
                .andExpect(content().string(not(containsString("synthetic"))));
    }
}
