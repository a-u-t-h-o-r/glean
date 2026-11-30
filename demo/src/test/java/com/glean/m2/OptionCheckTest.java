package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * A65：确定性「答案唯一性」检查（选项字母个数，零成本、不调模型）。
 * 不适用（无选项题 / 定位不到答案字母）时整条规则不出现，不制造噪音。
 */
class OptionCheckTest {

    private static final String SINGLE_CHOICE_STEM = "(3) 下列命题中正确的是\n\n"
            + "(A) 设 $(x_0,f(x_0))$ 是 $y=f(x)$ 的拐点，则 $x=x_0$ 不是极值点．\n\n"
            + "(B) 设 $x=x_0$ 是极小值点，$f$ 二阶可导，则 $f'(x_0)=0$，$f''(x_0)>0$．\n\n"
            + "(C) $f$ 在 $(a,b)$ 只有一个驻点 $x_0$ 且为极小值点，则 $f(x_0)$ 是最小值．\n\n"
            + "(D) 若 $f'_-(b)<0$，则 $f(b)$ 不是 $f$ 在 $[a,b]$ 的最小值．";

    private static final String SOLVED_BODY = "## 分步解析\n" + "逐个命题核对条件与反例，用导数定义、极值与拐点的定义主线判断。".repeat(4)
            + "\n\n## 涉及的考点\n- 拐点与极值点的区别\n\n## 易错点\n- 忘记端点";

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String stem, String solution, String finalAnswer) {
        return new SedimentDraft(stem, solution, finalAnswer,
                "先定位判定对象，再逐项回代验证，最后用反例排除",
                "只看结论不看定义", "", List.of("复合函数求导"),
                new BigDecimal("0.90"), Boolean.FALSE);
    }

    /** 真题 1596：单选题却给出 (C)、(D) 两个答案 → fail，指向上限「答案本身」。 */
    @Test
    void singleChoiceWithTwoAnswersFails() {
        GateService.GateResult result = gateService().evaluate(
                draft(SINGLE_CHOICE_STEM, SOLVED_BODY, "正确的是 **(C)、(D)**。"), null, null, SINGLE_CHOICE_STEM);
        GateService.GateRule rule = rule(result, "answerUniqueness");
        assertEquals("answerUniqueness", rule.rule());
        assertEquals("fail", rule.result());
        assertTrue(rule.reason().contains("C、D"), rule.reason());
        assertTrue(rule.reason().contains("单选题给出 2 个选项"), rule.reason());
        assertFalse(result.passed(), "答案唯一性 fail 时沉淀落 draft");
    }

    /** 单选且答案唯一 → pass（其余四行不变）。 */
    @Test
    void singleChoiceWithOneAnswerPasses() {
        GateService.GateResult result = gateService().evaluate(
                draft(SINGLE_CHOICE_STEM, SOLVED_BODY, "只有 $f'(0)$ 被唯一确定，选 **(B)**。"), null, null,
                SINGLE_CHOICE_STEM);
        GateService.GateRule rule = rule(result, "answerUniqueness");
        assertEquals("answerUniqueness", rule.rule());
        assertEquals("pass", rule.result());
        assertTrue(rule.reason().contains("答案唯一：B"), rule.reason());
    }

    /** 填空题（题面无选项）→ 规则整条不出现。 */
    @Test
    void fillInBlankHasNoOptionRule() {
        GateService.GateResult result = gateService().evaluate(
                draft("设 $f(x)=x^3-3x$，求 $f'(1)$。", SOLVED_BODY, "$f'(1)=0$"), null, null,
                "设 $f(x)=x^3-3x$，求 $f'(1)$。");
        // A135（v1.39）：常驻四行 + finalAnswerWellFormed（正文无答案段，answerBodyConsistency 不出现）\n        assertEquals(5, result.report().size(), "无选项题不应出现 answerUniqueness 行");
        assertTrue(result.report().stream().noneMatch(r -> "answerUniqueness".equals(r.rule())));
    }

    /** 多选题信号（题面含「多选」）→ 两个答案合法，判 pass。 */
    @Test
    void multiSelectSignalExempts() {
        String stem = "（多选）下列结论正确的有\n(A) 甲．\n(B) 乙．\n(C) 丙．\n(D) 丁．";
        GateService.GateResult result = gateService().evaluate(
                draft(stem, SOLVED_BODY, "正确的是 **(A)、(C)**。"), null, null, stem);
        GateService.GateRule rule = rule(result, "answerUniqueness");
        assertEquals("answerUniqueness", rule.rule());
        assertEquals("pass", rule.result());
        assertTrue(rule.reason().contains("多选信号"), rule.reason());
    }

    /** A135 之后行数变多：按规则名取行，不再依赖「最后一行」。 */
    private static GateService.GateRule rule(GateService.GateResult result, String name) {
        return result.report().stream().filter(r -> name.equals(r.rule())).findFirst().orElse(null);
    }
}
