package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.ltacode.aichatbot.slot.FashionCriteria;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Validated read-only facts from a single product's fashion JSON object. */
public record FashionProductFacts(Set<String> colors, Map<String, Size> sizes, Map<Pair, Variant> variants) {
    private static final Pattern COLOR = Pattern.compile("\\p{Ll}+(?: \\p{Ll}+)*");
    private static final Pattern SIZE = Pattern.compile("[A-Z0-9]{1,8}");

    public FashionProductFacts {
        colors = Set.copyOf(colors);
        sizes = Map.copyOf(sizes);
        variants = Map.copyOf(variants);
    }

    public static FashionProductFacts read(JsonNode node) {
        if (node == null) {
            return null;
        }
        object(node, Set.of("colors", "sizes", "variants"));

        var colors = new LinkedHashSet<String>();
        for (var item : entries(node, "colors", 32)) {
            require(colors.add(code(item, COLOR, 24)));
        }
        var sizes = new LinkedHashMap<String, Size>();
        for (var item : entries(node, "sizes", 32)) {
            object(item, Set.of("code", "height_cm", "weight_kg"));
            String code = code(item.get("code"), SIZE, 8);
            var size = new Size(range(item.get("height_cm")), range(item.get("weight_kg")));
            require(sizes.putIfAbsent(code, size) == null);
        }
        var variants = new LinkedHashMap<Pair, Variant>();
        for (var item : entries(node, "variants", 128)) {
            object(item, Set.of("color", "size", "stock_qty"));
            var pair = new Pair(code(item.get("color"), COLOR, 24), code(item.get("size"), SIZE, 8));
            require(colors.contains(pair.color()) && sizes.containsKey(pair.size()));
            var variant = new Variant(stock(item.get("stock_qty")));
            require(variants.putIfAbsent(pair, variant) == null);
        }
        return new FashionProductFacts(colors, sizes, variants);
    }

    Match match(FashionCriteria criteria) {
        String color = criteria.color();
        String size = criteria.size();
        if (color != null && !colors.contains(color) || size != null && !sizes.containsKey(size)) {
            throw new IllegalArgumentException("Invalid fashion lookup result");
        }
        boolean ambiguousFit = false;
        if (criteria.fitRequested()) {
            var candidates = sizes.entrySet().stream()
                    .filter(entry -> criteria.size() == null || criteria.size().equals(entry.getKey()))
                    .filter(entry -> entry.getValue().fits(criteria.heightCm(), criteria.weightKg()))
                    .map(Map.Entry::getKey)
                    .filter(code -> color == null || variants.containsKey(new Pair(color, code)))
                    .limit(2).toList();
            require(!candidates.isEmpty());
            ambiguousFit = candidates.size() > 1;
            size = ambiguousFit ? null : candidates.getFirst();
        }
        if (color != null && size != null) {
            require(variants.containsKey(new Pair(color, size)));
        }
        return new Match(this, color, size, ambiguousFit);
    }

    private static JsonNode entries(JsonNode object, String key, int max) {
        JsonNode value = object.path(key);
        require(value.isMissingNode() || value.isArray() && value.size() <= max);
        return value;
    }

    private static void object(JsonNode node, Set<String> keys) {
        require(node.isObject());
        node.fieldNames().forEachRemaining(key -> require(keys.contains(key)));
    }

    private static String code(JsonNode value, Pattern pattern, int max) {
        require(value != null && value.isTextual() && value.textValue().length() <= max
                && pattern.matcher(value.textValue()).matches());
        return value.textValue();
    }

    private static Range range(JsonNode value) {
        if (value == null) {
            return null;
        }
        object(value, Set.of("min", "max"));
        var min = positive(value.get("min"));
        var max = positive(value.get("max"));
        require(min.compareTo(max) <= 0);
        return new Range(min, max);
    }

    private static BigDecimal positive(JsonNode value) {
        require(value != null && value.isNumber() && (!value.isFloatingPointNumber() || Double.isFinite(value.doubleValue())));
        var number = value.decimalValue();
        require(number.signum() > 0 && number.stripTrailingZeros().scale() <= 2);
        return number;
    }

    private static Integer stock(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        require(value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 0);
        return value.intValue();
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid fashion catalog attributes");
        }
    }

    public record Range(BigDecimal min, BigDecimal max) {
        public boolean includes(BigDecimal value) {
            return min.compareTo(value) <= 0 && max.compareTo(value) >= 0;
        }
    }

    public record Size(Range heightCm, Range weightKg) {
        public boolean fits(BigDecimal height, BigDecimal weight) {
            return heightCm != null && weightKg != null && heightCm.includes(height) && weightKg.includes(weight);
        }
    }

    public record Pair(String color, String size) { }

    public record Variant(Integer stockQty) { }

    public record Match(FashionProductFacts facts, String color, String size, boolean ambiguousFit) {
        public Integer variantStock() {
            if (ambiguousFit || color == null || size == null) {
                return null;
            }
            var variant = facts.variants().get(new Pair(color, size));
            return variant == null ? null : variant.stockQty();
        }
    }
}
