package com.glean.ai;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.glean.config.GleanProperties;
import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.output.TokenUsage;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * P1 识图拆题（backend-guide §9.1 / §9.5）：视觉模型 → 单个 JSON 对象 → 校验 → 一次重试 → 降级。
 * 失败不抛 500，由调用方按 201 软降级处理。
 */
@Component
public class SplitOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(SplitOrchestrator.class);
    private static final String RETRY_MESSAGE = "上一次输出不是合法 JSON 或缺少必填字段，请只输出 JSON 对象";

    private final ChatModel visionModel;
    private final PromptRepository promptRepository;
    private final GleanProperties props;
    private final LlmLogService llmLogService;
    private final ObjectMapper objectMapper;

    public SplitOrchestrator(ChatModel qwenVisionModel, PromptRepository promptRepository, GleanProperties props,
            LlmLogService llmLogService, ObjectMapper objectMapper) {
        this.visionModel = qwenVisionModel;
        this.promptRepository = promptRepository;
        this.props = props;
        this.llmLogService = llmLogService;
        this.objectMapper = objectMapper;
    }

    /** 单题：题面文字 + 模型自评置信度与相对 bbox（v1.23 只读信号，可为 null）。 */
    public record SplitQuestion(int orderIndex, String stemMd, String subject, Double confidence,
            Double bboxX, Double bboxY, Double bboxW, Double bboxH) {

        /** 供老调用点/测试使用的无 bbox 构造。 */
        public SplitQuestion(int orderIndex, String stemMd, String subject, Double confidence) {
            this(orderIndex, stemMd, subject, confidence, null, null, null, null);
        }
    }

    /**
     * @param failed true 表示模型/解析失败，调用方应落 needs_review + 「解析服务暂不可用，请手动框选或重新拆题」
     */
    public record SplitResult(boolean failed, String subject, String detectNote, List<SplitQuestion> questions) {

        public static SplitResult failure() {
            return new SplitResult(true, "MATH", null, List.of());
        }
    }

    public SplitResult split(byte[] jpegBytes, String subjectHint, String hint, Long userId) {
        String prompt = promptRepository.splitPrompt();
        StringBuilder extra = new StringBuilder();
        if (subjectHint != null && !subjectHint.isBlank()) {
            extra.append("\n\n【用户指定学科】").append(subjectHint.trim());
        }
        if (hint != null && !hint.isBlank()) {
            extra.append("\n\n【用户附加提示】").append(hint.trim());
        }
        UserMessage userMessage = UserMessage.from(
                ImageContent.from(Base64.getEncoder().encodeToString(jpegBytes), "image/jpeg"),
                TextContent.from(prompt + extra));

        long start = System.currentTimeMillis();
        String content;
        TokenUsage usage;
        try {
            var response = visionModel.chat(userMessage);
            content = response.aiMessage().text();
            usage = response.tokenUsage();
        } catch (Exception e) {
            log.warn("视觉模型调用失败 userId={} err={}", userId, e.toString());
            llmLogService.record(userId, null, null, "SPLIT", "bailian",
                    props.getAi().getBailian().getVisionModel(), null, null,
                    (int) (System.currentTimeMillis() - start), false, "GLEAN-2003");
            return SplitResult.failure();
        }

        SplitResult first = parse(content, subjectHint);
        if (first != null) {
            llmLogService.record(userId, null, null, "SPLIT", "bailian",
                    props.getAi().getBailian().getVisionModel(), tokensIn(usage), tokensOut(usage),
                    (int) (System.currentTimeMillis() - start), true, null);
            return first;
        }

        // 首次解析失败也要落日志：契约要求「每次模型调用必须写 llm_call_log」（含失败）
        llmLogService.record(userId, null, null, "SPLIT", "bailian",
                props.getAi().getBailian().getVisionModel(), tokensIn(usage), tokensOut(usage),
                (int) (System.currentTimeMillis() - start), false, "GLEAN-2003");

        // 恰好重试一次（backend-guide §9.5）
        try {
            var response = visionModel.chat(userMessage, UserMessage.from(RETRY_MESSAGE));
            content = response.aiMessage().text();
            usage = response.tokenUsage();
        } catch (Exception e) {
            log.warn("视觉模型重试失败 userId={} err={}", userId, e.toString());
            llmLogService.record(userId, null, null, "SPLIT", "bailian",
                    props.getAi().getBailian().getVisionModel(), null, null,
                    (int) (System.currentTimeMillis() - start), false, "GLEAN-2003");
            return SplitResult.failure();
        }
        SplitResult second = parse(content, subjectHint);
        llmLogService.record(userId, null, null, "SPLIT", "bailian",
                props.getAi().getBailian().getVisionModel(), tokensIn(usage), tokensOut(usage),
                (int) (System.currentTimeMillis() - start), second != null, second == null ? "GLEAN-2003" : null);
        return second == null ? SplitResult.failure() : second;
    }

    /**
     * 框选图单独识图（backend-guide §9.6：crop 识图记 VISION）。返回题面 Markdown，识别失败返回 null。
     */
    public String recognizeSingle(byte[] jpegBytes, Long userId) {
        String prompt = promptRepository.splitPrompt()
                + "\n\n【本次输入仅一张裁切图】只输出该裁切图里这一道题的题面，questions 数组只含 1 个元素。";
        UserMessage userMessage = UserMessage.from(
                ImageContent.from(Base64.getEncoder().encodeToString(jpegBytes), "image/jpeg"),
                TextContent.from(prompt));
        long start = System.currentTimeMillis();
        TokenUsage usage;
        try {
            var response = visionModel.chat(userMessage);
            usage = response.tokenUsage();
            SplitResult parsed = parse(response.aiMessage().text(), null);
            String stem = parsed == null || parsed.questions().isEmpty() ? null : parsed.questions().get(0).stemMd();
            llmLogService.record(userId, null, null, "VISION", "bailian",
                    props.getAi().getBailian().getVisionModel(), tokensIn(usage), tokensOut(usage),
                    (int) (System.currentTimeMillis() - start), stem != null, stem == null ? "GLEAN-2003" : null);
            return stem;
        } catch (Exception e) {
            log.warn("裁切图识图失败 userId={} err={}", userId, e.toString());
            llmLogService.record(userId, null, null, "VISION", "bailian",
                    props.getAi().getBailian().getVisionModel(), null, null,
                    (int) (System.currentTimeMillis() - start), false, "GLEAN-2003");
            return null;
        }
    }

    /** 解析模型输出；不合法返回 null（交由调用方重试/降级）。 */
    private SplitResult parse(String raw, String subjectHint) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String json = stripFences(raw);
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception e) {
            log.debug("拆题 JSON 解析失败: {}", e.toString());
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode questionsNode = root.get("questions");
        if (questionsNode == null || !questionsNode.isArray()) {
            return null;
        }
        String subject = textOf(root.get("subject"));
        if (!"NETWORK".equals(subject)) {
            subject = "MATH";
        }
        if (subjectHint != null && !subjectHint.isBlank()) {
            subject = subjectHint.trim();
        }
        List<SplitQuestion> questions = new ArrayList<>();
        for (JsonNode node : questionsNode) {
            String stemMd = textOf(node.get("stemMd"));
            if (stemMd == null || stemMd.isBlank()) {
                continue;
            }
            int orderIndex = node.hasNonNull("orderIndex") ? node.get("orderIndex").asInt(questions.size())
                    : questions.size();
            JsonNode confidenceNode = node.get("confidence");
            Double confidence = confidenceNode != null && confidenceNode.isNumber() ? confidenceNode.asDouble() : null;
            JsonNode bboxNode = node.get("bbox");
            Double bboxX = numberOrNull(bboxNode, "x");
            Double bboxY = numberOrNull(bboxNode, "y");
            Double bboxW = numberOrNull(bboxNode, "w");
            Double bboxH = numberOrNull(bboxNode, "h");
            String questionSubject = textOf(node.get("subject"));
            questions.add(new SplitQuestion(orderIndex, stemMd.trim(),
                    "NETWORK".equals(questionSubject) ? "NETWORK" : subject, confidence,
                    bboxX, bboxY, bboxW, bboxH));
        }
        questions.sort((a, b) -> Integer.compare(a.orderIndex(), b.orderIndex()));
        return new SplitResult(false, subject, textOf(root.get("detectNote")), questions);
    }

    /** 剥掉 ```json 围栏（模型偶尔仍会加）。 */
    private String stripFences(String raw) {
        String trimmed = raw.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        if (firstNewline < 0) {
            return trimmed;
        }
        String body = trimmed.substring(firstNewline + 1);
        int closing = body.lastIndexOf("```");
        return (closing >= 0 ? body.substring(0, closing) : body).trim();
    }

    private String textOf(JsonNode node) {
        return node == null || node.isNull() ? null : node.asString();
    }

    /** 读 bbox 里的一个数值；缺失/非数字返回 null（bbox 是只读信号，不因缺字段失败）。 */
    private Double numberOrNull(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        return value != null && value.isNumber() ? value.asDouble() : null;
    }

    private Integer tokensIn(TokenUsage usage) {
        return usage == null ? null : usage.inputTokenCount();
    }

    private Integer tokensOut(TokenUsage usage) {
        return usage == null ? null : usage.outputTokenCount();
    }
}
