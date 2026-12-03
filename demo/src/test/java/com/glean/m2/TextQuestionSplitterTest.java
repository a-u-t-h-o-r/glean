package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.glean.common.util.TextQuestionSplitter;

/** todos-040 缺陷 B：文本建页切题——选项块必须并回上一题，不能切成残题。 */
class TextQuestionSplitterTest {

    @Test
    @DisplayName("题干 + 空行 + (A)…(D) → 1 题，选项留在同一题里")
    void optionsAfterBlankLineStayWithStem() {
        String text = "已知函数 $f(x)=x^2$，则 $f(2)=$（　　）\n\n"
                + "(A)$1$\n(B)$2$\n(C)$4$\n(D)$8$";
        List<String> pieces = TextQuestionSplitter.split(text);
        assertEquals(1, pieces.size(), "选项块被切成独立一题了：" + pieces);
        assertTrue(pieces.get(0).contains("(A)") && pieces.get(0).contains("(D)"),
                "题面里应含四个选项：" + pieces.get(0));
    }

    @Test
    @DisplayName("`A.` 版式与全角 `（A）` 同样并回上一题")
    void otherOptionStylesAlsoMerge() {
        String asciiDot = "求 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$\n\nA. $0$\nB. $1$\nC. $2$\nD. 不存在";
        assertEquals(1, TextQuestionSplitter.split(asciiDot).size());

        String fullWidth = "下列结论正确的是（　　）\n\n（A）甲\n（B）乙\n（C）丙\n（D）丁";
        assertEquals(1, TextQuestionSplitter.split(fullWidth).size());
    }

    @Test
    @DisplayName("两道完整题（各自带选项）仍然是 2 题")
    void twoCompleteQuestionsStayTwo() {
        String text = "第一题（　　）\n(A)$1$\n(B)$2$\n\n第二题（　　）\n(A)$3$\n(B)$4$";
        assertEquals(2, TextQuestionSplitter.split(text).size());
    }

    @Test
    @DisplayName("行首编号仍然逐题切开（选项并入各自编号块）")
    void numberingStillSplits() {
        String text = "1. 第一题\n(A)$1$\n(B)$2$\n\n2. 第二题\n(A)$3$\n(B)$4$";
        List<String> pieces = TextQuestionSplitter.split(text);
        assertEquals(2, pieces.size(), pieces.toString());
        assertTrue(pieces.get(1).startsWith("2."), pieces.get(1));
    }

    @Test
    @DisplayName("空正文返回空列表，不抛异常")
    void blankTextYieldsEmpty() {
        assertTrue(TextQuestionSplitter.split(null).isEmpty());
        assertTrue(TextQuestionSplitter.split("   ").isEmpty());
    }
}
