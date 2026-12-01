package io.github.ltacode.aichatbot.product;

import java.math.BigDecimal;
import java.util.UUID;

/** The subset of a catalog row that can be used as product facts. Nullable values are unknown. */
public record ProductFacts(UUID id, String sku, String name, String category, BigDecimal price, Integer stockQty,
                           Attributes attributes, FashionProductFacts.Match fashion) {
    public ProductFacts(UUID id, String sku, String name, String category, BigDecimal price, Integer stockQty,
                        Attributes attributes) {
        this(id, sku, name, category, price, stockQty, attributes, null);
    }

    public record Attributes(String accessoryType, String connection, Integer ramGb, Integer storageGb) { }
}
