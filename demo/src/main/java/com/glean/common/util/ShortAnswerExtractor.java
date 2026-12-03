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

    /** 选项行：`A.` / `A、` / `A．` / `A)` / `(A)` / `（A）`（todos-040 缺陷 A：AGIEval 全用 `(A)$…$`）。 */
    private static final Pattern OPTION_LINE =
            Pattern.compile("^\\s*[(（]?\\s*([A-D])\\s*[)）.、．]\\s*(.+)$");
    /** 选项标记（不依赖换行）：四个选项挤在同一行时按标记切段。 */
    private static final Pattern OPTION_MARKER =
            Pattern.compile("[(（]\\s*([A-D])\\s*[)）]|(?:^|[\\n\\s])([A-D])\\s*[.、．]");
    /** 分数（数学归一化用）：`\frac{a}{b}` → `(a)/(b)`；`\dfrac`/`\tfrac`/`\cfrac` 先视为 `\frac`。 */
    private static final Pattern FRAC = Pattern.compile("\\\\[dtc]?frac\\{([^{}]*)\\}\\{([^{}]*)\\}");
    /** 排版类命令（`\,` `\;` `\!` `\ ` `\quad` `\qquad`）：数学上无意义，比对前删掉。 */
    private static final Pattern TEX_SPACING = Pattern.compile("\\\\[,;! ]|\\\\q?quad");
    /** 答案段里点名了选项：`与选项 (B) 一致` / `选项B` —— 模型常用这种说法代替「选 B」。 */
    private static final Pattern ANSWER_OPTION_REF = Pattern.compile("选项\\s*[(（]?\\s*([A-D])");
    /** 行内/行间公式片段：`$…$`、`\\(…\\)`、`\\[…\\]`（答案的「真正内容」常只占其中一段）。 */
    private static final Pattern MATH_SPAN =
            Pattern.compile("\\$([^$]{1,200})\\$|\\\\\\((.{1,200}?)\\\\\\)|\\\\\\[(.{1,200}?)\\\\\\]");
    /** 纯数值（含小数与负号）：只有这种候选才允许走「数值 + 噪音后缀」的宽松对齐。 */
    private static final Pattern NUMERIC_FORM = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    /** 选择题问法（配合选项行一起判定）。 */
    private static final Pattern CHOICE_PROMPT = Pattern.compile("下列|以下|正确的是|不正确的是");
    /** 填空标记。 */
    private static final Pattern BLANK_MARK = Pattern.compile("_{2,}|＿{2,}|（\\s*）|\\(\\s*\\)|\\\\underline\\{");
    /** 计算证明类动词。 */
    private static final Pattern CALC_PROMPT = Pattern.compile("求|计算|化简|证明|解方程|解不等式|极限|积分|导数|微分");

    /** 答案段里的字母：`选 C` / `选 A、C` / `答案：B` / `答案 C,D`。 */
    private static final Pattern ANSWER_LETTERS =
            Pattern.compile("(?:选|答案\\s*[:：]?)\\s*([A-D](?:\\s*[、,，]\\s*[A-D])*)");

    /**
     * todos-042 缺陷 F（与 `GateService.ANSWER_LETTER` 同一口径）：`final_answer` 不一定带「选 X」前缀。
     * 真机 3243 写的是 `(D)$\frac{28\sqrt{2}}{3}$`、其它样本写 `B（3 盏）` / `B．3 盏`——
     * 不认这些前缀就抽不出字母，短答只能留空。
     */
    private static final Pattern ANSWER_LETTER_PREFIX =
            Pattern.compile("^\\s*[(（]\\s*([A-D])\\s*[)）]|^\\s*([A-D])\\s*[：:．.、]|^\\s*([A-D])\\s*[（(]");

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
        // todos-042 缺陷 F：没有「选 X」前缀的写法（真机 3243 的 `(D)$…$`、3224 的 `B（3 盏）`）。
        Matcher prefix = ANSWER_LETTER_PREFIX.matcher(text);
        if (prefix.find()) {
            for (int group = 1; group <= prefix.groupCount(); group++) {
                if (prefix.group(group) != null) {
                    return prefix.group(group);
                }
            }
        }
        // todos-040：模型也常用「…，与选项 (B) 一致」这种说法点名选项。
        Matcher optionRef = ANSWER_OPTION_REF.matcher(text);
        if (optionRef.find()) {
            return optionRef.group(1);
        }
        Map<String, String> options = optionTable(stemMd);
        if (options.isEmpty()) {
            return null;
        }
        // todos-040 缺陷 A：只认「整段等于选项原文」会让「答案是算式/带推导的结果」全部落空，
        // 这里再拿答案段里的若干候选片段（末尾等号右侧、按标点切出的片段）与选项做归一化比对，
        // 仍然要求**唯一命中**才算数——同时命中两项就返回 null，不猜。
        Set<Character> matched = new LinkedHashSet<>();
        for (String candidate : answerCandidates(text)) {
            for (Map.Entry<String, String> entry : options.entrySet()) {
                if (matchesOption(candidate, entry.getValue())) {
                    matched.add(entry.getKey().charAt(0));
                }
            }
        }
        if (matched.size() == 1) {
            return String.valueOf(matched.iterator().next());
        }
        return null;
    }

    /** 答案段里的候选片段：整段、末尾 `=` 右侧、按中文标点切出的各片段（保持原文，归一化交给 matchesOption）。 */
    private static List<String> answerCandidates(String text) {
        Set<String> candidates = new LinkedHashSet<>();
        addCandidate(candidates, text);
        int eq = text.lastIndexOf('=');
        if (eq >= 0 && eq + 1 < text.length()) {
            addCandidate(candidates, text.substring(eq + 1));
        }
        int lastEq = text.lastIndexOf("\\equiv");
        if (lastEq >= 0 && lastEq + 6 < text.length()) {
            addCandidate(candidates, text.substring(lastEq + 6));
        }
        for (String piece : text.split("[，,；;。]")) {
            addCandidate(candidates, piece);
        }
        // 「$b\in(…)$」「所成角为 $…$」这类写法：真正与选项对齐的是关系词右侧的那段。
        for (String marker : new String[] {"\\in", "=", "为", "是"}) {
            int at = text.lastIndexOf(marker);
            if (at > 0 && at + marker.length() < text.length()) {
                addCandidate(candidates, text.substring(at + marker.length()));
            }
        }
        // 答案常写成「……余弦为 $-\dfrac{\sqrt3}{2}$，取锐角后所成角为 $\dfrac{\pi}{6}$」：
        // 真正与选项对齐的是某个公式片段，所以把每段行内公式（含其 `=` 右侧）也作为候选。
        Matcher math = MATH_SPAN.matcher(text);
        while (math.find()) {
            String span = math.group(1) != null ? math.group(1)
                    : math.group(2) != null ? math.group(2) : math.group(3);
            addCandidate(candidates, span);
            if (span != null) {
                int spanEq = span.lastIndexOf('=');
                if (spanEq >= 0 && spanEq + 1 < span.length()) {
                    addCandidate(candidates, span.substring(spanEq + 1));
                }
            }
        }
        return new ArrayList<>(candidates);
    }

    private static void addCandidate(Set<String> candidates, String value) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (!trimmed.isEmpty() && trimmed.length() <= 120) {
            candidates.add(trimmed);
        }
    }

    /**
     * 候选片段与选项原文是否等价：算两种「宽松形态」，任一相等即算命中。
     *
     * <p>为什么不能只做一次朴素归一化：模型的答案与题面选项常在同一处写法不同——
     * `\dfrac{\sqrt{30}}{10}` vs `\frac{\sqrt{30}}{10}`、`\sqrt2` vs `\sqrt{2}`、`\ ` 与 `,` 混用。
     * 形态一直接抹掉分式命令与括号（同写法必然对齐），形态二把不嵌套的分式改写成 `a/b`
     * （处理「答案写 2/3、选项写 \frac{2}{3}」）。两种形态都不做数值计算，仍然要求唯一命中。</p>
     */
    private static boolean matchesOption(String candidate, String optionText) {
        Set<String> candidateForms = looseForms(candidate);
        Set<String> optionForms = looseForms(optionText);
        for (String form : candidateForms) {
            if (optionForms.contains(form)) {
                return true;
            }
        }
        // 数据集的选项偶有 OCR 噪声（实测 subset-30 [16] 选项写成「3 或」而正确值是 3）：
        // 纯数值答案允许与「数值 + 无数字后缀」的选项对齐。要求不带数字的后缀，避免 1 命中 12。
        for (String form : candidateForms) {
            if (!NUMERIC_FORM.matcher(form).matches()) {
                continue;
            }
            for (String option : optionForms) {
                if (option.startsWith(form) && !option.substring(form.length()).matches(".*\\d.*")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<String> looseForms(String raw) {
        Set<String> forms = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            return forms;
        }
        String trimmed = trimDelimiters(raw);
        forms.add(squeeze(trimmed.replaceAll("\\\\[dtc]?frac", "")));
        String slashed = trimmed;
        for (int round = 0; round < 4; round++) {
            Matcher matcher = FRAC.matcher(slashed);
            if (!matcher.find()) {
                break;
            }
            StringBuilder sb = new StringBuilder();
            do {
                matcher.appendReplacement(sb,
                        Matcher.quoteReplacement(matcher.group(1) + "/" + matcher.group(2)));
            } while (matcher.find());
            matcher.appendTail(sb);
            slashed = sb.toString();
        }
        forms.add(squeeze(slashed));
        forms.remove("");
        return forms;
    }

    /**
     * 去掉包裹公式的 LaTeX 定界符与行内 `$`：`\)`、`\]`、`\(`、`\[` 与首尾的 `$`。
     * 只动定界符，不动 `(`/`)` 本身——区间答案 `(-1,3)` 与选项必须保持可比较。
     */
    private static String trimDelimiters(String raw) {
        String value = raw.replaceAll("\\\\[()\\[\\]]", "");
        return value.replaceAll("^\\$|\\$$", "").trim();
    }

    /** 宽松收紧：去排版命令、`\le`/`\ge` 统一成符号、去 `$`、反斜杠、大括号与空白。 */
    private static String squeeze(String raw) {
        // 逐字符删除更安全：`[{}$\s]` 这种字符类里转义容易把 `\sqrt` 的 `s` 也吃掉（实测 `sqrt2` 变 `qrt2`）。
        String value = TEX_SPACING.matcher(raw).replaceAll("")
                .replace("\\left", "").replace("\\right", "")
                .replace("\\leq", "≤").replace("\\le", "≤")
                .replace("\\geq", "≥").replace("\\ge", "≥")
                .replace("\\mid", "|")
                .replace("\\cdot", "·");
        value = value.replaceAll("\\\\[dtc]?frac", "")
                .replace("$", "").replace("{", "").replace("}", "").replace("\\", "");
        return value.replaceAll("\\s+", "");
    }

    /** 数学归一化：去 `\left`/`\right`、`\frac{a}{b}` → `(a)/(b)`、去 `{}` 与空白、`\le`/`\ge` 转符号。 */
    private static String normalizeMath(String raw) {
        String value = TEX_SPACING.matcher(raw)
                .replaceAll("")
                .replace("\\left", "")
                .replace("\\right", "")
                .replace("\\leq", "≤").replace("\\le", "≤")
                .replace("\\geq", "≥").replace("\\ge", "≥")
                .replace("\\mid", "|")
                .replace("\\cdot", "·");
        Matcher frac = FRAC.matcher(value);
        StringBuilder out = new StringBuilder();
        while (frac.find()) {
            frac.appendReplacement(out, "(" + frac.group(1) + ")/(" + frac.group(2) + ")");
        }
        frac.appendTail(out);
        return out.toString().replace("{", "").replace("}", "").replaceAll("\\s+", "");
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

    /** 题面选项表：字母 → 选项原文（按出现顺序）。行式解析不足两项时退回按标记切段。 */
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
        if (options.size() >= 2) {
            return options;
        }
        // todos-040 缺陷 A 的兜底：`(A)$x$ (B)$y$` 四个选项挤在同一行时，行式正则整行只算一项。
        Map<String, String> byMarker = optionTableByMarker(stemMd);
        return byMarker.size() > options.size() ? byMarker : options;
    }

    /** 按标记切段：每个选项从标记后到下一个标记前（与 GateService 的口径一致）。 */
    private static Map<String, String> optionTableByMarker(String stemMd) {
        Map<String, String> options = new LinkedHashMap<>();
        List<String> letters = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> textStarts = new ArrayList<>();
        Matcher matcher = OPTION_MARKER.matcher(stemMd);
        while (matcher.find()) {
            String letter = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (!letters.isEmpty() && letters.get(letters.size() - 1).equals(letter)) {
                continue;
            }
            letters.add(letter);
            starts.add(matcher.start());
            textStarts.add(matcher.end());
        }
        for (int i = 0; i < letters.size(); i++) {
            int from = textStarts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : stemMd.length();
            if (from >= to) {
                continue;
            }
            String body = clean(stemMd.substring(from, to));
            if (!body.isEmpty()) {
                options.putIfAbsent(letters.get(i), body);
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
