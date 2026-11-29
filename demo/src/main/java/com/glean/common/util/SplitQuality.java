package com.glean.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 拆题信号的确定性工具（A83/A85）：置信度归一到 numeric(3,2)、选项字母连续性自检。
 * 纯函数，不依赖 Spring，也不改动任何数据。
 */
public final class SplitQuality {

    /** 题面里的选项字母标记：(A) / （A） / "A." / "A、" / "A．"。两个分组任取其一。 */
    private static final Pattern OPTION_LETTER =
            Pattern.compile("[（(]\\s*([A-D])\\s*[)）]|(?:^|[\\n\\s])([A-D])\\s*[.、．]");

    private SplitQuality() {
    }

    /** 置信度落到 numeric(3,2)：clamp 0~1 并保留两位；null/NaN/Infinity 保持 null（= 模型未提供）。 */
    public static BigDecimal scaleConfidence(Double confidence) {
        if (confidence == null || confidence.isNaN() || confidence.isInfinite()) {
            return null;
        }
        double clamped = Math.max(0.0d, Math.min(1.0d, confidence));
        return BigDecimal.valueOf(clamped).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * A132（todos-035）：bbox 是原图上的相对比例，模型偶尔给出越界值（实测 {@code y=1.08,h=0.22}）。
     * 落库前 clamp：x/y 截到 [0,1]，w ≤ 1-x、h ≤ 1-y，保证 {@code x+w ≤ 1} 且 {@code y+h ≤ 1}。
     *
     * @return 长度 4 的数组 {x, y, w, h}
     */
    public static double[] clampBbox(double x, double y, double w, double h) {
        double cx = clamp01(x);
        double cy = clamp01(y);
        double cw = Math.min(clamp01(w), 1.0d - cx);
        double ch = Math.min(clamp01(h), 1.0d - cy);
        return new double[] {cx, cy, cw, ch};
    }

    /** 是否与入参不同（用于「越界才打 WARN」的判定）。 */
    public static boolean bboxChanged(double x, double y, double w, double h, double[] clamped) {
        return x != clamped[0] || y != clamped[1] || w != clamped[2] || h != clamped[3];
    }

    private static double clamp01(double value) {
        return Math.max(0.0d, Math.min(1.0d, value));
    }

    /**
     * 选项字母是否「从 A 起连续」（A,B,C…）。
     * 只有 1 个字母或压根没有字母时不算缺陷（填空/解答题本来就没有选项）。
     */
    public static boolean hasOptionGap(String stemMd) {
        if (stemMd == null || stemMd.isBlank()) {
            return false;
        }
        Matcher matcher = OPTION_LETTER.matcher(stemMd);
        Set<Character> letters = new TreeSet<>();
        while (matcher.find()) {
            String letter = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (letter != null && !letter.isEmpty()) {
                letters.add(letter.charAt(0));
            }
        }
        if (letters.size() < 2) {
            return false;
        }
        char expected = 'A';
        for (Character letter : letters) {
            if (!Character.valueOf(expected).equals(letter)) {
                return true;
            }
            expected++;
        }
        return false;
    }
}
