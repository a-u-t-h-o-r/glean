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
