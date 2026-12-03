package io.github.ltacode.aichatbot.slot;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue.*;

public record FashionCriteria(boolean requested, String category, String color, String size,
                              BigDecimal heightCm, BigDecimal weightKg, List<String> categoryGroup, String gender) {
    public FashionCriteria(boolean requested, String category, String color, String size, BigDecimal heightCm, BigDecimal weightKg) {
        this(requested, category, color, size, heightCm, weightKg, List.of(), null);
    }

    public FashionCriteria {
        categoryGroup = List.copyOf(categoryGroup);
    }
    public static final FashionCriteria NONE = new FashionCriteria(false, null, null, null, null, null);
    public static final String SKU_PREFIX = "FP-";
    private static final Pattern SKU = Pattern.compile("FP-[0-9]{3}");
    private static final Map<String, String> CATEGORIES = Map.ofEntries(
            Map.entry("áo thun", "ao_thun"), Map.entry("ao_thun", "ao_thun"),
            Map.entry("áo sơ mi", "ao_so_mi"), Map.entry("ao_so_mi", "ao_so_mi"),
            Map.entry("áo polo", "ao_polo"), Map.entry("ao_polo", "ao_polo"),
            Map.entry("áo khoác", "ao_khoac"), Map.entry("ao_khoac", "ao_khoac"),
            Map.entry("quần jeans", "quan_jeans"), Map.entry("quan_jeans", "quan_jeans"),
            Map.entry("quần kaki", "quan_kaki"), Map.entry("quan_kaki", "quan_kaki"),
            Map.entry("quần short", "quan_short"), Map.entry("quan_short", "quan_short"),
            Map.entry("váy", "vay"), Map.entry("vay", "vay"),
            Map.entry("đồ thể thao", "do_the_thao"), Map.entry("do_the_thao", "do_the_thao"),
            Map.entry("hoodie", "hoodie"), Map.entry("áo phông", "ao_thun"),
            Map.entry("sơ mi", "ao_so_mi"), Map.entry("polo", "ao_polo"),
            Map.entry("quần jean", "quan_jeans"), Map.entry("quần bò", "quan_jeans"),
            Map.entry("chân váy", "vay"));
    private static final Pattern CATEGORY = Pattern.compile(SlotText.bounded(String.join("|", CATEGORIES.keySet())));
    private static final Pattern SIZE_LABEL = Pattern.compile(SlotText.bounded("size|cỡ"));
    private static final Pattern SIZE_VALUE = Pattern.compile(" *(?:[:=] *)?([a-z0-9]{1,8})(?![\\p{L}\\p{M}\\p{N}_-])");
    private static final Pattern OPTIONS = Pattern.compile(" +(?:gì|nào|bao nhiêu)(?![\\p{L}\\p{M}\\p{N}_])");
    private static final Pattern MEASUREMENT = Pattern.compile(SlotText.bounded(
            "([+-]?[0-9]++(?:[.,]++[0-9]++)*+) *(cm|kg)"));
    private static final Pattern BODY_MEASUREMENT = Pattern.compile(SlotText.bounded("cao|chiều cao|nặng|cân nặng")
            + " +[+-]?[0-9]");
    private static final Pattern WEAR = Pattern.compile(SlotText.bounded("mặc"));
    private static final Pattern RANGE_BEFORE = Pattern.compile(SlotText.bounded("từ|tầm|khoảng|hơn|ít nhất|tối đa") + " $");
    private static final Pattern RANGE_AFTER = Pattern.compile("^ *(?:đến|tới|trở lên|trở xuống)(?![\\p{L}\\p{M}\\p{N}_])");
    private static final Pattern AMOUNT = Pattern.compile("[0-9]{1,3}(?:[.,][0-9]{1,2})?");
    private static final Pattern COLOR_LABEL = Pattern.compile(SlotText.bounded("màu"));
    private static final Pattern COLOR = Pattern.compile("\\p{Ll}+(?: \\p{Ll}+)*");

    public static boolean isSku(String sku) {
        return sku != null && SKU.matcher(sku).matches();
    }

    static boolean isCategoryPhrase(String text) {
        return CATEGORIES.containsKey(text);
    }

    static boolean categorySkuPhrase(String text) {
        return CATEGORIES.keySet().stream().anyMatch(category ->
                text.matches(Pattern.quote(category) + " (?:mã |sku )?fp-[0-9]{3}"));
    }

    // Only a complete category + known color phrase is a filter, not an arbitrary product name.
    private static final Set<String> DEMO_COLORS = Set.of("đen", "trắng", "be", "hồng", "nâu", "xám",
            "xanh denim", "xanh navy", "xanh nhạt", "xanh rêu");

    static boolean categoryColorPhrase(String term, Set<String> colors) {
        for (String category : CATEGORIES.keySet()) {
            for (String color : DEMO_COLORS) {
                if (term.equals(category + " " + color) || term.equals(category + " màu " + color)) {
                    colors.add(color);
                    return true;
                }
            }
        }
        return false;
    }

    static FashionCriteria read(String text, Collection<String> skus, Set<String> products, Set<String> colors,
                                boolean electronics, Set<SlotExtractionResult.Issue> issues) {
        var categoryMentions = CATEGORY.matcher(text).results().toList();
        var categoryFilters = outsideProductNames(text, products, categoryMentions);
        var categories = categoryFilters.stream().map(match -> CATEGORIES.get(match.group())).distinct().toList();
        boolean fashionSku = skus.stream().anyMatch(FashionCriteria::isSku);
        boolean explicit = fashionSku || !categoryMentions.isEmpty();
        if (electronics) {
            if (fashionSku || !categories.isEmpty()) {
                issues.add(MULTIPLE_CATEGORIES);
            }
            return NONE;
        }
        if (!explicit && !SIZE_LABEL.matcher(text).find()
                && !(WEAR.matcher(text).find() && BODY_MEASUREMENT.matcher(text).find())) {
            return NONE;
        }

        // Recover omitted COLOR tags only from explicit category/color or 'màu <color>' phrases.
        var colorCandidates = new LinkedHashSet<String>(colors);
        for (String color : DEMO_COLORS) {
            var pattern = Pattern.compile(SlotText.bounded("(?:màu|" + String.join("|", CATEGORIES.keySet())
                    + ")(?: màu)? " + color));
            pattern.matcher(text).results().forEach(match -> {
                colorCandidates.add(color);
                var alternative = Pattern.compile("^ *(?:và|hoặc|hay|/|,) *(?:màu )?(?:"
                        + String.join("|", DEMO_COLORS) + ")(?![\\p{L}\\p{M}\\p{N}_])");
                if (SlotText.qualified(text, match.start(), match.end())
                        || alternative.matcher(text).region(match.end(), text.length()).lookingAt()) {
                    issues.add(AMBIGUOUS_FASHION_CRITERIA);
                }
            });
        }

        if (categories.size() > 1) {
            issues.add(MULTIPLE_CATEGORIES);
        }
        if (categoryFilters.stream().anyMatch(match -> SlotText.qualified(text, match.start(), match.end()))) {
            issues.add(AMBIGUOUS_FASHION_CRITERIA);
        }
        var sizes = new LinkedHashSet<String>();
        SIZE_LABEL.matcher(text).results().forEach(label -> {
            var value = SIZE_VALUE.matcher(text).region(label.end(), text.length());
            if (value.lookingAt()) {
                if (SlotText.qualified(text, label.start(), value.end())) {
                    issues.add(AMBIGUOUS_FASHION_CRITERIA);
                }
                sizes.add(value.group(1).toUpperCase(Locale.ROOT));
            } else if (!OPTIONS.matcher(text).region(label.end(), text.length()).lookingAt()) {
                issues.add(INVALID_FASHION_CRITERIA);
            }
        });

        var heights = new LinkedHashSet<BigDecimal>();
        var weights = new LinkedHashSet<BigDecimal>();
        MEASUREMENT.matcher(text).results().forEach(match -> {
            if (!AMOUNT.matcher(match.group(1)).matches()) {
                issues.add(INVALID_FASHION_CRITERIA);
            } else if (SlotText.qualified(text, match.start(), match.end())
                    || RANGE_BEFORE.matcher(text.substring(Math.max(0, match.start() - 24), match.start())).find()
                    || RANGE_AFTER.matcher(text).region(match.end(), text.length()).lookingAt()) {
                issues.add(AMBIGUOUS_FASHION_CRITERIA);
            } else {
                var value = new BigDecimal(match.group(1).replace(',', '.')).stripTrailingZeros();
                if (value.signum() <= 0) {
                    issues.add(INVALID_FASHION_CRITERIA);
                } else {
                    ("cm".equals(match.group(2)) ? heights : weights).add(value);
                }
            }
        });
        if (heights.isEmpty() != weights.isEmpty()
                || heights.isEmpty() && BODY_MEASUREMENT.matcher(text).find()) {
            issues.add(FASHION_MEASUREMENTS_REQUIRED);
        }
        if (sizes.size() > 1 || heights.size() > 1 || weights.size() > 1 || colorCandidates.size() > 1) {
            issues.add(AMBIGUOUS_FASHION_CRITERIA);
        }

        String color = first(colorCandidates);
        if (color != null && !validColor(color)) {
            issues.add(INVALID_FASHION_CRITERIA);
        }
        if (color == null && COLOR_LABEL.matcher(text).results().anyMatch(label ->
                !OPTIONS.matcher(text).region(label.end(), text.length()).lookingAt())) {
            issues.add(AMBIGUOUS_FASHION_CRITERIA);
        }
        return new FashionCriteria(true, categories.size() == 1 ? categories.getFirst() : null, color, first(sizes),
                first(heights), first(weights));
    }

    private static List<MatchResult> outsideProductNames(String text, Set<String> products, List<MatchResult> matches) {
        if (products.isEmpty() || matches.isEmpty()) {
            return matches;
        }
        var coverage = CatalogCriteria.productCoverage(text, products);
        return matches.stream().filter(match -> !coverage[match.start()] || !coverage[match.end() - 1]).toList();
    }

    private static <T> T first(Set<T> values) {
        return values.stream().findFirst().orElse(null);
    }

    public boolean fitRequested() {
        return heightCm != null || weightKg != null;
    }

    public boolean hasSelection() {
        return color != null || size != null || fitRequested();
    }

    public boolean valid() {
        return (requested || category == null && !hasSelection())
                && (category == null || CATEGORIES.containsValue(category))
                && categoryGroup.stream().allMatch(CATEGORIES::containsValue)
                && (gender == null || Set.of("nam", "nữ", "unisex").contains(gender))
                && (color == null || validColor(color))
                && (size == null || size.matches("[A-Z0-9]{1,8}"))
                && (!fitRequested() || validMeasurement(heightCm) && validMeasurement(weightKg));
    }

    private static boolean validColor(String value) {
        return value.length() <= 24 && COLOR.matcher(value).matches();
    }

    private static boolean validMeasurement(BigDecimal value) {
        return value != null && value.signum() > 0 && value.compareTo(BigDecimal.valueOf(1000)) < 0
                && value.stripTrailingZeros().scale() <= 2;
    }

    @Override
    public String toString() {
        return "FashionCriteria[requested=" + requested + ", fitRequested=" + fitRequested() + "]";
    }
}
