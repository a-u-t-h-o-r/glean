package com.glean.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.glean.ai.SedimentExtractor.SedimentDraft;
import com.glean.ai.SolvabilityChecker;
import com.glean.config.GleanProperties;

/**
 * 质量闸门（api-spec §3.7 `gate_report` = `{rule, result, reason}` 数组；backend-guide §5 `glean.gate.min-confidence`）。
 * 通过 → sediment.status='pending'（等用户确认）；未通过 → 'draft'（进待定区 GET /api/sediments/pending）。
 * 闸门只决定状态，不拒收：沉淀始终落库，便于用户修正后确认。
 */
@Service
public class GateService {

    private static final Logger log = LoggerFactory.getLogger(GateService.class);

    /** A76 口径 68：规则必须打命中计数（未命中/不适用的原因也要留痕）。 */
    private static final AtomicLong OPTION_CONSISTENCY_SKIPPED = new AtomicLong();

    public record GateRule(String rule, String result, String reason) {
    }

    public record GateResult(boolean passed, List<GateRule> report) {
    }

    private final GleanProperties props;

    public GateService(GleanProperties props) {
        this.props = props;
    }

    public GateResult evaluate(SedimentDraft draft, String followupChain) {
        return evaluate(draft, followupChain, null, null);
    }

    public GateResult evaluate(SedimentDraft draft, String followupChain,
            SolvabilityChecker.SolvabilityResult solvability) {
        return evaluate(draft, followupChain, solvability, null);
    }

    /**
     * A56：可解性复核结果可选。仅在复核过（solvability != null）时追加第五行，
     * 普通题仍是四行（api-spec v1.14：solvability 为可选规则）。
     * 语义：solvable=false（题面确实不足）→ pass（不惩罚模型）；solvable=true（题有解而解答说没解）→ fail。
     * A65：题面含选项时追加第六行 answerUniqueness（确定性判定，不调用模型；不适用则整条不出现）。
     * v1.20 改名：原规则名 optionCheck 与 message.quality.optionCheck（三重自检·选项回代）撞名，闸门侧改用 answerUniqueness。
     */
    public GateResult evaluate(SedimentDraft draft, String followupChain,
            SolvabilityChecker.SolvabilityResult solvability, String questionMd) {
        BigDecimal threshold = BigDecimal.valueOf(props.getGate().getMinConfidence());
        List<GateRule> report = new ArrayList<>();

        BigDecimal confidence = draft.confidence();
        if (confidence == null) {
            report.add(new GateRule("confidence", "fail", "模型未给出置信度"));
        } else if (confidence.compareTo(threshold) < 0) {
            report.add(new GateRule("confidence", "fail",
                    "置信度 " + confidence.toPlainString() + " 低于阈值 " + threshold.toPlainString()));
        } else {
            report.add(new GateRule("confidence", "pass", "置信度 " + confidence.toPlainString()));
        }

        String solution = draft.solutionMd() == null ? "" : draft.solutionMd();
        if (solution.length() < 80) {
            report.add(new GateRule("solutionDepth", "fail", "解析正文过短（" + solution.length() + " 字），疑似省步骤"));
        } else {
            report.add(new GateRule("solutionDepth", "pass", "解析正文 " + solution.length() + " 字"));
        }

        if (draft.methodMd() == null || draft.methodMd().isBlank()) {
            report.add(new GateRule("methodPresent", "fail", "缺少可迁移的方法/套路描述"));
        } else {
            report.add(new GateRule("methodPresent", "pass", "方法描述已给出"));
        }

        boolean hasFollowup = followupChain != null && !followupChain.isBlank();
        if (draft.errorCauseMd() != null && !draft.errorCauseMd().isBlank() && !hasFollowup) {
            report.add(new GateRule("errorCauseEvidence", "fail", "错因无学生原话依据（追问链为空）"));
        } else {
            report.add(new GateRule("errorCauseEvidence", "pass", "错因依据合规"));
        }

        appendSolvability(report, solvability);
        appendAnswerUniqueness(report, draft, questionMd);
        appendAnswerOptionConsistency(report, draft, questionMd);
        appendNoSolutionClaim(report, draft);
        // A135（v1.38）：答案自身的形态与一致性 —— 这两条拦的是「正文算对、答案段写坏、final_answer 又是第三个数」
        appendFinalAnswerWellFormed(report, draft);
        appendAnswerBodyConsistency(report, draft);

        boolean passed = report.stream().allMatch(rule -> "pass".equals(rule.result()));
        return new GateResult(passed, report);
    }

    /** A56 第五行：仅在复核过时追加。 */
    private void appendSolvability(List<GateRule> report, SolvabilityChecker.SolvabilityResult solvability) {
        if (solvability == null) {
            return;
        }
        String detail = solvability.reason() == null || solvability.reason().isBlank()
                ? ""
                : "：" + solvability.reason().trim();
        if (solvability.solvable()) {
            report.add(new GateRule("solvability", "fail", "解答声称条件不足，但复核认为题面条件已足够" + detail));
        } else {
            report.add(new GateRule("solvability", "pass", "复核确认题面条件确实不足（属题面问题）" + detail));
        }
    }

    /** A65 第 1 条：题面选项标记（≥2 个不同字母才算选择题）。 */
    private static final Pattern OPTION_MARKER = Pattern.compile("[(（]\\s*([A-D])\\s*[)）]");

    /** A65 第 3 条：多选信号（命中即豁免）。 */
    private static final List<String> MULTI_SELECT_HINTS = List.of("多选", "多选题", "多项选择", "至少两项", "正确的有",
            "选错不得分");

    /** A65 第 2 条：答案定位锚点。 */
    private static final List<String> ANSWER_HINTS = List.of("正确的是", "答案", "选项");

    private static final String FINAL_SECTION = "## 最终答案";

    private static final int ANSWER_TAIL_CHARS = 100;

    /**
     * A65：确定性「答案唯一性」检查。不调用模型；不适用（无选项 / 定位不到答案字母）时整条不出现。
     * 判定语义：答案字母数 ≥2 且无多选信号 → fail（指向答案本身，落 draft）；否则 pass。
     * v1.20：规则名由 optionCheck 改为 answerUniqueness（与 message.quality.optionCheck 撞名）。
     */
    private void appendAnswerUniqueness(List<GateRule> report, SedimentDraft draft, String questionMd) {
        if (questionMd == null || questionMd.isBlank()) {
            return;
        }
        Set<String> stemLetters = letters(questionMd);
        if (stemLetters.size() < 2) {
            return;
        }
        String answerZone = answerZone(draft);
        Set<String> answerLetters = letters(answerZone);
        if (answerLetters.isEmpty()) {
            return;
        }
        String joined = String.join("、", answerLetters);
        if (answerLetters.size() >= 2) {
            String multiText = questionMd + "\n" + answerZone;
            boolean multiSelect = MULTI_SELECT_HINTS.stream().anyMatch(multiText::contains);
            if (multiSelect) {
                report.add(new GateRule("answerUniqueness", "pass",
                        "题面/解答含多选信号，答案给出 " + answerLetters.size() + " 个选项（" + joined + "）"));
            } else {
                report.add(new GateRule("answerUniqueness", "fail",
                        "单选题给出 " + answerLetters.size() + " 个选项（" + joined + "），请确认是否漏看「多选」或答案有误"));
            }
        } else {
            report.add(new GateRule("answerUniqueness", "pass", "答案唯一：" + joined));
        }
    }

    private static Set<String> letters(String text) {
        Set<String> found = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return found;
        }
        Matcher matcher = OPTION_MARKER.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    /** A65 第 2 条：优先 `## 最终答案` 段，其次抽取出的 finalAnswer，最后取锚点后 100 字。 */
    private static String answerZone(SedimentDraft draft) {
        String solution = draft.solutionMd() == null ? "" : draft.solutionMd();
        int idx = solution.indexOf(FINAL_SECTION);
        if (idx >= 0) {
            return solution.substring(idx);
        }
        String finalAnswer = draft.finalAnswer() == null ? "" : draft.finalAnswer();
        if (!finalAnswer.isBlank()) {
            return finalAnswer;
        }
        int anchor = -1;
        for (String hint : ANSWER_HINTS) {
            anchor = Math.max(anchor, solution.lastIndexOf(hint));
        }
        if (anchor < 0) {
            return "";
        }
        return solution.substring(anchor, Math.min(solution.length(), anchor + ANSWER_TAIL_CHARS));
    }

    // ————————————————————— A76：答案与选项原文一致性 —————————————————————

    /** 选项标记：`(A)` / `（A）` / 行首或空白后的 `A.` `A、` `A．`。 */
    private static final Pattern OPTION_ANY_MARKER = Pattern
            .compile("[(（]\\s*([A-D])\\s*[)）]|(?:^|[\\n\\s])([A-D])\\s*[.、．]");

    /** 答案里的选择字母：`选 B` / `选 **C**` / `选 (D)`。大小写不敏感（todos-042 判据 3）。 */
    private static final Pattern CHOICE_LETTER = Pattern.compile("(?i)选\\s*\\**\\s*[（(]?\\s*([A-D])\\s*[)）]?");

    /** 新格式：`选 B：<选项原文>`。 */
    private static final Pattern VERBATIM_ANSWER = Pattern
            .compile("(?i)选\\s*\\**\\s*[（(]?\\s*([A-D])\\s*[)）]?\\**\\s*[：:]\\s*(.{1,300})");

    /**
     * A76 第 7 值：`answerOptionConsistency`（确定性，不调用模型）。
     * 只读 `final_answer` 列（P4 的 finalAnswer 字段），不读 solution_md——真实数据里 solution_md 根本不含答案段。
     * 判定：新格式「选 X：原文」→ 逐字比对；旧格式「…，选 X」→ 用答案内容反查选项表，对得上字母才算核对成功。
     * 核对不了（没写选项 / 没写「选 X」/内容与任一选项都对不上）→ **整条不出现**，并打计数日志（口径 68）。
     */
    private void appendAnswerOptionConsistency(List<GateRule> report, SedimentDraft draft, String questionMd) {
        if (!ruleEnabled("answerOptionConsistency")) {
            return;
        }
        Map<String, String> options = optionTable(questionMd);
        if (options.size() < 2) {
            skipConsistency("题面里没有 A–D 选项表");
            return;
        }
        String answer = draft.finalAnswer() == null ? "" : draft.finalAnswer().trim();
        if (answer.isBlank()) {
            skipConsistency("final_answer 为空");
            return;
        }
        Matcher verbatim = VERBATIM_ANSWER.matcher(answer);
        if (verbatim.find()) {
            String letter = verbatim.group(1).toUpperCase(Locale.ROOT);
            String original = options.get(letter);
            if (original == null) {
                skipConsistency("答案选的字母 " + letter + " 不在选项表里");
                return;
            }
            if (sameOptionText(verbatim.group(2), original)) {
                report.add(new GateRule("answerOptionConsistency", "pass",
                        "选 " + letter + " 与选项原文一致（" + shorten(original) + "）"));
            } else {
                report.add(new GateRule("answerOptionConsistency", "fail",
                        "所选字母 " + letter + " 的原文是「" + shorten(original) + "」，而答案写的是「"
                                + shorten(verbatim.group(2)) + "」，字母与原文不一致"));
            }
            return;
        }
        Matcher choice = CHOICE_LETTER.matcher(answer);
        if (!choice.find()) {
            skipConsistency("答案没有写「选 X」");
            return;
        }
        String letter = choice.group(1).toUpperCase(Locale.ROOT);
        String content = normalizeOptionText(answer.substring(0, choice.start()));
        if (content.length() < 6) {
            skipConsistency("答案里没有可核对的选项内容（只有字母）");
            return;
        }
        String matched = null;
        for (Map.Entry<String, String> entry : options.entrySet()) {
            String optionText = normalizeOptionText(entry.getValue());
            if (optionText.length() >= 6 && (content.contains(optionText) || optionText.contains(content))) {
                matched = entry.getKey();
                break;
            }
        }
        if (matched == null) {
            skipConsistency("答案内容与任一选项原文都对不上（旧格式无法核对）");
            return;
        }
        if (matched.equals(letter)) {
            report.add(new GateRule("answerOptionConsistency", "pass",
                    "选 " + letter + " 与选项原文一致（" + shorten(options.get(letter)) + "）"));
        } else {
            report.add(new GateRule("answerOptionConsistency", "fail",
                    "答案内容对应选项 " + matched + "「" + shorten(options.get(matched)) + "」，但字母写的是 " + letter
                            + "「" + shorten(options.get(letter)) + "」，字母与原文不一致"));
        }
    }

    private void skipConsistency(String reason) {
        long count = OPTION_CONSISTENCY_SKIPPED.incrementAndGet();
        log.info("gate rule skipped: answerOptionConsistency reason={} skippedTotal={}", reason, count);
    }

    /** 段落切分：每个选项从其标记后到下一个标记前。 */
    private static Map<String, String> optionTable(String questionMd) {
        Map<String, String> table = new LinkedHashMap<>();
        if (questionMd == null || questionMd.isBlank()) {
            return table;
        }
        List<String> found = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> textStarts = new ArrayList<>();
        Matcher matcher = OPTION_ANY_MARKER.matcher(questionMd);
        while (matcher.find()) {
            String letter = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            found.add(letter);
            starts.add(matcher.start());
            textStarts.add(matcher.end());
        }
        for (int i = 0; i < found.size(); i++) {
            int from = textStarts.get(i);
            int to = i + 1 < found.size() ? starts.get(i + 1) : questionMd.length();
            if (from <= to) {
                String text = quote(questionMd.substring(from, to));
                if (!text.isEmpty() && !table.containsKey(found.get(i))) {
                    table.put(found.get(i), text);
                }
            }
        }
        return table;
    }

    /** 去掉换行与两端的分隔符（选项之间常用 `|`、`；` 分隔）。 */
    private static String quote(String raw) {
        return raw.replace('\n', ' ').replace('\r', ' ')
                .replaceAll("^[\\s|；;，,]+", "")
                .replaceAll("[\\s|；;，,]+$", "");
    }

    /** `\mathbb{R}` → `R`（todos-044：真机 3509 选项写 `R`、答案写 `\mathbb{R}`，渲染是同一个数集符号）。 */
    private static final Pattern MATHBB_ONE_LETTER = Pattern.compile("\\\\mathbb\\s*\\{\\s*([A-Za-z])\\s*\\}");

    /**
     * LaTeX 渲染等价写法归一（todos-042 缺陷 E + todos-044）：`\mathbb{R}`→`R`/`ℝ`→`R`、
     * 删 `\,` `\;` `\!` `\ ` `\quad` `\qquad`、`\cdot`/`\times` → `*`、全角括号与逗号转半角。
     *
     * <p>这些写法渲染后完全一样，字面不同只是模型排版习惯差异（真机 3230/3232 的 `\dfrac{1}{9}` vs `\frac{1}{9}`），
     * 不归一就等于把正确答案判错。</p>
     */
    private static String normalizeTexAliases(String raw) {
        if (raw == null) {
            return "";
        }
        // todos-044：黑板粗体字母的三种写法（真机 3509：选项写 `R`，答案写 `\mathbb{R}`；数据集里也出现 `ℝ`）。
        String text = MATHBB_ONE_LETTER.matcher(raw).replaceAll("$1")
                .replace("ℝ", "R").replace("ℕ", "N").replace("ℤ", "Z").replace("ℚ", "Q").replace("ℂ", "C");
        return text
                .replace("\\dfrac", "\\frac").replace("\\tfrac", "\\frac").replace("\\cfrac", "\\frac")
                .replace("\\left", "").replace("\\right", "")
                .replace("\\quad", "").replace("\\qquad", "")
                .replace("\\ ", "").replace("\\;", "").replace("\\,", "").replace("\\!", "")
                .replace("\\cdot", "*").replace("\\times", "*")
                // todos-044：关系符号/竖线的同义写法（先长后短，避免 `\le` 吃掉 `\leq`、`\leqslant`）；
                // 真机 3378 的选项写 `\leq`、答案写 `\le`，不归一就等于把正确答案判错。
                .replace("\\leqslant", "≤").replace("\\leq", "≤").replace("\\le", "≤")
                .replace("\\geqslant", "≥").replace("\\geq", "≥").replace("\\ge", "≥")
                .replace("\\neq", "≠").replace("\\ne", "≠")
                .replace("\\lvert", "|").replace("\\rvert", "|").replace("\\vert", "|").replace("\\mid", "|")
                .replace("\\lt", "<").replace("\\gt", ">")
                .replace("（", "(").replace("）", ")")
                .replace("，", ",").replace("；", ";");
    }

    /** 比对用归一化：LaTeX 别名归一 → 去 `$` → 去空白 → 去句末标点。 */
    private static String normalizeOptionText(String raw) {
        if (raw == null) {
            return "";
        }
        return normalizeTexAliases(raw)
                .replace("$", "")
                .replaceAll("[\\s\\u00a0]+", "")
                .replaceAll("[,;:，。；：.]+$", "");
    }

    /**
     * todos-044：选项原文后缀的括注（`（注：…）`/`（说明：…）`/`（备注：…）`/`（按命题意图…）`）。
     *
     * <p>真机 3390 的 `final_answer` 是「选项 D 原文（注：严格按变换推导应为…；按命题意图选 D）」——
     * 主体逐字抄对了，只是模型在末尾补了一句自我纠正的括注。这类括注不是选项内容本身，
     * 比对前必须去掉，否则正确的逐字复述也会被判成「字母与原文不一致」。</p>
     */
    private static final Pattern TRAILING_NOTE = Pattern
            .compile("^(.*)[(（]\\s*(?:注|说明|备注|按命题意图)[\\s\\S]*[)）]\\s*$");

    /** 去掉末尾的括注（最多剥 3 层，避免「（注：…（…））」收尾漏剥）。 */
    private static String stripTrailingNote(String raw) {
        String text = raw == null ? "" : raw.trim();
        for (int i = 0; i < 3; i++) {
            Matcher m = TRAILING_NOTE.matcher(text);
            if (!m.matches()) {
                return text;
            }
            String head = m.group(1).trim();
            if (head.isEmpty()) {
                return text;
            }
            text = head;
        }
        return text;
    }

    /** 逐字一致：归一化后相等（含忽略大小写），或一方是另一方的前缀且长度差 ≤2（容许漏抄句末标点）。 */
    private static boolean sameOptionText(String copied, String original) {
        String left = normalizeOptionText(stripTrailingNote(copied));
        String right = normalizeOptionText(stripTrailingNote(original));
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        if (left.equals(right) || left.equalsIgnoreCase(right)) {
            return true;
        }
        String longer = left.length() >= right.length() ? left : right;
        String shorter = left.length() >= right.length() ? right : left;
        if (longer.length() - shorter.length() <= 2 && longer.toLowerCase().startsWith(shorter.toLowerCase())) {
            return true;
        }
        // todos-044：逐字抄完选项后又补了一段自己的话（真机 3477 的「…得到曲线 $C_{2}$。（严格验算：…）」）。
        // 只在原选项够长（≥12 字）且前缀之后是标点/中文标点时才放宽——短选项（「3 或」）与数字相邻的选项
        // 绝不走这条，避免把「3 盏」之类真不一致放过。
        if (shorter.length() >= 12 && longer.startsWith(shorter)) {
            char next = longer.charAt(shorter.length());
            // 只看 ASCII：中文（「按」「注」等）是新句子的开始，不算「还是同一个数/词」。
            boolean asciiAlnum = next < 128 && Character.isLetterOrDigit(next);
            return !asciiAlnum && next != '.';
        }
        return false;
    }

    private static String shorten(String text) {
        String flat = text == null ? "" : text.replace('\n', ' ').replace('\r', ' ').trim();
        return flat.length() <= 60 ? flat : flat.substring(0, 60) + "…";
    }

    // ————————————————————— A80：结论段「无解」类断言 —————————————————————

    /**
     * A80：只读结论段；命中即需人工确认（落 draft），不区分是题面问题还是解答问题。
     * todos-043：结论段由 {@link SolvabilityChecker#conclusionSection(String)} 统一提取（与 solvability 同源）——
     * 有 `## 最终答案` 取该段，否则取正文最后一个非空段落（并先切掉「易错点」等辅助小节），
     * 正文分段讨论里的「左段无解」不再触发（真机 3349 误伤）。
     */
    private static final List<String> NO_SOLUTION_CLAIMS = List.of("无解", "自相矛盾", "无法求解", "不存在满足",
            "不存在这样的", "题设矛盾", "条件矛盾",
            // todos-040 缺陷 C：模型改用「选项/题目本身有问题」的说法时也要拦（subset-30 [14] 实测漏判）
            "无正确选项", "没有正确选项", "选项设置有误", "选项有误", "四个选项均不成立", "选项均不成立",
            "题目有误", "题干有误", "题目条件有误");

    private void appendNoSolutionClaim(List<GateRule> report, SedimentDraft draft) {
        if (!ruleEnabled("noSolutionClaim")) {
            return;
        }
        // todos-043：结论段统一由 SolvabilityChecker.conclusionSection 提取（与 solvability 同源，避免两处漂移）
        String zone = SolvabilityChecker.conclusionSection(draft.solutionMd());
        if (zone == null || zone.isBlank()) {
            return;
        }
        for (String claim : NO_SOLUTION_CLAIMS) {
            int idx = zone.indexOf(claim);
            if (idx >= 0) {
                int from = Math.max(0, idx - 40);
                int to = Math.min(zone.length(), idx + claim.length() + 40);
                String snippet = zone.substring(from, to).replaceAll("\\s+", " ");
                report.add(new GateRule("noSolutionClaim", "fail",
                        "结论段声称「" + claim + "」，需人工确认：" + snippet));
                return;
            }
        }
        // 结论段干净时不加这一行：闸门只承担「发现问题」，不承担「证明没问题」的噪音
    }

    // ————————————————————— A135（v1.38）：答案形态与正文一致性 —————————————————————

    /** 答案段标题（与 ShortAnswerExtractor 保持一致）。 */
    private static final String ANSWER_SECTION = "## 最终答案";

    private static final AtomicLong ANSWER_BODY_SKIPPED = new AtomicLong();

    /**
     * A135-1：`final_answer` 形态自检。三种畸形都判 fail —— 空、`$` 未闭合、去标记后没有可读字符。
     * 实测背景：一道题正文算出 3，答案段落成 `极限值为 \$。`，`final_answer` 落成 `1`，四条常驻闸门全绿。
     */
    private void appendFinalAnswerWellFormed(List<GateRule> report, SedimentDraft draft) {
        if (!ruleEnabled("finalAnswerWellFormed")) {
            return;
        }
        String raw = draft.finalAnswer() == null ? "" : draft.finalAnswer().trim();
        if (raw.isEmpty()) {
            report.add(new GateRule("finalAnswerWellFormed", "fail", "最终答案为空"));
            return;
        }
        long dollars = raw.chars().filter(c -> c == '$').count();
        if (dollars % 2 != 0) {
            report.add(new GateRule("finalAnswerWellFormed", "fail",
                    "最终答案的 $ 未闭合（共 " + dollars + " 个），疑似畸形公式：" + shorten(raw)));
            return;
        }
        String readable = normalizeAnswer(raw);
        if (readable.isEmpty()) {
            report.add(new GateRule("finalAnswerWellFormed", "fail",
                    "最终答案去掉 $ / \\ / 空白后没有可读内容：" + shorten(raw)));
            return;
        }
        report.add(new GateRule("finalAnswerWellFormed", "pass", "最终答案格式正常：" + shorten(raw)));
    }

    /**
     * A135-2 / todos-041：`final_answer` 与正文「## 最终答案」段的可读文本比对（两边同一套归一化）。
     * 正文没有该段时**整条不出现**（无从比对，不制造噪音）；正文段比对为空的也跳过。
     *
     * <p>todos-041 修正（真机 30 题实证）：提示词明确要求把「验算」写进答案段，所以「答案段里只有答案」
     * 这个隐含前提不成立。原实现拿整段比对，导致凡写了验算的正确答案一律判 fail（30 题里 10 条被清空
     * `short_answer`）。现在三重判定（全部确定性，口径见 api-spec v1.40 §3.7）：</p>
     * <ol>
     *   <li><b>字母优先</b>：两侧都解析出选项字母且不同 → fail（这是最硬的信号，不能被下面的宽松比对放过）。</li>
     *   <li><b>核心相等</b>：去掉「选 A：」「(C)」「A：」「，选 B」「对应选项 B」这类字母写法后，文本相等 → pass。</li>
     *   <li><b>核心包含</b>：一侧是另一侧的子串，且边界两侧不是数字/小数点（防 `1` 命中 `12`）→ pass。</li>
     * </ol>
     */
    private void appendAnswerBodyConsistency(List<GateRule> report, SedimentDraft draft) {
        if (!ruleEnabled("answerBodyConsistency")) {
            return;
        }
        String section = answerSection(draft.solutionMd());
        if (section == null) {
            skipAnswerBody("正文里没有最终答案段");
            return;
        }
        List<String> paragraphs = answerParagraphs(section);
        if (paragraphs.isEmpty()) {
            skipAnswerBody("答案段里没有可读文本");
            return;
        }
        String finalAnswer = normalizeAnswer(draft.finalAnswer());
        String finalCore = answerCore(finalAnswer);
        String finalLetter = answerLetter(draft.finalAnswer());
        // todos-042 §4：题面含 A–D 选项表时，字母一致即可视为「答案段与最终答案不打架」。
        boolean stemHasOptions = optionTable(draft.stemMd()).size() >= 2;
        if (finalCore.isEmpty()) {
            skipAnswerBody("答案段或 final_answer 归一化后为空");
            return;
        }

        // 真机 3124/3137：答案段是「推导段 + 加粗答案行 + 验算段」，所以逐段找命中，而不是只看第一段。
        String letterConflict = null;
        for (String paragraph : paragraphs) {
            String body = normalizeAnswer(paragraph);
            if (body.isEmpty()) {
                continue;
            }
            String bodyLetter = answerLetter(paragraph);
            if (bodyLetter != null && finalLetter != null && !bodyLetter.equals(finalLetter)) {
                if (letterConflict == null) {
                    letterConflict = bodyLetter;
                }
                continue;
            }
            String bodyCore = answerCore(body);
            if (bodyCore.isEmpty()) {
                continue;
            }
            if (bodyCore.equals(finalCore)) {
                report.add(new GateRule("answerBodyConsistency", "pass",
                        "正文答案段与 final_answer 一致：" + shorten(paragraph)));
                return;
            }
            if (containsDelimited(bodyCore, finalCore) || containsDelimited(finalCore, bodyCore)) {
                report.add(new GateRule("answerBodyConsistency", "pass",
                        "正文答案段包含 final_answer 的核心答案：" + shorten(paragraph)));
                return;
            }
            // todos-042 §4：题面含 A–D 选项表且两侧都解析出字母且相同 → pass。
            // 3220 的正文答案是叙述句（「正确变换为：…」），与 final_answer 的「选 D（…）」核心文本天然不可比，
            // 但两者指向同一个选项；该规则的本意是「答案段与最终答案不打架」，字母一致已足够承担这个职能。
            if (stemHasOptions && bodyLetter != null && finalLetter != null && bodyLetter.equals(finalLetter)) {
                report.add(new GateRule("answerBodyConsistency", "pass",
                        "正文答案段与 final_answer 都指向选项 " + bodyLetter + "，题面含 A–D 选项表："
                                + shorten(paragraph)));
                return;
            }
            // 字母一致 + 数值一致：题面选项本身是 OCR 错字时（真机 3164「3 或」），
            // 正文抄错字、final_answer 写对，两者仍是同一答案。
            if (bodyLetter != null && finalLetter != null && bodyLetter.equals(finalLetter)) {
                String bodyNumbers = numberSignature(bodyCore);
                if (!bodyNumbers.isEmpty() && bodyNumbers.equals(numberSignature(finalCore))) {
                    report.add(new GateRule("answerBodyConsistency", "pass",
                            "正文答案段选 " + bodyLetter + "、数值同为 " + bodyNumbers + "：" + shorten(paragraph)));
                    return;
                }
            }
        }
        if (letterConflict != null) {
            report.add(new GateRule("answerBodyConsistency", "fail",
                    "正文答案段选 " + letterConflict + "，而 final_answer 选 " + finalLetter + "，两者不一致"));
            return;
        }
        report.add(new GateRule("answerBodyConsistency", "fail",
                "正文答案段写「" + shorten(paragraphs.get(0)) + "」，而 final_answer 是「"
                        + shorten(draft.finalAnswer()) + "」，两者不一致"));
    }

    /**
     * 取答案里的选项字母：`选 B` / `(C)` / `A：` / `，选 D` / `对应选项 B`。解析不出返回 null。
     *
     * <p>只认**答案语境**下的字母，不认正文里随手出现的变量名（如 `$A\cap B$`）。</p>
     */
    private static String answerLetter(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.replace("$", "").replace("\\", "");
        Matcher m = ANSWER_LETTER.matcher(clean);
        if (!m.find()) {
            return null;
        }
        for (int group = 1; group <= m.groupCount(); group++) {
            if (m.group(group) != null) {
                return m.group(group).toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }

    /** 去掉字母写法后的「核心答案」文本（两侧同一套处理，用于相等/包含比对）。 */
    private static String answerCore(String normalized) {
        String core = normalized;
        // todos-044：值后面的括注字母（真机 3467 的 `$\frac{\sqrt{30}}{10}$（选 C）` → 核心是数值本身）。
        core = core.replaceAll("[（(]\\s*选\\s*[A-D]\\s*[）)]", "");
        core = core.replaceAll("(?:对应)?选项[（(]?[A-D][）)]?", "");
        core = core.replaceAll("^(?:选)?[（(]?[A-D][）)]?[:：，,]?", "");
        // 尾部的字母写法有两种词序（真机 3149 `，选 (C)`、3097 `，对应选项 B`），必须都剥掉。
        core = core.replaceAll("[,，]?\\s*(?:对应)?(?:选项|选)?\\s*[（(]?[A-D][）)]?\\s*$", "");
        core = core.replaceAll("^[:：，,]+|[:：，,]+$", "");
        return core.trim();
    }

    /**
     * 答案里出现的数值（保持顺序）：用于「选项字母一致 + 数值一致」的收尾判定。
     * 真机 3164 题面选项本身是 OCR 错字「3 或」，正文抄了它、final_answer 写「3 盏」，
     * 字母同为 B 且数值同为 3 → 属于同一答案，不该拦。
     */
    private static String numberSignature(String core) {
        if (core == null || core.isEmpty()) {
            return "";
        }
        Matcher m = NUMBER_TOKEN.matcher(core);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(m.group());
        }
        return sb.toString();
    }

    /**
     * `shorter` 是否出现在 `longer` 里，且两侧边界不是数字/小数点/字母。
     * 目的：`1` 不得命中 `12`、`2` 不得命中 `2.5`，而 `[-1,+∞)` 可以命中一段叙述。
     */
    private static boolean containsDelimited(String longer, String shorter) {
        if (longer == null || shorter == null || shorter.isEmpty() || shorter.length() >= longer.length()) {
            return false;
        }
        int from = 0;
        while (true) {
            int idx = longer.indexOf(shorter, from);
            if (idx < 0) {
                return false;
            }
            boolean leftOk = idx == 0 || !isNumericEdge(longer.charAt(idx - 1));
            int end = idx + shorter.length();
            boolean rightOk = end == longer.length() || !isNumericEdge(longer.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = idx + 1;
        }
    }

    private static boolean isNumericEdge(char c) {
        return (c >= '0' && c <= '9') || c == '.' || c == '．';
    }

    private static void skipAnswerBody(String reason) {
        long total = ANSWER_BODY_SKIPPED.incrementAndGet();
        log.info("gate rule skipped: answerBodyConsistency reason={} skippedTotal={}", reason, total);
    }

    /** 答案段里的噪音行：验算 / 检验 / 说明 / 注 / 来源 —— 不属于「答案」本身。 */
    private static final Pattern ANSWER_NOISE_LINE =
            Pattern.compile("^\\s*(?:验算|检验|验证|说明|备注|注|来源|补充)\\s*[:：]");

    /**
     * 答案语境下的选项字母（三段任一，取第一个命中的非空分组）：
     * `选 B` / `(C)` 开头 / `A：` 开头。只认答案位置，不认正文变量名。
     */
    /**
     * todos-042 缺陷 F：`final_answer` 不一定带「选 X：」前缀（真机 3224 写 `B（3 盏）`、其它样本写 `故选 B`、
     * `答案为 B`、`(B) 3 盏`、`B．3 盏`）。前缀不补齐就解析不出字母 → 「字母冲突」与「字母同 + 数值同」两个分支
     * 都进不去 → 正文用叙述句写的正确答案全被判 fail。五段依次覆盖这五种写法，各组取值由 `answerLetter` 取首个非 null。
     */
    private static final Pattern ANSWER_LETTER = Pattern.compile(
            "(?i)(?:选|故选|应选|答案为|答案)\\s*[:：]?\\s*[（(]?\\s*([A-D])[）)]?"
                    + "|^[（(]\\s*([A-D])\\s*[）)]"
                    + "|^([A-D])\\s*[:：，,]"
                    + "|^([A-D])\\s*[．.、]"
                    + "|^([A-D])\\s*[（(]");

    /** 答案里的数值标记（`numberSignature` 用）：`-1`、`3`、`2.5`。 */
    private static final Pattern NUMBER_TOKEN = Pattern.compile("-?\\d+(?:\\.\\d+)?");

    /**
     * todos-041：把答案段拆成**段落列表**（丢掉空段与以「验算/检验/说明/注/来源」开头的噪音行）。
     *
     * <p>为什么不能整段比对：提示词要求把验算写进「## 最终答案」段，整段比对等于「答案段里除答案外
     * 不许有任何内容」，与提示词直接冲突（真机 30 题里 10 条正确答案因此被判 fail、`short_answer` 被清空）。
     * 为什么也不能只看首段：真机 3124/3137 的答案段是「推导段 → 加粗答案行 → 验算段」，
     * 真正的答案在第 2 段，只看首段会把正确答案判 fail。</p>
     */
    private static List<String> answerParagraphs(String section) {
        List<String> paragraphs = new ArrayList<>();
        if (section == null || section.isBlank()) {
            return paragraphs;
        }
        for (String paragraph : section.trim().split("\\n\\s*\\n+")) {
            StringBuilder kept = new StringBuilder();
            for (String line : paragraph.split("\\R")) {
                if (line.isBlank() || ANSWER_NOISE_LINE.matcher(line).find()) {
                    continue;
                }
                if (kept.length() > 0) {
                    kept.append('\n');
                }
                kept.append(line.trim());
            }
            if (kept.length() > 0) {
                paragraphs.add(kept.toString());
            }
        }
        return paragraphs;
    }

    /** 取最后一个「## 最终答案」段（含标题行之后的内容）；找不到返回 null。 */    private static String answerSection(String solutionMd) {
        if (solutionMd == null || solutionMd.isBlank()) {
            return null;
        }
        int idx = solutionMd.lastIndexOf(ANSWER_SECTION);
        if (idx < 0) {
            return null;
        }
        String tail = solutionMd.substring(idx + ANSWER_SECTION.length());
        int next = tail.indexOf("\n## ");
        if (next >= 0) {
            tail = tail.substring(0, next);
        }
        return tail;
    }

    /**
     * 归一化（两条规则共用，口径见 api-spec v1.38 §3.7）：
     * LaTeX 别名归一（todos-042 缺陷 E）→ 去首部「答：/答案：/最终答案：」、去 Markdown 行首标记、
     * 去 `$` 与反斜杠、全角数字转半角、压掉所有空白、去掉句末标点。
     * 说明：`1/2` 与 `\frac{1}{2}` **不要求**等价（只比纯数字/纯文本形态）；`\dfrac`/`\frac` 视为同一写法。
     */
    private static String normalizeAnswer(String raw) {
        if (raw == null) {
            return "";
        }
        String text = normalizeTexAliases(raw);
        text = text.replaceFirst("^\\s*(?:最终答案|答案|答)\\s*[:：]", "");
        text = text.replaceAll("(?m)^\\s*[#>*\\-]+\\s*", " ");
        text = text.replace("$", "").replace("\\", "");
        text = toHalfWidthDigits(text);
        text = text.replaceAll("\\s+", "");
        text = text.replaceAll("[。．.；;，,、：:]+$", "");
        return text.trim();
    }

    /** 全角数字（０-９）转半角。 */
    private static String toHalfWidthDigits(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\uFF10' && c <= '\uFF19') {
                sb.append((char) ('0' + (c - '\uFF10')));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 口径 69：单条规则可单独关闭（`glean.gate.rules.<rule>=false`，缺省启用）。 */
    private boolean ruleEnabled(String rule) {
        Map<String, Boolean> rules = props.getGate().getRules();
        if (rules == null) {
            return true;
        }
        Boolean enabled = rules.get(rule);
        return enabled == null || enabled;
    }
}