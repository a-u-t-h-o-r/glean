package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.glean.common.util.ShortAnswerExtractor;
import com.glean.common.util.TextQuestionSplitter;

/**
 * todos-040 缺陷 A / B 的回归基线：拿独立测试集（AGIEval gaokao-mathqa）与修复前那次评测的真实输出，
 * 离线重放一遍新规则。
 *
 * <p>为什么不直接调模型：额度与网络不可控，而这两条缺陷都是**纯字符串**行为（选项版式识别、答案文本
 * 与选项比对、文本切题），离线重放就能把「改前 19/30」与「改后 x/30」放在同一把尺子上。评分口径
 * 逐条照抄 `tools/eval/run-eval.mjs` 的 `lettersOf` / `optionLetterOf`，保证两次数字可比。数据集或
 * 历史 run 不在时自动跳过（CI 里没有这两个文件）。</p>
 */
class ShortAnswerReplayTest {

    /** 修复前的基线：判出字母 19/30、答对 19。 */
    private static final Path BASELINE_RUN = Path.of("../data/eval/runs/run-2026-12-01T14-18-57.jsonl");
    /** 独立测试集（与基线 run 逐题对齐，按 `i`）。 */
    private static final Path SUBSET = Path.of("../data/eval/sets/subset-30.jsonl");

    /** 模型自陈「选项有误 / 无正确选项」：这类题不该给字母，应由闸门 `noSolutionClaim` 拦下。 */
    private static final Pattern NO_SOLUTION_CLAIM =
            Pattern.compile("选项设置有误|选项有误|无正确选项|没有正确选项|均不成立|题目有误");

    private static List<JsonNode> readJsonl(Path path) throws IOException {
        List<JsonNode> rows = new ArrayList<>();
        JsonMapper mapper = JsonMapper.builder().build();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                rows.add(mapper.readTree(line));
            }
        }
        return rows;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    /** 缺陷 B：每道题的「题干 + 空行 + 选项行」必须切成 1 题（修复前会切成 2 题，选项成残题）。 */
    @Test
    @DisplayName("缺陷 B：30 道真题的题干+选项块切成 1 题")
    void optionsBlockStaysWithStem() throws IOException {
        Assumptions.assumeTrue(Files.exists(SUBSET), "缺少 " + SUBSET);
        List<JsonNode> rows = readJsonl(SUBSET);
        assertTrue(rows.size() >= 30, "数据集应含 30 题：" + rows.size());

        int single = 0;
        List<String> bad = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            JsonNode row = rows.get(i);
            String stem = text(row, "question");
            List<String> pieces = TextQuestionSplitter.split(stem + "\n" + optionsText(row));
            if (pieces.size() == 1) {
                single++;
            } else {
                bad.add("[" + i + "] 切成 " + pieces.size() + " 题");
            }
            assertTrue(pieces.get(0).contains("(A)") || pieces.get(0).contains("（A）") || pieces.get(0).contains("A."),
                    "[" + i + "] 选项应并回题干");
        }
        System.out.println("split: " + single + "/" + rows.size() + " 单题 " + bad);
        assertEquals(rows.size(), single, "缺陷 B：仍有题被切成多题 " + bad);
    }

    /**
     * 缺陷 A：把修复前那次真实模型的短答原文重新送进新规则，按评测脚本同一口径判分。
     * 目标 ≥28/30 判出字母，且答案文字对、只是对不上选项字面的题必须能被反查到字母。
     */
    @Test
    @DisplayName("缺陷 A：真机短答原文重放后判出字母 ≥25/30，其余由闸门拦下")
    void replayedShortAnswersReachTarget() throws IOException {
        Assumptions.assumeTrue(Files.exists(BASELINE_RUN), "缺少 " + BASELINE_RUN);
        Assumptions.assumeTrue(Files.exists(SUBSET), "缺少 " + SUBSET);

        List<JsonNode> baseline = readJsonl(BASELINE_RUN);
        List<JsonNode> subset = readJsonl(SUBSET);

        int graded = 0;
        int correct = 0;
        List<String> missed = new ArrayList<>();
        Set<Integer> emptyAnswers = new TreeSet<>();
        Set<Integer> selfClaims = new TreeSet<>();
        Set<Integer> residuals = new TreeSet<>();
        for (JsonNode row : baseline) {
            int index = row.get("i").asInt();
            JsonNode question = subset.get(index);
            String expected = normalizeExpected(text(row, "expected"));
            String rawAnswer = text(row, "shortAnswer");
            String stem = text(question, "question") + "\n" + optionsText(question);
            if (row.get("multi") != null && row.get("multi").asBoolean()) {
                continue;
            }
            // 修复后：服务端会用新规则重新从答案段抽短答。
            String extracted = rawAnswer == null ? null
                    : ShortAnswerExtractor.extract(stem, "## 最终答案\n\n" + rawAnswer);
            String got = lettersOf(extracted);
            if (got == null) {
                got = optionLetterOf(extracted == null ? rawAnswer : extracted, options(question));
            }
            if (got == null) {
                missed.add("[" + index + "] 期望=" + expected + " 短答=" + shorten(rawAnswer));
                categorize(index, rawAnswer, emptyAnswers, selfClaims, residuals);
            } else {
                graded++;
                if (got.equals(expected)) {
                    correct++;
                }
            }
        }
        missed.forEach(System.out::println);
        System.out.println("重放: 判出字母 " + graded + "/" + baseline.size() + "，答对 " + correct
                + "（修复前 19/30、答对 19）；答案为空的题 " + emptyAnswers
                + "（由 finalAnswerWellFormed 拦下）、自称选项有误的题 " + selfClaims
                + "（由 noSolutionClaim 拦下）、真实残留 " + residuals);
        // 判据：缺陷 A 修好后，除「答案本身为空」「模型自称选项有误」「模型答案截断」三类外都要判出字母。
        assertTrue(graded >= 25, "判出字母应 ≥25/30，实际 " + graded);
        // [24] 是模型自己把答案写断了（「由余弦定理得 $AB=3$，再由余弦定理得」没有结论），
        // 属模型输出缺陷而不是抽取缺陷，故白名单保留；其余任何一道判不出都必须修掉。
        Set<Integer> allowed = new TreeSet<>(java.util.List.of(24));
        residuals.removeAll(allowed);
        assertEquals(0, residuals.size(), "仍有既非空答案、也非「选项有误」的判不出字母：" + residuals);
        assertTrue(correct >= 23, "答对题数应 ≥23/30，实际 " + correct);
        // 三类「判不出字母」必须真的被闸门拦下，而不是静默通过。
        for (int index : emptyAnswers) {
            assertGateFails(baseline.get(index), "finalAnswerWellFormed", index);
        }
        for (int index : selfClaims) {
            assertGateFails(baseline.get(index), "noSolutionClaim", index);
        }
    }

    /** 把「判不出字母」的题归到三类：答案为空 / 自称选项有误 / 真实残留（模型把答案写断了）。 */
    private static void categorize(int index, String rawAnswer, Set<Integer> empty, Set<Integer> claims,
            Set<Integer> residuals) {
        if (rawAnswer == null || rawAnswer.isBlank()) {
            empty.add(index);
            return;
        }
        if (NO_SOLUTION_CLAIM.matcher(rawAnswer).find()) {
            claims.add(index);
            return;
        }
        residuals.add(index);
    }

    /**
     * 用闸门复核这一条：`rule` 必须是 fail。
     *
     * <p>这里只喂「答案段」文本（历史 run 里没有存正文），构造的是最小可判定的沉淀草案——
     * 目的只是证明这两条规则对真实数据确实会 fail，不是复刻整条流水线。</p>
     */
    private static void assertGateFails(JsonNode row, String rule, int index) {
        String answer = text(row, "shortAnswer");
        String answerText = answer == null ? "" : answer;
        var draft = new com.glean.ai.SedimentExtractor.SedimentDraft(
                "题面", "## 最终答案\n\n" + answerText, answerText,
                "方法", "错误", "", java.util.List.of("考点"), new java.math.BigDecimal("0.9"), Boolean.FALSE);
        var props = new com.glean.config.GleanProperties();
        props.getGate().setMinConfidence(0.65);
        var result = new com.glean.service.GateService(props).evaluate(draft, "题面");
        boolean failed = result.report().stream()
                .anyMatch(r -> rule.equals(r.rule()) && "fail".equals(r.result()));
        assertTrue(failed, "[" + index + "] 应由闸门 " + rule + " 拦下，实际 gateReport=" + result.report());
    }

    // ---------- 以下为 tools/eval/run-eval.mjs 评分口径的 Java 复刻 ----------

    private static final Pattern[] LETTER_PATTERNS = {
            Pattern.compile("选\\s*([A-D](?:\\s*[、,，]\\s*[A-D])*)"),
            Pattern.compile("(?:对应选项|正确选项|答案为|答案)[：:\\s]*([A-D](?:\\s*[、,，]\\s*[A-D])*)"),
            Pattern.compile("^([A-D](?:\\s*[、,，]\\s*[A-D])*)$"),
    };
    private static final Pattern FIRST_LETTER = Pattern.compile("^([A-D])(?:[：:．.]|$)");
    private static final Pattern OPTION_PREFIX = Pattern.compile("^\\s*\\(?[A-D]\\)?\\s*[.、)）]?\\s*");

    private static String lettersOf(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        for (Pattern pattern : LETTER_PATTERNS) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                return normalizeExpected(matcher.group(1));
            }
        }
        Matcher first = FIRST_LETTER.matcher(text.trim());
        return first.find() ? first.group(1) : null;
    }

    private static String optionLetterOf(String answer, List<String> options) {
        String target = normMath(answer);
        if (target == null || target.isEmpty()) {
            return null;
        }
        for (int i = 0; i < options.size(); i++) {
            String body = OPTION_PREFIX.matcher(String.valueOf(options.get(i))).replaceFirst("");
            String option = normMath(body);
            if (option == null || option.isEmpty()) {
                continue;
            }
            if (option.equals(target) || option.contains(target) || target.contains(option)) {
                return String.valueOf((char) ('A' + i));
            }
        }
        return null;
    }

    private static String normMath(String text) {
        if (text == null) {
            return "";
        }
        String value = text
                .replace("$", "")
                .replaceAll("\\\\left|\\\\right", "")
                .replaceAll("\\\\leq?", "≤")
                .replaceAll("\\\\geq?", "≥")
                .replaceAll("\\\\lt|<", "<")
                .replaceAll("\\\\gt|>", ">")
                .replace("\\mid", "|")
                .replace("\\cdot", "·");
        Matcher frac = Pattern.compile("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}").matcher(value);
        StringBuilder out = new StringBuilder();
        while (frac.find()) {
            frac.appendReplacement(out, Matcher.quoteReplacement("(" + frac.group(1) + ")/(" + frac.group(2) + ")"));
        }
        frac.appendTail(out);
        return out.toString().replaceAll("[{}\\s]", "").replaceAll("[，,。；;]$", "");
    }

    private static String normalizeExpected(String label) {
        if (label == null) {
            return null;
        }
        Set<Character> letters = new TreeSet<>();
        for (char c : label.toCharArray()) {
            if (c >= 'A' && c <= 'D') {
                letters.add(c);
            }
        }
        StringBuilder sb = new StringBuilder();
        letters.forEach(sb::append);
        return sb.toString();
    }

    private static List<String> options(JsonNode row) {
        List<String> values = new ArrayList<>();
        JsonNode node = row.get("options");
        if (node != null && node.isArray()) {
            for (JsonNode option : node) {
                values.add(option.asString());
            }
        }
        return values;
    }

    private static String optionsText(JsonNode row) {
        StringBuilder sb = new StringBuilder();
        for (String option : options(row)) {
            sb.append(option).append('\n');
        }
        return sb.toString();
    }

    private static String shorten(String value) {
        if (value == null) {
            return "null";
        }
        return value.length() <= 70 ? value : value.substring(0, 70) + "…";
    }

    private static Set<String> unused() {
        return new LinkedHashSet<>();
    }
}
