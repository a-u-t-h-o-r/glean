package com.glean.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.glean.config.GleanProperties;
import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A56：可解性定向复核（非流式，仍用 deepseek-v4.1-flash，口径 41「不用 Pro」）。
 * 只在触发时调用：解答正文出现「条件不足/无解/无法确定/需补充/无法证明」，或抽取置信度低于闸门阈值。
 * 判定语义：solvable=true（题面足够、是解答判错了）→ 闸门 solvability=fail；solvable=false → pass。
 * 复核本身失败（上游异常/JSON 不合法）返回 null，此时不追加第五行，避免误伤正常题。
 */
@Component
public class SolvabilityChecker {

    private static final Logger log = LoggerFactory.getLogger(SolvabilityChecker.class);

    /**
     * A64：强触发词。只在结论区命中且与「题面/假设」共现时才算「本题声称条件不足」。
     * A56 原文的「全文 contains」把分步解析里的局部否定也算了进来（真实数据 2/2 假阳性）。
     */
    private static final List<String> STRONG_TERMS = List.of("条件不足", "条件不够", "无法证明", "需补充");

    /** A64：弱触发词。必须与「题面/条件」共现，否则视为解答内部的局部结论。 */
    private static final List<String> WEAK_TERMS = List.of("无解", "无法确定");

    /** A64：「缺少…条件」结构（中间允许 30 字，不含句读与换行）。 */
    private static final Pattern MISSING_CONDITION = Pattern.compile("缺少[^。；\\n]{0,30}条件");

    /** A64：共现词——指向本题题面。 */
    private static final List<String> TOPIC_TERMS = List.of("题面", "题目", "本题", "已知条件");

    /** A64：共现词——指向「补充/假设」。 */
    private static final List<String> HYPOTHESIS_TERMS = List.of("假设", "补充");

    /** A64：结论区锚点（P2 结构固定小节）。 */
    private static final String FINAL_SECTION = "## 最终答案";

    /** todos-043：无「最终答案」段时，从正文末尾取多少字作为结论区（比 A64 的 200 略宽，含收尾语）。 */
    private static final int FALLBACK_TAIL_CHARS = 300;

    private static final int SNIPPET_PAD = 60;

    /**
     * todos-043：辅助小节标题关键词——「涉及的考点 / 易错点 / 来源」等不承载结论，
     * 若被算进结论区，正文措辞（如「左段无解」）会被误当成结论声明（真机 3349 实录）。
     */
    private static final List<String> AUX_SECTION_KEYWORDS = List.of("考点", "易错", "误区", "来源", "备注",
            "补充说明", "延伸", "复习提");

    /** A79：盲复核——复核员只看题面、独立求解，并给出自己的 answer。 */
    public record SolvabilityResult(boolean solvable, String reason, List<String> triedApproaches, String answer) {
    }

    private final ChatModel deepSeekChatModel;
    private final PromptRepository prompts;
    private final LlmLogService llmLogService;
    private final JsonMapper jsonMapper;
    private final GleanProperties props;

    public SolvabilityChecker(ChatModel deepSeekChatModel, PromptRepository prompts, LlmLogService llmLogService,
            JsonMapper jsonMapper, GleanProperties props) {
        this.deepSeekChatModel = deepSeekChatModel;
        this.prompts = prompts;
        this.llmLogService = llmLogService;
        this.jsonMapper = jsonMapper;
        this.props = props;
    }

    /** A64：结论区 = `## 最终答案` 起至末尾；无该段则取全文最后 200 字（此前的正文不参与判定）。 */
    public static String conclusionZone(String solutionMd) {
        return conclusionSection(solutionMd);
    }

    /**
     * todos-043：统一的「结论段」提取——`noSolutionClaim` 与 `solvability` 共用同一份实现，避免两处漂移。
     *
     * <p>有 {@code ## 最终答案}：从该标题截到下一个 {@code ## }（不含）或文末；不会把后面「易错点」等
     * 小节一起吞进来。没有该段：先切掉末尾的辅助小节（考点/易错点/来源…），再取正文最后一个非空段落。
     * 段落超过 {@value #FALLBACK_TAIL_CHARS} 字时只保留末尾这么多字。
     */
    public static String conclusionSection(String solutionMd) {
        if (solutionMd == null || solutionMd.isBlank()) {
            return "";
        }
        int idx = solutionMd.indexOf(FINAL_SECTION);
        if (idx >= 0) {
            int end = solutionMd.indexOf("\n## ", idx + FINAL_SECTION.length());
            String section = end > 0 ? solutionMd.substring(idx, end) : solutionMd.substring(idx);
            return section.trim();
        }
        String body = stripAuxSections(solutionMd);
        String paragraph = lastParagraph(body);
        String zone = paragraph.isEmpty() ? body.trim() : paragraph;
        if (zone.length() <= FALLBACK_TAIL_CHARS) {
            return zone;
        }
        return zone.substring(zone.length() - FALLBACK_TAIL_CHARS).trim();
    }

    /** todos-043：去掉末尾的辅助小节（从第一个命中关键词的二级标题起截断）。 */
    private static String stripAuxSections(String solutionMd) {
        String[] lines = solutionMd.split("\n", -1);
        int cut = lines.length;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.startsWith("## ") || line.startsWith(FINAL_SECTION)) {
                continue;
            }
            String title = line.substring(3);
            for (String keyword : AUX_SECTION_KEYWORDS) {
                if (title.contains(keyword)) {
                    cut = i;
                    break;
                }
            }
            if (cut != lines.length) {
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cut; i++) {
            sb.append(lines[i]).append('\n');
        }
        return sb.toString().trim();
    }

    /** todos-043：正文最后一个非空段落（结论段缺失时的近似）。 */
    private static String lastParagraph(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String[] paragraphs = text.split("\n\\s*\n+");
        for (int i = paragraphs.length - 1; i >= 0; i--) {
            String p = paragraphs[i].trim();
            if (!p.isEmpty() && !p.startsWith("#")) {
                return p;
            }
        }
        return "";
    }

    /** A64：一次命中的证据（命中词 + 前后 60 字摘录）。 */
    public record EscapeHit(String term, String snippet) {
    }

    /** A64：只在结论区判「本题声称条件不足」，并要求与题面/假设共现。 */
    public static EscapeHit detectEscapeHatch(String solutionMd) {
        String zone = conclusionZone(solutionMd);
        if (zone.isBlank()) {
            return null;
        }
        boolean topic = containsAny(zone, TOPIC_TERMS);
        boolean hypothesis = containsAny(zone, HYPOTHESIS_TERMS);
        for (String term : STRONG_TERMS) {
            if (zone.contains(term) && (topic || hypothesis)) {
                return new EscapeHit(term, snippet(zone, term));
            }
        }
        Matcher missing = MISSING_CONDITION.matcher(zone);
        if (missing.find()) {
            // 「缺少…条件」本身已指向题目条件，无需额外共现词（api-spec 016 判据 2 只对裸词要求共现）。
            return new EscapeHit("缺少…条件", snippet(zone, missing.group()));
        }
        for (String term : WEAK_TERMS) {
            if (zone.contains(term) && (topic || zone.contains("条件"))) {
                return new EscapeHit(term, snippet(zone, term));
            }
        }
        return null;
    }

    /** A64 第 3 条：命中必须留痕（questionId + 命中词 + 摘录）。 */
    public EscapeHit detectAndLog(String solutionMd, Long questionId) {
        EscapeHit hit = detectEscapeHatch(solutionMd);
        if (hit != null) {
            log.warn("escape hatch hit: questionId={}, term={}, snippet={}", questionId, hit.term(), hit.snippet());
        }
        return hit;
    }

    /** 兼容旧调用：是否触发（等价于 detectEscapeHatch(...) != null）。 */
    public static boolean mentionsEscapeHatch(String solutionMd) {
        return detectEscapeHatch(solutionMd) != null;
    }

    private static boolean containsAny(String text, List<String> terms) {
        for (String term : terms) {
            if (text.contains(term)) {
                return true;
            }
        }
        return false;
    }

    private static String snippet(String zone, String token) {
        int idx = zone.indexOf(token);
        if (idx < 0) {
            return zone.substring(0, Math.min(SNIPPET_PAD, zone.length())).replaceAll("\\s+", " ");
        }
        int from = Math.max(0, idx - SNIPPET_PAD);
        int to = Math.min(zone.length(), idx + token.length() + SNIPPET_PAD);
        return zone.substring(from, to).replaceAll("\\s+", " ");
    }

    /** 触发条件：正文含逃生舱措辞，或置信度低于闸门阈值（含未给出）。 */
    public boolean shouldReview(String solutionMd, java.math.BigDecimal confidence) {
        if (mentionsEscapeHatch(solutionMd)) {
            return true;
        }
        if (confidence == null) {
            return true;
        }
        return confidence.compareTo(java.math.BigDecimal
                .valueOf(props.getGate().getMinConfidence())) < 0;
    }

    /** A79：盲复核——只看题面独立求解；失败返回 null（不追加第五行）。 */
    public SolvabilityResult check(String questionMd, String subject, String trigger, Long userId,
            Long sessionId, Long messageId) {
        String prompt = buildPrompt(questionMd, subject);
        long begin = System.currentTimeMillis();
        try {
            var response = deepSeekChatModel.chat(List.<ChatMessage>of(UserMessage.from(prompt)));
            int latencyMs = (int) (System.currentTimeMillis() - begin);
            Integer tokensIn = null;
            Integer tokensOut = null;
            if (response.tokenUsage() != null) {
                tokensIn = response.tokenUsage().inputTokenCount();
                tokensOut = response.tokenUsage().outputTokenCount();
            }
            SolvabilityResult result = parse(response.aiMessage() == null ? null : response.aiMessage().text());
            llmLogService.record(userId, sessionId, messageId, "SELFCHECK", "deepseek", response.modelName(),
                    tokensIn, tokensOut, latencyMs, true, null);
            log.info("可解性复核 questionId 相关 trigger={} solvable={} reason={}", trigger,
                    result == null ? "unavailable" : result.solvable(), result == null ? "-" : result.reason());
            return result;
        } catch (RuntimeException e) {
            int latencyMs = (int) (System.currentTimeMillis() - begin);
            log.warn("可解性复核调用失败 model={} err={}", props.getAi().getDeepseek().getModel(), e.toString());
            llmLogService.record(userId, sessionId, messageId, "SELFCHECK", "deepseek", null, null, null, latencyMs,
                    false, "GLEAN-3005");
            return null;
        }
    }

    SolvabilityResult parse(String raw) {
        if (raw == null) {
            return null;
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = jsonMapper.readTree(raw.substring(start, end + 1));
            if (node == null || !node.isObject() || !node.get("solvable").isBoolean()) {
                return null;
            }
            List<String> tried = new ArrayList<>();
            JsonNode triedNode = node.get("triedApproaches");
            if (triedNode != null && triedNode.isArray()) {
                for (JsonNode item : triedNode) {
                    if (item.isString() && !item.asString().isBlank()) {
                        tried.add(item.asString());
                    }
                }
            }
            String reason = node.get("reason") != null && node.get("reason").isString()
                    ? node.get("reason").asString()
                    : "";
            String answer = node.get("answer") != null && node.get("answer").isString()
                    ? node.get("answer").asString()
                    : "";
            return new SolvabilityResult(node.get("solvable").asBoolean(), reason, tried, answer);
        } catch (RuntimeException e) {
            log.debug("可解性复核 JSON 解析失败: {}", e.toString());
            return null;
        }
    }

    private String buildPrompt(String questionMd, String subject) {
        StringBuilder sb = new StringBuilder(prompts.solvabilityPrompt());
        sb.append("\n\n【题目】\n").append(questionMd == null ? "" : questionMd);
        sb.append("\n\n【学科】").append(subject == null ? "MATH" : subject);
        return sb.toString();
    }
}
