package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.AdvisoryEvidence;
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
import java.util.List;
import io.github.ltacode.aichatbot.message.BotResponseMetadata;
import io.github.ltacode.aichatbot.message.BotResponseMetadata.*;
public final class BotReplyRenderer {
    private static final int MAX_RECOMMENDATIONS = 5;
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");

    public Result render(DecisionResult decision) {
        if (decision == null || decision.effectiveIntent() == null) {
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
                ? new Result(Status.RENDERED, text, safeMetadata(decision)) : new Result(Status.INVALID_CONTENT, null);
    }

    private static BotResponseMetadata safeMetadata(DecisionResult decision) {
        try { return metadata(decision); }
        catch (IllegalArgumentException | NullPointerException invalid) {
            org.slf4j.LoggerFactory.getLogger(BotReplyRenderer.class).warn("Skipping invalid optional BOT response metadata");
            return null; // Preserve the independently validated baseline text.
        }
    }

    private static BotResponseMetadata metadata(DecisionResult decision) {
        String kind = decision.decision() == PredictionDecision.CLARIFY ? "CLARIFY"
                : decision.reasonCode() == DecisionResult.ReasonCode.VERIFIED_FAQ_TEMPLATE ? "FAQ" : "GENERAL";
        List<ProductSnapshot> cards = List.of();
        List<QuickReply> actions = List.of();
        ResultInfo info = null;
        if (decision.decision() == PredictionDecision.AUTO_REPLY
                && decision.reasonCode() == DecisionResult.ReasonCode.VERIFIED_PRODUCT_FACTS
                && decision.evidence() instanceof ProductEvidence evidence
                && validProducts(decision.effectiveIntent(), evidence)
                && evidence.lookup().products().stream().allMatch(p -> p.sku().matches("FP-[0-9]{3}"))) {
            cards = evidence.lookup().products().stream().limit(3).map(BotReplyRenderer::snapshot).toList();
            kind = "PRODUCT";
            boolean more = evidence.lookup().truncated() || cards.size() < evidence.lookup().products().size();
            info = new ResultInfo(cards.size(), evidence.lookup().truncated() ? null : evidence.lookup().products().size(),more);
            if (cards.size() == 1) {
                String sku = cards.getFirst().sku();
                actions = List.of(new QuickReply("Xem chất liệu",sku+" có chất liệu gì?"),
                        new QuickReply("Xem màu sắc",sku+" có những màu gì?"),
                        new QuickReply("Xem kích thước",sku+" có những size gì?"));
            }
        } else if (decision.reasonCode() == DecisionResult.ReasonCode.VERIFIED_ADVISORY
                && decision.evidence() instanceof AdvisoryEvidence advice && validAdvice(advice)) {
            cards = advice.products().stream().map(BotReplyRenderer::snapshot).toList();
            actions = advice.actions();
            if (!cards.isEmpty()) {
                kind = "PRODUCT";
                info = new ResultInfo(cards.size(),cards.size(),false);
            }
        } else if (decision.decision() == PredictionDecision.AUTO_REPLY
                && decision.reasonCode() == DecisionResult.ReasonCode.APPROVED_GREETING) {
            actions = List.of(new QuickReply("Xem áo thun","Tìm áo thun"),
                    new QuickReply("Quần jeans nam","Tìm quần jeans nam"),
                    new QuickReply("Áo khoác dưới 500k","Tìm áo khoác dưới 500k"));
        }
        return new BotResponseMetadata(1,kind,cards,actions,info);
    }

    private static ProductSnapshot snapshot(ProductFacts p) {
        var inventory = p.inventory();
        var facts = inventory.facts();
        MatchedVariant pair = null;
        var match = p.fashion();
        if (match != null && match.color() != null && match.size() != null) {
            var stock = inventory.stock(match.color(),match.size());
            if (stock.quantity() != null) pair = new MatchedVariant(match.color(),match.size(),stock.quantity());
        }
        return new ProductSnapshot(p.id(),p.sku(),p.name(),p.category(),p.price(),p.stockQty(),
                facts == null ? List.of() : facts.colors().stream().sorted().toList(),
                facts == null ? List.of() : facts.sizes().keySet().stream().sorted().toList(),pair);
    }

    private static boolean validAdvice(AdvisoryEvidence a) {
        return CustomerText.usableLiteral(a.content()) && a.products().size() <= 3 && a.actions().size() <= 3
                && a.products().stream().map(ProductFacts::id).distinct().count() == a.products().size()
                && a.products().stream().allMatch(p -> p.id()!=null && p.sku()!=null && p.sku().matches("FP-[0-9]{3}")
                    && CustomerText.usableLiteral(p.name()));
    }

    private static String renderGrounded(DecisionResult decision) {
        return switch (decision.reasonCode()) {
            case VERIFIED_ADVISORY -> decision.evidence() instanceof AdvisoryEvidence a && validAdvice(a) ? a.content() : null;
            case APPROVED_GREETING -> decision.effectiveIntent() == Intent.GREETING
                    && decision.evidence() instanceof GreetingEvidence evidence
                    && DecisionEngine.GREETING.equals(evidence.template()) ? DecisionEngine.GREETING : null;
            case VERIFIED_FAQ_TEMPLATE -> renderFaq(decision);
            case VERIFIED_PRODUCT_FACTS -> renderProducts(decision);
            default -> null;
        };
    }

    private static String renderClarification(DecisionResult decision) {
        final String generic = "Dạ, shop chưa xác định rõ yêu cầu. Bạn mô tả thêm sản phẩm hoặc nội dung cần hỗ trợ giúp shop nhé.";
        boolean product = switch (decision.effectiveIntent()) {
            case PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION -> true;
            default -> false;
        };
        return switch (decision.reasonCode()) {
            case VERIFIED_ADVISORY -> decision.evidence() instanceof AdvisoryEvidence a && validAdvice(a) ? a.content() : null;
            case PARTIAL_PRODUCT_FACTS -> renderProducts(decision);
            case UNCLEAR_REQUESTED_FACTS -> decision.evidence() instanceof ProductEvidence evidence && !evidence.missingFacts().isEmpty()
                    ? renderProducts(decision) : generic;
            case HUMAN_SUPPORT_DECLINED -> "Dạ, shop tiếp tục hỗ trợ bạn bằng AI. Bạn muốn tìm sản phẩm hoặc cần tư vấn nội dung gì ạ?";
            case LOW_CONFIDENCE, MODEL_FALLBACK -> "Dạ, shop chưa hiểu rõ nội dung. Bạn diễn đạt lại hoặc chọn gặp nhân viên để được hỗ trợ nhé.";
            case NO_MATCHING_PRODUCTS -> decision.evidence() instanceof ProductEvidence evidence
                    && !evidence.lookup().references().isEmpty()
                    ? "Dạ, shop chưa tìm thấy sản phẩm theo mã hoặc tên bạn cung cấp. Bạn kiểm tra lại giúp shop nhé."
                    : "Dạ, rất tiếc shop chưa có sản phẩm phù hợp với các tiêu chí bạn yêu cầu. Bạn có muốn điều chỉnh ngân sách, màu hoặc size không ạ?";
            case OUTSIDE_DEMO_CATALOG -> "Dạ, ATELIER 4 hiện chuyên kinh doanh sản phẩm thời trang và chưa cung cấp mặt hàng này ạ.";
            case MISSING_REQUIRED_SLOT -> missingInformation(decision, generic);
            case AMBIGUOUS_PRODUCT -> product ? "Dạ, bạn cho shop biết tên hoặc mã sản phẩm cụ thể để tư vấn chính xác nhé." : generic;
            case MULTIPLE_FAQ_TOPICS -> switch (decision.effectiveIntent()) {
                case SHIPPING_INFO, RETURN_REFUND -> "Dạ, bạn muốn shop hỗ trợ nội dung nào trước ạ?";
                default -> generic;
            };
            case FAQ_UNCLEAR -> "Dạ, bạn muốn hỏi thời gian giao hàng, phí vận chuyển hay điều kiện đổi trả ạ?";
            case INVALID_INPUT, INVALID_CRITERIA, UNSUPPORTED_CRITERIA,
                    PARTIAL_COMPARISON, DUPLICATE_COMPARISON -> generic;
            default -> null;
        };
    }

    private static String missingInformation(DecisionResult decision, String generic) {
        if (!(decision.evidence() instanceof ProductEvidence evidence) || evidence.slots() == null) {
            return "Dạ, bạn cho shop biết tên, mã hoặc loại sản phẩm cần tư vấn nhé.";
        }
        var slots = evidence.slots();
        var fashion = slots.fashion();
        if (slots.issues().contains(Issue.FASHION_MEASUREMENTS_REQUIRED)) {
            String missing = fashion.heightCm() == null && fashion.weightKg() == null ? "chiều cao (cm) và cân nặng (kg)"
                    : fashion.heightCm() == null ? "chiều cao (cm)" : "cân nặng (kg)";
            return "Dạ, bạn cho shop biết thêm " + missing + " để đối chiếu bảng size nhé.";
        }
        return fashion.fitRequested() && fashion.category() == null
                ? "Dạ, bạn muốn shop tư vấn size cho loại hoặc mã sản phẩm nào ạ?"
                : "Dạ, bạn cho shop biết tên, mã hoặc loại sản phẩm cần tư vấn nhé.";
    }

    private static String renderFaq(DecisionResult decision) {
        if ((decision.effectiveIntent() != Intent.SHIPPING_INFO && decision.effectiveIntent() != Intent.RETURN_REFUND)
                || !(decision.evidence() instanceof FaqEvidence evidence) || evidence.match() == null
                || evidence.match().outcome() != FaqMatchResult.Outcome.MATCHED
                || DecisionEngine.verifiedFaq(decision.effectiveIntent(), evidence).decision() != PredictionDecision.AUTO_REPLY) {
            return null;
        }
        return evidence.match().evidence().answerTemplate();
    }

    private static String renderProducts(DecisionResult decision) {
        var intent = decision.effectiveIntent();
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
        boolean partial = decision.reasonCode() == DecisionResult.ReasonCode.PARTIAL_PRODUCT_FACTS
                || decision.reasonCode() == DecisionResult.ReasonCode.UNCLEAR_REQUESTED_FACTS;
        if (partial && evidence.missingFacts().isEmpty()) return null;
        if (!partial && !evidence.missingFacts().isEmpty()) return null;
        boolean recommendation = listing(intent, evidence);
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
                    if (!partial || !evidence.missingFacts().contains(fact)) return null;
                    value = factLabel(fact) + ": chưa có dữ liệu xác minh; shop chưa thể khẳng định";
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
        boolean recommendation = listing(intent, evidence);
        if (lookup == null || lookup.products().isEmpty() || lookup.products().size() > 20
                || !lookup.unresolved().isEmpty()
                || !evidence.requestedFacts().containsAll(evidence.missingFacts())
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

    private static boolean listing(Intent intent, ProductEvidence evidence) {
        return intent == Intent.PRODUCT_RECOMMENDATION || intent == Intent.PRODUCT_INFO
                && evidence.lookup() != null && evidence.lookup().outcome() == ProductLookupResult.Outcome.RECOMMENDATION_RESULTS
                && evidence.requestedFacts().contains(DecisionResult.ProductFact.FASHION_SELECTION);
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
            case NAME -> usableField(product.name()) ? "Tên sản phẩm: " + product.name() : null;
            case SKU -> usableField(product.sku()) ? "Mã sản phẩm: " + product.sku() : null;
            case CATEGORY -> usableField(product.category()) ? "Danh mục: " + product.category() : null;
            case MATERIAL -> usableField(product.detail("material")) ? "Chất liệu: " + product.detail("material") : null;
            case DESCRIPTION -> usableField(product.detail("description")) ? "Mô tả: " + product.detail("description") : null;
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
                if (selection == null) {
                    yield null;
                }
                var quantity = product.inventory().stock(fashion.color(), fashion.size()).quantity();
                if (quantity == null) yield null;
                String label = fashion.color() == null ? "Tồn kho theo size" : fashion.size() == null ? "Tồn kho theo màu" : "Tồn kho của cặp màu–size";
                yield selection + " | " + label + ": " + quantity
                        + (quantity == 0 ? (fashion.color() != null && fashion.size() != null
                            ? " (biến thể này hiện hết hàng)" : " (phân loại này hiện hết hàng)") : "");
            }
            case UNSUPPORTED_SPECIFICATION -> null;
        };
    }

    private static String factLabel(ProductFact fact) {
        return switch (fact) {
            case PRICE -> "Giá";
            case STOCK -> "Tổng tồn kho";
            case MATERIAL -> "Chất liệu";
            case DESCRIPTION -> "Mô tả";
            case NAME -> "Tên sản phẩm";
            case SKU -> "Mã sản phẩm";
            case CATEGORY -> "Danh mục";
            case FASHION_COLORS -> "Màu";
            case FASHION_SIZES -> "Size";
            case FASHION_VARIANT_STOCK -> "Tồn kho phân loại được hỏi";
            default -> "Thông tin được yêu cầu (" + fact.name() + ")";
        };
    }

    private static String fashionSelection(FashionProductFacts.Match match) {
        if (match == null || match.ambiguousFit() || match.color() == null && match.size() == null) {
            return null;
        }
        if (match.color() == null) {
            return "Size tham khảo theo bảng size: " + match.size() + "; bạn nên đối chiếu thêm số đo thực tế";
        }
        return match.size() == null ? "Màu phù hợp: " + match.color()
                : "Màu–size phù hợp: " + match.color() + " / " + match.size();
    }

    private static boolean usableField(String field) {
        return CustomerText.usableLiteral(field) && field.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                || cp == 0x2028 || cp == 0x2029);
    }

    public enum Status { RENDERED, INVALID_EVIDENCE, INVALID_CONTENT }

    public record Result(Status status, String content, BotResponseMetadata metadata) {
        public Result(Status status, String content) { this(status,content,null); }
        @Override
        public String toString() {
            return "BotReplyRenderResult[status=" + status + "]";
        }
    }
}
