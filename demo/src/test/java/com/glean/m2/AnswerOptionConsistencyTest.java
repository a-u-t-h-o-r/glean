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

    // ———————————————— todos-044：两类误伤（真机 3378 / 3390） ————————————————

    /** 真机 3378 的题面：选项用 `\leq`、模型答案用 `\le`，渲染完全一样 → 必须 pass。 */
    private static final String STEM_3378 = "设集合 $A=\\{x \\mid x \\geq 1\\}, B=\\{x \\mid-1<x<2\\}$, 则 $A \\cap B=$ ($\\quad$)\n"
            + "(A)$\\{x \\mid x>-1\\}$\n"
            + "(B)$\\{x \\mid x \\geq 1\\}$\n"
            + "(C)$\\{x \\mid-1<x<1\\}$\n"
            + "(D)$\\{x \\mid 1 \\leq x<2\\}$";

    /** 真机 3390 的题面（只留 A/D，够 optionTable ≥2）。 */
    private static final String STEM_3390 = "已知曲线 $C_{1}: y=\\cos x, C_{2}: y=\\sin \\left(2 x+\\frac{2 \\pi}{3}\\right)$, 则下面结论正确的是\n"
            + "(A)把 $C_{1}$ 上各点的横坐标伸长到原来的 $2$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{6}$ 个单位长度, 得到曲线 $C_{2}$\n"
            + "(D)把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{12}$ 个单位长度, 得到曲线 $C_{2}$";

    private static SedimentDraft draftOn(String stem, String solution, String finalAnswer) {
        return new SedimentDraft(stem, solution, finalAnswer,
                "先求导再回代，最后核对选项单位",
                "只看数字不看单位", "", List.of("导数的几何意义"),
                new BigDecimal("0.90"), Boolean.FALSE);
    }

    /** `\leq` 与 `\le` 是同一关系符号的两种写法，不能被判成「字母与原文不一致」。 */
    @Test
    void leAliasIsEquivalentForOptionText() {
        GateService.GateResult result = gateService().evaluate(
                draftOn(STEM_3378, BODY, "选 D：$\\{x\\mid 1\\le x<2\\}$"), null, null, STEM_3378);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit, hit == null ? "同一选项的两种写法必须能核对" : hit.reason());
        assertEquals("pass", hit.result(), "`\\le` 与 `\\leq` 等价，正确选项不能被拦下：" + hit.reason());
        assertTrue(result.passed(), "该规则 pass 后不应因它落 draft");
    }

    /** `\mid` 与 `|` 同理（3378 的集合描述符）。 */
    @Test
    void midAliasIsEquivalentForOptionText() {
        GateService.GateResult result = gateService().evaluate(
                draftOn(STEM_3378, BODY, "选 D：$\\{x | 1 \\le x<2\\}$"), null, null, STEM_3378);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "`\\mid` 与 `|` 等价：" + hit.reason());
    }

    /** 真机 3390：选项原文后追加「（注：…；按命题意图选 D）」的括注，主体逐字一致 → pass。 */
    @Test
    void trailingNoteAfterVerbatimCopyPasses() {
        String optionD = "把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{12}$ 个单位长度, 得到曲线 $C_{2}$";
        String answer = "选 D：" + optionD
                + "（注：严格按变换推导应为横坐标缩短为原来的 $\\frac{1}{2}$、再向左平移 $\\frac{\\pi}{12}$；按命题意图选 D）";
        GateService.GateResult result = gateService().evaluate(
                draftOn(STEM_3390, BODY, answer), null, null, STEM_3390);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "括注不是选项内容，去掉后逐字一致应通过：" + hit.reason());
    }

    /** 括注不能变成免死金牌：抄错选项（字母 D 但内容是 A 的原文）仍必须 fail。 */
    @Test
    void trailingNoteDoesNotRescueWrongOption() {
        String optionA = "把 $C_{1}$ 上各点的横坐标伸长到原来的 $2$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{6}$ 个单位长度, 得到曲线 $C_{2}$";
        GateService.GateResult result = gateService().evaluate(
                draftOn(STEM_3390, BODY, "选 D：" + optionA + "（注：按命题意图选 D）"), null, null, STEM_3390);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "字母与原文真的不一致时必须拦下：" + hit.reason());
    }

    /** 真机 3477：逐字抄完选项后补了一段「（严格验算：…）」——前缀一致即算抄对。 */
    @Test
    void trailingCommentaryAfterVerbatimCopyPasses() {
        String optionD = "把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{12}$ 个单位长度, 得到曲线 $C_{2}$";
        String answer = "选 D：" + optionD
                + "。（严格验算：将 $C_1$ 横坐标缩短为原来的 $\\frac{1}{2}$ 倍得 $y=\\cos 2x$，四选项字面均不严格成立。）";
        GateService.GateResult result = gateService().evaluate(
                draftOn(STEM_3390, BODY, answer), null, null, STEM_3390);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "原文之后补的验算说明不影响逐字一致：" + hit.reason());
    }

    /** 真机 3509：选项写 `R`、答案写 `\mathbb{R}` —— 同一个数集符号。 */
    @Test
    void blackboardLetterIsEquivalent() {
        String stem = "已知集合 $A=\\{x \\mid x^{2}-2 x>0\\}, B=\\{x \\mid-\\sqrt{5}<x<\\sqrt{5}\\}$, 则\n"
                + "(A)$A \\cap B=\\emptyset$\n(B)$A \\cup B=R$\n(C)$B \\subseteq A$\n(D)$A \\subseteq B$";
        GateService.GateResult result = gateService().evaluate(
                draftOn(stem, BODY, "选 B：$A \\cup B=\\mathbb{R}$"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "`\\mathbb{R}` 与 `R` 等价：" + hit.reason());
    }

    /** 但不同字母的集合不能因此等价：`\mathbb{R}` 对 `\mathbb{Z}` 仍 fail。 */
    @Test
    void differentBlackboardLetterStillFails() {
        String stem = "已知集合 $A$, $B$, 则\n(A)$A \\cup B=Z$\n(B)$A \\cup B=Q$";
        GateService.GateResult result = gateService().evaluate(
                draftOn(stem, BODY, "选 A：$A \\cup B=\\mathbb{R}$"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "R 与 Z 是两个不同集合：" + hit.reason());
    }
}
