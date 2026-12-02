package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;

class PhobertBusinessPolicyTest {
    @Test
    void mergedCategorySkuIsOneIdentityNotOverlappingReferences() {
        var slots = new SlotExtractor().extract("Áo thun FP-001 giá bao nhiêu?", analysis(PRODUCT_INFO, "Áo thun FP-001"));
        assertThat(slots.skus()).containsExactly("FP-001");
        assertThat(slots.productTerms()).isEmpty();
        assertThat(slots.issues()).isEmpty();
    }

    @Test
    void categoryAndBothMeasurementsAreEnoughForSizeAdvice() {
        var slots = new SlotExtractor().extract("Tôi cao 170cm nặng 65kg, mặc áo thun size gì?", analysis(PRODUCT_INFO, "áo thun"));
        assertThat(slots.fashion().heightCm()).isEqualByComparingTo("170");
        assertThat(slots.fashion().weightKg()).isEqualByComparingTo("65");
        assertThat(slots.fashion().category()).isEqualTo("ao_thun");
        assertThat(slots.issues()).isEmpty();
    }

    @Test
    void noMatchingBudgetIsNotMissingInformation() {
        var engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));
        var lookup = new ProductLookupResult(ProductLookupResult.Outcome.NOT_FOUND, List.of(), false, List.of(), List.of(), List.of());
        var decision = engine.product(PRODUCT_RECOMMENDATION, ProductFactRequest.from("tìm áo thun dưới 10k", true, false), lookup);
        assertThat(new BotReplyRenderer().render(decision).content()).contains("chưa có", "tiêu chí");
    }

    private static MlAnalysis analysis(MlAnalysis.Intent intent, String product) {
        return new MlAnalysis(intent, new BigDecimal("0.98"), "phobert-joint-v1",
                List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, product)));
    }
}
