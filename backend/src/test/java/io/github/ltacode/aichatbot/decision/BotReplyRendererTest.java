package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.GreetingEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.faq.FaqSubtopic;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.FashionProductFacts;
import io.github.ltacode.aichatbot.product.ProductFacts;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Reference;
import io.github.ltacode.aichatbot.product.ProductLookupResult.ReferenceResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.CsvSource;

import static io.github.ltacode.aichatbot.decision.BotReplyRenderer.Status.*;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.APPROVED_GREETING;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.HUMAN_SUPPORT_REQUESTED;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.VERIFIED_FAQ_TEMPLATE;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.VERIFIED_PRODUCT_FACTS;
import static io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;
import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.*;
import static org.assertj.core.api.Assertions.assertThat;

class BotReplyRendererTest {
    private final BotReplyRenderer renderer = new BotReplyRenderer();

    @Test
    void handoffDoesNotRenderBotReplyContent() {
        var decision = new DecisionResult(HANDOFF, HUMAN_SUPPORT_REQUESTED, Intent.SHIPPING_INFO, null);

        var result = renderer.render(decision);

        assertThat(result.status()).isNotEqualTo(RENDERED);
        assertThat(result.content()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOW_CONFIDENCE|GREETING|Dạ, shop chưa hiểu rõ nội dung. Bạn diễn đạt lại hoặc chọn gặp nhân viên để được hỗ trợ nhé.",
            "MODEL_FALLBACK|FALLBACK|Dạ, shop chưa hiểu rõ nội dung. Bạn diễn đạt lại hoặc chọn gặp nhân viên để được hỗ trợ nhé.",
            "MISSING_REQUIRED_SLOT|PRODUCT_INFO|Dạ, bạn cho shop biết tên, mã hoặc loại sản phẩm cần tư vấn nhé.",
            "AMBIGUOUS_PRODUCT|PRODUCT_RECOMMENDATION|Dạ, bạn cho shop biết tên hoặc mã sản phẩm cụ thể để tư vấn chính xác nhé.",
            "MULTIPLE_FAQ_TOPICS|RETURN_REFUND|Dạ, bạn muốn shop hỗ trợ nội dung nào trước ạ?",
            "MISSING_REQUIRED_SLOT|GREETING|Dạ, bạn cho shop biết tên, mã hoặc loại sản phẩm cần tư vấn nhé.",
            "PARTIAL_COMPARISON|PRODUCT_COMPARISON|Dạ, shop chưa xác định rõ yêu cầu. Bạn mô tả thêm sản phẩm hoặc nội dung cần hỗ trợ giúp shop nhé.",
            "FAQ_UNCLEAR|SHIPPING_INFO|Dạ, bạn muốn hỏi thời gian giao hàng, phí vận chuyển hay điều kiện đổi trả ạ?"
    })
    void clarificationUsesOnlyApprovedReasonSpecificOrGenericTemplates(DecisionResult.ReasonCode reason,
                                                                          Intent intent, String expected) {
        var reply = renderer.render(new DecisionResult(CLARIFY, reason, intent, null));
        assertThat(reply.status()).isEqualTo(RENDERED);
        assertThat(reply.content()).isEqualTo(expected);
    }

    @Test
    void greetingMustBeTheApprovedLiteralWithConsistentPolicy() {
        var greeting = new GreetingEvidence(DecisionEngine.GREETING);
        assertThat(renderer.render(new DecisionResult(AUTO_REPLY, APPROVED_GREETING, Intent.GREETING, greeting)).content())
                .isEqualTo(DecisionEngine.GREETING);
        assertThat(renderer.render(new DecisionResult(AUTO_REPLY, APPROVED_GREETING, Intent.FALLBACK, greeting)).status())
                .isEqualTo(INVALID_EVIDENCE);
        assertThat(renderer.render(new DecisionResult(AUTO_REPLY, APPROVED_GREETING, Intent.GREETING,
                new GreetingEvidence("Invented wording"))).status()).isEqualTo(INVALID_EVIDENCE);
        assertThat(renderer.render(new DecisionResult(CLARIFY, APPROVED_GREETING, Intent.GREETING, greeting)).status())
                .isEqualTo(INVALID_EVIDENCE);
    }

    @Test
    void faqPreservesTemplateAndHandlesUnicodeBoundaryWithoutExpansion() {
        String template = "  Giao hàng 📦\nChi tiết đã được duyệt.  ";
        assertThat(renderer.render(faq(template)).content()).isEqualTo(template);
        assertThat(renderer.render(faq("📦".repeat(4000))).status()).isEqualTo(RENDERED);
        var missing = new FaqMatchResult(Intent.SHIPPING_INFO, IntentCode.SHIPPING_POLICY, List.of(FaqSubtopic.SHIPPING_TIME),
                FaqMatchResult.Outcome.FAQ_NOT_AVAILABLE, null);
        assertThat(renderer.render(new DecisionResult(AUTO_REPLY, VERIFIED_FAQ_TEMPLATE, Intent.SHIPPING_INFO,
                new FaqEvidence(missing))).status()).isEqualTo(INVALID_EVIDENCE);
    }

    static Stream<String> invalidTemplates() {
        return Stream.of(null, "", " \u00a0\r\n ", "📦".repeat(4001), "\ud83d", "\u0000",
                "Phí {shipping_fee}", "#\u007b1 + 2}", "<%= 1 + 2 %>", "Dấu \u0007");
    }

    @ParameterizedTest
    @MethodSource("invalidTemplates")
    void unsafeOrInvalidFaqDoesNotRender(String text) {
        assertThat(renderer.render(faq(text)).status()).isEqualTo(INVALID_EVIDENCE);
    }

    @Test
    void productInfoUsesExactPriceAndOnlyRequestedFacts() {
        var product = product(1, new BigDecimal("300000.25"), 0);
        var result = renderer.render(productDecision(Intent.PRODUCT_INFO, resolved(product), PRICE, RAM_GB));
        assertThat(result.content()).isEqualTo("Thông tin sản phẩm:\n- Mẫu 1 (SKU-1) | Giá ghi nhận: 300000.25 VND | RAM: 16 GB");
        assertThat(renderer.render(productDecision(Intent.PRODUCT_INFO, resolved(product), STOCK)).content())
                .contains("Số lượng tồn ghi nhận: 0").doesNotContain("Giá", "RAM", "còn hàng");
    }

    @Test
    void unknownOptionalFieldsAreOmittedAndRequiredNullCannotBeRendered() {
        var unknown = resolved(product(1, null, null));
        assertThat(renderer.render(productDecision(Intent.PRODUCT_INFO, unknown, RAM_GB)).content())
                .contains("RAM: 16 GB").doesNotContain("Giá", "tồn");
        assertThat(renderer.render(productDecision(Intent.PRODUCT_INFO, unknown, PRICE)).status()).isEqualTo(INVALID_EVIDENCE);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_INFO, unknown, STOCK)).status()).isEqualTo(INVALID_EVIDENCE);
    }

    @Test
    void comparisonRequiresCompleteDistinctVerifiedProducts() {
        var first = product(1, BigDecimal.ONE, 0);
        var second = product(2, new BigDecimal("2.20"), 10);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_COMPARISON, resolved(first, second), PRICE)).content())
                .isEqualTo("So sánh theo thông tin đã ghi nhận:\n- Mẫu 1 (SKU-1) | Giá ghi nhận: 1 VND\n- Mẫu 2 (SKU-2) | Giá ghi nhận: 2.2 VND");
        assertThat(renderer.render(productDecision(Intent.PRODUCT_COMPARISON, resolved(first), PRICE)).status())
                .isEqualTo(INVALID_EVIDENCE);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_COMPARISON, resolved(first, first), PRICE)).status())
                .isEqualTo(INVALID_EVIDENCE);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_COMPARISON,
                new ProductLookupResult(PARTIAL_COMPARISON, List.of(first), false, List.of(), List.of(), List.of()),
                PRICE)).status()).isEqualTo(INVALID_EVIDENCE);
    }

    @Test
    void recommendationDisclosesLookupAndDisplayTruncation() {
        List<ProductFacts> rows = IntStream.rangeClosed(1, 6).mapToObj(index -> product(index, null, null)).toList();
        String omitted = "Danh sách chỉ hiển thị một phần kết quả phù hợp.";
        assertThat(renderer.render(productDecision(Intent.PRODUCT_RECOMMENDATION, recommendation(rows, false))).content())
                .contains("SKU-5", omitted).doesNotContain("SKU-6", "tốt nhất", "tồn ghi nhận");
        assertThat(renderer.render(productDecision(Intent.PRODUCT_RECOMMENDATION,
                recommendation(rows.subList(0, 3), true))).content()).contains(omitted);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_RECOMMENDATION,
                recommendation(rows.subList(0, 3), false))).content()).doesNotContain(omitted);
        assertThat(renderer.render(productDecision(Intent.PRODUCT_RECOMMENDATION,
                new ProductLookupResult(UNSUPPORTED_CRITERIA, rows, false, List.of(), List.of(), List.of()))).status())
                .isEqualTo(INVALID_EVIDENCE);
    }

    @Test
    void oversizedProductAnswerIsRejectedWithoutDroppingAFact() {
        var longName = new ProductFacts(UUID.randomUUID(), "SKU-1", "é".repeat(4000), "Laptop", BigDecimal.ONE,
                0, new ProductFacts.Attributes(null, null, 16, 512));
        assertThat(renderer.render(productDecision(Intent.PRODUCT_INFO, resolved(longName), RAM_GB)).status())
                .isEqualTo(INVALID_CONTENT);
    }

    @Test
    void rendersKnownZeroOnlyForTheSelectedPair() {
        var data = new FashionProductFacts(Set.of("đỏ"), Map.of("M", new FashionProductFacts.Size(null, null)),
                Map.of(new FashionProductFacts.Pair("đỏ", "M"), new FashionProductFacts.Variant(0)));
        var match = new FashionProductFacts.Match(data, "đỏ", "M", false);
        var product = new ProductFacts(UUID.randomUUID(), "FP-001", "Áo thun thử nghiệm", "ao_thun",
                BigDecimal.TEN, 99, new ProductFacts.Attributes(null, null, null, null), match);
        var result = renderer.render(productDecision(Intent.PRODUCT_INFO, resolved(product), FASHION_VARIANT_STOCK));
        assertThat(result.status()).isEqualTo(RENDERED);
        assertThat(result.content()).contains("đỏ / M", "Tồn kho của cặp màu–size: 0").doesNotContain("99");
    }

    private static DecisionResult faq(String text) {
        var evidence = new FaqMatchResult.Evidence(UUID.randomUUID(), IntentCode.SHIPPING_POLICY,
                FaqSubtopic.SHIPPING_FEE, text);
        return new DecisionResult(AUTO_REPLY, VERIFIED_FAQ_TEMPLATE, Intent.SHIPPING_INFO,
                new FaqEvidence(new FaqMatchResult(Intent.SHIPPING_INFO, IntentCode.SHIPPING_POLICY,
                        List.of(FaqSubtopic.SHIPPING_FEE), FaqMatchResult.Outcome.MATCHED, evidence)));
    }

    private static ProductFacts product(int index, BigDecimal price, Integer stock) {
        return new ProductFacts(UUID.randomUUID(), "SKU-" + index, "Mẫu " + index, "Laptop", price, stock,
                new ProductFacts.Attributes(null, null, 16, 512));
    }

    private static ProductLookupResult resolved(ProductFacts... products) {
        var references = Stream.of(products).map(product -> new ReferenceResult(
                new Reference(ProductLookupResult.ReferenceKind.SKU, product.sku()), ProductLookupResult.Match.EXACT_MATCH,
                List.of(product), false)).toList();
        return new ProductLookupResult(RESOLVED, List.of(products), false, references, List.of(), List.of());
    }

    private static ProductLookupResult recommendation(List<ProductFacts> products, boolean truncated) {
        return new ProductLookupResult(RECOMMENDATION_RESULTS, products, truncated, List.of(), List.of(), List.of());
    }

    private static DecisionResult productDecision(Intent intent, ProductLookupResult lookup, ProductFact... facts) {
        return new DecisionResult(AUTO_REPLY, VERIFIED_PRODUCT_FACTS, intent,
                new ProductEvidence(lookup, List.of(facts), List.of()));
    }
}
