package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.GTE;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE;
import static io.github.ltacode.aichatbot.slot.SlotExtractorTest.analysis;
import static org.assertj.core.api.Assertions.assertThat;

class PriceExpressionsTest {
    private final SlotExtractor extractor = new SlotExtractor();

    @ParameterizedTest
    @CsvSource({"giá thấp hơn 400 nghìn,LT,400000.00", "thấp hơn 249k,LT,249000.00", "cao hơn 249k,GT,249000.00",
            "từ 249000 đồng,GTE,249000.00"})
    void preservesStrictBoundsForExplicitPriceSynonyms(String input, Comparison operator, String expected) {
        var result=extract(input);
        assertThat(result.prices()).containsExactly(new Price(operator,new BigDecimal(expected)));
        assertThat(result.unresolved()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"dưới 300k,LT,300000.00", "không quá 300k,LTE,300000.00",
            "300 nghìn,AMOUNT_ONLY,300000.00", "tối đa 300 ngàn,LTE,300000.00",
            "2 triệu,AMOUNT_ONLY,2000000.00", "'2,5 triệu',AMOUNT_ONLY,2500000.00",
            "trên 500k,GT,500000.00", "ít nhất 500k,GTE,500000.00",
            "tối thiểu 500000 VND,GTE,500000.00", "dưới 300.000 đồng,LT,300000.00",
            "'tối đa 9.999.999.999,99 VND',LTE,9999999999.99",
            "'không quá 0,00001k',LTE,0.01", "tối đa 0 đồng,LTE,0.00",
            ">= 500000 đồng,GTE,500000.00"})
    void preservesApprovedOperatorsAndExactVnd(String input, Comparison operator, String expected) {
        var result = extract(input);
        assertThat(result.prices()).containsExactly(new Price(operator, new BigDecimal(expected)));
        assertThat(result.issues()).containsExactlyElementsOf(operator == Comparison.AMOUNT_ONLY
                ? List.of(Issue.PRICE_WITHOUT_OPERATOR) : List.of());
    }

    @Test
    void keepsBothInclusiveRangeBoundsAndIntersectsAdditionalConstraints() {
        var result = extract("từ 500k đến 1 triệu và dưới 950k");
        assertThat(result.prices()).containsExactly(new Price(GTE, new BigDecimal("500000.00")),
                new Price(LTE, new BigDecimal("1000000.00")),
                new Price(Comparison.LT, new BigDecimal("950000.00")));
        assertThat(result.issues()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"từ 1 triệu đến 500k", "trên 500k và không quá 500k",
            "dưới 0 VND", "trên 9999999999,99 đồng", "trên 0,01 đồng và dưới 0,02 đồng"})
    void rejectsEmptySetOfRepresentableCatalogPrices(String input) {
        var result = extract(input);
        assertThat(result.prices()).isNotEmpty();
        assertThat(result.issues()).containsExactly(Issue.CONTRADICTORY_PRICE_BOUNDS);
        assertThat(result.unresolved()).anyMatch(value -> value.criterion() == Criterion.PRICE);
    }

    @Test
    void equalInclusiveRangeAndAdjacentInclusiveEndpointAreFeasible() {
        assertThat(extract("từ 0 đồng đến 0 đồng").issues()).isEmpty();
        assertThat(extract("trên 0,01 đồng và không quá 0,02 đồng").issues()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"dưới 300,PRICE_WITHOUT_VND_UNIT", "từ 500 đến 1 triệu,PRICE_WITHOUT_VND_UNIT",
            "500 USD,PRICE_EXPRESSION_NOT_SUPPORTED", "$500,PRICE_EXPRESSION_NOT_SUPPORTED",
            "500 baht,PRICE_EXPRESSION_NOT_SUPPORTED", "không muốn dưới 300k,PRICE_EXPRESSION_NOT_SUPPORTED",
            "giảm 30%,PRICE_EXPRESSION_NOT_SUPPORTED", "trả góp 500k mỗi tháng,PRICE_EXPRESSION_NOT_SUPPORTED",
            "500k/tháng,PRICE_EXPRESSION_NOT_SUPPORTED", "tầm 2 triệu,PRICE_EXPRESSION_NOT_SUPPORTED",
            "300-500k,PRICE_EXPRESSION_NOT_SUPPORTED", "dưới 300k hoặc 500k,PRICE_EXPRESSION_NOT_SUPPORTED",
            "dưới 2 triệu 500k,PRICE_EXPRESSION_NOT_SUPPORTED", "dưới 2 triệu rưỡi,PRICE_EXPRESSION_NOT_SUPPORTED",
            "không dưới 500k,PRICE_EXPRESSION_NOT_SUPPORTED", "2.500 triệu,AMBIGUOUS_PRICE_SEPARATOR",
            "dưới -300k,INVALID_PRICE", "dưới −300k,INVALID_PRICE", "dưới 10000000000 đồng,INVALID_PRICE",
            "'không quá 0,001 đồng',INVALID_PRICE", "dưới 300..000 VND,INVALID_PRICE"})
    void exposesUnsupportedOrInvalidPriceWithoutInventingBound(String input, Issue expectedIssue) {
        var result = extract(input);
        assertThat(result.prices()).isEmpty();
        assertThat(result.issues()).containsExactly(expectedIssue);
        assertThat(result.unresolved()).anyMatch(value -> value.criterion() == Criterion.PRICE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"iPhone 17", "Galaxy S26", "256GB", "16GB RAM", "Bluetooth 5.3",
            "màn hình 6,7 inch", "RT-PK-001", "2.500", "a999k", "300khz"})
    void avoidsConvertingNonPriceNumbersToMoney(String input) {
        var result = extract(input);
        assertThat(result.prices()).isEmpty();
        assertThat(result.unresolved()).noneMatch(value -> value.criterion() == Criterion.PRICE);
    }

    private SlotExtractionResult extract(String text) {
        return extractor.extract(text, analysis(Intent.FALLBACK));
    }
}
