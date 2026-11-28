package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.glean.common.util.ShortAnswerExtractor;

/**
 * A119（api-spec v1.29 §3.4）：`question.short_answer` 的抽取规则。
 *
 * <p>契约只说「由服务端从 final_answer 抽取首句，抽不出即 null，不猜、不再调模型」，
 * 所以这里只测纯字符串行为：有答案段/无答案段、去 Markdown 装饰、选择题去前缀、超长丢弃。</p>
 */
class ShortAnswerExtractorTest {

    @Test
    void takesFirstSentenceOfAnswerSection() {
        String md = "## 分步解析\n\n先求导。\n\n## 最终答案\n\n$S=2$。因此三角形面积为 2。\n\n## 来源\n\n无";
        assertEquals("$S=2$", ShortAnswerExtractor.extract(md));
    }

    @Test
    void stripsChoicePrefixButKeepsOptionText() {
        // A76 的「选 X：原文」格式：short_answer 只要原文部分，不含「选 X：」。
        assertEquals("$2$", ShortAnswerExtractor.extract("## 最终答案\n\n选 **B**：$2$。"));
        assertEquals("$2$", ShortAnswerExtractor.extract("## 最终答案\n\n选 B：$2$"));
    }

    @Test
    void keepsOriginalSentenceWhenChoiceBodyIsEmpty() {
        // 「选 B：」后面没有原文时不能把答案吞成空串 → 保留原句（宁可带冒号也不要空）。
        assertEquals("选 B：", ShortAnswerExtractor.extract("## 最终答案\n\n选 B："));
    }

    @Test
    void returnsNullWithoutAnswerSection() {
        assertNull(ShortAnswerExtractor.extract("## 分步解析\n\n只有过程没有结论。"));
        assertNull(ShortAnswerExtractor.extract(""));
        assertNull(ShortAnswerExtractor.extract(null));
    }

    @Test
    void returnsNullWhenTooLong() {
        String longAnswer = "长".repeat(ShortAnswerExtractor.MAX_LENGTH + 1);
        assertNull(ShortAnswerExtractor.extract("## 最终答案\n\n" + longAnswer));
    }

    @Test
    void keepsAnswerAtBoundary() {
        String exact = "答".repeat(ShortAnswerExtractor.MAX_LENGTH);
        String extracted = ShortAnswerExtractor.extract("## 最终答案\n\n" + exact);
        assertEquals(ShortAnswerExtractor.MAX_LENGTH, extracted.length());
        assertTrue(extracted.startsWith("答"));
    }
}
