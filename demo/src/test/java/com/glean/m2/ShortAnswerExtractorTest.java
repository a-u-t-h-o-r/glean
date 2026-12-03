package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.glean.common.util.ShortAnswerExtractor;

/**
 * A119（api-spec v1.29 §3.4）：`question.short_answer` 的抽取规则。
 *
 * <p>契约只说「由服务端从 final_answer 抽取首句，抽不出即 null，不猜、不再调模型」，
 * 所以这里只测纯字符串行为：有答案段/无答案段、去 Markdown 装饰、选择题去前缀、超长丢弃。</p>
 */
class ShortAnswerExtractorTest {

    @Test
    void takesFirstSentenceOfAnswerSection() {
        String md = "## 分步解析\n\n先求导。\n\n## 最终答案\n\n$S=2$。因此三角形面积为 2。\n\n## 来源\n\n无";
        assertEquals("$S=2$", ShortAnswerExtractor.extract(md));
    }

    @Test
    void stripsChoicePrefixButKeepsOptionText() {
        // A76 的「选 X：原文」格式：short_answer 只要原文部分，不含「选 X：」。
        assertEquals("$2$", ShortAnswerExtractor.extract("## 最终答案\n\n选 **B**：$2$。"));
        assertEquals("$2$", ShortAnswerExtractor.extract("## 最终答案\n\n选 B：$2$"));
    }

    @Test
    void keepsOriginalSentenceWhenChoiceBodyIsEmpty() {
        // 「选 B：」后面没有原文时不能把答案吞成空串 → 保留原句（宁可带冒号也不要空）。
        assertEquals("选 B：", ShortAnswerExtractor.extract("## 最终答案\n\n选 B："));
    }

    @Test
    void returnsNullWithoutAnswerSection() {
        assertNull(ShortAnswerExtractor.extract("## 分步解析\n\n只有过程没有结论。"));
        assertNull(ShortAnswerExtractor.extract(""));
        assertNull(ShortAnswerExtractor.extract(null));
    }

    @Test
    void returnsNullWhenTooLong() {
        String longAnswer = "长".repeat(ShortAnswerExtractor.MAX_LENGTH + 1);
        assertNull(ShortAnswerExtractor.extract("## 最终答案\n\n" + longAnswer));
    }

    @Test
    void keepsAnswerAtBoundary() {
        String exact = "答".repeat(ShortAnswerExtractor.MAX_LENGTH);
        String extracted = ShortAnswerExtractor.extract("## 最终答案\n\n" + exact);
        assertEquals(ShortAnswerExtractor.MAX_LENGTH, extracted.length());
        assertTrue(extracted.startsWith("答"));
    }

    // ---------- todos-038 P3（v1.40 §3）：按题型取 ----------

    private static final String CHOICE_STEM = """
            下列函数在 $x=2$ 处的切线斜率是（ ）
            A. $1$
            B. $2$
            C. $4$
            D. $8$
            """;

    @Test
    void detectsKindFromStem() {
        assertEquals(ShortAnswerExtractor.Kind.CHOICE, ShortAnswerExtractor.kindOf(CHOICE_STEM));
        assertEquals(ShortAnswerExtractor.Kind.FILL, ShortAnswerExtractor.kindOf("已知 $f(x)=x^2$，则 $f(3)=$ ____。"));
        assertEquals(ShortAnswerExtractor.Kind.CALC, ShortAnswerExtractor.kindOf("求极限 $\\lim_{x\\to0}\\frac{\\sin 3x}{x}$"));
        assertEquals(ShortAnswerExtractor.Kind.OTHER, ShortAnswerExtractor.kindOf("你好，介绍一下你自己。"));
        assertEquals(ShortAnswerExtractor.Kind.OTHER, ShortAnswerExtractor.kindOf(null));
    }

    @Test
    void choiceAnswerIsLetter() {
        assertEquals("C", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n选 C：$4$。"));
        assertEquals("B", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n答案：B"));
    }

    @Test
    void choiceAnswerKeepsMultipleLetters() {
        String stem = "下列正确的是（ ）\nA. 甲\nB. 乙\nC. 丙\nD. 丁";
        assertEquals("A、C", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n答案：A、C"));
        assertEquals("A、C", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n选 A,C"));
    }

    @Test
    void choiceAnswerReturnsNullWhenNoLetterAndNoOptionText() {
        // 答案段既没有「选 X」也没有任何选项原文 → 不猜，返回 null。
        assertNull(ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n显然成立。"));
        // 只有一个选项行 + 问法：仍判 CHOICE，答案对不上任何选项 → null。
        assertNull(ShortAnswerExtractor.extract("下列正确的是（ ）\nA. 甲", "## 最终答案\n\n显然成立。"));
    }

    @Test
    void choiceAnswerFallsBackToOptionText() {
        // 只写了选项原文、没写字母：用题面选项表反查字母（只认整段相等，不认包含）。
        assertEquals("C", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n$4$"));
        assertEquals("C", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n4"));
        // 多解歧义（$2$ 与 $4$ 都不整段相等）不猜：真的等于某一条才反查。
        assertEquals("B", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n$2$"));
    }

    @Test
    void fillAnswerKeepsFilledValue() {
        String stem = "已知 $f(x)=x^2$，则 $f(3)=$ ____。";
        assertEquals("$3$", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n应填 $3$"));
        // 有等号时取右侧（落单的收尾 `$` 丢弃）。
        assertEquals("3", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n$\\underline{\\quad}=3$"));
    }

    @Test
    void fillAnswerReturnsNullWithoutAnswerSection() {
        assertNull(ShortAnswerExtractor.extract("填空 ____。", "## 分步解析\n\n只有过程。"));
    }

    @Test
    void calcAnswerReturnsResult() {
        String stem = "求极限 $\\lim_{x\\to0}\\frac{\\sin 3x}{x}$";
        assertEquals("$3$", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n故极限为 $3$。"));
        assertNull(ShortAnswerExtractor.extract(stem, "## 分步解析\n\n只有过程。"));
    }

    // ---------- todos-040 缺陷 A：(A) 版式选项行 ----------

    /** AGIEval 的题面形态：每一行都是 `(A)$…$`。 */
    private static final String PAREN_CHOICE_STEM = """
            $A \\cap B=$（　　）
            (A)$\\{x \\mid x>-1\\}$
            (B)$\\{x \\mid x \\geq 1\\}$
            (C)$\\{x \\mid-1<x<1\\}$
            (D)$\\{x \\mid 1 \\leq x<2\\}$
            """;

    @Test
    void parenthesizedOptionLinesAreRecognized() {
        assertEquals(ShortAnswerExtractor.Kind.CHOICE, ShortAnswerExtractor.kindOf(PAREN_CHOICE_STEM));
    }

    @Test
    void parenthesizedOptionsSupportAllFourStyles() {
        // `(A)$x$` / `（A）x` / `A.x` / `A、x` 四种版式都要能判出选择题。
        String[] styles = {
                "下列正确的是（　　）\n(A)$1$\n(B)$2$",
                "下列正确的是（　　）\n（A）甲\n（B）乙",
                "下列正确的是\nA.甲\nB.乙",
                "下列正确的是\nA、甲\nB、乙"
        };
        for (String stem : styles) {
            assertEquals(ShortAnswerExtractor.Kind.CHOICE, ShortAnswerExtractor.kindOf(stem), stem);
        }
    }

    @Test
    void parenthesizedOptionsReverseMatchToLetter() {
        // 只写选项原文、没写「选 X」：靠选项表反查字母（这是 30 题里最主要的一类失败）。
        assertEquals("D", ShortAnswerExtractor.extract(PAREN_CHOICE_STEM,
                "## 最终答案\n\n$\\{x \\mid 1 \\leq x<2\\}$"));
        assertEquals("B", ShortAnswerExtractor.extract(PAREN_CHOICE_STEM,
                "## 最终答案\n\n$\\{x \\mid x \\geq 1\\}$"));
    }

    @Test
    void optionsOnOneLineAreParsedByMarker() {
        String stem = "设 $x>0$，则 $x+\\frac{1}{x}$ 的最小值是（　　）(A)$1$(B)$2$(C)$3$(D)$4$";
        assertEquals(ShortAnswerExtractor.Kind.CHOICE, ShortAnswerExtractor.kindOf(stem));
        assertEquals("B", ShortAnswerExtractor.extract(stem, "## 最终答案\n\n$2$"));
    }

    @Test
    void answerMatchingOptionViaCandidate() {
        // 答案段写推导片段（`S_7=7a_4=28`）：取末尾 `=` 右侧 / 标点片段与选项比对，落在 $28$ 上。
        String stem = "求 $S_7$（　　）\nA. $14$\nB. $21$\nC. $28$\nD. $35$";
        assertEquals("C", ShortAnswerExtractor.extract(stem, "## 最终答案\n\na_4=4，S_7=7a_4=28"));
    }

    @Test
    void ambiguousCandidateYieldsNull() {
        // 两个选项数值相同 → 同时命中两项，不猜。
        String stem = "下列正确的是（　　）\n(A)$2$\n(B)$2$\n(C)$3$";
        assertNull(ShortAnswerExtractor.extract(stem, "## 最终答案\n\n$2$"));
    }

    /** todos-042 缺陷 F：没有「选 X：」前缀时也要抽得出字母（真机 3243 / 3224）。 */
    @Test
    void choiceAnswerWithoutChoicePrefix() {
        assertEquals("D", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\n(D)$\\frac{28\\sqrt{2}}{3}$"));
        assertEquals("B", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\nB（3 盏）"));
        assertEquals("B", ShortAnswerExtractor.extract(CHOICE_STEM, "## 最终答案\n\nB．3 盏"));
        assertEquals("A", ShortAnswerExtractor.extract(PAREN_CHOICE_STEM, "## 最终答案\n\n（A）$\\{x \\mid x>-1\\}$"));
    }
}
