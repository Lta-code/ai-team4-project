package io.github.ltacode.aichatbot.prediction;

/** Labels persisted by both model generations. The PhoBERT wire contract accepts its own set. */
public enum StoredPredictionIntent {
    PRODUCT_SEARCH,
    PRODUCT_INFO,
    SHIPPING_POLICY,
    RETURN_POLICY,
    HUMAN_SUPPORT,
    OTHER,
    COMPLAINT,
    FALLBACK,
    GREETING,
    ORDER_STATUS,
    PAYMENT_INFO,
    PRODUCT_COMPARISON,
    PRODUCT_RECOMMENDATION,
    PROMOTION,
    RETURN_REFUND,
    SHIPPING_INFO
}
