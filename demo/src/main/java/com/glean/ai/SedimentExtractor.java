package com.glean.ai;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * P4 沉淀抽取（backend-guide §9.4，M2 起接线）：非流式调用 DeepSeek，输出严格 JSON。
 * 解析失败恰好重试 1 次（§9.5）；仍失败返回 failed，由调用方把 async_job 置 failed，
 * 不影响 question/message 的 done。
 * 每次模型调用（含失败）写一条 llm_call_log，purpose=SEDIMENT、provider=deepseek。
 */
@Component
public class SedimentExtractor {

    private static final Logger log = LoggerFactory.getLogger(SedimentExtractor.class);
    private static final String RETRY_HINT = "上一次输出不是合法 JSON 或缺少必填字段，请只输出 JSON 对象";

    private final ChatModel deepSeekChatModel;
    private final PromptRepository prompts;
    private final LlmLogService llmLogService;
    private final JsonMapper jsonMapper;

    public SedimentExtractor(ChatModel deepSeekChatModel, PromptRepository prompts, LlmLogService llmLogService,
            JsonMapper jsonMapper) {
        this.deepSeekChatModel = deepSeekChatModel;
        this.prompts = prompts;
        this.llmLogService = llmLogService;
        this.jsonMapper = jsonMapper;
    }

    /** 抽取结果；failed=true 时 draft 为 null。 */
    public record SedimentResult(boolean failed, SedimentDraft draft) {
        public static SedimentResult failure() {
            return new SedimentResult(true, null);
        }
    }

    /** P4 输出契约（键名与 prompts/sediment.md 一致）；A52：selfCorrectionDetected 判输入正文是否含自我纠错。 */
    public record SedimentDraft(String stemMd, String solutionMd, String finalAnswer, String methodMd,
            String pitfallsMd, String errorCauseMd, List<String> knowledgePointNames, BigDecimal confidence,
            Boolean selfCorrectionDetected) {
    }

    /** A53：一次调用的原始结果，日志在 parse 之后写，才能带上 selfCorrectionDetected。 */
    private record CallOutcome(String text, String model, Integer tokensIn, Integer tokensOut, int latencyMs,
            boolean ok, String errorCode) {
    }

    public SedimentResult extract(String questionMd, String solutionMd, String followupChain, Long userId,
            Long sessionId, Long messageId) {
        String prompt = buildPrompt(questionMd, solutionMd, followupChain);
        CallOutcome first = call(prompt);
        SedimentDraft draft = first.text() == null ? null : parse(first.text());
        logCall(first, userId, sessionId, messageId, draft);
        if (draft != null) {
            return new SedimentResult(false, draft);
        }
        String retryPrompt = prompt + "\n\n【修正要求】" + RETRY_HINT;
        CallOutcome second = call(retryPrompt);
        SedimentDraft retried = second.text() == null ? null : parse(second.text());
        logCall(second, userId, sessionId, messageId, retried);
        if (retried != null) {
            return new SedimentResult(false, retried);
        }
        log.warn("P4 沉淀抽取两次均失败 userId={} questionMd={}", userId, abbreviate(questionMd));
        return SedimentResult.failure();
    }

    private void logCall(CallOutcome outcome, Long userId, Long sessionId, Long messageId, SedimentDraft draft) {
        Boolean selfCorrection = draft == null ? null : draft.selfCorrectionDetected();
        llmLogService.record(userId, sessionId, messageId, "SEDIMENT", "deepseek", outcome.model(),
                outcome.tokensIn(), outcome.tokensOut(), outcome.latencyMs(), outcome.ok(), outcome.errorCode(),
                selfCorrection);
    }

    private CallOutcome call(String prompt) {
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
            String text = response.aiMessage() == null ? null : response.aiMessage().text();
            return new CallOutcome(text, response.modelName(), tokensIn, tokensOut, latencyMs, true, null);
        } catch (RuntimeException e) {
            int latencyMs = (int) (System.currentTimeMillis() - begin);
            log.warn("P4 调用上游失败 err={}", e.toString());
            return new CallOutcome(null, null, null, null, latencyMs, false, "GLEAN-9002");
        }
    }

    SedimentDraft parse(String raw) {
        String json = stripFences(raw);
        if (json == null) {
            return null;
        }
        try {
            JsonNode node = jsonMapper.readTree(json);
            if (node == null || !node.isObject()) {
                return null;
            }
            String stemMd = text(node, "stemMd");
            String solutionMd = text(node, "solutionMd");
            if (stemMd == null || stemMd.isBlank() || solutionMd == null || solutionMd.isBlank()) {
                // 题面与解析是沉淀的最小必需字段，缺失按解析失败处理
                return null;
            }
            List<String> names = new ArrayList<>();
            JsonNode namesNode = node.get("knowledgePointNames");
            if (namesNode != null && namesNode.isArray()) {
                for (JsonNode item : namesNode) {
                    if (item.isString() && !item.asString().isBlank()) {
                        names.add(item.asString());
                    }
                }
            }
            BigDecimal confidence = null;
            JsonNode confidenceNode = node.get("confidence");
            if (confidenceNode != null && confidenceNode.isNumber()) {
                confidence = BigDecimal.valueOf(confidenceNode.asDouble()).setScale(2, java.math.RoundingMode.HALF_UP);
                if (confidence.compareTo(BigDecimal.ZERO) < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
                    confidence = null;
                }
            }
            // A52/A53：提示词要求该字段必填；缺省按「未检测到自我纠错」处理，不写 null（便于统计口径统一）。
            Boolean selfCorrection = Boolean.FALSE;
            JsonNode selfNode = node.get("selfCorrectionDetected");
            if (selfNode != null && selfNode.isBoolean()) {
                selfCorrection = selfNode.asBoolean();
            }
            return new SedimentDraft(stemMd, solutionMd, text(node, "finalAnswer"), text(node, "methodMd"),
                    text(node, "pitfallsMd"), text(node, "errorCauseMd"), names, confidence, selfCorrection);
        } catch (RuntimeException e) {
            log.debug("P4 JSON 解析失败: {}", e.toString());
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.isString() ? value.asString() : value.toString();
        return text.isBlank() || "无".equals(text.trim()) ? null : text;
    }

    /** 剥 ```json / ``` 围栏与前后空白（§9.5 第 1 条）。 */
    static String stripFences(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline < 0) {
                return null;
            }
            text = text.substring(firstNewline + 1);
            int lastFence = text.lastIndexOf("```");
            if (lastFence >= 0) {
                text = text.substring(0, lastFence);
            }
            text = text.trim();
        }
        if (text.isEmpty()) {
            return null;
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return text.substring(start, end + 1);
    }

    private String buildPrompt(String questionMd, String solutionMd, String followupChain) {
        StringBuilder sb = new StringBuilder(prompts.sedimentPrompt());
        sb.append("\n\n【题目】\n").append(questionMd == null ? "" : questionMd);
        sb.append("\n\n【最终解析全文】\n").append(solutionMd == null ? "" : solutionMd);
        sb.append("\n\n【追问链】\n").append(followupChain == null || followupChain.isBlank() ? "（无）" : followupChain);
        sb.append("\n\n【同知识点历史沉淀方法摘要】\n（无）");
        return sb.toString();
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 40 ? text : text.substring(0, 40) + "…";
    }
}