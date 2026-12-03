package io.github.ltacode.aichatbot.message;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.LoggerFactory;

/** Versioned, bounded public snapshot. Never contains internal decision evidence or credentials. */
public record BotResponseMetadata(int version, String replyKind, List<ProductSnapshot> suggestedProducts,
                                  List<QuickReply> quickReplies, ResultInfo resultInfo) {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> KINDS = Set.of("PRODUCT", "FAQ", "CLARIFY", "GENERAL");
    public BotResponseMetadata {
        if (version != 1 || !KINDS.contains(replyKind)) throw new IllegalArgumentException("Unsupported response metadata");
        suggestedProducts = List.copyOf(suggestedProducts);
        quickReplies = List.copyOf(quickReplies);
        if (suggestedProducts.size() > 3 || quickReplies.size() > 3
                || suggestedProducts.stream().map(ProductSnapshot::sku).distinct().count() != suggestedProducts.size()
                || suggestedProducts.stream().map(ProductSnapshot::id).distinct().count() != suggestedProducts.size()
                || !suggestedProducts.isEmpty() && !"PRODUCT".equals(replyKind)
                || resultInfo != null && resultInfo.displayedCount() != suggestedProducts.size())
            throw new IllegalArgumentException("Invalid response bounds");
    }
    public record ProductSnapshot(UUID id, String sku, String name, String category, BigDecimal price,
                                  Integer stockQty, List<String> colors, List<String> sizes, MatchedVariant matchedVariant) {
        public ProductSnapshot {
            if (id == null || sku == null || !sku.matches("FP-[0-9]{3}") || !text(name, 240)
                    || category != null && !text(category,120) || price != null && (price.signum() < 0
                    || price.compareTo(new BigDecimal("9999999999.99")) > 0 || price.stripTrailingZeros().scale() > 2)
                    || stockQty != null && stockQty < 0) throw new IllegalArgumentException("Invalid public product");
            colors = strings(colors); sizes = strings(sizes);
            if (price != null) price = price.stripTrailingZeros();
            if (matchedVariant != null && (!colors.contains(matchedVariant.color()) || !sizes.contains(matchedVariant.size())
                    || stockQty != null && matchedVariant.stockQty() > stockQty)) throw new IllegalArgumentException("Invalid matched pair");
        }
    }
    public record MatchedVariant(String color, String size, int stockQty) {
        public MatchedVariant {
            if (!text(color,80) || !text(size,80) || stockQty < 0) throw new IllegalArgumentException("Invalid matched pair");
        }
    }
    public record QuickReply(String label, String message) {
        public QuickReply {
            if (!text(label,80) || !text(message,1000)) throw new IllegalArgumentException("Invalid action");
        }
    }
    public record ResultInfo(int displayedCount, Integer matchedCount, boolean hasMore) {
        public ResultInfo {
            if (displayedCount < 0 || displayedCount > 3 || matchedCount != null && matchedCount < displayedCount)
                throw new IllegalArgumentException("Invalid result count");
        }
    }
    private static List<String> strings(List<String> values) {
        var result = List.copyOf(values);
        if (result.size() > 32 || result.stream().anyMatch(v -> !text(v,80))
                || result.stream().distinct().count() != result.size()) throw new IllegalArgumentException("Invalid options");
        return result;
    }
    private static boolean text(String value, int max) { return value != null && !value.isBlank() && value.length() <= max; }
    public JsonNode toJson() {
        JsonNode node = JSON.valueToTree(this);
        if (node.toString().getBytes(StandardCharsets.UTF_8).length > 32768) throw new IllegalArgumentException("Metadata too large");
        return node;
    }
    /** Invalid/unknown historical metadata must never make the conversation unreadable. */
    public static BotResponseMetadata read(JsonNode node) {
        if (node == null || node.isNull()) return null;
        try {
            if (node.toString().getBytes(StandardCharsets.UTF_8).length > 32768) throw new IllegalArgumentException("Metadata too large");
            return JSON.treeToValue(node, BotResponseMetadata.class);
        } catch (Exception invalid) {
            LoggerFactory.getLogger(BotResponseMetadata.class).warn("Ignoring invalid or unsupported BOT response metadata");
            return null;
        }
    }
}
