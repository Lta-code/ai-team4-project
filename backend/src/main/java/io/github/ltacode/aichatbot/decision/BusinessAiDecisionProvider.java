package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import io.github.ltacode.aichatbot.slot.SlotExtractor;

final class BusinessAiDecisionProvider implements AiDecisionProvider {
    private final DecisionEngine engine;
    private final SlotExtractor slots = new SlotExtractor();
    private final ProductLookupService products;
    private final FaqMatchingService faqs;

    BusinessAiDecisionProvider(DecisionEngine engine, ProductLookupService products, FaqMatchingService faqs) {
        this.engine = engine;
        this.products = products;
        this.faqs = faqs;
    }

    @Override
    public DecisionResult decide(String customerText, MlAnalysis analysis) {
        var terminal = engine.beforeLookup(customerText, analysis);
        if (terminal.isPresent()) {
            return terminal.get();
        }
        var intent = analysis.intent();
        return switch (intent) {
            case PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION -> {
                var requested = ProductFactRequest.from(SafetyOverrideRules.unquotedText(customerText));
                yield engine.product(intent, requested, products.lookup(intent, slots.extract(customerText, analysis)));
            }
            case SHIPPING_INFO, RETURN_REFUND -> engine.faq(intent, faqs.match(customerText, intent));
            default -> throw new IllegalStateException("Unexpected intent after policy precheck");
        };
    }
}
