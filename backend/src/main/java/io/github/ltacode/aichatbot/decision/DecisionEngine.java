package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.Evidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.FaqEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.GreetingEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductEvidence;
import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode;
import io.github.ltacode.aichatbot.faq.FaqMatchResult;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.product.ProductFacts;
import io.github.ltacode.aichatbot.product.ProductLookupResult;
import io.github.ltacode.aichatbot.product.ProductLookupResult.ReferenceResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Status;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static io.github.ltacode.aichatbot.decision.DecisionResult.ReasonCode.*;
import static io.github.ltacode.aichatbot.prediction.PredictionDecision.*;

/** Pure policy. The worker owns conversation eligibility and the provider prepares catalog evidence. */
final class DecisionEngine {
    static final String GREETING = "Xin chào bạn! ATELIER 4 có thể giúp bạn tìm sản phẩm thời trang hoặc hỗ trợ mua sắm ạ.";

    private final DecisionThreshold threshold;

    DecisionEngine(DecisionThreshold threshold) {
        this.threshold = threshold;
    }

    Optional<DecisionResult> beforeLookup(String customerText, MlAnalysis analysis) {
        Intent intent = analysis == null ? null : analysis.intent();
        if (!CustomerText.valid(customerText)) {
            return Optional.of(result(CLARIFY, INVALID_INPUT, intent, null));
        }
        ReasonCode safety = SafetyOverrideRules.detect(SafetyOverrideRules.unquotedText(customerText), intent);
        if (safety != null) {
            return Optional.of(result(HANDOFF, safety, intent, null));
        }
        if (analysis == null) {
            return Optional.of(result(HANDOFF, ML_FAILURE, null, null));
        }
        if (!validAnalysis(analysis)) {
            return Optional.of(result(HANDOFF, INVALID_ML_ANALYSIS, intent, null));
        }
        return switch (intent) {
            case PAYMENT_INFO, PROMOTION, ORDER_STATUS, COMPLAINT -> {
                // Explicit safety/personal cases and ML failures have already been checked above.
                // A misclassified refusal must not fall through to the unsupported-intent handoff.
                yield SafetyOverrideRules.declinesHuman(SafetyOverrideRules.unquotedText(customerText))
                        ? Optional.of(result(CLARIFY, HUMAN_SUPPORT_DECLINED, intent, null))
                        : Optional.of(result(HANDOFF, UNSUPPORTED_INTENT, intent, null));
            }
            case FALLBACK -> Optional.of(result(CLARIFY, MODEL_FALLBACK, intent, null));
            case GREETING, PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION, SHIPPING_INFO, RETURN_REFUND -> {
                if (!threshold.accepts(analysis.confidence())) {
                    yield Optional.of(result(CLARIFY, LOW_CONFIDENCE, intent, null));
                }
                yield intent == Intent.GREETING
                        ? Optional.of(result(AUTO_REPLY, APPROVED_GREETING, intent, new GreetingEvidence(GREETING)))
                        : Optional.empty();
            }
        };
    }

    DecisionResult product(Intent intent, ProductFactRequest request, ProductLookupResult lookup) {
        var context = new ProductEvidence(lookup, request.facts(), List.of());
        return switch (lookup.outcome()) {
            case INCOMPLETE_CRITERIA -> result(CLARIFY, MISSING_REQUIRED_SLOT, intent, context);
            case INVALID_CRITERIA -> result(CLARIFY, INVALID_CRITERIA, intent, context);
            case CANDIDATE_MATCH, AMBIGUOUS_IDENTITY, CONFLICTING_REFERENCES, AMBIGUOUS_CRITERIA ->
                    result(CLARIFY, AMBIGUOUS_PRODUCT, intent, context);
            case PARTIAL_COMPARISON -> result(CLARIFY, PARTIAL_COMPARISON, intent, context);
            case DUPLICATE_PRODUCT -> result(CLARIFY, DUPLICATE_COMPARISON, intent, context);
            case UNSUPPORTED_CRITERIA -> result(HANDOFF, UNSUPPORTED_CRITERIA, intent, context);
            case NOT_FOUND -> request.fashion() ? result(CLARIFY, NO_MATCHING_PRODUCTS, intent, context)
                    : result(HANDOFF, PRODUCT_NOT_FOUND, intent, context);
            case DATABASE_FAILURE -> result(HANDOFF, DATABASE_FAILURE, intent, context);
            case RESOLVED, RECOMMENDATION_RESULTS -> verifiedProducts(intent, request, context);
        };
    }

    DecisionResult faq(Intent intent, FaqMatchResult match) {
        var context = new FaqEvidence(match);
        return switch (match.outcome()) {
            case MATCHED -> verifiedFaq(intent, context);
            case PERSONAL_CASE -> result(HANDOFF, PERSONAL_CASE, intent, context);
            case MULTIPLE_TOPICS -> result(CLARIFY, MULTIPLE_FAQ_TOPICS, intent, context);
            case SUBTOPIC_NOT_RECOGNIZED, AMBIGUOUS_SUBTOPIC, UNRESOLVED_CONTEXT ->
                    result(CLARIFY, FAQ_UNCLEAR, intent, context);
            case INVALID_INPUT -> result(CLARIFY, INVALID_INPUT, intent, context);
            case UNSUPPORTED_SUBTOPIC -> result(HANDOFF, UNSUPPORTED_FAQ_SUBTOPIC, intent, context);
            case UNSUPPORTED_INTENT -> result(HANDOFF, UNSUPPORTED_INTENT, intent, context);
            case FAQ_NOT_AVAILABLE -> result(HANDOFF, FAQ_NOT_AVAILABLE, intent, context);
            case UNUSABLE_TEMPLATE -> result(HANDOFF, UNUSABLE_TEMPLATE, intent, context);
            case CATALOG_INCONSISTENCY -> result(HANDOFF, FAQ_CATALOG_INCONSISTENCY, intent, context);
            case DATABASE_FAILURE -> result(HANDOFF, DATABASE_FAILURE, intent, context);
        };
    }

    private static DecisionResult verifiedProducts(Intent intent, ProductFactRequest request, ProductEvidence context) {
        var lookup = context.lookup();
        if (!lookup.unresolved().isEmpty() || lookup.issues().stream().anyMatch(issue -> issue.status() == Status.UNSUPPORTED)) {
            return result(HANDOFF, UNSUPPORTED_CRITERIA, intent, context);
        }
        if (lookup.issues().stream().anyMatch(issue -> issue != Issue.MULTIPLE_PRODUCT_REFERENCES)) {
            return result(CLARIFY, INVALID_CRITERIA, intent, context);
        }
        if (lookup.products().isEmpty() || lookup.products().stream().anyMatch(product -> product.id() == null
                || !CustomerText.valid(product.name()) || !CustomerText.valid(product.sku()))) {
            return result(HANDOFF, PRODUCT_NOT_FOUND, intent, context);
        }
        boolean recommendation = intent == Intent.PRODUCT_RECOMMENDATION || sizeAdvice(request, lookup);
        if (!recommendation || lookup.outcome() == ProductLookupResult.Outcome.RESOLVED) {
            ReasonCode identityProblem = identityProblem(intent, lookup);
            if (identityProblem != null) {
                return result(CLARIFY, identityProblem, intent, context);
            }
        }
        if (request.facts().contains(ProductFact.UNSUPPORTED_SPECIFICATION)) {
            return result(HANDOFF, UNSUPPORTED_CRITERIA, intent,
                    new ProductEvidence(lookup, request.facts(), List.of(ProductFact.UNSUPPORTED_SPECIFICATION)));
        }
        if (request.unclear() || !recommendation && request.facts().isEmpty()
                || lookup.products().stream().anyMatch(product -> product.fashion() != null && product.fashion().ambiguousFit())) {
            return result(CLARIFY, UNCLEAR_REQUESTED_FACTS, intent, context);
        }

        List<ProductFact> missing = request.facts().stream()
                .filter(fact -> lookup.products().stream().anyMatch(product -> !hasFact(product, fact)))
                .toList();
        if (!missing.isEmpty()) {
            if (request.fashion()) {
                return result(CLARIFY, request.facts().equals(List.of(ProductFact.FASHION_VARIANT_STOCK))
                        ? UNCLEAR_REQUESTED_FACTS : PARTIAL_PRODUCT_FACTS, intent,
                        new ProductEvidence(lookup, request.facts(), missing));
            }
            ReasonCode reason = missing.contains(ProductFact.PRICE) ? REQUIRED_PRICE_UNKNOWN
                    : missing.contains(ProductFact.STOCK) ? REQUIRED_STOCK_UNKNOWN : REQUIRED_ATTRIBUTE_UNKNOWN;
            return result(HANDOFF, reason, intent, new ProductEvidence(lookup, request.facts(), missing));
        }
        return result(AUTO_REPLY, VERIFIED_PRODUCT_FACTS, intent, context);
    }

    static ReasonCode identityProblem(Intent intent, ProductLookupResult lookup) {
        boolean comparison = intent == Intent.PRODUCT_COMPARISON;
        ReasonCode incomplete = comparison ? PARTIAL_COMPARISON : AMBIGUOUS_PRODUCT;
        var ids = lookup.products().stream().map(ProductFacts::id).collect(Collectors.toSet());
        if (comparison && ids.size() < lookup.products().size()) {
            return DUPLICATE_COMPARISON;
        }
        if (lookup.outcome() != ProductLookupResult.Outcome.RESOLVED || lookup.truncated()
                || lookup.references().isEmpty() || !lookup.references().stream().allMatch(ReferenceResult::exactIdentity)
                || (comparison ? ids.size() < 2 : lookup.products().size() != 1)) {
            return incomplete;
        }
        var referenceIds = lookup.references().stream()
                .map(ref -> ref.candidates().getFirst().id()).collect(Collectors.toSet());
        if (comparison && referenceIds.size() < lookup.references().size()) {
            return DUPLICATE_COMPARISON;
        }
        return ids.equals(referenceIds) ? null : incomplete;
    }

    private static boolean sizeAdvice(ProductFactRequest request, ProductLookupResult lookup) {
        return lookup.outcome() == ProductLookupResult.Outcome.RECOMMENDATION_RESULTS && request.fashion()
                && request.facts().contains(ProductFact.FASHION_SELECTION) && lookup.references().isEmpty();
    }

    private static boolean hasFact(ProductFacts product, ProductFact fact) {
        var attributes = product.attributes();
        var fashion = product.fashion();
        return switch (fact) {
            case PRICE -> product.price() != null;
            case STOCK -> product.stockQty() != null;
            case NAME -> CustomerText.usableLiteral(product.name());
            case SKU -> CustomerText.usableLiteral(product.sku());
            case CATEGORY -> CustomerText.usableLiteral(product.category());
            case MATERIAL -> CustomerText.usableLiteral(product.detail("material"));
            case DESCRIPTION -> CustomerText.usableLiteral(product.detail("description"));
            case ACCESSORY_TYPE -> attributes != null && attributes.accessoryType() != null && !attributes.accessoryType().isBlank();
            case CONNECTION -> attributes != null && attributes.connection() != null && !attributes.connection().isBlank();
            case RAM_GB -> attributes != null && attributes.ramGb() != null;
            case STORAGE_GB -> attributes != null && attributes.storageGb() != null;
            case FASHION_COLORS -> fashion != null && !fashion.facts().colors().isEmpty();
            case FASHION_SIZES -> fashion != null && !fashion.facts().sizes().isEmpty();
            case FASHION_SELECTION -> fashion != null && (fashion.color() != null || fashion.size() != null);
            case FASHION_VARIANT_STOCK -> fashion != null && (fashion.color() != null || fashion.size() != null)
                    && product.inventory().stock(fashion.color(), fashion.size()).quantity() != null;
            case UNSUPPORTED_SPECIFICATION -> false;
        };
    }

    static DecisionResult verifiedFaq(Intent intent, FaqEvidence context) {
        var match = context.match();
        var row = match.evidence();
        IntentCode expected = intent == Intent.SHIPPING_INFO ? IntentCode.SHIPPING_POLICY : IntentCode.RETURN_POLICY;
        if (row == null || row.id() == null || match.originalIntent() != intent
                || row.intent() != expected || match.mappedIntent() != expected || row.subtopic() == null
                || row.subtopic().legacyIntent() != expected
                || match.candidates().size() != 1 || match.candidates().getFirst() != row.subtopic()) {
            return result(HANDOFF, FAQ_CATALOG_INCONSISTENCY, intent, null);
        }
        if (!FaqMatchResult.Evidence.isUsableTemplate(row.answerTemplate())) {
            return result(HANDOFF, UNUSABLE_TEMPLATE, intent, null);
        }
        return result(AUTO_REPLY, VERIFIED_FAQ_TEMPLATE, intent, context);
    }

    private static boolean validAnalysis(MlAnalysis analysis) {
        String version = analysis.modelVersion();
        return analysis.intent() != null && DecisionThreshold.validScore(analysis.confidence())
                && version != null && version.length() <= 80 && version.codePointCount(0, version.length()) <= 40
                && !"active".equals(version) && CustomerText.valid(version)
                && analysis.entities().size() <= 2_500
                && validEntities(analysis.entities());
    }

    private static boolean validEntities(List<MlAnalysis.Entity> entities) {
        int remaining = 65_536;
        for (var entity : entities) {
            if (entity.type() == null || !CustomerText.valid(entity.text()) || entity.text().length() > remaining) {
                return false;
            }
            remaining -= entity.text().length();
        }
        return true;
    }

    private static DecisionResult result(PredictionDecision action, ReasonCode reason, Intent intent, Evidence evidence) {
        return new DecisionResult(action, reason, intent, evidence);
    }
}
