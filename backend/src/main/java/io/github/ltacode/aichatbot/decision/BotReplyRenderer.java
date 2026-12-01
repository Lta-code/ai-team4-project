package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.GreetingEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.product.FashionProductFacts;
import io.github.ltacode.aichatbot.product.ProductFacts;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
public final class BotReplyRenderer {
    private static final int MAX_RECOMMENDATIONS = 5;
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");

    public Result render(DecisionResult decision) {
        if (decision == null || decision.originalIntent() == null) {
            return new Result(Status.INVALID_EVIDENCE, null);
        }
        String text = switch (decision.decision()) {
            case AUTO_REPLY -> renderGrounded(decision);
            case CLARIFY -> renderClarification(decision);
            case HANDOFF -> null;
        };
        if (text == null) {
            return new Result(Status.INVALID_EVIDENCE, null);
        }
        return CustomerText.usableLiteral(text)
                ? new Result(Status.RENDERED, text) : new Result(Status.INVALID_CONTENT, null);
    }

    private static String renderGrounded(DecisionResult decision) {
        return switch (decision.reasonCode()) {
            case APPROVED_GREETING -> decision.originalIntent() == Intent.GREETING
                    && decision.evidence() instanceof GreetingEvidence evidence
                    && DecisionEngine.GREETING.equals(evidence.template()) ? DecisionEngine.GREETING : null;
            case VERIFIED_FAQ_TEMPLATE -> renderFaq(decision);
            case VERIFIED_PRODUCT_FACTS -> renderProducts(decision);
            default -> null;
        };
    }

    private static String renderClarification(DecisionResult decision) {
        final String generic = "Bạn có thể cung cấp thêm thông tin để tôi hiểu rõ yêu cầu của bạn không?";
        boolean product = switch (decision.originalIntent()) {
            case PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION -> true;
            default -> false;
        };
        return switch (decision.reasonCode()) {
            case LOW_CONFIDENCE, MODEL_FALLBACK -> "Bạn có thể mô tả rõ hơn nội dung cần hỗ trợ không?";
            case MISSING_REQUIRED_SLOT -> product ? "Bạn có thể cung cấp thêm thông tin về sản phẩm cần tư vấn không?" : generic;
            case AMBIGUOUS_PRODUCT -> product ? "Bạn có thể cho biết tên hoặc mã sản phẩm chính xác không?" : generic;
            case MULTIPLE_FAQ_TOPICS -> switch (decision.originalIntent()) {
                case SHIPPING_INFO, RETURN_REFUND -> "Bạn muốn được hỗ trợ về nội dung nào trước?";
                default -> generic;
            };
            case INVALID_INPUT, INVALID_CRITERIA, UNCLEAR_REQUESTED_FACTS, FAQ_UNCLEAR,
                    PARTIAL_COMPARISON, DUPLICATE_COMPARISON -> generic;
            default -> null;
        };
    }

    private static String renderFaq(DecisionResult decision) {
        if ((decision.originalIntent() != Intent.SHIPPING_INFO && decision.originalIntent() != Intent.RETURN_REFUND)
                || !(decision.evidence() instanceof FaqEvidence evidence) || evidence.match() == null
                || evidence.match().outcome() != FaqMatchResult.Outcome.MATCHED
                || DecisionEngine.verifiedFaq(decision.originalIntent(), evidence).decision() != PredictionDecision.AUTO_REPLY) {
            return null;
        }
        return evidence.match().evidence().answerTemplate();
    }

    private static String renderProducts(DecisionResult decision) {
        var intent = decision.originalIntent();
        String heading = switch (intent) {
            case PRODUCT_INFO -> "Thông tin sản phẩm:";
            case PRODUCT_COMPARISON -> "So sánh theo thông tin đã ghi nhận:";
            case PRODUCT_RECOMMENDATION -> "Sản phẩm phù hợp với tiêu chí:";
            default -> null;
        };
        if (heading == null || !(decision.evidence() instanceof ProductEvidence evidence)
                || !validProducts(intent, evidence)) {
            return null;
        }
        var lookup = evidence.lookup();
        boolean recommendation = intent == Intent.PRODUCT_RECOMMENDATION;
        int displayed = recommendation ? Math.min(lookup.products().size(), MAX_RECOMMENDATIONS) : lookup.products().size();
        StringBuilder reply = new StringBuilder(heading);
        for (int index = 0; index < lookup.products().size(); index++) {
            ProductFacts product = lookup.products().get(index);
            boolean display = index < displayed;
            if (display) {
                reply.append("\n- ").append(product.name()).append(" (").append(product.sku()).append(')');
            }
            for (ProductFact fact : evidence.requestedFacts()) {
                String value = renderFact(product, fact);
                if (value == null) {
                    return null;
                }
                if (display) {
                    reply.append(" | ").append(value);
                }
            }
        }
        if (recommendation && (lookup.truncated() || displayed < lookup.products().size())) {
            reply.append("\nDanh sách chỉ hiển thị một phần kết quả phù hợp.");
        }
        return reply.toString();
    }

    private static boolean validProducts(Intent intent, ProductEvidence evidence) {
        var lookup = evidence.lookup();
        boolean recommendation = intent == Intent.PRODUCT_RECOMMENDATION;
        if (lookup == null || lookup.products().isEmpty() || lookup.products().size() > 20
                || !lookup.unresolved().isEmpty() || !evidence.missingFacts().isEmpty()
                || lookup.issues().stream().anyMatch(issue -> issue != Issue.MULTIPLE_PRODUCT_REFERENCES)
                || new HashSet<>(evidence.requestedFacts()).size() != evidence.requestedFacts().size()
                || (!recommendation && evidence.requestedFacts().isEmpty())) {
            return false;
        }
        Set<UUID> ids = new HashSet<>();
        Set<String> skus = new HashSet<>();
        for (ProductFacts product : lookup.products()) {
            if (product.id() == null || !ids.add(product.id()) || !usableField(product.sku())
                    || product.fashion() != null && product.fashion().ambiguousFit()
                    || !skus.add(product.sku()) || !usableField(product.name())) {
                return false;
            }
        }
        if (recommendation && lookup.outcome() == ProductLookupResult.Outcome.RECOMMENDATION_RESULTS) {
            return lookup.references().isEmpty();
        }
        return DecisionEngine.identityProblem(intent, lookup) == null && lookup.references().stream()
                .allMatch(ref -> lookup.products().contains(ref.candidates().getFirst()));
    }

    private static String renderFact(ProductFacts product, ProductFact fact) {
        var attributes = product.attributes();
        var price = product.price();
        var stock = product.stockQty();
        var fashion = product.fashion();
        return switch (fact) {
            case PRICE -> price != null && price.signum() >= 0 && price.compareTo(MAX_PRICE) <= 0
                    && price.stripTrailingZeros().scale() <= 2 ? "Giá ghi nhận: " + price.stripTrailingZeros().toPlainString() + " VND" : null;
            case STOCK -> stock != null && stock >= 0 ? "Số lượng tồn ghi nhận: " + stock : null;
            case ACCESSORY_TYPE -> attributes != null && usableField(attributes.accessoryType())
                    ? "Loại phụ kiện: " + attributes.accessoryType() : null;
            case CONNECTION -> attributes != null && usableField(attributes.connection())
                    ? "Kết nối: " + attributes.connection() : null;
            case RAM_GB -> attributes != null && attributes.ramGb() != null && attributes.ramGb() > 0
                    ? "RAM: " + attributes.ramGb() + " GB" : null;
            case STORAGE_GB -> attributes != null && attributes.storageGb() != null && attributes.storageGb() > 0
                    ? "Dung lượng lưu trữ: " + attributes.storageGb() + " GB" : null;
            case FASHION_COLORS -> fashion == null || fashion.facts().colors().isEmpty() ? null
                    : "Màu của sản phẩm: " + String.join(", ", fashion.facts().colors().stream().sorted().toList());
            case FASHION_SIZES -> fashion == null || fashion.facts().sizes().isEmpty() ? null
                    : "Size của sản phẩm: " + String.join(", ", fashion.facts().sizes().keySet().stream().sorted().toList());
            case FASHION_SELECTION -> fashionSelection(fashion);
            case FASHION_VARIANT_STOCK -> {
                var selection = fashionSelection(fashion);
                if (selection == null || fashion.color() == null || fashion.size() == null || fashion.variantStock() == null
                        || fashion.variantStock() < 0) {
                    yield null;
                }
                yield selection + " | Tồn kho của cặp màu–size: " + fashion.variantStock();
            }
            case UNSUPPORTED_SPECIFICATION -> null;
        };
    }

    private static String fashionSelection(FashionProductFacts.Match match) {
        if (match == null || match.ambiguousFit() || match.color() == null && match.size() == null) {
            return null;
        }
        if (match.color() == null) {
            return "Size phù hợp: " + match.size();
        }
        return match.size() == null ? "Màu phù hợp: " + match.color()
                : "Màu–size phù hợp: " + match.color() + " / " + match.size();
    }

    private static boolean usableField(String field) {
        return CustomerText.usableLiteral(field) && field.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                || cp == 0x2028 || cp == 0x2029);
    }

    public enum Status { RENDERED, INVALID_EVIDENCE, INVALID_CONTENT }

    public record Result(Status status, String content) {
        @Override
        public String toString() {
            return "BotReplyRenderResult[status=" + status + "]";
        }
    }
}
