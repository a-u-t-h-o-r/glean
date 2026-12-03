package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.ai.SolvabilityChecker;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * todos-043：`noSolutionClaim` 只读结论段，正文里的「无解」不得误伤正确答案。
 *
 * <p>正例用真机 3349 的 `solution_md`原文（`fixtures/nosolution-3349.md`）：正文分段讨论里写着
 * 「取 $a=-2$…左段无解」，但结论是「结果为 $a\in[-1,+\infty)$，对应选项 (C)」——闸门里**不得出现**
 * `noSolutionClaim`（既不是 pass 也不是 fail）。反例是 3360 形态：结论段自陈「无正确选项」必须 fail。
 */
class NoSolutionScopeTest {

    private static final String STEM = "已知 $f(x)=\\begin{cases}e^{x},&x\\le0\\\\ \\ln x,&x>0\\end{cases}$，"
            + "若 $g(x)=f(x)+x+a$ 恰有 2 个零点，求 $a$ 的取值范围。(A) $(-\\infty,-1)$ (B) $[-1,+\\infty)$ "
            + "(C) $(-\\infty,-1]$ (D) $[1,+\\infty)$";

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String stem, String solution, String finalAnswer) {
        return new SedimentDraft(stem, solution, finalAnswer, "构造 $h(x)=f(x)+x$", "漏掉分段值域", "",
                List.of("分段函数"), new BigDecimal("0.90"), Boolean.FALSE);
    }

    private static String row(GateService.GateResult result, String rule) {
        return result.report().stream().filter(r -> r.rule().equals(rule)).map(r -> r.result() + "|" + r.reason())
                .findFirst().orElse(null);
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = NoSolutionScopeTest.class.getResourceAsStream("/fixtures/" + name)) {
            Assumptions.assumeTrue(in != null, "缺少夹具 /fixtures/" + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 判据 1：3349 原文——正文含「左段无解」，结论段干净 → 整条规则不出现。 */
    @Test
    void bodyContainingNoSolutionDoesNotTriggerRule() throws IOException {
        String solution = fixture("nosolution-3349.md");
        // 前提校验：夹具本身既没有「## 最终答案」段，也真的写了「无解」
        assertFalse(solution.contains("## 最终答案"), "夹具应是无结论段形态");
        assertTrue(solution.contains("无解"), "夹具正文应包含「无解」");

        GateService.GateResult result = gateService().evaluate(
                draft(STEM, solution, "$a\\in[-1,+\\infty)$，选 (C)"), "");

        assertFalse(result.report().stream().anyMatch(r -> r.rule().equals("noSolutionClaim")),
                "正文里的「无解」不该让结论段规则出现：" + row(result, "noSolutionClaim"));
    }

    /** 判据 1 的边界：结论区取的是正文最后一个段落，不吞「易错点」这类辅助小节。 */
    @Test
    void conclusionSectionStopsAtAuxiliarySections() throws IOException {
        String solution = fixture("nosolution-3349.md");
        String zone = SolvabilityChecker.conclusionSection(solution);

        assertTrue(zone.contains("对应选项 (C)"), "结论区应包含最终选择：" + zone);
        assertFalse(zone.contains("易错点"), "结论区不应包含辅助小节标题：" + zone);
        assertFalse(zone.contains("左段无解"), "结论区不应包含正文分段讨论：" + zone);
    }

    /** 判据 1：有「## 最终答案」时只截到下一个 `## `，后面小节里的「无解」不算结论。 */
    @Test
    void sectionAfterFinalAnswerIsNotConclusion() {
        String solution = "## 分步解析\n\n分段讨论后得到结果。\n\n## 最终答案\n\n选 C：$[-1,+\\infty)$\n\n"
                + "## 易错点\n\n1. 忘记左段在 $-a>1$ 时无解。";
        GateService.GateResult result = gateService().evaluate(
                draft(STEM, solution, "选 C：$[-1,+\\infty)$"), "");

        assertFalse(result.report().stream().anyMatch(r -> r.rule().equals("noSolutionClaim")),
                "「易错点」小节里的「无解」不该触发结论段规则");
    }

    /** 判据 2：结论段写「本题无正确选项」→ 必须 fail。 */
    @Test
    void conclusionClaimingNoCorrectOptionFails() {
        String solution = "## 分步解析\n\n四个选项的平移方向都相反。\n\n## 最终答案\n\n"
                + "题面四个选项的平移方向均为「向右」，与所需方向相反，故本题按题面选项无正确选项。";
        GateService.GateResult result = gateService().evaluate(
                draft(STEM, solution, "无正确选项"), "");

        assertEquals("fail", result.report().stream().filter(r -> r.rule().equals("noSolutionClaim"))
                .map(GateService.GateRule::result).findFirst().orElse(null));
    }

    /** 判据 2：结论段写「不存在这样的函数」→ 必须 fail。 */
    @Test
    void conclusionClaimingNotExistFails() {
        String solution = "## 分步解析\n\n推导后发现与题设矛盾。\n\n## 最终答案\n\n"
                + "按题面条件不存在这样的函数，题目条件彼此不相容。";
        GateService.GateResult result = gateService().evaluate(
                draft(STEM, solution, "不存在这样的函数"), "");

        assertEquals("fail", result.report().stream().filter(r -> r.rule().equals("noSolutionClaim"))
                .map(GateService.GateRule::result).findFirst().orElse(null));
    }

    /** 无结论段时退化到「最后一个非空段落」，该段落自陈无解仍要拦（不能因为收窄读段而漏判）。 */
    @Test
    void lastParagraphClaimStillFails() {
        String solution = "## 分步解析\n\n推导过程略。\n\n本题无正确选项，四个选项均不成立。";
        GateService.GateResult result = gateService().evaluate(
                draft(STEM, solution, "无正确选项"), "");

        assertEquals("fail", result.report().stream().filter(r -> r.rule().equals("noSolutionClaim"))
                .map(GateService.GateRule::result).findFirst().orElse(null));
    }
}
