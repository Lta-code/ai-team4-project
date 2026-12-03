package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

record ProductFactRequest(List<ProductFact> facts, boolean unclear, boolean fashion) {
    ProductFactRequest(List<ProductFact> facts, boolean unclear) {
        this(facts, unclear, false);
    }

    private static final Pattern PRICE = rule("giá|bao nhiêu tiền");
    private static final Pattern STOCK = rule("còn hàng|hết hàng|tồn kho|có sẵn|số lượng còn|còn bao nhiêu|có bao nhiêu");
    private static final Pattern VARIANT_STOCK = rule("còn không|có hàng không|còn size|còn cỡ|còn màu");
    private static final Pattern ACCESSORY_TYPE = rule("loại phụ kiện");
    private static final Pattern CONNECTION = rule("kết nối|chuẩn kết nối|bluetooth");
    private static final Pattern RAM = rule("ram");
    private static final Pattern STORAGE = rule("bộ nhớ trong|dung lượng lưu trữ|lưu trữ|ổ ssd|ssd");
    private static final Pattern COLORS = rule("có màu gì|màu gì|có những màu nào");
    private static final Pattern SIZES = rule("size nào|size gì|cỡ nào|cỡ gì");
    private static final Pattern OTHER_FACT = rule("cpu|gpu|pin|bảo hành|trả góp|khuyến mãi|công suất|tần số quét"
            + "|độ phân giải|màn hình bao nhiêu inch|tương thích|nâng cấp"
            + "|lắp thêm|hỗ trợ thêm");
    private static final Pattern UNCLEAR = rule("giá rẻ|rẻ nhất|tốt nhất");

    static ProductFactRequest from(String normalizedText, boolean fashion, boolean filteredFashion) {
        var facts = new ArrayList<ProductFact>();
        if (fashion) {
            add(facts, rule("tên sản phẩm|tên"), ProductFact.NAME, normalizedText);
            add(facts, rule("mã sản phẩm|sku"), ProductFact.SKU, normalizedText);
            add(facts, rule("danh mục|thuộc loại"), ProductFact.CATEGORY, normalizedText);
            add(facts, rule("chất liệu|làm bằng|vải gì"), ProductFact.MATERIAL, normalizedText);
            add(facts, rule("mô tả|đặc điểm"), ProductFact.DESCRIPTION, normalizedText);
        }
        add(facts, PRICE, ProductFact.PRICE, normalizedText);
        if (filteredFashion) {
            if (STOCK.matcher(normalizedText).find() || VARIANT_STOCK.matcher(normalizedText).find()) {
                facts.add(ProductFact.FASHION_VARIANT_STOCK);
            }
        } else {
            add(facts, STOCK, ProductFact.STOCK, normalizedText);
        }
        add(facts, ACCESSORY_TYPE, ProductFact.ACCESSORY_TYPE, normalizedText);
        add(facts, CONNECTION, ProductFact.CONNECTION, normalizedText);
        add(facts, RAM, ProductFact.RAM_GB, normalizedText);
        add(facts, STORAGE, ProductFact.STORAGE_GB, normalizedText);
        add(facts, OTHER_FACT, ProductFact.UNSUPPORTED_SPECIFICATION, normalizedText);
        if (COLORS.matcher(normalizedText).find()) {
            var colorFact = fashion ? ProductFact.FASHION_COLORS : ProductFact.UNSUPPORTED_SPECIFICATION;
            if (!facts.contains(colorFact)) {
                facts.add(colorFact);
            }
        }
        if (fashion) {
            add(facts, SIZES, ProductFact.FASHION_SIZES, normalizedText);
        }
        if (filteredFashion && !facts.contains(ProductFact.FASHION_VARIANT_STOCK)) {
            facts.add(ProductFact.FASHION_SELECTION);
        }
        return new ProductFactRequest(facts, UNCLEAR.matcher(normalizedText).find(), fashion);
    }

    ProductFactRequest {
        facts = List.copyOf(facts);
    }

    private static void add(List<ProductFact> facts, Pattern pattern, ProductFact fact, String text) {
        if (pattern.matcher(text).find()) {
            facts.add(fact);
        }
    }

    private static Pattern rule(String phrases) {
        return Pattern.compile(CustomerText.bounded(phrases));
    }
}
