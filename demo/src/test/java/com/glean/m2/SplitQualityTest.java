package com.glean.m2;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.glean.common.util.SplitQuality;

/** A83/A85：拆题信号的确定性工具（置信度归一 + 选项字母连续性）。 */
class SplitQualityTest {

    @Test
    void confidenceIsClampedAndScaledToTwoDecimals() {
        assertThat(SplitQuality.scaleConfidence(0.947d)).isEqualTo(new BigDecimal("0.95"));
        assertThat(SplitQuality.scaleConfidence(1.4d)).isEqualTo(new BigDecimal("1.00"));
        assertThat(SplitQuality.scaleConfidence(-0.2d)).isEqualTo(new BigDecimal("0.00"));
        assertThat(SplitQuality.scaleConfidence(null)).isNull();
        assertThat(SplitQuality.scaleConfidence(Double.NaN)).isNull();
    }

    @Test
    void contiguousOptionLettersHaveNoGap() {
        String stem = "下列说法正确的是\n(A) 甲\n(B) 乙\n(C) 丙\n(D) 丁";
        assertThat(SplitQuality.hasOptionGap(stem)).isFalse();
    }

    @Test
    void missingMiddleLetterCountsAsGap() {
        String stem = "下列说法正确的是\n(A) 甲\n(C) 丙\n(D) 丁";
        assertThat(SplitQuality.hasOptionGap(stem)).isTrue();
    }

    @Test
    void dotStyleOptionsAreRecognized() {
        assertThat(SplitQuality.hasOptionGap("A. 甲\nB. 乙\nC. 丙")).isFalse();
        assertThat(SplitQuality.hasOptionGap("A. 甲\nC. 丙")).isTrue();
    }

    @Test
    void noOptionsIsNotAGap() {
        assertThat(SplitQuality.hasOptionGap("求 $\\lim_{x\\to0}\\frac{\\sin x}{x}$")).isFalse();
        assertThat(SplitQuality.hasOptionGap("")).isFalse();
        assertThat(SplitQuality.hasOptionGap(null)).isFalse();
    }
}
