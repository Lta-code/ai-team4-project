package io.github.ltacode.aichatbot.slot;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class VndPrice {
    // products.price is NUMERIC(12,2) with a nonnegative CHECK in V1.
    static final BigDecimal MAX = new BigDecimal("9999999999.99");

    private VndPrice() { }

    static BigDecimal exact(BigDecimal quantity, int unitExponent) {
        BigDecimal value = quantity.scaleByPowerOfTen(unitExponent);
        if (value.signum() < 0 || value.compareTo(MAX) > 0) {
            throw new ArithmeticException("VND amount outside catalog precision");
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
