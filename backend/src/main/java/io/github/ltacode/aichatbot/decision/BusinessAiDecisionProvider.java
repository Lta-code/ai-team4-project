package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ai.AiDecisionProvider;
import io.github.ltacode.aichatbot.faq.FaqMatchingService;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.product.ProductLookupService;
import io.github.ltacode.aichatbot.product.LegacyProductIdentity;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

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
        if (fashionOnly && analysis != null && (terminal.isEmpty() || java.util.Set.of(
                DecisionResult.ReasonCode.UNSUPPORTED_INTENT, DecisionResult.ReasonCode.APPROVED_GREETING,
                DecisionResult.ReasonCode.LOW_CONFIDENCE, DecisionResult.ReasonCode.MODEL_FALLBACK).contains(terminal.get().reasonCode()))) {
            try {
                var support = new BusinessSupport(products,faqs).decide(customerText,analysis);
                if (support.isPresent()) return support.get();
                var advice = new ProductAdvisory(products).explicit(customerText, analysis);
                if (advice.isPresent()) return advice.get();
            } catch (DataAccessException | TransactionException failure) {
                return new DecisionResult(io.github.ltacode.aichatbot.prediction.PredictionDecision.HANDOFF,
                        DecisionResult.ReasonCode.DATABASE_FAILURE, analysis.intent(), null);
            }
        }
        boolean semanticAllowed = terminal.isEmpty() || terminal.get().reasonCode() == DecisionResult.ReasonCode.UNSUPPORTED_INTENT
                || terminal.get().reasonCode() == DecisionResult.ReasonCode.APPROVED_GREETING
                || terminal.get().reasonCode() == DecisionResult.ReasonCode.LOW_CONFIDENCE
                    && FashionSemanticResolver.literalCatalogFacts(customerText);
        if (fashionOnly && analysis != null && semanticAllowed && FashionSemanticResolver.candidate(customerText, analysis)) {
            FashionSemanticResolver.Resolution resolved;
            try {
                var tokens = LegacyProductIdentity.tokens(SafetyOverrideRules.unquotedText(customerText));
                String semanticText = customerText;
                var semanticAnalysis = analysis;
                if (!tokens.isEmpty()) {
                    var verified = products.verifiedLegacySkus(tokens);
                    try {
                        semanticText = LegacyProductIdentity.translate(customerText, verified);
                        semanticAnalysis = new MlAnalysis(analysis.intent(), analysis.confidence(), analysis.modelVersion(),
                                analysis.entities().stream().map(e -> new MlAnalysis.Entity(e.type(),
                                        LegacyProductIdentity.translate(e.text(), verified))).toList());
                    } catch (IllegalArgumentException unverified) {
                        return new DecisionResult(io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY,
                                DecisionResult.ReasonCode.AMBIGUOUS_PRODUCT, analysis.intent(), null,
                                MlAnalysis.Intent.PRODUCT_INFO);
                    }
                }
                resolved = new FashionSemanticResolver().resolve(semanticText, semanticAnalysis, products.fashionReferences());
            } catch (DataAccessException | TransactionException failure) {
                return new DecisionResult(io.github.ltacode.aichatbot.prediction.PredictionDecision.HANDOFF,
                        DecisionResult.ReasonCode.DATABASE_FAILURE, analysis.intent(), null);
            }
            if (resolved.outsideDomain()) {
                return new DecisionResult(io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY,
                        DecisionResult.ReasonCode.OUTSIDE_DEMO_CATALOG, analysis.intent(), null);
            }
            if (resolved.active()) {
                var effective = new MlAnalysis(resolved.intent(), analysis.confidence(), analysis.modelVersion(), analysis.entities());
                var policy = engine.beforeLookup(customerText, effective);
                // Keep original inference/confidence intact. Only an explicit, unambiguous SKU fact request
                // may use the deterministic catalog path; safety/ML failures have already won above.
                boolean catalogFacts = policy.isPresent() && policy.get().reasonCode() == DecisionResult.ReasonCode.LOW_CONFIDENCE
                        && FashionSemanticResolver.literalCatalogFacts(customerText, resolved);
                if (policy.isPresent() && !catalogFacts) {
                    var result = policy.get();
                    return new DecisionResult(result.decision(), result.reasonCode(), analysis.intent(), result.evidence(), resolved.intent());
                }
                return product(customerText, analysis.intent(), resolved.intent(), resolved.slots());
            }
        }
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
                yield product(customerText, intent, intent, extracted);
            }
            case SHIPPING_INFO, RETURN_REFUND -> engine.faq(intent, faqs.match(customerText, intent));
            default -> throw new IllegalStateException("Unexpected intent after policy precheck");
        };
    }

    private DecisionResult product(String text, MlAnalysis.Intent raw, MlAnalysis.Intent intent, SlotExtractionResult extracted) {
        boolean sizeAdvice = intent == MlAnalysis.Intent.PRODUCT_INFO && extracted.fashion().fitRequested()
                && extracted.fashion().category() != null && extracted.productTerms().isEmpty() && extracted.skus().isEmpty();
        var lookup = products.lookup(sizeAdvice ? MlAnalysis.Intent.PRODUCT_RECOMMENDATION : intent, extracted);
        boolean fashion = extracted.fashion().requested() || !lookup.products().isEmpty()
                && lookup.products().stream().allMatch(product -> product.fashion() != null);
        var requested = ProductFactRequest.from(SafetyOverrideRules.unquotedText(text), fashion, extracted.fashion().hasSelection());
        if (fashionOnly && intent == MlAnalysis.Intent.PRODUCT_INFO && requested.facts().isEmpty()
                && !requested.unclear() && !extracted.fashion().hasSelection()) {
            requested = new ProductFactRequest(List.of(DecisionResult.ProductFact.PRICE,
                    DecisionResult.ProductFact.FASHION_COLORS, DecisionResult.ProductFact.FASHION_SIZES,
                    DecisionResult.ProductFact.STOCK), false, true);
        }
        var result = engine.product(intent, requested, lookup);
        if (fashionOnly && intent == MlAnalysis.Intent.PRODUCT_RECOMMENDATION
                && result.reasonCode() == DecisionResult.ReasonCode.NO_MATCHING_PRODUCTS) {
            var alternative = new ProductAdvisory(products).alternative(text,raw,extracted,lookup);
            if (alternative.isPresent()) return alternative.get();
        }
        var decision = result.decision();
        if (fashionOnly && result.reasonCode() == DecisionResult.ReasonCode.UNSUPPORTED_CRITERIA) {
            decision = io.github.ltacode.aichatbot.prediction.PredictionDecision.CLARIFY;
        }
        if (result.evidence() instanceof DecisionResult.ProductEvidence evidence) {
            return new DecisionResult(decision, result.reasonCode(), raw,
                    new DecisionResult.ProductEvidence(lookup, evidence.requestedFacts(), evidence.missingFacts(), extracted), intent);
        }
        return new DecisionResult(decision, result.reasonCode(), raw, result.evidence(), intent);
    }
}
