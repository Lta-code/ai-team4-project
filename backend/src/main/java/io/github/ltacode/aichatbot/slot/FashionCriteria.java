package io.github.ltacode.aichatbot.slot;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue.*;

public record FashionCriteria(boolean requested, String category, String color, String size,
                              BigDecimal heightCm, BigDecimal weightKg) {
    public static final FashionCriteria NONE = new FashionCriteria(false, null, null, null, null, null);
    public static final String SKU_PREFIX = "FP-";
    private static final Pattern SKU = Pattern.compile("FP-[0-9]{3}");
    private static final Pattern CATEGORY = Pattern.compile(SlotText.bounded("áo thun|ao_thun"));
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
        return CATEGORY.matcher(text).matches();
    }

    static FashionCriteria read(String text, Collection<String> skus, Set<String> colors, boolean electronics,
                                Set<SlotExtractionResult.Issue> issues) {
        var category = CATEGORY.matcher(text).results().toList();
        boolean fashionSku = skus.stream().anyMatch(FashionCriteria::isSku);
        boolean explicit = fashionSku || !category.isEmpty();
        if (electronics) {
            if (explicit) {
                issues.add(MULTIPLE_CATEGORIES);
            }
            return NONE;
        }
        if (!explicit && !SIZE_LABEL.matcher(text).find()
                && !(WEAR.matcher(text).find() && BODY_MEASUREMENT.matcher(text).find())) {
            return NONE;
        }

        if (category.stream().anyMatch(match -> SlotText.qualified(text, match.start(), match.end()))) {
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
        if (sizes.size() > 1 || heights.size() > 1 || weights.size() > 1 || colors.size() > 1) {
            issues.add(AMBIGUOUS_FASHION_CRITERIA);
        }

        String color = first(colors);
        if (color != null && !validColor(color)) {
            issues.add(INVALID_FASHION_CRITERIA);
        }
        if (color == null && COLOR_LABEL.matcher(text).results().anyMatch(label ->
                !OPTIONS.matcher(text).region(label.end(), text.length()).lookingAt())) {
            issues.add(AMBIGUOUS_FASHION_CRITERIA);
        }
        return new FashionCriteria(true, category.isEmpty() ? null : "ao_thun", color, first(sizes),
                first(heights), first(weights));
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
                && (category == null || category.equals("ao_thun"))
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
