package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.util.List;

public record ProductLookupResult(Outcome outcome, List<ProductFacts> products, boolean truncated,
                                  List<ReferenceResult> references, List<Issue> issues,
                                  List<RequestedCriterion> unresolved) {
    public ProductLookupResult {
        products = List.copyOf(products);
        references = List.copyOf(references);
        issues = List.copyOf(issues);
        unresolved = List.copyOf(unresolved);
    }

    public enum Outcome {
        RESOLVED, RECOMMENDATION_RESULTS, CANDIDATE_MATCH, AMBIGUOUS_IDENTITY, NOT_FOUND,
        CONFLICTING_REFERENCES, PARTIAL_COMPARISON, DUPLICATE_PRODUCT,
        INCOMPLETE_CRITERIA, UNSUPPORTED_CRITERIA, INVALID_CRITERIA, AMBIGUOUS_CRITERIA, DATABASE_FAILURE
    }

    public enum ReferenceKind { SKU, NAME }

    public record Reference(ReferenceKind kind, String value) {
        @Override
        public String toString() {
            return "Reference[kind=" + kind + "]";
        }
    }

    public enum Match { EXACT_MATCH, CANDIDATE_MATCH, NOT_FOUND, NOT_EVALUATED }

    public record ReferenceResult(Reference reference, Match match, List<ProductFacts> candidates, boolean truncated) {
        public ReferenceResult {
            candidates = List.copyOf(candidates);
        }

        public boolean exactIdentity() {
            return match == Match.EXACT_MATCH && candidates.size() == 1 && !truncated;
        }

        @Override
        public String toString() {
            return "ReferenceResult[reference=" + reference + ", match=" + match + ", candidates="
                    + candidates.size() + ", truncated=" + truncated + "]";
        }
    }

    @Override
    public String toString() {
        return "ProductLookupResult[outcome=" + outcome + ", products=" + products.size()
                + ", references=" + references.size() + ", issues=" + issues + "]";
    }
}
