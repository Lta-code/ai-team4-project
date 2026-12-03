package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.product.ProductLookupResult.Reference;
import io.github.ltacode.aichatbot.product.ProductLookupResult.ReferenceKind;
import io.github.ltacode.aichatbot.slot.CatalogVocabulary;
import io.github.ltacode.aichatbot.slot.FashionCriteria;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Pattern;

record ProductLookupCriteria(List<Reference> references, Category category, ProductFacts.Attributes attributes,
                             ProductPriceBounds price, FashionCriteria fashion, boolean availableOnly) {
    ProductLookupCriteria(List<Reference> references, Category category, ProductFacts.Attributes attributes,
                          ProductPriceBounds price, FashionCriteria fashion) {
        this(references, category, attributes, price, fashion, false);
    }
    static final int MAX_REFERENCES = 5;
    private static final int MAX_PRICE_EXPRESSIONS = 32;
    private static final Pattern SKU = Pattern.compile("RT-(?:DT|LT|PC|TB|MH|PK)-[0-9]{3}");
    private static final Pattern SPACE = Pattern.compile("\\p{IsWhite_Space}+");

    static ProductLookupCriteria from(SlotExtractionResult slots) {
        return from(slots, false);
    }

    static ProductLookupCriteria from(SlotExtractionResult slots, boolean availableOnly) {
        if (!validText(slots.customerText(), 4_000) || slots.attributes() == null
                || slots.productTerms().size() + (long) slots.skus().size() > MAX_REFERENCES * 2L
                || slots.prices().size() > MAX_PRICE_EXPRESSIONS || !slots.fashion().valid()) {
            throw new IllegalArgumentException("Invalid or oversized product criteria");
        }
        var references = new LinkedHashSet<Reference>();
        var skus = new LinkedHashSet<String>();
        for (String sku : slots.skus()) {
            if (!SKU.matcher(sku).matches() && !FashionCriteria.isSku(sku)) {
                throw new IllegalArgumentException("Invalid product SKU");
            }
            skus.add(sku);
            references.add(new Reference(ReferenceKind.SKU, sku));
        }
        for (String term : slots.productTerms()) {
            if (!validText(term, 255)) {
                throw new IllegalArgumentException("Invalid product name");
            }
            String name = SPACE.matcher(Normalizer.normalize(term, Normalizer.Form.NFC).toLowerCase(Locale.ROOT))
                    .replaceAll(" ").strip();
            if (!skus.contains(name.toUpperCase(Locale.ROOT))) {
                references.add(new Reference(ReferenceKind.NAME, name));
            }
        }
        if (references.size() > MAX_REFERENCES) {
            throw new IllegalArgumentException("Too many product references");
        }
        var attrs = slots.attributes();
        var price = ProductPriceBounds.from(slots.prices());
        if (slots.fashion().requested()) {
            price = price.wholeVnd();
        }
        return new ProductLookupCriteria(List.copyOf(references), single(slots.categories(), category -> true),
                new ProductFacts.Attributes(single(attrs.accessoryTypes(), CatalogVocabulary::supportsAccessoryType),
                        single(attrs.connections(), CatalogVocabulary::supportsConnection),
                        single(attrs.ramGb(), value -> value > 0),
                        single(attrs.storageGb(), value -> value > 0)),
                price, slots.fashion(), availableOnly);
    }

    boolean hasFilters() {
        return category != null || fashion.category() != null || !fashion.categoryGroup().isEmpty() || fashion.gender() != null || fashion.hasSelection()
                || price.lower() != null || price.upper() != null
                || attributes.accessoryType() != null || attributes.connection() != null
                || attributes.ramGb() != null || attributes.storageGb() != null;
    }

    private static <T> T single(List<T> values, Predicate<T> valid) {
        if (values.isEmpty()) {
            return null;
        }
        if (values.size() != 1 || !valid.test(values.getFirst())) {
            throw new IllegalArgumentException("Invalid or conflicting product criterion");
        }
        return values.getFirst();
    }

    private static boolean validText(String text, int maxScalars) {
        return text != null && !text.isEmpty() && text.length() <= maxScalars * 2
                && text.codePointCount(0, text.length()) <= maxScalars && !SPACE.matcher(text).matches()
                && text.codePoints().noneMatch(cp -> cp == 0 || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }
}
