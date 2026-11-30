package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.ai.SolvabilityChecker.SolvabilityResult;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * A56 第五行的两条分支（不调模型，纯判定）：
 * solvable=true（题有解而解答说没解）→ fail → 闸门不过 → 沉淀 draft；
 * solvable=false（题面确实不足）→ pass，不惩罚模型；null（复核失败）→ 只保留四行。
 */
class SolvabilityGateTest {

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft() {
        return new SedimentDraft(
                "设 f 在 [0,1] 可导，f(0)=f(1)=-2，∫_0^1 f=0，证存在 ξ 使 f'(ξ)-f(ξ)-ξ=0",
                "x".repeat(120) + " 分步解析正文（足够长，用于通过 solutionDepth 规则）",
                "存在 ξ",
                "构造辅助函数 F(x)=e^{-x}(f(x)+x+1) 后对 F 用罗尔定理",
                "端点值算错、忘记乘 e^{-x}",
                "",
                List.of("复合与隐函数求导"),
                new BigDecimal("0.90"),
                false);
    }

    @Test
    void solvableTrueOnClaimedInsufficiencyFailsGate() {
        GateService.GateResult result = gateService().evaluate(draft(), null,
                new SolvabilityResult(true, "题面条件已足够：f(0)=f(1)=-2 与积分为 0 足以构造辅助函数", List.of("罗尔定理"), "$f'(\\xi)=0$"));
        assertEquals(6, result.report().size(), "四常驻 + solvability + finalAnswerWellFormed");
        GateService.GateRule last = result.report().get(4);
        assertEquals("solvability", last.rule());
        assertEquals("fail", last.result());
        assertTrue(last.reason().contains("复核认为题面条件已足够"), last.reason());
        assertFalse(result.passed(), "第五行 fail 时闸门不过 → 沉淀落 draft");
    }

    @Test
    void solvableFalseKeepsGatePassing() {
        GateService.GateResult result = gateService().evaluate(draft(), null,
                new SolvabilityResult(false, "题面只给可导性，缺少端点等值，确实不足", List.of("罗尔", "反例"), ""));
        assertEquals(6, result.report().size());
        assertEquals("pass", result.report().get(4).result());
        assertTrue(result.passed(), "题面确实不足时不惩罚模型");
    }

    @Test
    void nullSolvabilityKeepsFourRows() {
        GateService.GateResult result = gateService().evaluate(draft(), null, null);
        assertEquals(5, result.report().size(), "复核未执行时不追加 solvability（常驻四行 + finalAnswerWellFormed）");
        assertTrue(result.passed());
    }

    @Test
    void confidenceBelowSixtyFiveIsRejected() {
        SedimentDraft low = new SedimentDraft(draft().stemMd(), draft().solutionMd(), draft().finalAnswer(),
                draft().methodMd(), draft().pitfallsMd(), "", draft().knowledgePointNames(),
                new BigDecimal("0.60"), false);
        GateService.GateResult result = gateService().evaluate(low, null, null);
        assertEquals("fail", result.report().get(0).result(), "A57：0.60 低于 0.65 应判 fail");
        assertFalse(result.passed());
    }
}
