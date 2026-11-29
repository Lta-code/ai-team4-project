package io.github.ltacode.aichatbot.decision;

import io.github.ltacode.aichatbot.decision.DecisionResult.ProductFact;
import io.github.ltacode.aichatbot.text.CustomerText;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

record ProductFactRequest(List<ProductFact> facts, boolean unclear) {
    private static final Pattern PRICE = rule("giá|bao nhiêu tiền");
    private static final Pattern STOCK = rule("còn hàng|hết hàng|tồn kho|có sẵn|số lượng còn|còn bao nhiêu");
    private static final Pattern ACCESSORY_TYPE = rule("loại phụ kiện");
    private static final Pattern CONNECTION = rule("kết nối|chuẩn kết nối|bluetooth");
    private static final Pattern RAM = rule("ram");
    private static final Pattern STORAGE = rule("bộ nhớ trong|dung lượng lưu trữ|lưu trữ|ổ ssd|ssd");
    private static final Pattern OTHER_FACT = rule("cpu|gpu|pin|bảo hành|trả góp|khuyến mãi|công suất|tần số quét"
            + "|độ phân giải|có màu gì|màu gì|có những màu nào|màn hình bao nhiêu inch|tương thích|nâng cấp"
            + "|lắp thêm|hỗ trợ thêm");
    private static final Pattern UNCLEAR = rule("giá rẻ|rẻ nhất|tốt nhất");

    static ProductFactRequest from(String normalizedText) {
        var facts = new ArrayList<ProductFact>();
        add(facts, PRICE, ProductFact.PRICE, normalizedText);
        add(facts, STOCK, ProductFact.STOCK, normalizedText);
        add(facts, ACCESSORY_TYPE, ProductFact.ACCESSORY_TYPE, normalizedText);
        add(facts, CONNECTION, ProductFact.CONNECTION, normalizedText);
        add(facts, RAM, ProductFact.RAM_GB, normalizedText);
        add(facts, STORAGE, ProductFact.STORAGE_GB, normalizedText);
        add(facts, OTHER_FACT, ProductFact.UNSUPPORTED_SPECIFICATION, normalizedText);
        return new ProductFactRequest(facts, UNCLEAR.matcher(normalizedText).find());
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
