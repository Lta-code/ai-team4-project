package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Attributes;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.github.ltacode.aichatbot.slot.CatalogVocabulary.ACCESSORIES;
import static io.github.ltacode.aichatbot.slot.CatalogVocabulary.CONNECTIONS;

final class CatalogCriteria {
    private static final Map<String, Category> CATEGORIES = Map.ofEntries(
            Map.entry("điện thoại", Category.PHONE), Map.entry("dien_thoai", Category.PHONE),
            Map.entry("laptop", Category.LAPTOP), Map.entry("máy tính xách tay", Category.LAPTOP),
            Map.entry("máy tính để bàn", Category.DESKTOP), Map.entry("may_tinh_de_ban", Category.DESKTOP),
            Map.entry("pc", Category.DESKTOP), Map.entry("máy tính bảng", Category.TABLET),
            Map.entry("may_tinh_bang", Category.TABLET), Map.entry("màn hình", Category.MONITOR),
            Map.entry("man_hinh", Category.MONITOR), Map.entry("phụ kiện", Category.ACCESSORY),
            Map.entry("phu_kien", Category.ACCESSORY));
    private static final Set<String> KNOWN_UNSUPPORTED_CATEGORIES = Set.of(
            "tai nghe", "loa", "máy ảnh", "máy in", "tivi", "ti vi", "đồng hồ thông minh",
            "máy giặt", "tủ lạnh", "điều hòa", "máy lạnh", "máy chiếu", "máy chơi game");
    private static final Set<String> DEICTIC = Set.of("mẫu này", "mẫu đó", "sản phẩm này", "sản phẩm đó", "cái này");
    private static final Pattern CATEGORY = dictionary(CATEGORIES.keySet());
    private static final Pattern ACCESSORY = dictionary(ACCESSORIES.keySet());
    private static final Pattern CONNECTION = dictionary(CONNECTIONS.keySet());
    private static final Pattern UNSUPPORTED_CATEGORY = dictionary(KNOWN_UNSUPPORTED_CATEGORIES);
    private static final Pattern CATEGORY_LABEL = Pattern.compile(SlotText.bounded("danh mục|category")
            + " *(?:[:=] *)?([^,;.!?]{1,120})");
    private static final Pattern CATEGORY_VALUE_STOP = Pattern.compile(
            "[,;.!?:=]| (?:giá|có|cho|với|dưới|trên|từ|khoảng|và|hoặc|hay|bluetooth|ram|ssd)(?: |$)");
    private static final String SKU_TOKEN = "[a-z0-9_]+(?:-[a-z0-9_]*)*+";
    private static final Pattern SKU = Pattern.compile("rt-(?:dt|lt|pc|tb|mh|pk)-[0-9]{3}");
    private static final Pattern SKU_CANDIDATE = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_-])(?:rt|fp)-[a-z0-9_-]*+(?![\\p{L}\\p{M}\\p{N}_-])");
    private static final Pattern SKU_LABEL = Pattern.compile(SlotText.bounded("sku") + " *(?:[:=] *)?(" + SKU_TOKEN + ")?");
    private static final String MEMORY_KEY = "bộ nhớ trong|dung lượng lưu trữ|lưu trữ|ram|ssd";
    private static final String MEMORY_UNITS = "gb|gib|tb|mb";
    private static final String QUANTITY = "[+-]?[0-9]++(?:[.,]+[0-9]++)*+";
    private static final Pattern MEMORY = Pattern.compile(SlotText.bounded(
            "(?:(?<key>" + MEMORY_KEY + ") *[:=]? *(?<amount>" + QUANTITY + ") *(?<unit>" + MEMORY_UNITS + ")"
                    + "|(?<reverseAmount>" + QUANTITY + ") *(?<reverseUnit>" + MEMORY_UNITS + ") +(?<reverseKey>ram|ssd))"));
    private static final Pattern UNQUALIFIED_MEMORY = Pattern.compile(SlotText.bounded(QUANTITY + " *(?:" + MEMORY_UNITS + ")"));
    private static final Pattern MEMORY_LABEL = Pattern.compile(SlotText.bounded(MEMORY_KEY));
    private static final Pattern MEMORY_FACT_QUESTION = Pattern.compile("^ (?:là )?(?:bao nhiêu|mấy gb)"
            + "(?![\\p{L}\\p{M}\\p{N}_])");
    private static final Pattern INTEGER = Pattern.compile("[0-9]{1,10}");
    private static final Pattern MEMORY_COMPARISON_SUFFIX = Pattern.compile(
            "^ (?:trở lên|trở xuống|đến)(?=$|[^\\p{L}\\p{M}\\p{N}_])");
    private static final String SCREEN_SPEC = "màn hình (?:rộng )?[0-9]++(?:[.,][0-9]++)? *(?:inch|in|\")";
    private static final Pattern SCREEN_SPEC_START = Pattern.compile("^" + SCREEN_SPEC);
    private static final Pattern UNSUPPORTED_ATTRIBUTE = Pattern.compile(SlotText.bounded(
            SCREEN_SPEC + "|bluetooth [0-9]++(?:[.,][0-9]++)*+|wi-fi|wifi|usb-c|không dây|có dây|"
                    + "chống nước|chống bụi|ip[0-9]{2}|[0-9]++ *hz|[45]g|[0-9]++ *mah|esim"));
    private static final Pattern ATTRIBUTE_LABEL = Pattern.compile(SlotText.bounded("thuộc tính|attribute")
            + " *[:=] *([^,;.!?]{1,120})");

    private CatalogCriteria() { }

    static Result extract(String text, Set<String> products, Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        var categories = new LinkedHashSet<Category>();
        var accessories = new LinkedHashSet<String>();
        var connections = new LinkedHashSet<String>();
        var ram = new LinkedHashSet<Integer>();
        var storage = new LinkedHashSet<Integer>();
        boolean[] recognizedAttributes = new boolean[text.length()];

        CATEGORY.matcher(text).results().forEach(match -> {
            if (!screenSpecification(text, match)
                    && accepted(text, match, Criterion.CATEGORY, issues, unresolved)) {
                categories.add(CATEGORIES.get(match.group()));
            }
        });
        UNSUPPORTED_CATEGORY.matcher(text).results().forEach(match -> report(match.group(), Criterion.CATEGORY,
                Issue.UNKNOWN_CATEGORY, issues, unresolved));
        CATEGORY_LABEL.matcher(text).results().forEach(match -> {
            String value = categoryLabelValue(match.group(1));
            if (!value.isEmpty() && !CATEGORIES.containsKey(value) && !ACCESSORIES.containsKey(value)
                    && !KNOWN_UNSUPPORTED_CATEGORIES.contains(value) && !FashionCriteria.isCategoryPhrase(value)) {
                report(value, Criterion.CATEGORY, Issue.UNKNOWN_CATEGORY, issues, unresolved);
            }
        });
        ACCESSORY.matcher(text).results().forEach(match -> {
            mark(recognizedAttributes, match);
            if (accepted(text, match, Criterion.CATEGORY, issues, unresolved)) {
                categories.add(Category.ACCESSORY);
                accessories.add(ACCESSORIES.get(match.group()));
            }
        });
        CONNECTION.matcher(text).results().forEach(match -> {
            mark(recognizedAttributes, match);
            if (accepted(text, match, Criterion.ATTRIBUTE, issues, unresolved)) {
                connections.add(CONNECTIONS.get(match.group()));
            }
        });
        MEMORY.matcher(text).results().forEach(match -> {
            mark(recognizedAttributes, match);
            var comparison = MEMORY_COMPARISON_SUFFIX.matcher(text).region(match.end(), text.length());
            if (comparison.lookingAt()) {
                report(text.substring(match.start(), comparison.end()), Criterion.ATTRIBUTE,
                        Issue.ATTRIBUTE_NOT_SUPPORTED, issues, unresolved);
            } else if (accepted(text, match, Criterion.ATTRIBUTE, issues, unresolved)) {
                extractMemory(match, ram, storage, issues, unresolved);
            }
        });
        unqualifiedMemory(text, products, recognizedAttributes, issues, unresolved);
        MEMORY_LABEL.matcher(text).results().filter(match -> !recognizedAttributes[match.start()])
                .filter(match -> !MEMORY_FACT_QUESTION.matcher(text).region(match.end(), text.length()).lookingAt())
                .forEach(match -> report(match.group(), Criterion.ATTRIBUTE, Issue.ATTRIBUTE_NOT_SUPPORTED, issues, unresolved));
        UNSUPPORTED_ATTRIBUTE.matcher(text).results()
                .filter(match -> !recognizedAttributes[match.start()] || match.group().startsWith("bluetooth "))
                .forEach(match -> report(match.group(), Criterion.ATTRIBUTE, Issue.ATTRIBUTE_NOT_SUPPORTED, issues, unresolved));
        ATTRIBUTE_LABEL.matcher(text).results().filter(match -> !recognizedAttributes[match.start(1)])
                .forEach(match -> report(match.group(1).strip(), Criterion.ATTRIBUTE, Issue.ATTRIBUTE_NOT_SUPPORTED, issues, unresolved));

        if (categories.size() > 1) {
            issues.add(Issue.MULTIPLE_CATEGORIES);
        }
        if (accessories.size() > 1 || connections.size() > 1 || ram.size() > 1 || storage.size() > 1) {
            issues.add(Issue.MULTIPLE_ATTRIBUTE_VALUES);
        }
        return new Result(skus(text, issues, unresolved), List.copyOf(categories),
                new Attributes(List.copyOf(accessories), List.copyOf(connections), List.copyOf(ram), List.copyOf(storage)));
    }

    static boolean genericProductTerm(String term) {
        if (CATEGORIES.containsKey(term) || ACCESSORIES.containsKey(term) || DEICTIC.contains(term)
                || KNOWN_UNSUPPORTED_CATEGORIES.contains(term) || CONNECTIONS.containsKey(term)
                || UNQUALIFIED_MEMORY.matcher(term).matches() || FashionCriteria.isCategoryPhrase(term)) {
            return true;
        }
        for (Pattern category : List.of(CATEGORY, ACCESSORY, UNSUPPORTED_CATEGORY)) {
            var match = category.matcher(term);
            if (match.lookingAt() && CONNECTIONS.containsKey(term.substring(match.end()).strip())) {
                return true;
            }
        }
        return false;
    }

    private static void unqualifiedMemory(String text, Set<String> products, boolean[] recognized,
                                          Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        var matches = UNQUALIFIED_MEMORY.matcher(text).results().filter(match -> !recognized[match.start()]).toList();
        if (matches.isEmpty()) {
            return;
        }
        var coverage = productCoverage(text, products);
        matches.stream().filter(match -> !coverage[match.start()])
                .forEach(match -> report(match.group(), Criterion.ATTRIBUTE, Issue.MEMORY_KIND_UNCLEAR, issues, unresolved));
    }

    static boolean[] productCoverage(String text, Set<String> products) {
        boolean[] coverage = new boolean[text.length()];
        for (String product : products) {
            for (int start = SlotText.nextMention(text, product, 0); start >= 0;
                    start = SlotText.nextMention(text, product, start + 1)) {
                Arrays.fill(coverage, start, start + product.length(), true);
            }
        }
        return coverage;
    }

    private static List<String> skus(String text, Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        var skus = new LinkedHashSet<String>();
        SKU_CANDIDATE.matcher(text).results().forEach(match -> {
            if (!accepted(text, match, Criterion.SKU, issues, unresolved)) {
                return;
            }
            if (validSku(match.group())) {
                skus.add(match.group().toUpperCase(Locale.ROOT));
            } else {
                report(match.group(), Criterion.SKU, Issue.INVALID_SKU, issues, unresolved);
            }
        });
        SKU_LABEL.matcher(text).results().forEach(match -> {
            String candidate = match.group(1);
            if (candidate == null || !validSku(candidate)
                    || SlotText.nextMention(text, candidate, match.start(1)) != match.start(1)) {
                report(match.group().strip(), Criterion.SKU, Issue.INVALID_SKU, issues, unresolved);
            }
        });
        return List.copyOf(skus);
    }

    private static boolean validSku(String normalized) {
        return SKU.matcher(normalized).matches() || FashionCriteria.isSku(normalized.toUpperCase(Locale.ROOT));
    }

    private static void extractMemory(MatchResult match, Set<Integer> ram, Set<Integer> storage,
                                      Set<Issue> issues, Set<RequestedCriterion> unresolved) {
        boolean reversed = match.group("key") == null;
        String key = reversed ? match.group("reverseKey") : match.group("key");
        String amount = reversed ? match.group("reverseAmount") : match.group("amount");
        String unit = reversed ? match.group("reverseUnit") : match.group("unit");
        if (!unit.equals("gb")) {
            report(match.group(), Criterion.ATTRIBUTE, Issue.ATTRIBUTE_NOT_SUPPORTED, issues, unresolved);
        } else if (!INTEGER.matcher(amount).matches()) {
            report(match.group(), Criterion.ATTRIBUTE, Issue.INVALID_ATTRIBUTE_VALUE, issues, unresolved);
        } else {
            long value = Long.parseLong(amount);
            if (value == 0 || value > Integer.MAX_VALUE) {
                report(match.group(), Criterion.ATTRIBUTE, Issue.INVALID_ATTRIBUTE_VALUE, issues, unresolved);
            } else {
                ("ram".equals(key) ? ram : storage).add((int) value);
            }
        }
    }

    private static String categoryLabelValue(String value) {
        var stop = CATEGORY_VALUE_STOP.matcher(value);
        return (stop.find() ? value.substring(0, stop.start()) : value).strip();
    }

    private static boolean screenSpecification(String text, MatchResult match) {
        return match.group().equals("màn hình")
                && SCREEN_SPEC_START.matcher(text).region(match.start(), text.length()).lookingAt();
    }

    private static boolean accepted(String text, MatchResult match, Criterion criterion, Set<Issue> issues,
                                    Set<RequestedCriterion> unresolved) {
        if (SlotText.qualified(text, match.start(), match.end())) {
            report(match.group(), criterion, Issue.QUALIFIED_CATALOG_CRITERIA, issues, unresolved);
            return false;
        }
        return true;
    }

    private static void mark(boolean[] recognized, MatchResult match) {
        Arrays.fill(recognized, match.start(), match.end(), true);
    }

    private static Pattern dictionary(Set<String> terms) {
        return Pattern.compile(SlotText.bounded(terms.stream().sorted(Comparator.comparingInt(String::length).reversed())
                .map(Pattern::quote).collect(Collectors.joining("|"))));
    }

    private static void report(String phrase, Criterion criterion, Issue issue, Set<Issue> issues,
                               Set<RequestedCriterion> unresolved) {
        issues.add(issue);
        unresolved.add(new RequestedCriterion(criterion, phrase));
    }

    record Result(List<String> skus, List<Category> categories, Attributes attributes) { }
}
