package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotInputTest {
    @Test
    void keepsMeaningfulPunctuationAndAccentsInANormalizedCopy() {
        String original = Normalizer.normalize("\u00a0  Máy\u00a0 tính  Galaxy S26 Ultra+ USB-C / 256GB\n",
                Normalizer.Form.NFD);
        assertThat(SlotText.valid(original)).isTrue();
        assertThat(SlotText.normalize(original)).isEqualTo("máy tính galaxy s26 ultra+ usb-c / 256gb");
        assertThat(Normalizer.isNormalized(original, Normalizer.Form.NFC)).isFalse();
    }

    @Test
    void countsUnicodeScalarsAndRejectsInvalidSurrogates() {
        assertThat(SlotText.valid("😀".repeat(4_000))).isTrue();
        assertThat(SlotText.valid("😀".repeat(4_001))).isFalse();
        assertThat(SlotText.valid("r" + (char) 0xD800)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"\t\n\u00a0", "text\u0000"})
    void rejectsInvalidCustomerOrEntityText(String invalid) {
        assertThat(SlotText.valid(invalid)).isFalse();
    }

    @Test
    void phraseMatchingUsesUnicodeWordBoundaries() {
        assertThat(SlotText.nextMention("ultralaptop", "laptop", 0)).isEqualTo(-1);
        assertThat(SlotText.nextMention("test_laptop", "laptop", 0)).isEqualTo(-1);
        assertThat(SlotText.nextMention("(laptop)", "laptop", 0)).isEqualTo(1);
    }

    @Test
    void preservesOrderedRepeatedEntityEvidenceAndRedactsDiagnostics() {
        var product = new Entity(EntityType.PRODUCT, "iPhone 17 Pro+");
        var color = new Entity(EntityType.COLOR, "đen");
        var source = List.of(product, color, product);
        var analysis = new MlAnalysis(Intent.PRODUCT_INFO, BigDecimal.ONE, "synthetic", source);

        String text = "iPhone 17 Pro+ đen, iPhone 17 Pro+";
        var mentions = SlotEntities.read(text, SlotText.normalize(text), analysis);

        assertThat(mentions).extracting(SlotExtractionResult.EntityMention::original)
                .containsExactly("iPhone 17 Pro+", "đen", "iPhone 17 Pro+");
        assertThat(mentions).allMatch(SlotExtractionResult.EntityMention::supportedByText);
        assertThat(mentions.toString()).doesNotContain("iPhone", "đen");
        assertThat(analysis.entities()).containsExactlyElementsOf(source);
        assertThatThrownBy(mentions::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void recordsUnmatchedEvidenceWithoutInventingOffsets() {
        var analysis = new MlAnalysis(Intent.PRODUCT_INFO, BigDecimal.ONE, "synthetic",
                List.of(new Entity(EntityType.PRODUCT, "another product")));
        assertThat(SlotEntities.read("written product", "written product", analysis)).singleElement()
                .satisfies(mention -> assertThat(mention.supportedByText()).isFalse());
    }

    @Test
    void boundsDirectCallerEntityCountAndCumulativeText() {
        var repeated = new Entity(EntityType.PRODUCT, "x");
        var many = new MlAnalysis(Intent.PRODUCT_INFO, BigDecimal.ONE, "synthetic",
                Collections.nCopies(2_501, repeated));
        var longText = "x".repeat(4_000);
        var large = new MlAnalysis(Intent.PRODUCT_INFO, BigDecimal.ONE, "synthetic",
                Collections.nCopies(17, new Entity(EntityType.PRODUCT, longText)));
        assertThatThrownBy(() -> SlotEntities.read("x", "x", many))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid slot analysis input");
        assertThatThrownBy(() -> SlotEntities.read(longText, longText, large))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid slot entity input");
    }

    @ParameterizedTest
    @CsvSource({"0,0,0.00", "0.01,0,0.01", "9999999999.99,0,9999999999.99",
            "300,3,300000.00", "2.5,6,2500000.00", "0.00001,3,0.01"})
    void usesExactArithmeticForCatalogNumeric(String input, int exponent, String expected) {
        assertThat(VndPrice.exact(new BigDecimal(input), exponent)).isEqualTo(new BigDecimal(expected));
    }

    @ParameterizedTest
    @CsvSource({"-0.01,0", "10000000000,0", "0.001,0", "12345678901234567890123456789,6"})
    void rejectsOutOfRangeOrInexactAmounts(String input, int exponent) {
        assertThatThrownBy(() -> VndPrice.exact(new BigDecimal(input), exponent)).isInstanceOf(ArithmeticException.class);
    }
}
