package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Match;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Reference;
import io.github.ltacode.aichatbot.product.ProductLookupResult.ReferenceKind;
import io.github.ltacode.aichatbot.product.ProductLookupResult.ReferenceResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.*;

@Service
@Profile("(local | test) & !migration")
public class ProductLookupService {
    private static final Logger LOG = LoggerFactory.getLogger(ProductLookupService.class);
    private static final Set<Intent> PRODUCT_INTENTS = Set.of(
            Intent.PRODUCT_INFO, Intent.PRODUCT_COMPARISON, Intent.PRODUCT_RECOMMENDATION);

    private final ProductCatalogQuery catalog;
    private final TransactionTemplate readTransaction;

    public List<String> fashionReferences() {
        return readTransaction.execute(status -> catalog.fashionReferences());
    }

    public List<String> fashionCategories() {
        return readTransaction.execute(status -> catalog.fashionCategories());
    }

    public java.util.Map<String, List<String>> verifiedLegacySkus(List<String> legacy) {
        return readTransaction.execute(status -> {
            var result = new java.util.HashMap<String, List<String>>();
            legacy.forEach(code -> result.put(code, catalog.verifiedLegacySkus(code)));
            return java.util.Map.copyOf(result);
        });
    }

    ProductLookupService(ProductCatalogQuery catalog, PlatformTransactionManager transactions) {
        this.catalog = catalog;
        this.readTransaction = new TransactionTemplate(transactions);
        this.readTransaction.setReadOnly(true);
        this.readTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.readTransaction.setTimeout(5);
    }

    public ProductLookupResult lookup(Intent intent, SlotExtractionResult slots) {
        if (slots == null) {
            return new Evidence(List.of(), List.of()).empty(INVALID_CRITERIA);
        }
        var issues = new LinkedHashSet<Issue>(slots.issues());
        if (slots.prices().stream().anyMatch(price -> price.comparison() == Comparison.AMOUNT_ONLY)) {
            issues.add(Issue.PRICE_WITHOUT_OPERATOR);
        }
        if (!slots.fashion().requested()
                && slots.mentions().stream().anyMatch(mention -> mention.type() == EntityType.COLOR)) {
            issues.add(Issue.COLOR_FILTER_NOT_IN_CATALOG);
        }
        var evidence = new Evidence(List.copyOf(issues), slots.unresolved());
        if (intent == null || !PRODUCT_INTENTS.contains(intent)) {
            return evidence.empty(INVALID_CRITERIA);
        }
        // These two issues can be handled without broadening the query.
        var unconditional = evidence.issues.stream()
                .filter(issue -> issue != Issue.MULTIPLE_PRODUCT_REFERENCES)
                .filter(issue -> intent != Intent.PRODUCT_COMPARISON || issue != Issue.COMPARISON_CANDIDATE_REQUIRED)
                .toList();
        Outcome blocker = blockingOutcome(unconditional);
        if (blocker != null) {
            return evidence.empty(blocker);
        }
        if (!evidence.unresolved.isEmpty()) {
            return evidence.empty(UNSUPPORTED_CRITERIA);
        }

        ProductLookupCriteria criteria;
        try {
            criteria = ProductLookupCriteria.from(slots, intent == Intent.PRODUCT_RECOMMENDATION);
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return evidence.empty(INVALID_CRITERIA);
        }
        var references = criteria.references();
        boolean pair = intent != Intent.PRODUCT_COMPARISON && references.size() == 2
                && references.getFirst().kind() == ReferenceKind.SKU && references.getLast().kind() == ReferenceKind.NAME;
        if (!pair && (issues.contains(Issue.MULTIPLE_PRODUCT_REFERENCES)
                || intent != Intent.PRODUCT_COMPARISON && references.size() > 1)) {
            return evidence.empty(AMBIGUOUS_CRITERIA);
        }
        if (references.isEmpty() && (intent != Intent.PRODUCT_RECOMMENDATION || !criteria.hasFilters())) {
            return evidence.empty(INCOMPLETE_CRITERIA);
        }

        try {
            return readTransaction.execute(status -> {
                if (intent == Intent.PRODUCT_COMPARISON) {
                    return comparison(criteria, evidence);
                }
                if (pair) {
                    return resolvePair(criteria, evidence);
                }
                if (references.isEmpty()) {
                    var rows = catalog.find(criteria, null, null);
                    return evidence.result(rows.products().isEmpty() ? NOT_FOUND : RECOMMENDATION_RESULTS,
                            rows.products(), rows.truncated(), List.of());
                }
                ReferenceResult reference = resolve(criteria, references.getFirst());
                return evidence.result(identityOutcome(reference), reference.candidates(),
                        reference.truncated(), List.of(reference));
            });
        } catch (DataAccessException | TransactionException failure) {
            LOG.warn("Catalog lookup failed outcome=DATABASE_FAILURE");
            return evidence.empty(DATABASE_FAILURE);
        }
    }

    private ProductLookupResult resolvePair(ProductLookupCriteria criteria, Evidence evidence) {
        Reference sku = criteria.references().getFirst();
        Reference name = criteria.references().getLast();
        ReferenceResult skuResult = resolve(criteria, sku);
        if (skuResult.match() == Match.NOT_FOUND) {
            return evidence.result(NOT_FOUND, List.of(), false,
                    List.of(skuResult, new ReferenceResult(name, Match.NOT_EVALUATED, List.of(), false)));
        }
        if (!skuResult.exactIdentity()) {
            return evidence.result(AMBIGUOUS_IDENTITY, List.of(), skuResult.truncated(),
                    List.of(skuResult, new ReferenceResult(name, Match.NOT_EVALUATED, List.of(), false)));
        }
        var common = catalog.find(criteria, sku.value(), name.value());
        if (common.products().size() == 1 && common.exact() && !common.truncated()) {
            return evidence.result(RESOLVED, common.products(), false,
                    List.of(skuResult, reference(name, common)));
        }
        ReferenceResult nameResult = resolve(criteria, name);
        return evidence.result(CONFLICTING_REFERENCES, List.of(), nameResult.truncated(), List.of(skuResult, nameResult));
    }

    private ProductLookupResult comparison(ProductLookupCriteria criteria, Evidence evidence) {
        List<ReferenceResult> resolved = criteria.references().stream().map(ref -> resolve(criteria, ref)).toList();
        boolean truncated = resolved.stream().anyMatch(ReferenceResult::truncated);
        boolean incomplete = evidence.issues.contains(Issue.COMPARISON_CANDIDATE_REQUIRED)
                || resolved.size() < 2 || !resolved.stream().allMatch(ReferenceResult::exactIdentity);
        if (incomplete) {
            return evidence.result(PARTIAL_COMPARISON, List.of(), truncated, resolved);
        }
        List<ProductFacts> products = resolved.stream().map(ref -> ref.candidates().getFirst()).toList();
        if (products.stream().map(ProductFacts::id).distinct().count() != products.size()) {
            return evidence.result(DUPLICATE_PRODUCT, List.of(), truncated, resolved);
        }
        return evidence.result(RESOLVED, products, false, resolved);
    }

    private ReferenceResult resolve(ProductLookupCriteria criteria, Reference ref) {
        return reference(ref, ref.kind() == ReferenceKind.SKU
                ? catalog.find(criteria, ref.value(), null)
                : catalog.find(criteria, null, ref.value()));
    }

    private static ReferenceResult reference(Reference ref, ProductCatalogQuery.Rows rows) {
        Match match = rows.products().isEmpty() ? Match.NOT_FOUND
                : rows.exact() ? Match.EXACT_MATCH : Match.CANDIDATE_MATCH;
        return new ReferenceResult(ref, match, rows.products(), rows.truncated());
    }

    private static Outcome identityOutcome(ReferenceResult ref) {
        if (ref.match() == Match.NOT_FOUND) {
            return NOT_FOUND;
        }
        if (ref.truncated() || ref.candidates().size() > 1) {
            return AMBIGUOUS_IDENTITY;
        }
        return ref.exactIdentity() ? RESOLVED : CANDIDATE_MATCH;
    }

    private static Outcome blockingOutcome(List<Issue> issues) {
        var statuses = issues.stream().map(Issue::status).toList();
        if (statuses.contains(SlotExtractionResult.Status.INVALID)) {
            return INVALID_CRITERIA;
        }
        if (statuses.contains(SlotExtractionResult.Status.UNSUPPORTED)) {
            return UNSUPPORTED_CRITERIA;
        }
        if (statuses.contains(SlotExtractionResult.Status.AMBIGUOUS)) {
            return AMBIGUOUS_CRITERIA;
        }
        return statuses.contains(SlotExtractionResult.Status.MISSING) ? INCOMPLETE_CRITERIA : null;
    }

    private record Evidence(List<Issue> issues, List<RequestedCriterion> unresolved) {
        ProductLookupResult result(Outcome outcome, List<ProductFacts> products, boolean truncated,
                                   List<ReferenceResult> references) {
            return new ProductLookupResult(outcome, products, truncated, references, issues, unresolved);
        }

        ProductLookupResult empty(Outcome outcome) {
            return result(outcome, List.of(), false, List.of());
        }
    }
}
