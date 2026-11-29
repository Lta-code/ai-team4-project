package io.github.ltacode.aichatbot.decision;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DecisionThresholdTest {
    @ParameterizedTest
    @CsvSource({"0.80,0,false", "0.80,0.79999999999,false", "0.80,0.80000,true",
            "0.80,0.80000000001,true", "0.80,1,true", "0.80,-0.1,false", "0.80,1.00001,false",
            "0.00001,0,false", "1,0.999999,false", "1,1.00000,true"})
    void comparesExactScoresWithoutRounding(String threshold, String confidence, boolean accepted) {
        assertThat(new DecisionThreshold(new BigDecimal(threshold)).accepts(new BigDecimal(confidence)))
                .isEqualTo(accepted);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"-0.01", "0", "1.01"})
    void rejectsMissingAndOutOfRangeThresholds(String threshold) {
        var value = threshold == null ? null : new BigDecimal(threshold);
        assertThatThrownBy(() -> new DecisionThreshold(value)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("AI confidence threshold must be in (0,1]");
    }
}
