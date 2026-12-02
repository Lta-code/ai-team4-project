package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SlotExtractor {
    public SlotExtractionResult extract(String customerText, MlAnalysis analysis) {
        if (!SlotText.valid(customerText)) {
            throw new IllegalArgumentException("Invalid slot customer text");
        }
        String text = SlotText.normalize(customerText);
        var mentions = SlotEntities.read(customerText, text, analysis);
        var issues = new LinkedHashSet<Issue>();
        var unresolved = new LinkedHashSet<RequestedCriterion>();
        var productTerms = new LinkedHashSet<String>();
        var colors = new LinkedHashSet<String>();
        for (var mention : mentions) {
            if (!mention.supportedByText()) {
                issues.add(Issue.ENTITY_NOT_IN_TEXT);
            } else if (mention.type() == EntityType.COLOR) {
                colors.add(mention.normalized());
                unresolved.add(new RequestedCriterion(Criterion.COLOR, mention.original()));
                if (hasQualifiedOccurrence(text, mention.normalized())) {
                    issues.add(Issue.COLOR_NEGATION_OR_ALTERNATIVE);
                }
            } else if (!CatalogCriteria.genericProductTerm(mention.normalized())
                    && !FashionCriteria.categorySkuPhrase(mention.normalized())) {
                if (hasQualifiedOccurrence(text, mention.normalized())) {
                    issues.add(Issue.QUALIFIED_CATALOG_CRITERIA);
                    unresolved.add(new RequestedCriterion(Criterion.PRODUCT, mention.original()));
                } else if (!FashionCriteria.categoryColorPhrase(mention.normalized(), colors)) {
                    productTerms.add(mention.normalized());
                }
            }
        }
        var catalog = CatalogCriteria.extract(text, productTerms, issues, unresolved);
        var prices = PriceExpressions.extract(text, issues, unresolved);
        var fashionColors = new LinkedHashSet<String>();
        colors.forEach(color -> fashionColors.add(color.startsWith("màu ") ? color.substring(4) : color));
        var fashion = FashionCriteria.read(text, catalog.skus(), productTerms, fashionColors,
                !catalog.categories().isEmpty() || catalog.skus().stream().anyMatch(sku -> !FashionCriteria.isSku(sku))
                        || !catalog.attributes().connections().isEmpty() || !catalog.attributes().ramGb().isEmpty()
                        || !catalog.attributes().storageGb().isEmpty(), issues);

        var references = new LinkedHashSet<>(productTerms);
        catalog.skus().forEach(sku -> references.add(sku.toLowerCase(Locale.ROOT)));
        var anchors = independentReferences(text, references);
        if (anchors.overlap) {
            issues.add(Issue.OVERLAPPING_PRODUCT_REFERENCES);
        }
        if (analysis.intent() != MlAnalysis.Intent.PRODUCT_COMPARISON && references.size() > 1) {
            issues.add(Issue.MULTIPLE_PRODUCT_REFERENCES);
        }
        if (fashion.requested()) {
            unresolved.removeIf(criterion -> criterion.criterion() == Criterion.COLOR);
            if (issues.remove(Issue.COLOR_NEGATION_OR_ALTERNATIVE)
                    || fashion.hasSelection() && analysis.intent() == MlAnalysis.Intent.PRODUCT_COMPARISON) {
                issues.add(Issue.AMBIGUOUS_FASHION_CRITERIA);
            }
        } else if (!colors.isEmpty()) {
            issues.add(Issue.COLOR_FILTER_NOT_IN_CATALOG);
            if (colors.size() > 1) {
                issues.add(Issue.MULTIPLE_COLORS);
            }
            if (references.size() > 1) {
                issues.add(Issue.PRODUCT_COLOR_ASSOCIATION);
            }
        }

        addCompleteness(analysis.intent(), catalog, prices, anchors, fashion, issues);
        return new SlotExtractionResult(customerText, mentions, List.copyOf(productTerms), catalog.skus(),
                catalog.categories(), catalog.attributes(), prices, List.copyOf(unresolved), List.copyOf(issues), fashion);
    }

    private static boolean hasQualifiedOccurrence(String text, String term) {
        for (int start = SlotText.nextMention(text, term, 0); start >= 0;
                start = SlotText.nextMention(text, term, start + 1)) {
            if (SlotText.qualified(text, start, start + term.length())) {
                return true;
            }
        }
        return false;
    }

    private static References independentReferences(String text, Set<String> terms) {
        if (terms.size() < 2) {
            return new References(!terms.isEmpty(), false, false);
        }
        // Local lexical matches detect shadowed terms. They are never exposed as NER offsets.
        String[] longestAt = new String[text.length()];
        for (String term : terms) {
            for (int start = SlotText.nextMention(text, term, 0); start >= 0;
                    start = SlotText.nextMention(text, term, start + 1)) {
                if (longestAt[start] == null || term.length() > longestAt[start].length()) {
                    longestAt[start] = term;
                }
            }
        }
        int furthestEnd = 0;
        int firstEnd = 0;
        int secondEnd = Integer.MAX_VALUE;
        String first = null;
        boolean distinct = false;
        boolean crossing = false;
        var independent = new LinkedHashSet<String>();
        for (int start = 0; start < longestAt.length; start++) {
            String term = longestAt[start];
            if (term == null) {
                continue;
            }
            int end = start + term.length();
            if (end <= furthestEnd) {
                continue;
            }
            crossing |= start < furthestEnd;
            furthestEnd = end;
            independent.add(term);
            if (first == null) {
                first = term;
                firstEnd = end;
            } else if (first.equals(term)) {
                distinct |= start >= secondEnd;
            } else {
                distinct |= start >= firstEnd;
                secondEnd = Math.min(secondEnd, end);
            }
        }
        return new References(first != null, distinct, crossing || independent.size() < terms.size());
    }

    private static void addCompleteness(MlAnalysis.Intent intent, CatalogCriteria.Result catalog, List<Price> prices,
                                        References references, FashionCriteria fashion, Set<Issue> issues) {
        switch (intent) {
            case PRODUCT_INFO -> {
                if (!references.present && !(fashion.category() != null && fashion.fitRequested())) {
                    issues.add(Issue.PRODUCT_REQUIRED);
                }
            }
            case PRODUCT_COMPARISON -> {
                if (!references.distinct) {
                    issues.add(Issue.COMPARISON_CANDIDATE_REQUIRED);
                }
            }
            case PRODUCT_RECOMMENDATION -> {
                if (!references.present && catalog.categories().isEmpty() && fashion.category() == null
                        && !fashion.hasSelection() && !hasSupportedFilter(catalog, prices, issues)) {
                    issues.add(Issue.RECOMMENDATION_REFERENCE_REQUIRED);
                }
            }
            default -> { }
        }
    }

    private static boolean hasSupportedFilter(CatalogCriteria.Result catalog, List<Price> prices, Set<Issue> issues) {
        var attributes = catalog.attributes();
        return !attributes.accessoryTypes().isEmpty() || !attributes.connections().isEmpty()
                || !attributes.ramGb().isEmpty() || !attributes.storageGb().isEmpty()
                || !issues.contains(Issue.CONTRADICTORY_PRICE_BOUNDS)
                        && prices.stream().anyMatch(price -> price.comparison() != Comparison.AMOUNT_ONLY);
    }

    private record References(boolean present, boolean distinct, boolean overlap) { }
}
