-- Keep historical prediction labels and accept PhoBERT labels in this column.
ALTER TABLE public.intent_predictions
    DROP CONSTRAINT ck_intent_predictions_intent,
    ADD CONSTRAINT ck_intent_predictions_intent CHECK (
        intent_code IN (
            'PRODUCT_SEARCH', 'PRODUCT_INFO', 'SHIPPING_POLICY', 'RETURN_POLICY',
            'HUMAN_SUPPORT', 'OTHER',
            'COMPLAINT', 'FALLBACK', 'GREETING', 'ORDER_STATUS', 'PAYMENT_INFO',
            'PRODUCT_COMPARISON', 'PRODUCT_RECOMMENDATION', 'PROMOTION',
            'RETURN_REFUND', 'SHIPPING_INFO'
        )
    );
