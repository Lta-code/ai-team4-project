package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import java.math.BigDecimal;
import java.util.List;

public record SlotExtractionResult(String customerText, List<EntityMention> mentions, List<String> productTerms,
                                   List<String> skus, List<Category> categories, Attributes attributes,
                                   List<Price> prices, List<RequestedCriterion> unresolved, List<Issue> issues,
                                   FashionCriteria fashion) {
    public SlotExtractionResult(String customerText, List<EntityMention> mentions, List<String> productTerms,
                                List<String> skus, List<Category> categories, Attributes attributes,
                                List<Price> prices, List<RequestedCriterion> unresolved, List<Issue> issues) {
        this(customerText, mentions, productTerms, skus, categories, attributes, prices, unresolved, issues,
                FashionCriteria.NONE);
    }

    public SlotExtractionResult {
        mentions = List.copyOf(mentions);
        productTerms = List.copyOf(productTerms);
        skus = List.copyOf(skus);
        categories = List.copyOf(categories);
        prices = List.copyOf(prices);
        unresolved = List.copyOf(unresolved);
        issues = List.copyOf(issues);
        java.util.Objects.requireNonNull(fashion);
    }

    public enum Category {
        PHONE("dien_thoai"), LAPTOP("laptop"), DESKTOP("may_tinh_de_ban"),
        TABLET("may_tinh_bang"), MONITOR("man_hinh"), ACCESSORY("phu_kien");

        private final String catalogValue;

        Category(String catalogValue) {
            this.catalogValue = catalogValue;
        }

        public String catalogValue() {
            return catalogValue;
        }
    }

    public record EntityMention(EntityType type, String original, String normalized, boolean supportedByText) {
        @Override
        public String toString() {
            return "EntityMention[type=" + type + ", supportedByText=" + supportedByText + "]";
        }
    }

    public record Attributes(List<String> accessoryTypes, List<String> connections, List<Integer> ramGb,
                             List<Integer> storageGb) {
        public Attributes {
            accessoryTypes = List.copyOf(accessoryTypes);
            connections = List.copyOf(connections);
            ramGb = List.copyOf(ramGb);
            storageGb = List.copyOf(storageGb);
        }
    }

    public record Price(Comparison comparison, BigDecimal vnd) { }

    public enum Comparison { LT, LTE, GT, GTE, AMOUNT_ONLY }

    public enum Criterion { PRODUCT, CATEGORY, ATTRIBUTE, COLOR, SKU, PRICE }

    public record RequestedCriterion(Criterion criterion, String text) {
        @Override
        public String toString() {
            return "RequestedCriterion[criterion=" + criterion + "]";
        }
    }

    public enum Status { MISSING, AMBIGUOUS, INVALID, UNSUPPORTED }

    public enum Issue {
        PRODUCT_REQUIRED(Status.MISSING),
        COMPARISON_CANDIDATE_REQUIRED(Status.MISSING),
        RECOMMENDATION_REFERENCE_REQUIRED(Status.MISSING),
        ENTITY_NOT_IN_TEXT(Status.AMBIGUOUS),
        OVERLAPPING_PRODUCT_REFERENCES(Status.AMBIGUOUS),
        MULTIPLE_PRODUCT_REFERENCES(Status.AMBIGUOUS),
        MULTIPLE_CATEGORIES(Status.AMBIGUOUS),
        MULTIPLE_ATTRIBUTE_VALUES(Status.AMBIGUOUS),
        MULTIPLE_COLORS(Status.AMBIGUOUS),
        PRODUCT_COLOR_ASSOCIATION(Status.AMBIGUOUS),
        COLOR_NEGATION_OR_ALTERNATIVE(Status.UNSUPPORTED),
        COLOR_FILTER_NOT_IN_CATALOG(Status.UNSUPPORTED),
        UNKNOWN_CATEGORY(Status.UNSUPPORTED),
        ATTRIBUTE_NOT_SUPPORTED(Status.UNSUPPORTED),
        MEMORY_KIND_UNCLEAR(Status.AMBIGUOUS),
        QUALIFIED_CATALOG_CRITERIA(Status.UNSUPPORTED),
        INVALID_SKU(Status.INVALID),
        INVALID_ATTRIBUTE_VALUE(Status.INVALID),
        INVALID_FASHION_CRITERIA(Status.INVALID),
        AMBIGUOUS_FASHION_CRITERIA(Status.AMBIGUOUS),
        FASHION_MEASUREMENTS_REQUIRED(Status.MISSING),
        PRICE_WITHOUT_OPERATOR(Status.AMBIGUOUS),
        AMBIGUOUS_PRICE_SEPARATOR(Status.AMBIGUOUS),
        PRICE_WITHOUT_VND_UNIT(Status.UNSUPPORTED),
        PRICE_EXPRESSION_NOT_SUPPORTED(Status.UNSUPPORTED),
        CONTRADICTORY_PRICE_BOUNDS(Status.INVALID),
        INVALID_PRICE(Status.INVALID);

        private final Status status;

        Issue(Status status) {
            this.status = status;
        }

        public Status status() {
            return status;
        }
    }

    @Override
    public String toString() {
        return "SlotExtractionResult[mentions=" + mentions.size() + ", issues=" + issues + "]";
    }
}
