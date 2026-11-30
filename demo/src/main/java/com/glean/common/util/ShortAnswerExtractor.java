package com.glean.common.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A119（api-spec v1.29 §3.4）/ todos-038 P3（v1.40 §3.4）：从解答正文的「## 最终答案」段抽一句短答，
 * 供卡片/复习正面展示；有题面时按题型取（选择题取字母、填空/计算取结果、其它取首句）。
 *
 * <p>纪律：只做字符串处理，**不调模型、不做数学等价、不猜**。抽不出（没有答案段、答案段为空、
 * 结果超 200 字、选择题找不到字母）一律返回 {@code null}，由前端显示「—」，绝不用正文截断伪造。</p>
 */
public final class ShortAnswerExtractor {

    /** 契约 §3.4：`short_answer varchar(200)`。 */
    public static final int MAX_LENGTH = 200;

    private static final String ANSWER_SECTION = "## 最终答案";
    /** 句末标点：中文句号/问号/叹号/分号与换行、以及英文句号后跟空白。 */
    private static final char[] SENTENCE_ENDS = {'。', '！', '？', '；', '\n', '!', '?', ';'};

    /** 题型（todos-038 §3.1）。 */
    public enum Kind {
        /** 选择题：题面有选项表。 */
        CHOICE,
        /** 填空题：题面有下划线/空括号/underline。 */
        FILL,
        /** 计算证明题：题面是求值/证明类动词。 */
        CALC,
        /** 其它：维持首句。 */
        OTHER
    }

    /** 选项行：`A.` / `A、` / `A．` / `A)`。 */
    private static final Pattern OPTION_LINE = Pattern.compile("^\\s*([A-D])\\s*[.、．)）]\\s*(.+)$");
    /** 选择题问法（配合选项行一起判定）。 */
    private static final Pattern CHOICE_PROMPT = Pattern.compile("下列|以下|正确的是|不正确的是");
    /** 填空标记。 */
    private static final Pattern BLANK_MARK = Pattern.compile("_{2,}|＿{2,}|（\\s*）|\\(\\s*\\)|\\\\underline\\{");
    /** 计算证明类动词。 */
    private static final Pattern CALC_PROMPT = Pattern.compile("求|计算|化简|证明|解方程|解不等式|极限|积分|导数|微分");

    /** 答案段里的字母：`选 C` / `选 A、C` / `答案：B` / `答案 C,D`。 */
    private static final Pattern ANSWER_LETTERS =
            Pattern.compile("(?:选|答案\\s*[:：]?)\\s*([A-D](?:\\s*[、,，]\\s*[A-D])*)");

    /** 答案段引导词（长的在前，避免「答案」吃掉「答案为」）。 */
    private static final String[] LEADING_WORDS = {
        "最终答案为", "最终得", "所以有", "所以", "答案为", "答案", "结果应为", "结果为", "结果",
        "极限为", "极限是", "应填", "填", "故为", "故", "因此", "因而", "从而", "即", "得", "得到",
        "综上", "可以写成", "写成", "为"
    };

    private ShortAnswerExtractor() {
    }

    /**
     * 兼容入口（无题面）：按「其它」题型取首句，保留「选 X：<原文>」去前缀的既有行为。
     *
     * @param solutionMd 解答正文（Markdown）
     * @return 首句短答，抽不出返回 {@code null}
     */
    public static String extract(String solutionMd) {
        return extract(null, solutionMd);
    }

    /**
     * 抽取短答（按题型）。
     *
     * @param stemMd     题面（可为 null，为 null 时退化为「其它」题型）
     * @param solutionMd 解答正文（Markdown）
     * @return 短答；抽不出返回 {@code null}
     */
    public static String extract(String stemMd, String solutionMd) {
        if (solutionMd == null || solutionMd.isBlank()) {
            return null;
        }
        String section = answerSection(solutionMd);
        if (section == null) {
            return null;
        }
        Kind kind = kindOf(stemMd);
        String value = switch (kind) {
            case CHOICE -> choiceAnswer(stemMd, section);
            case FILL -> filledAnswer(section);
            case CALC -> calcAnswer(section);
            case OTHER -> otherAnswer(section);
        };
        if (value == null || value.isEmpty() || value.length() > MAX_LENGTH) {
            return null;
        }
        return value;
    }

    /**
     * 题型判定（todos-038 §3.1）：判定顺序 CHOICE → FILL → CALC → OTHER。
     *
     * @param stemMd 题面，可为 null
     * @return 题型，判不出返回 {@link Kind#OTHER}
     */
    public static Kind kindOf(String stemMd) {
        if (stemMd == null || stemMd.isBlank()) {
            return Kind.OTHER;
        }
        Map<String, String> options = optionTable(stemMd);
        if (options.size() >= 2 || (!options.isEmpty() && CHOICE_PROMPT.matcher(stemMd).find())) {
            return Kind.CHOICE;
        }
        if (BLANK_MARK.matcher(stemMd).find()) {
            return Kind.FILL;
        }
        if (CALC_PROMPT.matcher(stemMd).find()) {
            return Kind.CALC;
        }
        return Kind.OTHER;
    }

    /** 选择题：先找字母，再拿原文反查选项表；都没有 → null（不猜）。 */
    private static String choiceAnswer(String stemMd, String section) {
        String text = clean(section);
        Matcher matcher = ANSWER_LETTERS.matcher(text);
        if (matcher.find()) {
            Set<Character> letters = new LinkedHashSet<>();
            for (char ch : matcher.group(1).toCharArray()) {
                if (ch >= 'A' && ch <= 'D') {
                    letters.add(ch);
                }
            }
            if (!letters.isEmpty()) {
                return joinLetters(letters);
            }
        }
        Map<String, String> options = optionTable(stemMd);
        if (options.isEmpty()) {
            return null;
        }
        String probe = normalizeText(text);
        List<String> hits = new ArrayList<>();
        for (Map.Entry<String, String> entry : options.entrySet()) {
            String optionText = normalizeText(entry.getValue());
            // 只认「答案段就是这条选项原文」的反查；`contains` 会让 $2$ / $4$ 这类数字互相误命中。
            if (!optionText.isEmpty() && probe.equals(optionText)) {
                hits.add(entry.getKey() + optionText);
            }
        }
        if (hits.size() == 1) {
            return hits.get(0).substring(0, 1);
        }
        return null;
    }

    private static String joinLetters(Set<Character> letters) {
        StringBuilder builder = new StringBuilder();
        for (char ch : letters) {
            if (builder.length() > 0) {
                builder.append('、');
            }
            builder.append(ch);
        }
        return builder.toString();
    }

    /** 填空题：去引导词；有 `=` 取右侧；保留 `$...$`。 */
    private static String filledAnswer(String section) {
        String value = stripLeadingWords(clean(section));
        int eq = value.lastIndexOf('=');
        if (eq >= 0 && eq + 1 < value.length()) {
            value = stripLeadingWords(value.substring(eq + 1).trim());
        }
        return balanceDollars(trimTrailingPunct(value));
    }

    /** 计算题：去引导词后取首句；首句过长且含 `=` 时取最后一个 `=` 右侧的结果。 */
    private static String calcAnswer(String section) {
        String sentence = stripLeadingWords(firstSentence(section));
        if (sentence.length() > MAX_LENGTH) {
            int eq = sentence.lastIndexOf('=');
            if (eq >= 0 && eq + 1 < sentence.length()) {
                sentence = stripLeadingWords(sentence.substring(eq + 1).trim());
            }
        }
        return balanceDollars(trimTrailingPunct(sentence));
    }

    /** 截取 `=` 右侧后可能留下落单的收尾 `$`（如 `$x=3$` → `3$`），奇数个即丢弃。 */
    private static String balanceDollars(String raw) {
        String value = raw;
        while (!value.isEmpty() && value.endsWith("$") && countDollars(value) % 2 != 0) {
            value = value.substring(0, value.length() - 1).trim();
        }
        return value;
    }

    private static int countDollars(String value) {
        int count = 0;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == '$') {
                count++;
            }
        }
        return count;
    }

    /** 其它题型：维持 A119 行为（首句 + 「选 X：」去前缀）。 */
    private static String otherAnswer(String section) {
        String sentence = firstSentence(section);
        if (sentence.isEmpty()) {
            return null;
        }
        return stripChoicePrefix(sentence);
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

    /** 循环剥离答案引导词与句首标点。 */
    private static String stripLeadingWords(String raw) {
        String value = clean(raw);
        boolean changed = true;
        while (changed && !value.isEmpty()) {
            changed = false;
            for (String word : LEADING_WORDS) {
                if (value.startsWith(word)) {
                    value = clean(value.substring(word.length()));
                    changed = true;
                    break;
                }
            }
            if (!changed && !value.isEmpty()) {
                char first = value.charAt(0);
                if (first == '：' || first == ':' || first == '，' || first == ',' || first == '=' || first == ' '|| first == '　') {
                    value = clean(value.substring(1));
                    changed = true;
                }
            }
        }
        return value.trim();
    }

    /** 去句末标点（保留 `$`/`$$` 本身）。 */
    private static String trimTrailingPunct(String raw) {
        String value = raw;
        while (!value.isEmpty()) {
            char last = value.charAt(value.length() - 1);
            if (last == '。' || last == '．' || last == '.' || last == '；' || last == ';' || last == '，'
                    || last == ',' || last == '、' || last == '：' || last == ':') {
                value = value.substring(0, value.length() - 1).trim();
            } else {
                break;
            }
        }
        return value;
    }

    /** 题面选项表：字母 → 选项原文（按出现顺序）。 */
    private static Map<String, String> optionTable(String stemMd) {
        Map<String, String> options = new LinkedHashMap<>();
        if (stemMd == null) {
            return options;
        }
        for (String line : stemMd.split("\\r?\\n")) {
            Matcher matcher = OPTION_LINE.matcher(line);
            if (matcher.matches()) {
                options.putIfAbsent(matcher.group(1), clean(matcher.group(2)));
            }
        }
        return options;
    }

    /** 与答案段比对用的朴素归一化：去 `$`、去反斜杠、压空白。 */
    private static String normalizeText(String raw) {
        return clean(raw).replace("$", "").replace("\\", "").replaceAll("\\s+", "");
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
