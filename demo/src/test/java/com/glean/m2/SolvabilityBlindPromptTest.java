package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

import com.glean.ai.SolvabilityChecker;

/**
 * A79：可解性复核必须「盲」——只看题面，不看已有解答。
 * 依据：closeout-001 §2.3 A79「复核与解答不一致时以复核为准，但不能让它先读到原解答」。
 */
class SolvabilityBlindPromptTest {

    private static final String QUESTION = "设 $f(x)$ 在 $[0,1]$ 上连续，且 $f(0)=f(1)=-2$，$\\int_0^1 f(x)dx=0$，"
            + "证明存在 $\\xi\\in(0,1)$ 使 $f'(\\xi)-f(\\xi)-\\xi=0$。";

    private String buildPrompt(String questionMd, String subject) throws Exception {
        SolvabilityChecker checker = new SolvabilityChecker(null, new com.glean.ai.PromptRepository(), null, null, null);
        Method m = SolvabilityChecker.class.getDeclaredMethod("buildPrompt", String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(checker, questionMd, subject);
    }

    /** prompt 里必须只有题面，不含任何「待复核解答」段落。 */
    @Test
    void promptCarriesOnlyQuestion() throws Exception {
        String prompt = buildPrompt(QUESTION, "MATH");
        assertTrue(prompt.contains("f(0)=f(1)=-2"), "题面必须在 prompt 里");
        assertFalse(prompt.contains("待复核的解答正文"), "盲复核不得带解答段");
    }

    /** 判据的反向验证：把解答里的特征串塞进题面则应该出现——说明上面的断言确实在比字符串。 */
    @Test
    void promptReflectsStemContent() throws Exception {
        String stemWithMarker = QUESTION + "\n\n（本题特征串：ANSWER-MARKER-42）";
        String prompt = buildPrompt(stemWithMarker, "MATH");
        assertTrue(prompt.contains("ANSWER-MARKER-42"), "题面内容应当被带进 prompt");
    }
}
