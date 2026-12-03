package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.slot.FashionCriteria;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Resolves demo business criteria without altering the supplied model inference. */
final class FashionSemanticResolver {
    private static final List<String> ALL_CATEGORIES = List.of("ao_thun", "ao_so_mi", "ao_polo", "ao_khoac",
            "quan_jeans", "quan_kaki", "quan_short", "vay", "do_the_thao", "hoodie");
    private static final Set<String> CONTAINER_WORDS = Set.of("bộ", "cái", "mẫu", "sản phẩm", "các sản phẩm", "sản", "phẩm", "áo", "quần", "hàng", "thời trang", "cửa hàng");
    private static final Pattern SKU = phrase("fp-[0-9]{3}");
    private static final Pattern GENDER = phrase("nam|nữ|unisex");
    private static final Pattern PRODUCT_TASK = phrase("tìm|mua|xem|tư vấn|gợi ý|chọn|thông tin|giá|màu|size|cỡ|còn hàng|so sánh|chất liệu|mô tả|tồn kho|bao nhiêu|tên|danh mục");
    private static final Set<String> FACT_LABELS = Set.of("mô tả", "chất liệu", "tên", "tên sản phẩm", "mã sản phẩm", "danh mục", "đặc điểm");
    private static final Pattern OTHER_BUSINESS = phrase("khuyến mãi|giảm giá|thanh toán|chuyển khoản|đơn hàng|mã đơn|giao hàng|đổi trả|hoàn tiền|khiếu nại");
    private static final Pattern KNOWLEDGE_QUESTION = phrase("là gì|vì sao|tại sao|hình thành|giải toán|viết code|lập trình|viết thơ|ai là");
    private static final Pattern CATALOG = phrase("sản phẩm|mặt hàng|danh mục|thời trang");
    private static final Pattern PURCHASE = phrase("mua|tìm|tư vấn|gợi ý|chọn");
    private static final Pattern BUDGET_OWNER = Pattern.compile(CustomerText.bounded("(?:tôi|mình|em|anh|chị) (?:chỉ )?có")
            + " +[0-9][0-9.,]* *(?:triệu|nghìn|ngàn|k|đồng|vnd) *[,;]? *"
            + "(?:(?:để )?(?:mua|tìm|tư vấn|gợi ý|chọn)(?![\\p{L}\\p{M}\\p{N}_])|[.!?]?$)");

    record Resolution(boolean active, boolean outsideDomain, Intent intent, SlotExtractionResult slots) { }

    /** Explicit SKU facts can be answered from the public catalog without relying on an inferred intent.
     * This only admits lookup; exact identity, all criteria and each requested fact are still verified downstream.
     */
    static boolean literalCatalogFacts(String customerText) {
        String text = SafetyOverrideRules.unquotedText(customerText);
        if (!SKU.matcher(text).find() || OTHER_BUSINESS.matcher(text).find()
                || phrase("không muốn|không cần|không hỏi|đừng|bỏ qua|giả sử|nếu").matcher(text).find()) return false;
        var request = ProductFactRequest.from(text, true, false);
        return !request.unclear() && !request.facts().contains(DecisionResult.ProductFact.UNSUPPORTED_SPECIFICATION)
                && (!request.facts().isEmpty() || phrase("thông tin").matcher(text).find());
    }

    static boolean literalCatalogFacts(String customerText, Resolution resolution) {
        var slots = resolution.slots();
        return literalCatalogFacts(customerText) && resolution.intent() == Intent.PRODUCT_INFO && slots != null
                && slots.skus().size() == 1 && slots.productTerms().isEmpty()
                && slots.issues().isEmpty() && slots.unresolved().isEmpty() && !slots.fashion().fitRequested();
    }

    static boolean candidate(String customerText, MlAnalysis raw) {
        String text = SafetyOverrideRules.unquotedText(customerText);
        return !OTHER_BUSINESS.matcher(text).find() && (Set.of(Intent.PRODUCT_INFO, Intent.PRODUCT_RECOMMENDATION,
                Intent.PRODUCT_COMPARISON).contains(raw.intent()) || KNOWLEDGE_QUESTION.matcher(text).find()
                || phrase("xem|tìm|mua|chọn").matcher(text).find() && phrase("áo|quần|váy|hoodie|sản phẩm|danh mục|thời trang").matcher(text).find()
                || (SKU.matcher(text).find() || !io.github.ltacode.aichatbot.product.LegacyProductIdentity.tokens(text).isEmpty())
                    && PRODUCT_TASK.matcher(text).find());
    }

    Resolution resolve(String customerText, MlAnalysis raw, List<String> catalogReferences) {
        String text = SafetyOverrideRules.unquotedText(customerText);
        if (!candidate(customerText, raw)) {
            return new Resolution(false, false, raw.intent(), null);
        }
        var names = catalogReferences.stream().map(CustomerText::normalize).distinct()
                .filter(name -> phrase(Pattern.quote(name)).matcher(text).find())
                .sorted(Comparator.comparingInt(String::length).reversed()).toList();
        var independentNames = names.stream().filter(name -> names.stream()
                .noneMatch(longer -> longer.length() > name.length() && longer.contains(name))).toList();
        var skuTokens = SKU.matcher(text).results().map(match -> match.group()).toList();
        var entities = new ArrayList<Entity>();
        for (var entity : raw.entities()) {
            String value = CustomerText.normalize(entity.text());
            if (entity.type() == EntityType.COLOR) {
                entities.add(new Entity(entity.type(), value));
            } else if (!CONTAINER_WORDS.contains(value) && !FACT_LABELS.contains(value)
                    && FACT_LABELS.stream().noneMatch(label -> label.contains(value) && phrase(Pattern.quote(label)).matcher(text).find())
                    && !(value.endsWith(" fp") && !skuTokens.isEmpty() && CONTAINER_WORDS.contains(value.substring(0, value.length() - 3)))
                    && !(value.equals("fp") && !skuTokens.isEmpty())
                    && skuTokens.stream().noneMatch(sku -> sku.contains(value))
                    && independentNames.stream().noneMatch(name -> name.contains(value))
                    && !categoryWithGender(value)) {
                entities.add(new Entity(entity.type(), value));
            }
        }
        independentNames.forEach(name -> entities.add(new Entity(EntityType.PRODUCT, name)));
        // Comparison remains a comparison. A single detail request cannot silently consume two identities.
        Intent extractionIntent = raw.intent() == Intent.PRODUCT_COMPARISON || phrase("so sánh").matcher(text).find()
                ? Intent.PRODUCT_COMPARISON : Intent.PRODUCT_RECOMMENDATION;
        var extracted = new SlotExtractor().extract(text,
                new MlAnalysis(extractionIntent, raw.confidence(), raw.modelVersion(), entities));
        var fashion = extracted.fashion();
        boolean groupShirts = fashion.category() == null && independentNames.isEmpty() && skuTokens.isEmpty()
                && phrase("áo").matcher(text).find();
        boolean groupPants = fashion.category() == null && independentNames.isEmpty() && skuTokens.isEmpty()
                && phrase("quần").matcher(text).find();
        var categoryLabels = extracted.unresolved().stream()
                .filter(criterion -> criterion.criterion() == SlotExtractionResult.Criterion.CATEGORY).toList();
        boolean knownGroupLabel = !categoryLabels.isEmpty() && categoryLabels.stream()
                .allMatch(criterion -> CustomerText.normalize(criterion.text()).matches("(?:áo|quần)(?: (?:nào|gì|không))?"));
        boolean outside = independentNames.isEmpty() && skuTokens.isEmpty()
                && (KNOWLEDGE_QUESTION.matcher(text).find() && fashion.category() == null || !extracted.categories().isEmpty()
                    || extracted.issues().contains(Issue.UNKNOWN_CATEGORY) && !knownGroupLabel);
        if (outside) return new Resolution(true, true, raw.intent(), extracted);

        var groups = new ArrayList<String>();
        if (groupShirts) groups.addAll(List.of("ao_thun", "ao_so_mi", "ao_polo", "ao_khoac", "hoodie"));
        if (groupPants) groups.addAll(List.of("quan_jeans", "quan_kaki", "quan_short"));
        boolean detailWithoutReference = phrase("thông tin").matcher(text).find() && skuTokens.isEmpty()
                && independentNames.isEmpty() && extracted.productTerms().isEmpty() && fashion.category() == null;
        boolean broadSearch = groups.isEmpty() && fashion.category() == null && skuTokens.isEmpty() && independentNames.isEmpty()
                && !detailWithoutReference && (CATALOG.matcher(text).find() || !extracted.prices().isEmpty());
        if (broadSearch) groups.addAll(ALL_CATEGORIES);
        var genders = new LinkedHashSet<String>();
        GENDER.matcher(text).results().filter(match -> independentNames.stream().noneMatch(name ->
                phrase(Pattern.quote(name)).matcher(text).results()
                        .anyMatch(reference -> reference.start() <= match.start() && reference.end() >= match.end())))
                .forEach(match -> genders.add(match.group()));
        var issues = new LinkedHashSet<>(extracted.issues());
        if (detailWithoutReference) issues.add(Issue.PRODUCT_REQUIRED);
        if (genders.size() > 1) issues.add(Issue.AMBIGUOUS_FASHION_CRITERIA);
        GENDER.matcher(text).results().forEach(match -> {
            String prefix = text.substring(0, match.start());
            if (Pattern.compile("(?:không|trừ|ngoại trừ)(?: (?:dành|cho|phải|chọn))? $").matcher(prefix).find()) {
                issues.add(Issue.AMBIGUOUS_FASHION_CRITERIA);
            }
        });
        if (!groups.isEmpty()) issues.remove(Issue.RECOMMENDATION_REFERENCE_REQUIRED);
        var prices = extracted.prices();
        var unresolved = extracted.unresolved();
        if (knownGroupLabel) {
            issues.remove(Issue.UNKNOWN_CATEGORY);
            unresolved = unresolved.stream().filter(criterion -> criterion.criterion() != SlotExtractionResult.Criterion.CATEGORY).toList();
        }
        if (BUDGET_OWNER.matcher(text).find() && PURCHASE.matcher(text).find()
                && prices.size() == 1 && prices.getFirst().comparison() == Comparison.AMOUNT_ONLY) {
            prices = List.of(new Price(Comparison.LTE, prices.getFirst().vnd()));
            issues.remove(Issue.PRICE_WITHOUT_OPERATOR);
            unresolved = unresolved.stream().filter(criterion -> criterion.criterion() != SlotExtractionResult.Criterion.PRICE).toList();
        }
        var criteria = new FashionCriteria(true, fashion.category(), fashion.color(), fashion.size(),
                fashion.heightCm(), fashion.weightKg(), groups, genders.stream().findFirst().orElse(null));
        var slots = new SlotExtractionResult(customerText, extracted.mentions(), extracted.productTerms(), extracted.skus(),
                extracted.categories(), extracted.attributes(), prices, unresolved, List.copyOf(issues), criteria);
        Intent effective = extractionIntent == Intent.PRODUCT_COMPARISON ? extractionIntent
                : !slots.skus().isEmpty() || !slots.productTerms().isEmpty() ? Intent.PRODUCT_INFO : Intent.PRODUCT_RECOMMENDATION;
        // Keep fit advice on the existing INFO path which prepares size-chart evidence.
        if (criteria.fitRequested()) effective = Intent.PRODUCT_INFO;
        return new Resolution(true, false, effective, slots);
    }

    private static boolean categoryWithGender(String text) {
        String category = text.replaceAll(" (?:nam|nữ|unisex)$", "");
        return Set.of("áo thun", "áo phông", "áo sơ mi", "sơ mi", "áo polo", "polo", "áo khoác",
                "quần jeans", "quần jean", "quần bò", "quần kaki", "quần short", "váy", "chân váy", "đồ thể thao", "hoodie").contains(category);
    }

    private static Pattern phrase(String value) {
        return Pattern.compile(CustomerText.bounded(value));
    }
}
