package io.github.ltacode.aichatbot.slot;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class VndPrice {
    // products.price is NUMERIC(12,2) with a nonnegative CHECK in V1.
    public static final BigDecimal MAX = new BigDecimal("9999999999.99");

    private VndPrice() { }

    static BigDecimal exact(BigDecimal quantity, int unitExponent) {
        return exactVnd(quantity.scaleByPowerOfTen(unitExponent));
    }

    public static BigDecimal exactVnd(BigDecimal value) {
        if (value.signum() < 0 || value.compareTo(MAX) > 0) {
            throw new ArithmeticException("VND amount outside catalog precision");
        }
        BigDecimal exact = value.stripTrailingZeros();
        if (exact.scale() > 2) {
            throw new ArithmeticException("VND amount outside catalog scale");
        }
        return exact.setScale(2, RoundingMode.UNNECESSARY);
    }
}
