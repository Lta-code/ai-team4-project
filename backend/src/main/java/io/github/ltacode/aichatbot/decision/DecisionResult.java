package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import java.util.List;
import java.util.Objects;

public record DecisionResult(PredictionDecision decision, ReasonCode reasonCode, Intent originalIntent,
                             Evidence evidence, Intent effectiveIntent) {
    public DecisionResult(PredictionDecision decision, ReasonCode reasonCode, Intent originalIntent, Evidence evidence) {
        this(decision, reasonCode, originalIntent, evidence, originalIntent);
    }
    public DecisionResult {
        Objects.requireNonNull(decision);
        Objects.requireNonNull(reasonCode);
    }

    public enum ReasonCode {
        INVALID_INPUT, HUMAN_SUPPORT_REQUESTED, HUMAN_SUPPORT_DECLINED, COMPLAINT_DETECTED, PERSONAL_CASE,
        ML_FAILURE, INVALID_ML_ANALYSIS, MODEL_FALLBACK, LOW_CONFIDENCE, UNSUPPORTED_INTENT,
        MISSING_REQUIRED_SLOT, INVALID_CRITERIA, AMBIGUOUS_PRODUCT, PARTIAL_COMPARISON, DUPLICATE_COMPARISON,
        UNCLEAR_REQUESTED_FACTS, PARTIAL_PRODUCT_FACTS, UNSUPPORTED_CRITERIA, PRODUCT_NOT_FOUND,
        REQUIRED_PRICE_UNKNOWN, REQUIRED_STOCK_UNKNOWN, REQUIRED_ATTRIBUTE_UNKNOWN,
        MULTIPLE_FAQ_TOPICS, FAQ_UNCLEAR, UNSUPPORTED_FAQ_SUBTOPIC, FAQ_NOT_AVAILABLE, FAQ_CATALOG_INCONSISTENCY,
        UNUSABLE_TEMPLATE, DATABASE_FAILURE,
        VERIFIED_ADVISORY, VERIFIED_PRODUCT_FACTS, VERIFIED_FAQ_TEMPLATE, APPROVED_GREETING, NO_MATCHING_PRODUCTS, OUTSIDE_DEMO_CATALOG
    }

    public enum ProductFact {
        PRICE, STOCK, NAME, SKU, CATEGORY, MATERIAL, DESCRIPTION, ACCESSORY_TYPE, CONNECTION, RAM_GB, STORAGE_GB,
        FASHION_COLORS, FASHION_SIZES, FASHION_SELECTION, FASHION_VARIANT_STOCK, UNSUPPORTED_SPECIFICATION
    }

    public sealed interface Evidence permits ProductEvidence, FaqEvidence, GreetingEvidence, AdvisoryEvidence { }

    /** Already evaluated deterministic advice and its catalog snapshots; never inference-generated text. */
    public record AdvisoryEvidence(String content, List<io.github.ltacode.aichatbot.product.ProductFacts> products,
                                   List<io.github.ltacode.aichatbot.message.BotResponseMetadata.QuickReply> actions) implements Evidence {
        public AdvisoryEvidence { products = List.copyOf(products); actions = List.copyOf(actions); }
        @Override public String toString() { return "AdvisoryEvidence[products=" + products.size() + "]"; }
    }

    public record ProductEvidence(ProductLookupResult lookup, List<ProductFact> requestedFacts,
                                  List<ProductFact> missingFacts,
                                  io.github.ltacode.aichatbot.slot.SlotExtractionResult slots) implements Evidence {
        public ProductEvidence(ProductLookupResult lookup, List<ProductFact> requestedFacts, List<ProductFact> missingFacts) {
            this(lookup, requestedFacts, missingFacts, null);
        }
        public ProductEvidence {
            requestedFacts = List.copyOf(requestedFacts);
            missingFacts = List.copyOf(missingFacts);
        }
    }

    public record FaqEvidence(FaqMatchResult match) implements Evidence { }

    public record GreetingEvidence(String template) implements Evidence {
        @Override
        public String toString() {
            return "GreetingEvidence[template=redacted]";
        }
    }

    @Override
    public String toString() {
        return "DecisionResult[decision=" + decision + ", reasonCode=" + reasonCode + ", originalIntent="
                + originalIntent + ", evidencePresent=" + (evidence != null) + "]";
    }
}
