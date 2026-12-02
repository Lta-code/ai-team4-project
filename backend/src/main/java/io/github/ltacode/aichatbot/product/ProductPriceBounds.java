package io.github.ltacode.aichatbot.product;

import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.VndPrice;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.GT;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LT;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.GTE;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LTE;

record ProductPriceBounds(Price lower, Price upper) {
    private static final BigDecimal CENT = new BigDecimal("0.01");

    static ProductPriceBounds from(List<Price> prices) {
        Price lower = null;
        Price upper = null;
        for (Price price : prices) {
            if (price.comparison() == null || price.vnd() == null) {
                throw new IllegalArgumentException("Invalid catalog price criterion");
            }
            Price exact = new Price(price.comparison(), VndPrice.exactVnd(price.vnd()));
            switch (exact.comparison()) {
                case GT, GTE -> {
                    if (lower == null || exact.vnd().compareTo(lower.vnd()) > 0
                            || exact.vnd().equals(lower.vnd()) && exact.comparison() == GT) {
                        lower = exact;
                    }
                }
                case LT, LTE -> {
                    if (upper == null || exact.vnd().compareTo(upper.vnd()) < 0
                            || exact.vnd().equals(upper.vnd()) && exact.comparison() == LT) {
                        upper = exact;
                    }
                }
                case AMOUNT_ONLY -> { }
            }
        }
        BigDecimal min = lower == null ? BigDecimal.ZERO
                : lower.comparison() == GT ? lower.vnd().add(CENT) : lower.vnd();
        BigDecimal max = upper == null ? VndPrice.MAX
                : upper.comparison() == LT ? upper.vnd().subtract(CENT) : upper.vnd();
        if (min.compareTo(max) > 0) {
            throw new IllegalArgumentException("Empty catalog price interval");
        }
        return new ProductPriceBounds(lower, upper);
    }

    ProductPriceBounds wholeVnd() {
        var prices = new java.util.ArrayList<Price>();
        if (lower != null) {
            BigDecimal value = lower.comparison() == GT
                    ? lower.vnd().setScale(0, RoundingMode.FLOOR).add(BigDecimal.ONE)
                    : lower.vnd().setScale(0, RoundingMode.CEILING);
            prices.add(new Price(GTE, value));
        }
        if (upper != null) {
            BigDecimal value = upper.comparison() == LT
                    ? upper.vnd().setScale(0, RoundingMode.CEILING).subtract(BigDecimal.ONE)
                    : upper.vnd().setScale(0, RoundingMode.FLOOR);
            prices.add(new Price(LTE, value));
        }
        return from(prices);
    }
}
