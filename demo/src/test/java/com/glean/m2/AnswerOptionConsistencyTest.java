package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * A76：`answerOptionConsistency` —— 字母与选项原文必须一致（确定性，零模型调用）。
 * 只读 `final_answer`：真实数据里 `solution_md` 根本不含答案段（closeout-001 §2.2）。
 */
class AnswerOptionConsistencyTest {

    /** 真机样本：question 1737 的题面（四个选项单位不同，极易看错）。 */
    private static final String STEM = "已知函数 $f(x)=x^2$ 在 $x=2$ 处的切线与两坐标轴围成的三角形面积为 $S$，"
            + "则\n\n(A) $M = a, m = d$\n\n(B) $M = b, m = c$\n\n(C) $M = b, m = d$\n\n(D) $M = a, m = c$";

    private static final String BODY = "## 分步解析\n" + "先求导数、再算切线方程，最后用截距求面积。".repeat(6)
            + "\n\n## 涉及的考点\n- 导数几何意义\n\n## 易错点\n- 选项单位不同";

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String solution, String finalAnswer) {
        return new SedimentDraft(STEM, solution, finalAnswer,
                "先求导再回代，最后核对选项单位",
                "只看数字不看单位", "", List.of("导数的几何意义"),
                new BigDecimal("0.90"), Boolean.FALSE);
    }

    private static GateService.GateRule rule(GateService.GateResult result, String name) {
        return result.report().stream().filter(r -> name.equals(r.rule())).findFirst().orElse(null);
    }

    /** 新格式：`选 B：<选项原文>`，与选项表逐字一致 → pass。 */
    @Test
    void verbatimAnswerMatchesOption() {
        GateService.GateResult result = gateService().evaluate(
                draft(BODY, "选 **B**：$M = b, m = c$"), null, null, STEM);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit, "抄了原文时该行必须出现");
        assertEquals("pass", hit.result(), "抄了原文且一致应通过");
        assertTrue(hit.reason().contains("选 B"), hit.reason());
    }

    /** 真题 138 型：内容算对（对应 B），字母写成 C → fail，且 reason 同时给出两个字母。 */
    @Test
    void letterMismatchFails() {
        GateService.GateResult result = gateService().evaluate(
                draft(BODY, "$M=b,\\;m=c$，选 **C**"), null, null, STEM);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit, "字母与原文不一致时必须留一行");
        assertEquals("fail", hit.result(), "字母与原文不一致必须拦下");
        assertTrue(hit.reason().contains("选项 B"), hit.reason());
        assertTrue(hit.reason().contains("写的是 C"), hit.reason());
        assertFalse(result.passed(), "该规则 fail 时沉淀落 draft");
    }

    /** 模型只写字母、没抄原文 → 规则整条不出现（不制造假阳性）。 */
    @Test
    void missingVerbatimSkipsRule() {
        GateService.GateResult result = gateService().evaluate(
                draft(BODY, "故选 **C**"), null, null, STEM);
        assertEquals(null, rule(result, "answerOptionConsistency"), "无法核对时不应出现该行");
        // A135（v1.39）：常驻四行 + finalAnswerWellFormed（本用例正文无答案段，故 answerBodyConsistency 不出现）\n        assertEquals(5, result.report().size(), "四常驻 + finalAnswerWellFormed，answerOptionConsistency 不出现");
    }
}
