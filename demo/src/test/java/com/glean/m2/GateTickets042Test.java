package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.config.GleanProperties;
import com.glean.service.GateService;

/**
 * todos-042：真机复跑暴露的两条确定性误伤（正确答案被判 fail 并落 draft）。
 *
 * <p>缺陷 E：`\dfrac` 与 `\frac` 等渲染等价写法被判成不同内容（3232 / 3230）。</p>
 * <p>缺陷 F：`final_answer` 没有「选 X：」前缀时解析不出字母（3224 的 `B（3 盏）`）。</p>
 * <p>§4：题面含选项表且两侧字母一致时，正文可以写叙述句（3220）。</p>
 *
 * <p>反例纪律（todos-042 §6.4）：不许放宽成「任何字母相同即 pass」——`B` vs `C` 必须仍 fail。</p>
 */
class GateTickets042Test {

    /** 3232 原题：四个选项都是分数。 */
    private static final String STEM_3232 = "从 1, 2, 3, 4, 5 中任取 3 个不同的数，则取出的 3 个数之和为 6 的概率是\n\n"
            + "(A)$\\frac{1}{9}$\n(B)$\\frac{1}{6}$\n(C)$\\frac{1}{3}$\n(D)$\\frac{1}{2}$";

    /** 3230 原题：选项用 `\left[ \frac{}{} \right]` 区间。 */
    private static final String STEM_3230 = "已知正四棱雉的侧棱长为 $l$，其各顶点都在同一球面上。若该球的体积为 $36 \\pi$，"
            + "且 $3 \\leq l \\leq 3 \\sqrt{3}$，则该正四棱雉体积的取值范围是 （$\\qquad$）\\\\\n"
            + "(A)$\\left[18, \\frac{81}{4}\\right]$\n(B)$\\left[\\frac{27}{4}, \\frac{81}{4}\\right]$\n"
            + "(C)$\\left[\\frac{27}{4}, \\frac{64}{3}\\right]$\n(D)[18, 27]";

    /** 3224 原题：选项 (B) 原文是 OCR 错字「3 或」。 */
    private static final String STEM_3224 = "一座 7 层塔共挂了 381 盏灯，且相邻两层中的下一层灯数是上一层灯数的 2 倍，"
            + "则塔的顶层共有灯 （$\\qquad$）\\\\\n(A)1 盏\n(B)3 或\n(C)5 盏\n(D)9 盏";

    /** 3220 原题（节选）：三角函数图像变换的四个叙述式选项。 */
    private static final String STEM_3220 = "已知曲线 $C_{1}: y=\\cos x, C_{2}: y=\\sin \\left(2 x+\\frac{2 \\pi}{3}\\right)$，"
            + "则下面结论正确的是 （$\\qquad$）\\\\\n"
            + "(A)把 $C_{1}$ 上各点的横坐标伸长到原来的 $2$ 倍，纵坐标不变，再向右平移 $\\frac{\\pi}{6}$ 个单位长度\n"
            + "(B)把 $C_{1}$ 上各点的横坐标伸长到原来的 $2$ 倍，纵坐标不变，再向右平移 $\\frac{\\pi}{12}$ 个单位长度\n"
            + "(C)把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍，纵坐标不变，再向右平移 $\\frac{\\pi}{6}$ 个单位长度\n"
            + "(D)把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍，纵坐标不变，再向右平移 $\\frac{\\pi}{12}$ 个单位长度";

    private static final String FILLER = "先把题面条件逐项列出，再按定义逐步推导。".repeat(6);

    private static GateService gateService() {
        GleanProperties props = new GleanProperties();
        props.getGate().setMinConfidence(0.65);
        return new GateService(props);
    }

    private static SedimentDraft draft(String stem, String solution, String finalAnswer) {
        return new SedimentDraft(stem, solution, finalAnswer,
                "按题面条件逐步推导，最后回到选项",
                "只看数字不看写法", "", List.of("函数与导数"),
                new BigDecimal("0.90"), Boolean.FALSE);
    }

    private static GateService.GateRule rule(GateService.GateResult result, String name) {
        return result.report().stream().filter(r -> name.equals(r.rule())).findFirst().orElse(null);
    }

    private static String solution(String body, String answerSection) {
        return "## 分步解析\n" + FILLER + "\n\n## 涉及的考点\n- 函数与导数\n\n## 最终答案\n\n" + answerSection;
    }

    // ————————————————————— 缺陷 E：LaTeX 别名 —————————————————————

    /** 3232：选项 `\frac{1}{9}` vs 答案 `\dfrac{1}{9}` → 同一内容，必须 pass。 */
    @Test
    void dfracAndFracAreSameOption3232() {
        GateService.GateResult result = gateService().evaluate(
                draft(STEM_3232, solution("推导略。", "选 A：$\\dfrac{1}{9}$"), "选 A：$\\dfrac{1}{9}$"), null, null, STEM_3232);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit, "抄了选项内容时该行必须出现");
        assertEquals("pass", hit.result(), "\\dfrac 与 \\frac 是同一写法：" + hit.reason());
    }

    /** 3230：选项含 `\left[ \frac{27}{4}, \frac{64}{3} \right]`，答案含 `\dfrac` 与 `\ ` → 必须 pass。 */
    @Test
    void leftRightAndSpacingAreIgnored3230() {
        GateService.GateResult result = gateService().evaluate(
                draft(STEM_3230, solution("推导略。", "选 C：$\\left[\\dfrac{27}{4},\\ \\dfrac{64}{3}\\right]$"),
                        "选 C：$\\left[\\dfrac{27}{4},\\ \\dfrac{64}{3}\\right]$"), null, null, STEM_3230);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "排版等价写法不应判错：" + hit.reason());
    }

    /** 反例：选项 `\frac{1}{2}`、答案 `\frac{1}{3}` 必须仍 fail（不能因别名归一而放过真不同）。 */
    @Test
    void differentValueStillFails() {
        String stem = "则所求概率是 （$\\qquad$）\\\\\n(A)$\\frac{1}{2}$\n(B)$\\frac{1}{4}$\n(C)$\\frac{1}{8}$\n(D)$\\frac{1}{3}$";
        GateService.GateResult result = gateService().evaluate(
                draft(stem, solution("推导略。", "选 A：$\\dfrac{1}{3}$"), "选 A：$\\dfrac{1}{3}$"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "数值不同必须拦下");
    }

    /** 大小写与全角括号差异不影响判定（判据 3）。 */
    @Test
    void caseAndFullWidthParenthesesAreIgnored() {
        String stem = "下列结论正确的是 （$\\qquad$）\\\\\n（A）$X = 1$\n（B）$X = 2$\n（C）$X = 3$\n（D）$X = 4$";
        GateService.GateResult result = gateService().evaluate(
                draft(stem, solution("推导略。", "选 a：$x=1$"), "选 a：$x=1$"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerOptionConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "大小写与全角括号差异不影响判定：" + hit.reason());
    }

    // ————————————————————— 缺陷 F + §4：字母解析 —————————————————————

    /** 3224：`final_answer = B（3 盏）`、正文 `选 B：3 或` → 字母一致且题面有选项表，必须 pass。 */
    @Test
    void bareLetterWithParenthesisIsParsed3224() {
        GateService.GateResult result = gateService().evaluate(
                draft(STEM_3224, solution("设顶层 $x$ 盏。", "选 B：3 或"), "B（3 盏）"), null, null, STEM_3224);
        GateService.GateRule hit = rule(result, "answerBodyConsistency");
        assertNotNull(hit, "两侧都有答案时必须留一行");
        assertEquals("pass", hit.result(), "字母一致即视为不打架：" + hit.reason());
    }

    /** 反例：`B（3 盏）` 与正文 `选 C：3 或` 字母冲突，必须 fail。 */
    @Test
    void conflictingLetterStillFails() {
        GateService.GateResult result = gateService().evaluate(
                draft(STEM_3224, solution("设顶层 $x$ 盏。", "选 C：3 或"), "B（3 盏）"), null, null, STEM_3224);
        GateService.GateRule hit = rule(result, "answerBodyConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "字母冲突优先于宽松比对");
        assertEquals(Boolean.FALSE, result.passed(), "该规则 fail 时沉淀落 draft");
    }

    /** 3220：正文首段是叙述句，第二段才是 `选 D：…`，`final_answer = 选 D（…）` → 字母一致 → pass。 */
    @Test
    void narrativeAnswerParagraphPassesViaLetter3220() {
        String answerSection = "正确变换为：把 $C_1$ 上各点横坐标缩短为原来的 $\\frac{1}{2}$（纵坐标不变）得 $y=\\cos 2x$，"
                + "再向左平移 $\\frac{\\pi}{12}$ 个单位得 $y=\\cos\\left(2x+\\frac{\\pi}{6}\\right)=\\sin\\left(2x+\\frac{2\\pi}{3}\\right)$。\n\n"
                + "选 D：把 $C_{1}$ 上各点的横坐标伸长到原来的 $\\frac{1}{2}$ 倍, 纵坐标不变, 再把得到的曲线 向右平移 $\\frac{\\pi}{12}$ 个单位长度";
        GateService.GateResult result = gateService().evaluate(
                draft(STEM_3220, solution("化简后再比较四个叙述。", answerSection),
                        "选 D（伸缩倍数 $\\frac{1}{2}$ 与平移量 $\\frac{\\pi}{12}$ 数值吻合）"), null, null, STEM_3220);
        GateService.GateRule hit = rule(result, "answerBodyConsistency");
        assertNotNull(hit);
        assertEquals("pass", hit.result(), "叙述式正确答案不能被判 fail：" + hit.reason());
    }

    /** 判据 F.3：正文出现 `$A=\left\{…\right\}$` 时不能把变量名 A 当答案字母。 */
    @Test
    void variableNameIsNotTreatedAsAnswerLetter() {
        String stem = "已知集合 $A=\\{x \\mid x>1\\}$，则 $A \\cap B$ 的元素个数是 （$\\qquad$）\\\\\n"
                + "(A)$1$\n(B)$2$\n(C)$3$\n(D)$4$";
        String answerSection = "$A=\\left\\{x \\mid x>1\\right\\}$，$B=\\left\\{x \\mid x<4\\right\\}$，故交集非空。";
        GateService.GateResult result = gateService().evaluate(
                draft(stem, solution("先化简集合。", answerSection), "选 C：$3$"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerBodyConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "正文没写选项字母时不能靠变量名判一致：" + hit.reason());
        assertFalse(hit.reason().contains("都指向选项"), "变量名 A 不得被当成答案字母：" + hit.reason());
    }

    /** 题面没有选项表时，字母一致也不足以 pass（§4 的前提条件）。 */
    @Test
    void letterAgreementWithoutOptionTableDoesNotPass() {
        String stem = "求 $\\lim_{x\\to 0}\\dfrac{\\sin 3x}{x}$ 的值。";
        GateService.GateResult result = gateService().evaluate(
                draft(stem, solution("用等价无穷小。", "选 B：$3$"), "B：2"), null, null, stem);
        GateService.GateRule hit = rule(result, "answerBodyConsistency");
        assertNotNull(hit);
        assertEquals("fail", hit.result(), "无选项表时仍按核心文本比：" + hit.reason());
    }
}
