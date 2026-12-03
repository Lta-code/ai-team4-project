package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.HashMap;
import java.util.Map;

/** Read-only inventory. Canonical variants are the only quantities; source is a checked projection. */
public record FashionInventory(Status status, FashionProductFacts facts) {
    public enum Status { KNOWN_POSITIVE, KNOWN_ZERO, UNKNOWN, NOT_FOUND, INVALID_DATA }
    public record Stock(Status status, Integer quantity) {
        public boolean available() { return status == Status.KNOWN_POSITIVE; }
    }

    public static FashionInventory read(JsonNode attributes) {
        if (attributes == null || !attributes.hasNonNull("fashion")) return new FashionInventory(Status.UNKNOWN, null);
        try {
            var facts = FashionProductFacts.read(attributes.get("fashion"));
            var source = attributes.path("source");
            if (source.has("variants")) validateProjection(facts, source.get("variants"));
            return from(facts);
        } catch (IllegalArgumentException invalid) {
            return new FashionInventory(Status.INVALID_DATA, null);
        }
    }

    public static FashionInventory from(FashionProductFacts facts) {
        if (facts != null && facts.variants().values().stream().anyMatch(v -> v.stockQty() != null && v.stockQty() < 0))
            return new FashionInventory(Status.INVALID_DATA, null);
        if (facts == null || facts.variants().isEmpty() || facts.variants().values().stream().anyMatch(v -> v.stockQty() == null))
            return new FashionInventory(Status.UNKNOWN, facts);
        long total = facts.variants().values().stream().mapToLong(v -> v.stockQty()).sum();
        return total > Integer.MAX_VALUE ? new FashionInventory(Status.INVALID_DATA, null)
                : new FashionInventory(total == 0 ? Status.KNOWN_ZERO : Status.KNOWN_POSITIVE, facts);
    }

    public Stock stock(String color, String size) {
        if (status == Status.INVALID_DATA || facts == null || facts.variants().isEmpty()) return new Stock(status, null);
        var selected = facts.variants().entrySet().stream()
                .filter(e -> color == null || color.equals(e.getKey().color()))
                .filter(e -> size == null || size.equals(e.getKey().size())).toList();
        if (selected.isEmpty()) return new Stock(Status.NOT_FOUND, null);
        if (selected.stream().anyMatch(e -> e.getValue().stockQty() == null)) return new Stock(Status.UNKNOWN, null);
        long sum = selected.stream().mapToLong(e -> e.getValue().stockQty()).sum();
        if (sum > Integer.MAX_VALUE || sum < 0) return new Stock(Status.INVALID_DATA, null);
        return new Stock(sum == 0 ? Status.KNOWN_ZERO : Status.KNOWN_POSITIVE, (int)sum);
    }

    private static void validateProjection(FashionProductFacts facts, JsonNode source) {
        if (!source.isArray() || source.size() != facts.variants().size()) throw new IllegalArgumentException("Invalid inventory projection");
        Map<FashionProductFacts.Pair,Integer> projection = new HashMap<>();
        for (var v : source) {
            if (!v.isObject() || !v.path("color").isTextual() || !v.path("size").isTextual()) throw new IllegalArgumentException("Invalid variant identity");
            var pair = new FashionProductFacts.Pair(CustomerText.normalize(v.path("color").asText()),
                    v.path("size").asText().strip().toUpperCase(java.util.Locale.ROOT));
            var quantity = v.get("stock_quantity");
            if (quantity != null && !quantity.isNull() && (!quantity.isIntegralNumber() || !quantity.canConvertToInt() || quantity.intValue() < 0))
                throw new IllegalArgumentException("Invalid projection stock");
            Integer stock = quantity == null || quantity.isNull() ? null : quantity.intValue();
            if (projection.containsKey(pair)) throw new IllegalArgumentException("Duplicate projection");
            projection.put(pair,stock);
        }
        if (!projection.keySet().equals(facts.variants().keySet())) throw new IllegalArgumentException("Variant projection mismatch");
        projection.forEach((pair,stock) -> {
            if (!java.util.Objects.equals(stock,facts.variants().get(pair).stockQty())) throw new IllegalArgumentException("Stock projection mismatch");
        });
    }
}
