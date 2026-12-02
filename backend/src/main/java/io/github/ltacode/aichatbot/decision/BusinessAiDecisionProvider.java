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
    private final boolean fashionOnly;

    BusinessAiDecisionProvider(DecisionEngine engine, ProductLookupService products, FaqMatchingService faqs) {
        this(engine, products, faqs, false);
    }

    BusinessAiDecisionProvider(DecisionEngine engine, ProductLookupService products, FaqMatchingService faqs, boolean fashionOnly) {
        this.engine = engine;
        this.products = products;
        this.faqs = faqs;
        this.fashionOnly = fashionOnly;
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
                var extracted = slots.extract(customerText, analysis);
                if (fashionOnly && !extracted.fashion().requested()
                        && (!extracted.categories().isEmpty() || extracted.issues().contains(
                                io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue.UNKNOWN_CATEGORY))
                        && extracted.issues().stream().noneMatch(issue -> issue.name().contains("QUALIFIED"))) {
                    yield new DecisionResult(io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY,
                            DecisionResult.ReasonCode.OUTSIDE_DEMO_CATALOG, intent, null);
                }
                boolean sizeAdvice = intent == MlAnalysis.Intent.PRODUCT_INFO && extracted.fashion().fitRequested()
                        && extracted.fashion().category() != null && extracted.productTerms().isEmpty() && extracted.skus().isEmpty();
                var lookup = products.lookup(sizeAdvice ? MlAnalysis.Intent.PRODUCT_RECOMMENDATION : intent, extracted);
                boolean fashion = extracted.fashion().requested() || !lookup.products().isEmpty()
                        && lookup.products().stream().allMatch(product -> product.fashion() != null);
                var requested = ProductFactRequest.from(SafetyOverrideRules.unquotedText(customerText),
                        fashion, extracted.fashion().hasSelection());
                var result = engine.product(intent, requested, lookup);
                if (result.evidence() instanceof DecisionResult.ProductEvidence evidence) {
                    yield new DecisionResult(result.decision(), result.reasonCode(), result.originalIntent(),
                            new DecisionResult.ProductEvidence(lookup, evidence.requestedFacts(), evidence.missingFacts(), extracted));
                }
                yield result;
            }
            case SHIPPING_INFO, RETURN_REFUND -> engine.faq(intent, faqs.match(customerText, intent));
            default -> throw new IllegalStateException("Unexpected intent after policy precheck");
        };
    }
}
