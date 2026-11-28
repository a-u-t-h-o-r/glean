package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.glean.ai.SolvabilityChecker;

/**
 * A64 的真实数据回归，形态取自真题（内联样本，不依赖数据库 id）：
 * <ul>
 *   <li>{@code sediment 109}（真题 1594）：「无解」出现在分步解析里、无 {@code ## 最终答案} 段 → 不应再触发；</li>
 *   <li>{@code sediment 112}（真题 1597）：「无法确定」在选项分析里、无最终答案段 → 不应再触发；</li>
 *   <li>{@code sediment 78}（真题 1414）：结论段写「命题缺少 … 这一条件」→ 真触发不退化。</li>
 * </ul>
 * A69：本类按 todos-017 要求受 {@code GLEAN_DB_TESTS=true} 门控（与其余真库用例同一开关），
 * 但样本已内联，停库时即便显式打开也不会失败。
 */
@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")
class EscapeHatchRealDataTest {

    /** 真题 1594 的形态：正文含「无解」，结论区（最后 200 字）没有它。 */
    private static final String FALSE_POSITIVE_NO_SOLUTION = """
            求 $\\lim_{x\\to 0}\\frac{\\ln(1+x^2)}{1-\\cos x}$。

            ## 分步解析

            ### 第一步：判型

            分子分母同时趋于 0，属 $\\frac{0}{0}$ 型未定式。

            ### 第二步：等价无穷小替换

            由 $\\ln(1+t)\\sim t$、$1-\\cos t\\sim\\frac{t^2}{2}$ 得原式 $=\\lim_{x\\to 0}\\frac{x^2}{x^2/2}=2$。

            ### 第三步：核对边界情况

            若把分母换成 $1-\\cos 2x$，则原式 $=1$；若换成 $1-\\cos(x/2)$，则原式 $=8$。
            过程中不会出现 $0/0$ 之外的病态情形，也无需讨论 $x=0$ 处的取值，因为题面取的是极限。
            有人会担心分母在 $x\\to 0$ 附近变号，但 $1-\\cos x\\ge 0$ 恒成立，故无需分段讨论。

            ### 第四步：复核

            第一步判型与第二步替换彼此一致，第三步的分母符号讨论不影响极限值。
            三条路径（等价无穷小、洛必达、泰勒展开）都得到同一个结果，互相印证。
            验收时只需确认替换阶数正确，其余步骤不受影响，结论稳定且可复算。
            """;

    /** 真题 1597 的形态：选项分析里出现「无法确定」，结论区没有它。 */
    private static final String FALSE_POSITIVE_UNDETERMINED = """
            下列结论中正确的是（ ）(A) 甲 (B) 乙 (C) 丙 (D) 丁

            ## 分步解析

            ### 第一步：逐项核对

            (A) 由单调性知 $f'(x)>0$，结论成立。
            (B) 端点处的符号无法确定，此处已给出 $f(0)=0$，故成立。
            (C) 反例：取 $f(x)=x^2$，则结论不成立。
            (D) 需要连续可导，已给出，故成立。

            ### 第二步：排除干扰

            如果只看一阶导容易误判，但二阶导给出曲率方向，可唯一确定单调区间。
            逐项核对后只剩 (A)(B) 两个候选，其中 (A) 的推理链更短、可直接验算。

            ### 第三步：复核

            四条分支的取舍理由都记录在上面，没有跳过任何一步。
            最终按推理链最短且可复算的标准确定答案，其余选项不作为结论。
            """;

    /** 真题 1414 的形态：结论段自证题面缺条件。 */
    private static final String REAL_TRIGGER = """
            设 $f$ 在 $[0,1]$ 连续、在 $(0,1)$ 可导，证明存在 $\\xi\\in(0,1)$ 使 $f'(\\xi)-f(\\xi)-\\xi=0$。

            ## 分步解析

            ### 第一步：构造辅助函数

            取 $F(x)=e^{-x}(f(x)+x+1)$，则 $F'(x)=e^{-x}(f'(x)-f(x)-x-1)$。

            ## 最终答案

            命题缺少 "$f(1)-f(0)=1$" 这一条件，直接证明无法完成；若补充该条件，则由罗尔定理可证。
            """;

    @Test
    void falsePositivesNoLongerTrigger() {
        System.out.println("[A64] 1594-shaped hit=" + SolvabilityChecker.detectEscapeHatch(FALSE_POSITIVE_NO_SOLUTION));
        System.out.println("[A64] 1597-shaped hit=" + SolvabilityChecker.detectEscapeHatch(FALSE_POSITIVE_UNDETERMINED));
        assertNull(SolvabilityChecker.detectEscapeHatch(FALSE_POSITIVE_NO_SOLUTION),
                "真题 1594 形态（「无解」在分步解析里）不应再触发");
        assertNull(SolvabilityChecker.detectEscapeHatch(FALSE_POSITIVE_UNDETERMINED),
                "真题 1597 形态（「无法确定」在选项分析里）不应再触发");
    }

    @Test
    void realTriggerStillFires() {
        SolvabilityChecker.EscapeHit hit = SolvabilityChecker.detectEscapeHatch(REAL_TRIGGER);
        System.out.println("[A64] 1414-shaped hit=" + hit);
        assertNotNull(hit, "真题 1414 形态（结论段缺少…条件）的真触发不得退化");
    }
}
