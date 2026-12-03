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

    /**
     * todos-044 真机 3467：答案段是「推导段（末尾给出数值）+ 单独一行 `选 C`」，
     * final_answer 写成 `$\frac{\sqrt{30}}{10}$（选 C）`。值在推导段里、字母在另一行 →
     * 剥掉括注字母后的数值核心必须能在答案段里找到。
     */
    @Test
    void valueInsideDerivationWithLetterInParensPasses() {
        SedimentDraft draft = new SedimentDraft(
                "在直三棱柱中求异面直线所成角",
                BODY_PREFIX + "\n\n## 最终答案\n\n"
                        + "设 $BC=CA=CC_1=2$，建系得 $\\overrightarrow{BM}=(-1,1,2)$，$\\overrightarrow{AN}=(0,-1,2)$，故\n"
                        + "$$\\cos\\theta=\\frac{|{-1}\\cdot0+1\\cdot(-1)+2\\cdot2|}{\\sqrt6\\cdot\\sqrt5}=\\frac{3}{\\sqrt{30}}=\\frac{\\sqrt{30}}{10}.$$\n\n"
                        + "选 C",
                "$\\frac{\\sqrt{30}}{10}$（选 C）",
                "建系求法向量，再用夹角公式",
                "把异面直线夹角当成向量夹角",
                "",
                List.of("空间向量"),
                new BigDecimal("0.80"),
                false);

        GateService.GateResult gate = gateService().evaluate(draft, null);
        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "答案段推导里给出的数值与 final_answer 的核心值一致，必须 pass");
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

    @Test
    void verificationParagraphAfterAnswerStillPasses() {
        // todos-041 判据 1（真机 question 3059 原样）：提示词要求在答案段写验算，
        // 首段就是答案、第二段是验算 —— 必须 pass，否则正确答案会被清空 short_answer
        String section = "选 C：$[-1,+\\infty)$\n\n验算：$a=-1$ 时 $g(0)=e^0+0-1=0$，且右段另有唯一零点，共 2 个。";
        GateService.GateResult gate = gateService().evaluate(draftWithSection("选 C：$[-1,+\\infty)$", section), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "答案段首段一致、后面跟验算，不得判 fail");
    }

    @Test
    void differentLetterInAnswerSectionStillFails() {
        // todos-041 判据 2：不能为了让上一条过而把规则废掉 —— 字母不同必须 fail
        GateService.GateResult gate = gateService().evaluate(draftWithSection("选 C：$x=3$", "选 B：$x=2$"), null);

        assertEquals(Optional.of("fail"), resultOf(gate, "answerBodyConsistency"),
                "答案段与 final_answer 字母不同必须判 fail");
    }

    @Test
    void noiseLineOnlyParagraphIsSkipped() {
        // 首段只有一行「说明：……」，属于噪音 → 取第二段的真实答案
        GateService.GateResult gate = gateService().evaluate(draftWithSection("3", "说明：以下为最终结果\n\n3"), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "噪音段应被跳过，第二段才是答案");
    }

    @Test
    void derivationFirstParagraphThenBoldAnswerStillPasses() {
        // 真机 3124 原样：答案段 =「推导段 → 加粗答案行 → 验算段」，答案在第 2 段
        String section = "由 $(a+bi)^3$ 为实数得虚部 $b(3a^2-b^2)=0$，结合 $b\\neq 0$ 得 $b^2=3a^2$，对应选项 (A)。\n\n"
                + "**选 A：$b^{2}=3 a^{2}$**\n\n"
                + "验算：$a=1,b=\\sqrt3$ 时 $(1+\\sqrt3 i)^3=-8$，为实数，符合条件。";
        GateService.GateResult gate = gateService()
                .evaluate(draftWithSection("选 A：$b^{2}=3 a^{2}$", section), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "推导段在前、答案在中段时必须仍判 pass（只看首段会误伤）");
        assertTrue(gate.passed(), "该样本四类规则都不该拦");
    }

    @Test
    void trailingOptionMarkerAfterAnswerStillPasses() {
        // 真机 3149 原样：答案段是一整句推导，结论「范围为 $[-1,+\infty)$」；final_answer 在其后追加「，选 (C)」
        String section = "左支在 $a\\ge -1$ 时恰有 1 个零点、否则无零点；右支对任意 $a$ 恰有 1 个零点。"
                + "要总共有 2 个零点，只需左支有零点，即 $a\\ge -1$，范围为 $[-1,+\\infty)$。\n\n"
                + "验算：$a=-1$ 时两支各有唯一根，共 2 个零点，端点取到。";
        GateService.GateResult gate = gateService()
                .evaluate(draftWithSection("$[-1,+\\infty)$，选 (C)", section), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "尾部「，选 (C)」必须被剥掉，否则与正文答案段对不上");
    }

    @Test
    void ocrGarbledOptionWithSameLetterAndNumberPasses() {
        // 真机 3164 原样：题面选项本身是 OCR 错字「3 或」，正文抄了它、final_answer 写「3 盏」
        String section = "设顶层有 $x$ 盏，则 $x+2x+\\cdots+64x=127x=381$，得 $x=3$。\n\n选 B：3 或";
        GateService.GateResult gate = gateService().evaluate(draftWithSection("3 盏，选 B", section), null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "字母同为 B、数值同为 3 时应判一致（错字来自题面 OCR，不是答案分歧）");
    }

    @Test
    void answerLetterInsideDerivationDoesNotConflict() {
        // 真机 3137 原样：推导段里写「(A)」无关，结论段写「选 B」，final_answer 同为 B
        String section = "综合两支得 $b\\in\\left(1-\\frac{\\sqrt{2}}{2},\\frac12\\right)$（其中 $a<\\frac13$ 情形对应 (A) 支）。\n\n"
                + "**选 B：$\\left(1-\\frac{\\sqrt{2}}{2}, \\frac{1}{2}\\right)$**\n\n"
                + "验算：$a\\to0^+$ 时 $b=1-\\frac{\\sqrt2}{2}$，相似比为 $\\frac{\\sqrt2}{2}$，面积 $\\frac12$，恰平分 ✓。";
        GateService.GateResult gate = gateService()
                .evaluate(draftWithSection("$\\left(1-\\frac{\\sqrt{2}}{2},\\ \\frac{1}{2}\\right)$，选 B", section),
                        null);

        assertEquals(Optional.of("pass"), resultOf(gate, "answerBodyConsistency"),
                "推导段里出现的字母不能与结论字母冲突");
    }
}
