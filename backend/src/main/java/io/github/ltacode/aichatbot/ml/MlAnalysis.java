package io.github.ltacode.aichatbot.ml;

import java.math.BigDecimal;
import java.util.List;

public record MlAnalysis(Intent intent, BigDecimal confidence, String modelVersion, List<Entity> entities) {
    public MlAnalysis {
        entities = List.copyOf(entities);
    }

    public enum Intent {
        COMPLAINT, FALLBACK, GREETING, ORDER_STATUS, PAYMENT_INFO, PRODUCT_COMPARISON, PRODUCT_INFO,
        PRODUCT_RECOMMENDATION, PROMOTION, RETURN_REFUND, SHIPPING_INFO
    }

    public enum EntityType { PRODUCT, COLOR }

    public record Entity(EntityType type, String text) {
        @Override public String toString() { return "MlAnalysis.Entity[redacted]"; }
    }

    @Override public String toString() { return "MlAnalysis[entities=" + entities.size() + "]"; }
}
