package io.github.ltacode.aichatbot.product;

import java.math.BigDecimal;
import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;

/** The subset of a catalog row that can be used as product facts. Nullable values are unknown. */
public record ProductFacts(UUID id, String sku, String name, String category, BigDecimal price, Integer stockQty,
                           Attributes attributes, FashionProductFacts.Match fashion, JsonNode catalogSource) {
    public ProductFacts {
        if (io.github.ltacode.aichatbot.slot.FashionCriteria.isSku(sku)) {
            var inventory = catalogSource != null ? FashionInventory.read(catalogSource) : FashionInventory.from(fashion == null ? null : fashion.facts());
            stockQty = inventory.stock(null, null).quantity();
        }
    }

    public FashionInventory inventory() {
        return catalogSource != null ? FashionInventory.read(catalogSource)
                : FashionInventory.from(fashion == null ? null : fashion.facts());
    }

    public String detail(String field) {
        if (catalogSource == null) return null;
        JsonNode value = catalogSource.get(field);
        if (value == null) value = catalogSource.path("source").path("product").get(field);
        return value != null && value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }
    public ProductFacts(UUID id, String sku, String name, String category, BigDecimal price, Integer stockQty,
                        Attributes attributes) {
        this(id, sku, name, category, price, stockQty, attributes, null, null);
    }

    public ProductFacts(UUID id, String sku, String name, String category, BigDecimal price, Integer stockQty,
                        Attributes attributes, FashionProductFacts.Match fashion) {
        this(id, sku, name, category, price, stockQty, attributes, fashion, null);
    }

    public record Attributes(String accessoryType, String connection, Integer ramGb, Integer storageGb) { }
}
