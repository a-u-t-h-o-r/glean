package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * A80：`noSolutionClaim` —— 结论段声称「无解 / 题面自相矛盾」时落 draft。
 * 只读结论段（`## 最终答案` 之后；无该段时取正文最后一个非空段落，见 todos-043 的
 * `SolvabilityChecker.conclusionSection`），避免正文里的「无解」误伤（A64 的教训）。
 */
class NoSolutionClaimTest {

    private static final String STEM = "设 $f(x)$ 在 $[0,1]$ 上连续，证明存在 $\\xi$ 使 $f'(\\xi)=1$。";

    private static final String CLEAN_BODY = "## 分步解析\n" + "构造辅助函数并验证端点条件，再用罗尔定理得结论。".repeat(6)
            + "\n\n## 涉及的考点\n- 罗尔定理\n\n## 最终答案\n\n取 $F(x)=f(x)-x$，由罗尔定理得证。";

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String solution) {
        // A135：答案段与 final_answer 必须一致，否则 answerBodyConsistency 会拦下这条「干净」样本
        return new SedimentDraft(STEM, solution, "取 $F(x)=f(x)-x$，由罗尔定理得证",
                "构造辅助函数", "忘记验证端点", "", List.of("罗尔定理"),
                new BigDecimal("0.90"), Boolean.FALSE);
    }

    private static GateService.GateRule rule(GateService.GateResult result, String name) {
        return result.report().stream().filter(r -> name.equals(r.rule())).findFirst().orElse(null);
    }

    /** 结论段声称「无解」→ fail（第 8 行出现），沉淀落 draft。 */
    @Test
    void noSolutionClaimFails() {
        String body = CLEAN_BODY + "\n\n本题在给定条件下无解，题面自相矛盾。";
        GateService.GateResult result = gateService().evaluate(draft(body), null, null, STEM);
        GateService.GateRule hit = rule(result, "noSolutionClaim");
        assertNotNull(hit, "结论段声称无解时必须留一行");
        assertEquals("fail", hit.result());
        assertTrue(hit.reason().contains("无解"), hit.reason());
        assertFalse(result.passed(), "该规则 fail 时沉淀落 draft");
    }

    /** 结论段干净 → 不出现该行（闸门只报问题，不证明没问题）。 */
    @Test
    void cleanConclusionHasNoRow() {
        GateService.GateResult result = gateService().evaluate(draft(CLEAN_BODY), null, null, STEM);
        assertNull(rule(result, "noSolutionClaim"));
        // A135（v1.39）：常驻四行 + 两条答案规则（本用例正文含「## 最终答案」段），且无 noSolutionClaim
        assertEquals(6, result.report().size(), "四常驻 + finalAnswerWellFormed + answerBodyConsistency");
        assertTrue(result.passed());
    }

    /** 正文（结论段之外）出现「无解」不算：A64 已证明全文 contains 会误伤。 */
    @Test
    void bodyMentionOutsideConclusionZoneIgnored() {
        String body = "## 分步解析\n先用反证法：假设存在，则与题面矛盾，故排除该分支。".repeat(8)
                + "\n\n## 最终答案\n\n存在，取 $F(x)=f(x)-x$ 即可。";
        GateService.GateResult result = gateService().evaluate(draft(body), null, null, STEM);
        assertNull(rule(result, "noSolutionClaim"), "只看结论段");
    }

    /** todos-040 缺陷 C：模型改用「选项/题目本身有问题」的说法时同样要拦（subset-30 [14] 实测漏判）。 */
    @Test
    void optionSetIsWrongClaimFails() {
        String body = CLEAN_BODY + "\n\n逐项检验 (A)(B)(C)(D) 均不成立，本题四个选项与题面矛盾，无正确选项（题目选项设置有误）。";
        GateService.GateResult result = gateService().evaluate(draft(body), null, null, STEM);
        GateService.GateRule hit = rule(result, "noSolutionClaim");
        assertNotNull(hit, "结论段声称选项设置有误时必须留一行");
        assertEquals("fail", hit.result());
        assertFalse(result.passed());
    }
}
