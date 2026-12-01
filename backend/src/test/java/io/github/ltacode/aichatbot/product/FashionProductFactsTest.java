package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class FashionProductFactsTest {
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    @Test
    void keepsAbsentFactsAndIncompleteSizeChartsUnknown() throws Exception {
        assertThat(FashionProductFacts.read(null)).isNull();
        var empty = FashionProductFacts.read(json.readTree("{}"));
        assertThat(empty.colors()).isEmpty();
        assertThat(empty.sizes()).isEmpty();
        assertThat(empty.variants()).isEmpty();
        try (var source = Objects.requireNonNull(getClass().getResourceAsStream("/fashion/fashion-poc-v1.json"))) {
            var dataset = json.readTree(source);
            assertThat(dataset.path("classification").asText()).isEqualTo("SYNTHETIC_TEST_ONLY");
            for (var product : dataset.path("products")) {
                assertThat(FashionProductFacts.read(product.path("attributes_json").get("fashion")).sizes())
                        .isNotEmpty();
            }
            var incomplete = FashionProductFacts.read(dataset.path("products").get(1).path("attributes_json").get("fashion"));
            assertThat(incomplete.sizes().get("M").fits(new BigDecimal("170"), new BigDecimal("65"))).isFalse();
            assertThat(incomplete.variants().get(new FashionProductFacts.Pair("xanh", "M")).stockQty()).isNull();
        }
    }

    @Test
    void matchesStockOnlyForAnExplicitPairAndIncludesBothRangeBoundaries() throws Exception {
        try (var source = Objects.requireNonNull(getClass().getResourceAsStream("/fashion/fashion-poc-v1.json"))) {
            var product = json.readTree(source).path("products").get(0);
            var facts = FashionProductFacts.read(product.path("attributes_json").get("fashion"));
            assertThat(facts.variants().get(new FashionProductFacts.Pair("đỏ", "M")).stockQty()).isZero();
            assertThat(facts.variants().get(new FashionProductFacts.Pair("đen", "L")).stockQty()).isEqualTo(3);
            assertThat(facts.variants().get(new FashionProductFacts.Pair("đen", "M")).stockQty()).isNull();
            assertThat(facts.variants()).doesNotContainKey(new FashionProductFacts.Pair("đỏ", "L"));
            assertThat(facts.sizes().get("M").fits(new BigDecimal("160"), new BigDecimal("50"))).isTrue();
            assertThat(facts.sizes().get("M").fits(new BigDecimal("170"), new BigDecimal("65"))).isTrue();
            assertThat(facts.sizes().get("M").fits(new BigDecimal("160"), new BigDecimal("66"))).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null", "[]", "{\"colors\":\"red\"}", "{\"colors\":[\"đỏ\",\"đỏ\"]}",
        "{\"sizes\":[{\"code\":1}]}", "{\"sizes\":[{\"code\":\"M\"},{\"code\":\"M\"}]}",
        "{\"sizes\":[{\"code\":\"M\",\"height_cm\":{\"min\":170,\"max\":160}}]}",
        "{\"sizes\":[{\"code\":\"M\",\"weight_kg\":{\"min\":-1,\"max\":50}}]}",
        "{\"sizes\":[{\"code\":\"M\",\"weight_kg\":{\"min\":50}}]}",
        "{\"colors\":[\"đỏ\"],\"sizes\":[{\"code\":\"M\"}],\"variants\":[{\"color\":\"đen\",\"size\":\"M\"}]}",
        "{\"colors\":[\"đỏ\"],\"sizes\":[{\"code\":\"M\"}],\"variants\":[{\"color\":\"đỏ\",\"size\":\"L\"}]}",
        "{\"colors\":[\"đỏ\"],\"sizes\":[{\"code\":\"M\"}],\"variants\":[{\"color\":\"đỏ\",\"size\":\"M\",\"stock_qty\":-1}]}",
        "{\"colors\":[\"đỏ\"],\"sizes\":[{\"code\":\"M\"}],\"variants\":[{\"color\":\"đỏ\",\"size\":\"M\",\"stock_qty\":0.5}]}",
        "{\"colors\":[\"đỏ\"],\"sizes\":[{\"code\":\"M\"}],\"variants\":[{\"color\":\"đỏ\",\"size\":\"M\"},{\"color\":\"đỏ\",\"size\":\"M\"}]}"
    })
    void rejectsMalformedCatalogFacts(String source) throws Exception {
        var node = json.readTree(source);
        assertThatIllegalArgumentException().isThrownBy(() -> FashionProductFacts.read(node));
    }
}
