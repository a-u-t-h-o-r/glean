package com.glean.common.util;

/**
 * A119（api-spec v1.29 §3.4）：从解答正文的「## 最终答案」段抽一句短答，供卡片/复习正面展示。
 *
 * <p>纪律：只做字符串处理，**不调模型、不猜**。抽不出（没有答案段、答案段为空、首句超 200 字）一律返回
 * {@code null}，由前端显示「—」，绝不用正文截断伪造。</p>
 */
public final class ShortAnswerExtractor {

    /** 契约 §3.4：`short_answer varchar(200)`。 */
    public static final int MAX_LENGTH = 200;

    private static final String ANSWER_SECTION = "## 最终答案";
    /** 句末标点：中文句号/问号/叹号/分号与换行、以及英文句号后跟空白。 */
    private static final char[] SENTENCE_ENDS = {'。', '！', '？', '；', '\n', '!', '?', ';'};

    private ShortAnswerExtractor() {
    }

    /**
     * 抽取短答。
     *
     * @param solutionMd 解答正文（Markdown）
     * @return 首句短答（选择题已去掉「选 X：」前缀、保留选项原文），抽不出返回 {@code null}
     */
    public static String extract(String solutionMd) {
        if (solutionMd == null || solutionMd.isBlank()) {
            return null;
        }
        String section = answerSection(solutionMd);
        if (section == null) {
            return null;
        }
        String sentence = firstSentence(section);
        if (sentence.isEmpty()) {
            return null;
        }
        String stripped = stripChoicePrefix(sentence);
        if (stripped.isEmpty() || stripped.length() > MAX_LENGTH) {
            return null;
        }
        return stripped;
    }

    /** 「## 最终答案」之后到下一个同级标题或文末。没有该段返回 null。 */
    private static String answerSection(String solutionMd) {
        int start = solutionMd.indexOf(ANSWER_SECTION);
        if (start < 0) {
            return null;
        }
        int bodyStart = start + ANSWER_SECTION.length();
        int next = solutionMd.indexOf("\n## ", bodyStart);
        String body = next < 0 ? solutionMd.substring(bodyStart) : solutionMd.substring(bodyStart, next);
        return body.trim();
    }

    /** 首句：遇句末标点或换行即止；跳过行首的列表符号与加粗星号。 */
    private static String firstSentence(String text) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (isSentenceEnd(ch)) {
                break;
            }
            builder.append(ch);
        }
        return clean(builder.toString());
    }

    private static boolean isSentenceEnd(char ch) {
        for (char end : SENTENCE_ENDS) {
            if (ch == end) {
                return true;
            }
        }
        return false;
    }

    /** 去 Markdown 装饰与空白：`-`/`>`/`*` 前缀、成对的 `**`。 */
    private static String clean(String raw) {
        String value = raw.trim();
        while (!value.isEmpty() && (value.charAt(0) == '-' || value.charAt(0) == '>' || value.charAt(0) == '*'
                || Character.isWhitespace(value.charAt(0)))) {
            value = value.substring(1).trim();
        }
        value = value.replace("**", "").replace("__", "").trim();
        return value;
    }

    /**
     * 选择题：`选 B：$2$` / `选 **B**：$2$` / `选 (B)：$2$` → 只留冒号后的选项原文。
     * 不是「选 X：」形态（含只有字母、没有原文的情况）则保持原句。
     */
    private static String stripChoicePrefix(String sentence) {
        String value = sentence;
        if (!value.startsWith("选")) {
            return value;
        }
        int colon = -1;
        char[] colons = {'：', ':'};
        for (char c : colons) {
            int index = value.indexOf(c);
            if (index > 0) {
                colon = index;
                break;
            }
        }
        if (colon < 0) {
            return value;
        }
        String head = value.substring(0, colon);
        if (head.length() > 12) {
            return value;
        }
        String tail = value.substring(colon + 1).trim();
        // 冒号后必须真有选项原文；只有字母/空格说明模型没抄原文，保留原句交由闸门判定。
        return tail.isEmpty() ? value : tail;
    }
}
