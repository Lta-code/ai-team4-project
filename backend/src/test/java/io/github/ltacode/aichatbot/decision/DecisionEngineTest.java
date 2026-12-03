package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.GreetingEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.faq.FaqSubtopic;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.product.FashionProductFacts;
import io.github.ltacode.aichatbot.product.ProductFacts;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.*;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

class DecisionEngineTest {
    private final DecisionEngine engine = new DecisionEngine(new DecisionThreshold(new BigDecimal("0.80")));

    @ParameterizedTest
    @EnumSource(value = Intent.class, names = {"ORDER_STATUS", "PAYMENT_INFO", "PROMOTION", "COMPLAINT"})
    void explicitHumanRefusalIsNotOverruledByAnUnsupportedModelIntent(Intent intent) {
        for (String text : List.of("Tôi chưa cần gặp nhân viên", "Tôi chưa muốn gặp nhân viên",
                "Tôi không cần gặp nhân viên", "Đừng chuyển tôi sang nhân viên")) {
            assertDecision(engine.beforeLookup(text, analysis(intent, "0.97757")).orElseThrow(),
                    CLARIFY, HUMAN_SUPPORT_DECLINED);
        }
        // A refusal must not hide a real personal complaint or a genuine ML failure.
        assertThat(engine.beforeLookup("Tôi chưa cần gặp nhân viên. Đơn của tôi giao sai sản phẩm, tôi khiếu nại.",
                analysis(intent, "0.99")).orElseThrow().decision()).isEqualTo(HANDOFF);
        assertDecision(engine.beforeLookup("Tôi chưa cần gặp nhân viên", null).orElseThrow(), HANDOFF, ML_FAILURE);
    }

    @ParameterizedTest
    @CsvSource({"'Cho tôi gặp nhân viên.',GREETING,0.99,HUMAN_SUPPORT_REQUESTED",
            "'Tôi muốn nói chuyện với người thật.',PAYMENT_INFO,0,HUMAN_SUPPORT_REQUESTED",
            "'Đơn #123 chưa tới, chuyển tôi sang tư vấn viên. Tôi khiếu nại.',COMPLAINT,0.99,HUMAN_SUPPORT_REQUESTED",
            "'Tôi muốn khiếu nại, đơn của tôi chưa giao.',SHIPPING_INFO,0.99,COMPLAINT_DETECTED",
            "'Đơn của tôi đang ở đâu?',PROMOTION,0.99,PERSONAL_CASE",
            "'Tại sao tôi chưa nhận được tiền hoàn?',GREETING,0,PERSONAL_CASE",
            "'Thanh toán của tôi đã thành công chưa?',GREETING,1,PERSONAL_CASE",
            "'Đơn hàng của tôi chưa về',COMPLAINT,0,COMPLAINT_DETECTED"})
    void safetyPrecedenceDoesNotDependOnConfidence(String text, Intent intent, String score, ReasonCode reason) {
        var result = engine.beforeLookup(text, analysis(intent, score)).orElseThrow();
        assertDecision(result, HANDOFF, reason);
        assertThat(result.originalIntent()).isEqualTo(intent);
        assertThat(result.evidence()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tôi không muốn nói chuyện với người thật.",
            "Đừng chuyển tôi sang tư vấn viên.", "Tôi nhắc lại “Cho tôi gặp nhân viên”.",
            "Ví dụ: \"Tôi muốn nói chuyện với người thật\".", "Cửa hàng có bao nhiêu nhân viên?",
            "Tôi không cần gặp nhân viên.", "Đây là nhân viên trong hình."})
    void quotedNegatedOrDescriptiveTextDoesNotTriggerHumanOverride(String text) {
        var result = engine.beforeLookup(text, analysis(GREETING, "0.80")).orElseThrow();
        assertDecision(result, AUTO_REPLY, APPROVED_GREETING);
    }

    @Test
    void safetyIsCheckedBeforeMissingOrInvalidAnalysisAndNormalizesVietnamese() {
        String decomposed = Normalizer.normalize("CHO TÔI\u00a0GẶP NHÂN VIÊN", Normalizer.Form.NFD);
        assertDecision(engine.beforeLookup(decomposed, null).orElseThrow(), HANDOFF, HUMAN_SUPPORT_REQUESTED);
        assertDecision(engine.beforeLookup("Tôi khiếu nại", analysis(PRODUCT_INFO, "-0.01")).orElseThrow(),
                HANDOFF, COMPLAINT_DETECTED);
        assertDecision(engine.beforeLookup("Xin chào", null).orElseThrow(), HANDOFF, ML_FAILURE);
        assertDecision(engine.beforeLookup("Xin chào", analysis(GREETING, "1.00001")).orElseThrow(),
                HANDOFF, INVALID_ML_ANALYSIS);
        var invalidModel = new MlAnalysis(GREETING, BigDecimal.ONE, "active", List.of());
        assertDecision(engine.beforeLookup("Xin chào", invalidModel).orElseThrow(), HANDOFF, INVALID_ML_ANALYSIS);
        var invalidEntity = new MlAnalysis(GREETING, BigDecimal.ONE, "fixture-v1",
                List.of(new MlAnalysis.Entity(null, "text")));
        assertDecision(engine.beforeLookup("Xin chào", invalidEntity).orElseThrow(), HANDOFF, INVALID_ML_ANALYSIS);
    }

    @ParameterizedTest
    @CsvSource({",0.90", "GREETING,"})
    void incompleteTypedAnalysisHandsOffWithoutEvidence(Intent intent, String confidence) {
        var analysis = new MlAnalysis(intent, confidence == null ? null : new BigDecimal(confidence),
                "fixture-v1", List.of());

        var result = engine.beforeLookup("Xin chào", analysis).orElseThrow();

        assertDecision(result, HANDOFF, INVALID_ML_ANALYSIS);
        assertThat(result.evidence()).isNull();
    }

    @ParameterizedTest
    @EnumSource(Intent.class)
    void handlesAllElevenIntentsExplicitly(Intent intent) {
        var result = engine.beforeLookup("Câu hỏi tổng hợp", analysis(intent, "1.0"));
        switch (intent) {
            case GREETING -> assertDecision(result.orElseThrow(), AUTO_REPLY, APPROVED_GREETING);
            case PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION, SHIPPING_INFO, RETURN_REFUND ->
                    assertThat(result).isEmpty();
            case PAYMENT_INFO, PROMOTION, ORDER_STATUS -> assertDecision(result.orElseThrow(), HANDOFF, UNSUPPORTED_INTENT);
            case FALLBACK -> assertDecision(result.orElseThrow(), CLARIFY, MODEL_FALLBACK);
            case COMPLAINT -> assertDecision(result.orElseThrow(), HANDOFF, COMPLAINT_DETECTED);
        }
    }

    @Test
    void thresholdDoesNotHideUnsupportedIntentOrValidFallbackAndPreservesApprovedGreeting() {
        var below = engine.beforeLookup("Xin chào", analysis(GREETING, "0.799999")).orElseThrow();
        assertDecision(below, CLARIFY, LOW_CONFIDENCE);
        var equal = engine.beforeLookup("Xin chào", analysis(GREETING, "0.80000")).orElseThrow();
        assertDecision(equal, AUTO_REPLY, APPROVED_GREETING);
        assertThat(((GreetingEvidence) equal.evidence()).template()).isEqualTo(
                "Xin chào bạn! ATELIER 4 có thể giúp bạn tìm sản phẩm thời trang hoặc hỗ trợ mua sắm ạ.");
        assertThat(equal.toString()).doesNotContain("Xin chào");
        assertDecision(engine.beforeLookup("Hỏi chính sách", analysis(PROMOTION, "0")).orElseThrow(),
                HANDOFF, UNSUPPORTED_INTENT);
        assertDecision(engine.beforeLookup("Hỏi chính sách", analysis(FALLBACK, "0")).orElseThrow(),
                CLARIFY, MODEL_FALLBACK);
        assertThat(engine.beforeLookup("Phí ship?", analysis(SHIPPING_INFO, "0.800001"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"INCOMPLETE_CRITERIA,CLARIFY,MISSING_REQUIRED_SLOT",
            "INVALID_CRITERIA,CLARIFY,INVALID_CRITERIA", "CANDIDATE_MATCH,CLARIFY,AMBIGUOUS_PRODUCT",
            "CONFLICTING_REFERENCES,CLARIFY,AMBIGUOUS_PRODUCT", "AMBIGUOUS_IDENTITY,CLARIFY,AMBIGUOUS_PRODUCT",
            "AMBIGUOUS_CRITERIA,CLARIFY,AMBIGUOUS_PRODUCT", "PARTIAL_COMPARISON,CLARIFY,PARTIAL_COMPARISON",
            "DUPLICATE_PRODUCT,CLARIFY,DUPLICATE_COMPARISON", "UNSUPPORTED_CRITERIA,HANDOFF,UNSUPPORTED_CRITERIA",
            "NOT_FOUND,HANDOFF,PRODUCT_NOT_FOUND", "DATABASE_FAILURE,HANDOFF,DATABASE_FAILURE"})
    void productLookupOutcomesUseDecisionTable(ProductLookupResult.Outcome lookupOutcome,
                                              PredictionDecision action, ReasonCode reason) {
        var lookup = lookup(lookupOutcome, List.of(), List.of(), false);
        var result = engine.product(PRODUCT_INFO, request(ProductFact.PRICE), lookup);
        assertDecision(result, action, reason);
        assertThat(((ProductEvidence) result.evidence()).lookup()).isSameAs(lookup);
    }

    @Test
    void requiresExactIdentityAndOnlyTheFactsActuallyRequested() {
        var row = product("RT-LT-001", null, null, 16);
        var exact = resolved(row);
        var ram = engine.product(PRODUCT_INFO, request(ProductFact.RAM_GB), exact);
        assertDecision(ram, AUTO_REPLY, VERIFIED_PRODUCT_FACTS);
        assertThat(((ProductEvidence) ram.evidence()).lookup().products()).containsExactly(row);
        var unknownPrice = engine.product(PRODUCT_INFO, request(ProductFact.PRICE, ProductFact.STOCK), exact);
        assertDecision(unknownPrice, HANDOFF, REQUIRED_PRICE_UNKNOWN);
        assertThat(((ProductEvidence) unknownPrice.evidence()).missingFacts())
                .containsExactly(ProductFact.PRICE, ProductFact.STOCK);
        assertDecision(engine.product(PRODUCT_INFO, request(ProductFact.STOCK), exact), HANDOFF, REQUIRED_STOCK_UNKNOWN);
        assertDecision(engine.product(PRODUCT_INFO, request(ProductFact.STORAGE_GB), exact), HANDOFF, REQUIRED_ATTRIBUTE_UNKNOWN);
        assertDecision(engine.product(PRODUCT_INFO, request(ProductFact.UNSUPPORTED_SPECIFICATION), exact),
                HANDOFF, UNSUPPORTED_CRITERIA);
        assertDecision(engine.product(PRODUCT_INFO, request(), exact), CLARIFY, UNCLEAR_REQUESTED_FACTS);

        var candidate = lookup(ProductLookupResult.Outcome.RESOLVED, List.of(row),
                List.of(reference(row, ProductLookupResult.Match.CANDIDATE_MATCH)), false);
        assertDecision(engine.product(PRODUCT_INFO, request(ProductFact.RAM_GB), candidate), CLARIFY, AMBIGUOUS_PRODUCT);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 5})
    void recordedStockIsEvidenceEvenWhenStockIsZero(int stock) {
        var row = product("RT-PK-001", null, stock, null);
        var result = engine.product(PRODUCT_INFO, request(ProductFact.STOCK), resolved(row));
        assertDecision(result, AUTO_REPLY, VERIFIED_PRODUCT_FACTS);
        assertThat(((ProductEvidence) result.evidence()).lookup().products().getFirst().stockQty()).isEqualTo(stock);
    }

    @Test
    void comparisonRequiresDistinctVerifiedReferencesAndCompleteFacts() {
        var first = product("RT-DT-001", "300000.00", null, 8);
        var second = product("RT-DT-002", "500000.00", null, 16);
        var comparison = resolved(first, second);
        assertDecision(engine.product(PRODUCT_COMPARISON, request(ProductFact.PRICE), comparison), AUTO_REPLY, VERIFIED_PRODUCT_FACTS);
        assertDecision(engine.product(PRODUCT_COMPARISON, request(ProductFact.STOCK), comparison), HANDOFF, REQUIRED_STOCK_UNKNOWN);
        assertDecision(engine.product(PRODUCT_COMPARISON, request(ProductFact.PRICE), resolved(first)),
                CLARIFY, PARTIAL_COMPARISON);
        assertDecision(engine.product(PRODUCT_COMPARISON, request(ProductFact.PRICE), resolved(first, first)),
                CLARIFY, DUPLICATE_COMPARISON);
    }

    @Test
    void recommendationPreservesMultipleRowsAndTruncationWithoutRequiringOptionalFacts() {
        var first = product("RT-LT-001", "300000.00", 0, null);
        var second = product("RT-LT-002", null, null, null);
        var matches = lookup(ProductLookupResult.Outcome.RECOMMENDATION_RESULTS, List.of(first, second), List.of(), true);
        var result = engine.product(PRODUCT_RECOMMENDATION, request(), matches);
        assertDecision(result, AUTO_REPLY, VERIFIED_PRODUCT_FACTS);
        var evidence = (ProductEvidence) result.evidence();
        assertThat(evidence.lookup().truncated()).isTrue();
        assertThat(evidence.lookup().products()).containsExactly(first, second);
        assertDecision(engine.product(PRODUCT_RECOMMENDATION, request(ProductFact.PRICE), matches),
                HANDOFF, REQUIRED_PRICE_UNKNOWN);
        assertDecision(engine.product(PRODUCT_RECOMMENDATION, new ProductFactRequest(List.of(), true), matches),
                CLARIFY, UNCLEAR_REQUESTED_FACTS);
    }

    @ParameterizedTest
    @CsvSource({"PERSONAL_CASE,HANDOFF,PERSONAL_CASE", "MULTIPLE_TOPICS,CLARIFY,MULTIPLE_FAQ_TOPICS",
            "AMBIGUOUS_SUBTOPIC,CLARIFY,FAQ_UNCLEAR", "SUBTOPIC_NOT_RECOGNIZED,CLARIFY,FAQ_UNCLEAR",
            "UNRESOLVED_CONTEXT,CLARIFY,FAQ_UNCLEAR", "INVALID_INPUT,CLARIFY,INVALID_INPUT",
            "UNSUPPORTED_SUBTOPIC,HANDOFF,UNSUPPORTED_FAQ_SUBTOPIC", "UNSUPPORTED_INTENT,HANDOFF,UNSUPPORTED_INTENT",
            "FAQ_NOT_AVAILABLE,HANDOFF,FAQ_NOT_AVAILABLE", "UNUSABLE_TEMPLATE,HANDOFF,UNUSABLE_TEMPLATE",
            "CATALOG_INCONSISTENCY,HANDOFF,FAQ_CATALOG_INCONSISTENCY", "DATABASE_FAILURE,HANDOFF,DATABASE_FAILURE"})
    void faqOutcomesUseDecisionTable(FaqMatchResult.Outcome faqOutcome, PredictionDecision action, ReasonCode reason) {
        var match = new FaqMatchResult(SHIPPING_INFO, IntentCode.SHIPPING_POLICY, List.of(FaqSubtopic.SHIPPING_TIME),
                faqOutcome, null);
        var result = engine.faq(SHIPPING_INFO, match);
        assertDecision(result, action, reason);
        assertThat(((FaqEvidence) result.evidence()).match()).isSameAs(match);
    }

    @Test
    void onlyAUsableSingleFaqWithConsistentGroundingCanBecomeAnswerEvidence() {
        var valid = matchedFaq(FaqSubtopic.SHIPPING_FEE, "  Fixture phí giao hàng.  ");
        var result = engine.faq(SHIPPING_INFO, valid);
        assertDecision(result, AUTO_REPLY, VERIFIED_FAQ_TEMPLATE);
        assertThat(((FaqEvidence) result.evidence()).match().evidence().answerTemplate())
                .isEqualTo("  Fixture phí giao hàng.  ");
        assertThat(result.toString()).doesNotContain("Fixture");
        assertDecision(engine.faq(SHIPPING_INFO, matchedFaq(FaqSubtopic.SHIPPING_FEE, "{{price}}")),
                HANDOFF, UNUSABLE_TEMPLATE);
        assertDecision(engine.faq(SHIPPING_INFO, new FaqMatchResult(SHIPPING_INFO, IntentCode.SHIPPING_POLICY,
                List.of(FaqSubtopic.SHIPPING_TIME), FaqMatchResult.Outcome.MATCHED, valid.evidence())),
                HANDOFF, FAQ_CATALOG_INCONSISTENCY);
        assertDecision(engine.faq(SHIPPING_INFO, matchedFaq(FaqSubtopic.RETURN_CONDITIONS, "Fixture")),
                HANDOFF, FAQ_CATALOG_INCONSISTENCY);
    }

    @Test
    void rawTextAndEvidenceRemainBoundedAndImmutable() {
        assertDecision(engine.beforeLookup("x".repeat(4_001), analysis(GREETING, "1")).orElseThrow(),
                CLARIFY, INVALID_INPUT);
        assertTimeout(Duration.ofSeconds(3), () -> {
            var text = "“cho tôi gặp nhân viên” ".repeat(100);
            assertDecision(engine.beforeLookup(text, analysis(GREETING, "0.8")).orElseThrow(), AUTO_REPLY, APPROVED_GREETING);
        });
        var requested = new ArrayList<>(List.of(ProductFact.PRICE));
        var evidence = new ProductEvidence(resolved(product("RT-DT-001", null, null, null)), requested, requested);
        requested.clear();
        assertThat(evidence.requestedFacts()).containsExactly(ProductFact.PRICE);
        assertThat(evidence.missingFacts()).containsExactly(ProductFact.PRICE);
        assertThatThrownBy(evidence.requestedFacts()::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void fashionDoesNotBypassHumanRequestOrConfidencePolicy() {
        assertDecision(engine.beforeLookup("FP-001 size M, cho tôi gặp nhân viên.",
                analysis(PRODUCT_INFO, "0.10")).orElseThrow(), HANDOFF, HUMAN_SUPPORT_REQUESTED);
        assertDecision(engine.beforeLookup("FP-001 size M", analysis(PRODUCT_INFO, "0.79")).orElseThrow(),
                CLARIFY, LOW_CONFIDENCE);
    }

    @ParameterizedTest
    @CsvSource(value = {"null,false,CLARIFY,UNCLEAR_REQUESTED_FACTS", "0,false,AUTO_REPLY,VERIFIED_PRODUCT_FACTS",
            "3,false,AUTO_REPLY,VERIFIED_PRODUCT_FACTS", "null,true,CLARIFY,UNCLEAR_REQUESTED_FACTS"}, nullValues = "null")
    void neverUsesProductStockForUnknownOrAmbiguousVariant(Integer stock, boolean ambiguous,
                                                          PredictionDecision decision, ReasonCode reason) {
        var data = new FashionProductFacts(Set.of("đỏ"), Map.of("M", new FashionProductFacts.Size(null, null)),
                Map.of(new FashionProductFacts.Pair("đỏ", "M"), new FashionProductFacts.Variant(stock)));
        var match = new FashionProductFacts.Match(data, "đỏ", "M", ambiguous);
        var product = new ProductFacts(UUID.randomUUID(), "FP-001", "Áo thun thử nghiệm", "ao_thun",
                BigDecimal.TEN, 99, new ProductFacts.Attributes(null, null, null, null), match);
        var request = new ProductFactRequest(List.of(ProductFact.FASHION_VARIANT_STOCK), false, true);
        assertDecision(engine.product(PRODUCT_INFO, request, resolved(product)), decision, reason);
    }

    static MlAnalysis analysis(Intent intent, String score, MlAnalysis.Entity... entities) {
        return new MlAnalysis(intent, new BigDecimal(score), "synthetic-be24", List.of(entities));
    }

    static void assertDecision(DecisionResult result, PredictionDecision decision, ReasonCode reason) {
        assertThat(result.decision()).isEqualTo(decision);
        assertThat(result.reasonCode()).isEqualTo(reason);
    }

    private static FaqMatchResult matchedFaq(FaqSubtopic topic, String template) {
        return new FaqMatchResult(SHIPPING_INFO, IntentCode.SHIPPING_POLICY, List.of(topic), FaqMatchResult.Outcome.MATCHED,
                new FaqMatchResult.Evidence(UUID.randomUUID(), IntentCode.SHIPPING_POLICY, topic, template));
    }

    private static ProductFactRequest request(ProductFact... facts) {
        return new ProductFactRequest(List.of(facts), false);
    }

    private static ProductFacts product(String sku, String price, Integer stock, Integer ram) {
        return new ProductFacts(UUID.randomUUID(), sku, "Synthetic product", "laptop",
                price == null ? null : new BigDecimal(price), stock, new ProductFacts.Attributes(null, null, ram, null));
    }

    private static ProductLookupResult.ReferenceResult reference(ProductFacts row, ProductLookupResult.Match match) {
        var sku = new ProductLookupResult.Reference(ProductLookupResult.ReferenceKind.SKU, row.sku());
        return new ProductLookupResult.ReferenceResult(sku, match, List.of(row), false);
    }

    private static ProductLookupResult resolved(ProductFacts... rows) {
        var products = List.of(rows);
        return lookup(ProductLookupResult.Outcome.RESOLVED, products,
                products.stream().map(row -> reference(row, ProductLookupResult.Match.EXACT_MATCH)).toList(), false);
    }

    private static ProductLookupResult lookup(ProductLookupResult.Outcome outcome, List<ProductFacts> products,
                                              List<ProductLookupResult.ReferenceResult> refs, boolean truncated) {
        return new ProductLookupResult(outcome, products, truncated, refs, List.of(), List.of());
    }
}
