package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.glean.ai.SolvabilityChecker;

/**
 * A64：逃生舱触发只在结论区、且带共现条件（缺陷 A 的回归防线）。
 * 真题 1594 / 1597 的正文片段直接内联为用例，防止再退化成全文 contains。
 */
class EscapeHatchRulesTest {

    /** 长正文的中段（非结论区）出现局部否定，不应触发。 */
    @Test
    void unSolvableEquationInStepsDoesNotTrigger() {
        String body = "### 第一步：求极限\n若 $f(x)=-1$，则 $\\frac{2}{e^x+1}=2$，即 $e^x=0$，无解；\n"
                + "### 第二步：求另一端\n".concat("正文占位".repeat(80))
                + "\n故端点 $-1,1$ 均为开。值域为 $(-1,1)$，每个中间值都能取到。";
        assertNull(SolvabilityChecker.detectEscapeHatch(body), "分步解析里的『无解』不应触发复核");
    }

    /** 选项分析里的「无法确定」同理（真题 1597）。 */
    @Test
    void unDeterminedInOptionAnalysisDoesNotTrigger() {
        String body = "### 选项分析\n(A) 需要 $f'(1)=2$：由 $g'(1)=f'(0)\\cdot 1=2$ 可得，而 $f'(1)$ 不受约束，无法确定。\n"
                .concat("继续核对其它选项。".repeat(40))
                + "\n结论：只有 $f'(0)$ 被唯一确定，选 (B)。";
        assertNull(SolvabilityChecker.detectEscapeHatch(body));
    }

    /** 结论段明确提出「本题条件不足」并要求补充假设 → 触发。 */
    @Test
    void escapeHatchInFinalSectionTriggers() {
        String body = "## 分步解析\n略。\n\n## 最终答案\n本题条件不足，以下按 $f$ 单调递增的假设求解。";
        SolvabilityChecker.EscapeHit hit = SolvabilityChecker.detectEscapeHatch(body);
        assertNotNull(hit, "结论段声称条件不足应触发");
        assertEquals("条件不足", hit.term());
    }

    /** 结论段指出缺少某个具体条件 → 触发（「缺少…条件」自证）。 */
    @Test
    void missingSpecificConditionInFinalSectionTriggers() {
        String body = "## 分步解析\n略。\n\n## 最终答案\n结论：缺少 $f(0)$ 条件，罗尔定理无法直接使用。";
        SolvabilityChecker.EscapeHit hit = SolvabilityChecker.detectEscapeHatch(body);
        assertNotNull(hit);
    }

    /** 回归：sediment 78（真题 1414）的真实触发不得退化。 */
    @Test
    void realSediment78StillTriggers() {
        String body = "## 分步解析\n略。\n\n# 最终答案\n\n在题面给定条件下结论不成立：命题缺少 \"$f(1)-f(0)=1$\" 这一条件。"
                + "反例 $f(x)=2x$ 在 $[0,1]$ 上可导且 $f'(x)\\equiv 2$，故不存在这样的 $\\xi$。"
                + "若补充条件 $f(1)-f(0)=1$，则由罗尔定理可得。";
        // 注意：锚点是 "## 最终答案"，这里用一个等价的两井号版本确保命中
        String text = body.replace("# 最终答案", "## 最终答案");
        SolvabilityChecker.EscapeHit hit = SolvabilityChecker.detectEscapeHatch(text);
        assertNotNull(hit, "78 的真触发不得退化");
        assertEquals("缺少…条件", hit.term());
    }

    /** 结论区之外的强词不触发：分步里的「条件不足」若不在结论区也不算。 */
    @Test
    void strongTermOutsideConclusionZoneDoesNotTrigger() {
        String body = "### 第一步\n这里先说明条件不足时怎么办。\n".concat("正文占位".repeat(80))
                + "\n## 最终答案\n值域为 $(-1,1)$。";
        assertNull(SolvabilityChecker.detectEscapeHatch(body));
    }
}
