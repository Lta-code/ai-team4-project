package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.AMOUNT_ONLY;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.GT;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.GTE;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LT;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductPriceBoundsTest {
    @Test
    void preservesTightestLowerAndUpperAndStrictTies() {
        var bounds = ProductPriceBounds.from(List.of(price(GTE, "0"), price(GTE, "100"), price(GT, "100.0"),
                price(LTE, "500"), price(LTE, "300"), price(LT, "300.000"), price(LT, "400")));
        assertThat(bounds.lower()).isEqualTo(price(GT, "100.00"));
        assertThat(bounds.upper()).isEqualTo(price(LT, "300.00"));
    }

    @Test
    void standaloneAmountSuppliesNoPredicate() {
        var bounds = ProductPriceBounds.from(List.of(price(AMOUNT_ONLY, "300000")));
        assertThat(bounds.lower()).isNull();
        assertThat(bounds.upper()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0.01,0.01", "9999999999.99,9999999999.99", "300000.00,300000.00"})
    void permitsEqualInclusiveBoundsAndCatalogExtrema(String lower, String upper) {
        var bounds = ProductPriceBounds.from(List.of(price(GTE, lower), price(LTE, upper)));
        assertThat(bounds.upper().vnd()).isEqualByComparingTo(bounds.lower().vnd());
    }

    @ParameterizedTest
    @CsvSource({"0.01,0.02", "0.01,0.01", "500000,300000"})
    void rejectsEmptyIntervalsAtCatalogScale(String lower, String upper) {
        assertThatThrownBy(() -> ProductPriceBounds.from(List.of(price(GT, lower), price(LT, upper))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Empty catalog price interval");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "10000000000", "0.0001", "1e-2147483647", "1e2147483647"})
    void rejectsInvalidOrUnrepresentableValuesBeforeQuery(String value) {
        assertThatThrownBy(() -> ProductPriceBounds.from(List.of(price(LTE, value))))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void rejectsMissingOperatorOrValue() {
        assertThatThrownBy(() -> ProductPriceBounds.from(List.of(new Price(null, BigDecimal.ONE))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProductPriceBounds.from(List.of(new Price(LT, null))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Price price(Comparison comparison, String amount) {
        return new Price(comparison, new BigDecimal(amount));
    }
}
