package io.github.ltacode.aichatbot.decision;

import java.math.BigDecimal;

record DecisionThreshold(BigDecimal value) {
    DecisionThreshold {
        if (!validScore(value) || value.signum() == 0) {
            throw new IllegalArgumentException("AI confidence threshold must be in (0,1]");
        }
    }

    boolean accepts(BigDecimal confidence) {
        return validScore(confidence) && confidence.compareTo(value) >= 0;
    }

    static boolean validScore(BigDecimal value) {
        return value != null && value.signum() >= 0 && value.compareTo(BigDecimal.ONE) <= 0;
    }
}
