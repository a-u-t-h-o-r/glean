package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * A135（api-spec v1.39 §3.7）：两条确定性答案规则。
 *
 * <p>背景：一次真实解答正文算出 {@code 3}，「## 最终答案」段写成 {@code 极限值为 \$。}，
 * {@code final_answer} 又落成 {@code 1}，四条常驻闸门全绿，错误答案照样进库。
 * 本用例覆盖：畸形 final_answer → {@code finalAnswerWellFormed=fail}；
 * final_answer 与正文答案段不一致 → {@code answerBodyConsistency=fail}；
 * 正文没有答案段 → 该规则整条不出现（不制造噪音）。</p>
 */
class FinalAnswerGateTest {

    private static final String BODY_PREFIX = "先凑成重要极限，令 $t=3x$，则 $\\frac{\\sin 3x}{x}=3\\cdot\\frac{\\sin 3x}{3x}$，"
            + "于是极限为 $3\\times 1=3$。验算：洛必达一次，仍得 3。补充说明以凑足正文长度，避免 solutionDepth 干扰判定。";

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String finalAnswer) {
        return new SedimentDraft(
                "求 $\\lim_{x\\to 0}\\frac{\\sin 3x}{x}$",
                BODY_PREFIX,
                finalAnswer,
                "凑成重要极限 $\\lim_{t\\to 0}\\frac{\\sin t}{t}=1$，或洛必达验证一次",
                "分母为 0 时不能直接代入，需先判型",
                "",
                List.of("链式法则"),
                new BigDecimal("0.88"),
                false);
    }

    private static SedimentDraft draftWithSection(String finalAnswer, String answerSection) {
        String solution = BODY_PREFIX + "\n\n## 最终答案\n\n" + answerSection;
        return new SedimentDraft(
                "求 $\\lim_{x\\to 0}\\frac{\\sin 3x}{x}$",
                solution,
                finalAnswer,
                "凑成重要极限，或洛必达验证一次",
                "分母为 0 时不能直接代入",
                "",
                List.of("链式法则"),
                new BigDecimal("0.88"),
                false);
    }

    private static Optional<String> resultOf(GateService.GateResult gate, String rule) {
        return gate.report().stream()
                .filter(item -> item.rule().equals(rule))
                .map(GateService.GateRule::result)
                .findFirst();
    }

    @Test
    void malformedFinalAnswerFailsWellFormed() {
        // 实测原样：答案段与 final_answer 都写成了未闭合的 `极限值为 \$`
        GateService.GateResult gate = gateService().evaluate(draft("极限值为 \\$"), null);

        assertEquals(Optional.of("fail"), resultOf(gate, "finalAnswerWellFormed"),
                "未闭合的 $ 必须判 fail");
        assertTrue(!gate.passed(), "任一规则 fail 时闸门整体不得通过（沉淀落 draft）");
    }

    @Test
    void finalAnswerDisagreeingWithBodyFailsConsistency() {
        // 实测原样：正文算出 3，答案段落成畸形文本，final_answer 却是 1
        GateService.GateResult gate = gateService().evaluate(draftWithSection("1", "极限值为 \\$。"), null);

        assertEquals(Optional.of("fail"), resultOf(gate, "answerBodyConsistency"),
                "正文答案段与 final_answer 不一致必须判 fail");
        assertTrue(!gate.passed(), "任一规则 fail 时闸门整体不得通过（沉淀落 draft）");
    }

    @Test
    void consistentAnswerPassesBothRules() {
        GateService.GateResult gate = gateService().evaluate(draftWithSection("3", "3"), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "finalAnswerWellFormed"));
        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"));
    }

    @Test
    void missingAnswerSectionOmitsConsistencyRule() {
        // 正文没有「## 最终答案」段：无从比对，规则整条不出现（与其它可选规则的处置一致）
        GateService.GateResult gate = gateService().evaluate(draft("3"), null);

        assertTrue(resultOf(gate, "answerBodyConsistency").isEmpty(), "无答案段时不应出现该规则");
        assertEquals(Optional.of("pass"), resultOf(gate, "finalAnswerWellFormed"));
    }
}
