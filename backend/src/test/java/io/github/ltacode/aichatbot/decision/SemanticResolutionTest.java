package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;

class SemanticResolutionTest {
    @org.junit.jupiter.api.Test
    void productFactLabelFragmentsAreNotIndependentProductIdentities() {
        var raw = new io.github.ltacode.aichatbot.ml.MlAnalysis(
                io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.PRODUCT_INFO, new java.math.BigDecimal("0.99"), "phobert-joint-v1",
                java.util.List.of(new io.github.ltacode.aichatbot.ml.MlAnalysis.Entity(
                        io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.PRODUCT,"Mô"),
                        new io.github.ltacode.aichatbot.ml.MlAnalysis.Entity(
                        io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.PRODUCT,"sản phẩm FP")));
        var result = new FashionSemanticResolver().resolve("Mô tả sản phẩm FP-001",raw,java.util.List.of("Áo thun nam Regular Logo"));
        org.junit.jupiter.api.Assertions.assertTrue(result.slots().productTerms().isEmpty());
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("FP-001"),result.slots().skus());
    }
    private final DecisionEngine engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));

    @ParameterizedTest
    @ValueSource(strings = {"Mình muốn liên hệ nhân viên", "Tôi cần trao đổi với tư vấn viên", "Chuyển sang người thật giúp tôi",
            "Tôi không muốn tiếp tục nói chuyện với bot", "Tôi muốn gặp nhân viên và hỏi áo khoác",
            "Anh cần nói với nhân viên", "Em muốn dừng trò chuyện với trợ lý ảo"})
    void explicitHumanRequestsOverrideWrongLowConfidenceModel(String text) {
        var analysis = new MlAnalysis(RETURN_REFUND, new BigDecimal("0.48"), "synthetic-component", List.of());
        assertThat(engine.beforeLookup(text, analysis).orElseThrow().reasonCode())
                .isEqualTo(DecisionResult.ReasonCode.HUMAN_SUPPORT_REQUESTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tôi không cần gặp nhân viên", "Đừng chuyển sang nhân viên", "Tôi chỉ muốn AI tư vấn",
            "Bạn tôi nói \"muốn gặp nhân viên\"", "Nếu cần thì tôi sẽ liên hệ nhân viên", "Tôi không muốn ngừng nói chuyện với bot",
            "Chưa cần liên hệ với nhân viên", "Mình chưa muốn gặp người thật"})
    void negatedQuotedAndConditionalRequestsDoNotEscalate(String text) {
        assertThat(SafetyOverrideRules.explicitlyRequestsHuman(text)).isFalse();
    }

    @Test
    void rawAnalysisIsPreservedWhenCategoryInfoBecomesSearch() {
        var raw = new MlAnalysis(PRODUCT_INFO, new BigDecimal("0.99"), "synthetic-component", List.of());
        var resolution = new FashionSemanticResolver().resolve("Có áo sơ mi nữ dưới 400k không?", raw, List.of());
        assertThat(resolution.intent()).isEqualTo(PRODUCT_RECOMMENDATION);
        assertThat(resolution.slots().fashion().category()).isEqualTo("ao_so_mi");
        assertThat(resolution.slots().fashion().gender()).isEqualTo("nữ");
        assertThat(raw.intent()).isEqualTo(PRODUCT_INFO);
    }

    @ParameterizedTest
    @ValueSource(strings = {"áo thun", "áo sơ mi", "áo polo", "áo khoác", "quần jeans", "quần kaki", "quần short", "váy", "đồ thể thao", "hoodie"})
    void bothRawProductIntentsUseTheSameCategorySearch(String category) {
        var resolver = new FashionSemanticResolver();
        String expectedCategory = null;
        for (var intent : List.of(PRODUCT_INFO, PRODUCT_RECOMMENDATION)) {
            var raw = new MlAnalysis(intent, new BigDecimal("0.99"), "synthetic-component",
                    List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, category)));
            var result = resolver.resolve("Shop có " + category + " không?", raw, List.of());
            assertThat(result.intent()).isEqualTo(PRODUCT_RECOMMENDATION);
            assertThat(result.slots().issues()).isEmpty();
            if (expectedCategory == null) expectedCategory = result.slots().fashion().category();
            assertThat(result.slots().fashion().category()).isNotNull().isEqualTo(expectedCategory);
        }
    }

    @Test
    void partialNerDoesNotOverrideExactSkuAndImplicitBudgetIsScoped() {
        var raw = new MlAnalysis(PRODUCT_INFO, new BigDecimal("0.99"), "synthetic-component",
                List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "FP")));
        var resolver = new FashionSemanticResolver();
        for (int i = 1; i <= 30; i++) {
            var slots = resolver.resolve("fp-%03d giá bao nhiêu?".formatted(i), raw, List.of()).slots();
            assertThat(slots.skus()).containsExactly("FP-%03d".formatted(i));
            assertThat(slots.productTerms()).isEmpty();
            assertThat(slots.issues()).isEmpty();
        }
        var budget = resolver.resolve("Mình có 2 triệu để mua áo khoác", raw, List.of()).slots();
        assertThat(budget.prices()).singleElement().satisfies(price -> {
            assertThat(price.comparison()).isEqualTo(io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE);
            assertThat(price.vnd()).isEqualByComparingTo("2000000");
        });
        assertThat(budget.unresolved()).isEmpty();
        assertThat(resolver.resolve("Cho tôi thông tin sản phẩm", raw, List.of()).slots().issues())
                .contains(io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue.PRODUCT_REQUIRED);
        assertThat(new SlotExtractor().extract("Tôi đã thanh toán 2 triệu cho áo khoác", raw).prices())
                .noneMatch(p -> p.comparison() == io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE);
    }

    @Test
    void exactNamesAliasesConflictsAndMultipleSkusRemainDistinct() {
        var resolver = new FashionSemanticResolver();
        var raw = new MlAnalysis(PRODUCT_INFO, new BigDecimal("0.99"), "synthetic-component",
                List.of(new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "áo thun nam regular")));
        var names = List.of("Áo thun nam Regular Logo", "áo phông nam logo", "Áo thun nữ Boxy cơ bản");
        var exact = resolver.resolve("Cho tôi xem áo thun nam Regular Logo", raw, names).slots();
        assertThat(exact.productTerms()).containsExactly("áo thun nam regular logo");
        var alias = resolver.resolve("Giá áo phông nam logo bao nhiêu?", new MlAnalysis(PRODUCT_INFO,
                raw.confidence(), raw.modelVersion(), List.of()), names).slots();
        assertThat(alias.productTerms()).containsExactly("áo phông nam logo");
        var conflict = resolver.resolve("FP-001 và Áo thun nữ Boxy cơ bản giá bao nhiêu?",
                new MlAnalysis(PRODUCT_INFO, raw.confidence(), raw.modelVersion(), List.of()), names).slots();
        assertThat(conflict.skus()).containsExactly("FP-001");
        assertThat(conflict.productTerms()).containsExactly("áo thun nữ boxy cơ bản");
        assertThat(conflict.fashion().gender()).isNull();
        var pair = resolver.resolve("FP-001 và FP-002 giá bao nhiêu?", new MlAnalysis(PRODUCT_INFO,
                raw.confidence(), raw.modelVersion(), List.of()), names).slots();
        assertThat(pair.skus()).containsExactly("FP-001", "FP-002");
        assertThat(pair.issues()).contains(io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue.MULTIPLE_PRODUCT_REFERENCES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tôi có 2 triệu tiền học phí, tìm áo khoác", "Tôi đã mua áo khoác giá 2 triệu",
            "Mình có 2 triệu tiền hoàn, tư vấn áo khoác"})
    void incidentalAmountsAreNotConvertedToMaximumBudget(String text) {
        var raw = new MlAnalysis(PRODUCT_RECOMMENDATION, new BigDecimal("0.99"), "synthetic-component", List.of());
        var resolved = new FashionSemanticResolver().resolve(text, raw, List.of());
        if (resolved.active()) {
            assertThat(resolved.slots().prices()).noneMatch(p -> p.comparison()
                    == io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE);
        }
    }

    @Test
    void complaintLabelFromReportedSpeechDoesNotOverrideTheSpeakersPurchaseRequest() {
        var raw = new MlAnalysis(COMPLAINT, new BigDecimal("0.99"), "synthetic-component", List.of());
        assertThat(engine.beforeLookup("Bạn tôi bảo 'cần gặp người thật', còn mình muốn mua váy", raw)
                .orElseThrow().reasonCode()).isEqualTo(DecisionResult.ReasonCode.UNSUPPORTED_INTENT);
        assertThat(engine.beforeLookup("Bạn tôi bảo 'cần gặp người thật', áo bị rách, mình muốn mua váy", raw)
                .orElseThrow().reasonCode()).isEqualTo(DecisionResult.ReasonCode.COMPLAINT_DETECTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Đừng chuyển em qua tư vấn viên", "Mình chưa cần gặp nhân viên", "Tôi không muốn liên hệ với người thật"})
    void explicitDeclineIsNotTurnedIntoAHandoffByAComplaintLabel(String text) {
        var raw = new MlAnalysis(COMPLAINT, new BigDecimal("0.99"), "synthetic-component", List.of());
        assertThat(engine.beforeLookup(text, raw).orElseThrow().decision())
                .isEqualTo(io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY);
        assertThat(new BotReplyRenderer().render(engine.beforeLookup(text, raw).orElseThrow()).status())
                .isEqualTo(BotReplyRenderer.Status.RENDERED);
        assertThat(engine.beforeLookup(text + ", tôi muốn khiếu nại", raw).orElseThrow().decision())
                .isEqualTo(io.github.ltacode.aichatbot.prediction.PredictionDecision.HANDOFF);
    }

    @Test
    void categoryGroupLabelsAreResolvedWithoutDroppingOtherUnknownCategories() {
        var raw = new MlAnalysis(PRODUCT_INFO, new BigDecimal("0.99"), "synthetic-component", List.of());
        var resolver = new FashionSemanticResolver();
        var group = resolver.resolve("Shop có danh mục quần nào?", raw, List.of());
        assertThat(group.outsideDomain()).isFalse();
        assertThat(group.slots().fashion().categoryGroup()).containsExactly("quan_jeans", "quan_kaki", "quan_short");
        assertThat(group.slots().unresolved()).isEmpty();
        assertThat(resolver.resolve("Danh mục tai nghe và quần", raw, List.of()).outsideDomain()).isTrue();
    }
}
