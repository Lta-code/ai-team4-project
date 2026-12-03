package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

final class PriceExpressions {
    private static final String WORD = "[\\p{L}\\p{M}\\p{N}_]";
    private static final String NUMBER = "[+−-]?[0-9]++(?:[.,]++[0-9]++)*+";
    private static final String FOREIGN_UNITS = "usd|eur|gbp|jpy|cny|aud|cad|krw|thb|sgd|hkd|twd|rub|"
            + "đô la|đô|baht|won|yên|nhân dân tệ|\\$|€|£|¥";
    private static final String UNIT = "nghìn|ngàn|triệu|đồng|vnd|k|" + FOREIGN_UNITS + "|%";
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_.])(" + NUMBER
            + ")(?: *(" + UNIT + "))?(?!" + WORD + ")");
    private static final Pattern PREFIX = Pattern.compile("(?<!" + WORD + ")(?:"
            + "(không dưới|không trên|không ít hơn|không nhiều hơn|xấp xỉ|khoảng|tầm|cỡ|gần|tầm giá|"
            + "trả góp|trả trước|đặt cọc|mỗi tháng|giảm giá|giảm|từ|đến|tới|dưới|thấp hơn|không quá|tối đa|trên|cao hơn|ít nhất|tối thiểu|giá)"
            + " |(<=|>=|[<>≤≥~≈$€£¥]) *)$");
    private static final Pattern CONTEXTUAL_AMOUNT = Pattern.compile(SlotText.bounded(
            "trả góp|trả trước|đặt cọc|mỗi tháng|hàng tháng|mỗi tuần|hàng tuần|mỗi năm"));
    private static final Pattern CONTEXT_SUFFIX = Pattern.compile("(?<!" + WORD + ")"
            + "(?:không(?: (?:muốn|chọn|cần|phải))?|hoặc|hay|khoảng|tầm|xấp xỉ|cỡ|gần)$");
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile("^ *(?:(?:/ *)?(?:tháng|tuần|năm)"
            + "|mỗi (?:tháng|tuần|năm)|trở (?:lên|xuống)|rưỡi|lẻ|chẵn)(?!" + WORD + ")");
    private static final Pattern SPACED_GROUPS = Pattern.compile("^[+-]?[0-9]{1,3}$");
    private static final Pattern THREE_DIGITS = Pattern.compile("[0-9]{3}");
    private static final Pattern GROUPED_VND = Pattern.compile("[0-9]{1,3}(?:\\.[0-9]{3})+(?:,[0-9]+)?");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:,[0-9]+)?");
    private static final Pattern OR_SUFFIX = Pattern.compile("^ *(?:hoặc|hay)(?!" + WORD + ")");
    private static final Pattern FOREIGN = Pattern.compile(FOREIGN_UNITS);
    private static final BigDecimal CENT = new BigDecimal("0.01");

    private PriceExpressions() { }

    static List<Price> extract(String text, Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        var matcher = AMOUNT.matcher(text);
        var tokens = new ArrayList<Amount>();
        while (matcher.find()) {
            tokens.add(new Amount(matcher.start(), matcher.end(), matcher.group(1), matcher.group(2)));
        }
        var prices = new LinkedHashSet<Price>();
        for (int i = 0; i < tokens.size(); i++) {
            Amount amount = tokens.get(i);
            String preceding = prefix(text, amount.start);
            Amount next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;
            String gap = next == null ? "" : text.substring(amount.end, next.start);
            if ("từ".equals(preceding) && next != null && "đến".equals(gap.strip())) {
                addRange(text, amount, next, prices, issues, unresolved);
                i++;
            } else if (next != null && connectedAmounts(amount, next, gap, preceding)) {
                addIssue(text.substring(qualifierStart(text, amount.start, preceding), next.end),
                        Issue.PRICE_EXPRESSION_NOT_SUPPORTED, issues, unresolved);
                i++;
            } else {
                addSingle(text, amount, preceding, prices, issues, unresolved);
            }
        }
        validateBounds(text, prices, issues, unresolved);
        return List.copyOf(prices);
    }

    private static boolean connectedAmounts(Amount first, Amount second, String gap, String prefix) {
        if (first.unit == null && second.unit == null && prefix.isEmpty()) {
            return false;
        }
        return switch (gap.strip()) {
            case "-", "–", "—", "đến", "tới", "hoặc", "hay", "/", "÷" -> true;
            default -> gap.isBlank() && (first.unit != null || second.unit != null
                    && SPACED_GROUPS.matcher(first.number).matches() && THREE_DIGITS.matcher(second.number).matches());
        };
    }

    private static void addRange(String text, Amount first, Amount last, Set<Price> prices, Set<Issue> issues,
                                 Set<RequestedCriterion> unresolved) {
        String expression = text.substring(qualifierStart(text, first.start, "từ"), last.end);
        if (unsupportedContext(text, first, "từ") || unsupportedContext(text, last, "")) {
            addIssue(expression, Issue.PRICE_EXPRESSION_NOT_SUPPORTED, issues, unresolved);
            return;
        }
        BigDecimal lower = value(first, expression, issues, unresolved);
        BigDecimal upper = value(last, expression, issues, unresolved);
        if (lower != null && upper != null) {
            prices.add(new Price(Comparison.GTE, lower));
            prices.add(new Price(Comparison.LTE, upper));
        }
    }

    private static void addSingle(String text, Amount amount, String prefix, Set<Price> prices, Set<Issue> issues,
                                  Set<RequestedCriterion> unresolved) {
        if (amount.unit == null && prefix.isEmpty()) {
            return;
        }
        String term = text.substring(qualifierStart(text, amount.start, prefix), amount.end);
        Comparison comparison = switch (prefix) {
            case "dưới", "thấp hơn", "<" -> Comparison.LT;
            case "không quá", "tối đa", "<=", "≤" -> Comparison.LTE;
            case "trên", "cao hơn", ">" -> Comparison.GT;
            case "từ", "ít nhất", "tối thiểu", ">=", "≥" -> Comparison.GTE;
            case "", "giá" -> Comparison.AMOUNT_ONLY;
            default -> null;
        };
        if (comparison == null || unsupportedContext(text, amount, prefix)) {
            addIssue(term, Issue.PRICE_EXPRESSION_NOT_SUPPORTED, issues, unresolved);
            return;
        }
        BigDecimal value = value(amount, term, issues, unresolved);
        if (value != null) {
            prices.add(new Price(comparison, value));
            if (comparison == Comparison.AMOUNT_ONLY) {
                addIssue(term, Issue.PRICE_WITHOUT_OPERATOR, issues, unresolved);
            }
        }
    }

    private static BigDecimal value(Amount amount, String term, Set<Issue> issues,
                                    Set<RequestedCriterion> unresolved) {
        if (amount.unit == null) {
            addIssue(term, Issue.PRICE_WITHOUT_VND_UNIT, issues, unresolved);
            return null;
        }
        int exponent = switch (amount.unit) {
            case "k", "nghìn", "ngàn" -> 3;
            case "triệu" -> 6;
            case "đồng", "vnd" -> 0;
            default -> -1;
        };
        String digits = amount.number;
        if (exponent < 0) {
            addIssue(term, Issue.PRICE_EXPRESSION_NOT_SUPPORTED, issues, unresolved);
            return null;
        }
        if (exponent != 0 && digits.indexOf('.') >= 0 && digits.length() <= 32
                && GROUPED_VND.matcher(digits).matches()) {
            addIssue(term, Issue.AMBIGUOUS_PRICE_SEPARATOR, issues, unresolved);
            return null;
        }
        if (digits.length() > 32 || !(DECIMAL.matcher(digits).matches()
                || exponent == 0 && GROUPED_VND.matcher(digits).matches())) {
            addIssue(term, Issue.INVALID_PRICE, issues, unresolved);
            return null;
        }
        try {
            return VndPrice.exact(new BigDecimal(digits.replace(".", "").replace(',', '.')), exponent);
        } catch (ArithmeticException invalid) {
            addIssue(term, Issue.INVALID_PRICE, issues, unresolved);
            return null;
        }
    }

    private static void validateBounds(String text, Set<Price> prices, Set<Issue> issues,
                                       Set<RequestedCriterion> unresolved) {
        BigDecimal min = BigDecimal.ZERO;
        BigDecimal max = VndPrice.MAX;
        for (Price price : prices) {
            switch (price.comparison()) {
                case LT -> max = max.min(price.vnd().subtract(CENT));
                case LTE -> max = max.min(price.vnd());
                case GT -> min = min.max(price.vnd().add(CENT));
                case GTE -> min = min.max(price.vnd());
                case AMOUNT_ONLY -> { }
            }
        }
        if (min.compareTo(max) > 0) {
            addIssue(text, Issue.CONTRADICTORY_PRICE_BOUNDS, issues, unresolved);
        }
    }

    private static boolean unsupportedContext(String text, Amount amount, String prefix) {
        // Bound both windows so a long message with many numbers cannot cause repeated full-text scans.
        int start = qualifierStart(text, amount.start, prefix);
        String before = text.substring(Math.max(0, start - 40), start).stripTrailing();
        String after = text.substring(amount.end, Math.min(text.length(), amount.end + 40));
        if (amount.unit != null && (FOREIGN.matcher(amount.unit).matches() || amount.unit.equals("%"))) {
            return true;
        }
        return CONTEXT_SUFFIX.matcher(before).find()
                || CONTEXTUAL_AMOUNT.matcher(before).find()
                || AMOUNT_SUFFIX.matcher(after).find() || OR_SUFFIX.matcher(after).find();
    }

    private static String prefix(String text, int start) {
        var prefix = PREFIX.matcher(text.substring(Math.max(0, start - 40), start));
        if (!prefix.find()) {
            return "";
        }
        return prefix.group(1) == null ? prefix.group(2) : prefix.group(1);
    }

    private static int qualifierStart(String text, int start, String prefix) {
        if (prefix.isEmpty()) {
            return start;
        }
        int end = start;
        while (end > 0 && text.charAt(end - 1) == ' ') {
            end--;
        }
        return end - prefix.length();
    }

    private static void addIssue(String term, Issue issue, Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        issues.add(issue);
        unresolved.add(new RequestedCriterion(Criterion.PRICE, term));
    }

    private record Amount(int start, int end, String number, String unit) { }
}
