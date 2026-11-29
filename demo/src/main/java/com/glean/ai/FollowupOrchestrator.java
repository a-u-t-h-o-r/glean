package com.glean.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.glean.config.GleanProperties;
import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.TokenUsage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * P3 追问（backend-guide §9.3，purpose=FOLLOWUP）：只解释某一步，指代不明时按提示词回
 * {"clarify":true,...}，此时不发 delta 改发 need_clarify（api-spec §6.3）。
 */
@Component
public class FollowupOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(FollowupOrchestrator.class);

    private final StreamingChatModel streamingModel;
    private final PromptRepository promptRepository;
    private final LlmLogService llmLogService;
    private final GleanProperties props;
    private final ObjectMapper jsonMapper;

    public FollowupOrchestrator(StreamingChatModel deepSeekStreamingModel, PromptRepository promptRepository,
            LlmLogService llmLogService, GleanProperties props, ObjectMapper jsonMapper) {
        this.streamingModel = deepSeekStreamingModel;
        this.promptRepository = promptRepository;
        this.llmLogService = llmLogService;
        this.props = props;
        this.jsonMapper = jsonMapper;
    }

    public record FollowupOutcome(boolean failed, String errorCode, String errorMessage, Integer tokensIn,
            Integer tokensOut, boolean clarify, String clarifyQuestion, List<String> clarifyOptions, String fullText) {
    }

    public interface DeltaSink {
        void onDelta(String text);
    }

    public FollowupOutcome stream(String questionMd, String solutionMd, String content, JsonNode anchors, Long userId,
            Long sessionId, Long messageId, DeltaSink sink) {
        return stream(questionMd, solutionMd, content, anchors, userId, sessionId, messageId, false, sink);
    }

    /**
     * A131：{@code chatMode=true} 走 prompts/chat.md（无题面的通用对话），
     * 并且**永不解析 clarify** —— 契约要求 CHAT 会话不发 need_clarify。
     */
    public FollowupOutcome stream(String questionMd, String solutionMd, String content, JsonNode anchors, Long userId,
            Long sessionId, Long messageId, boolean chatMode, DeltaSink sink) {
        String prompt = buildPrompt(questionMd, solutionMd, content, anchors, chatMode);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean failed = new AtomicBoolean(false);
        AtomicBoolean sinkBroken = new AtomicBoolean(false);
        StringBuilder full = new StringBuilder();
        StringBuilder pending = new StringBuilder();
        boolean[] decided = new boolean[1];
        boolean[] clarifyMode = new boolean[1];
        String[] errorCode = new String[1];
        String[] errorMessage = new String[1];
        TokenUsage[] usage = new TokenUsage[1];
        long start = System.currentTimeMillis();

        try {
            streamingModel.chat(List.<dev.langchain4j.data.message.ChatMessage>of(UserMessage.from(prompt)),
                    new StreamingChatResponseHandler() {
                        @Override
                        public void onPartialResponse(String partialResponse) {
                            if (partialResponse == null || partialResponse.isEmpty()) {
                                return;
                            }
                            full.append(partialResponse);
                            if (!decided[0]) {
                                pending.append(partialResponse);
                                String trimmed = pending.toString().trim();
                                if (trimmed.isEmpty()) {
                                    return;
                                }
                                decided[0] = true;
                                clarifyMode[0] = trimmed.startsWith("{");
                                if (!clarifyMode[0] && !sinkBroken.get()) {
                                    try {
                                        sink.onDelta(pending.toString());
                                    } catch (Exception e) {
                                        sinkBroken.set(true);
                                    }
                                }
                                pending.setLength(0);
                                return;
                            }
                            if (clarifyMode[0] || sinkBroken.get()) {
                                return;
                            }
                            try {
                                sink.onDelta(partialResponse);
                            } catch (Exception e) {
                                sinkBroken.set(true);
                                log.debug("追问 delta 下发失败，标记客户端断开: {}", e.toString());
                            }
                        }

                        @Override
                        public void onCompleteResponse(ChatResponse response) {
                            if (response != null) {
                                usage[0] = response.tokenUsage();
                            }
                            latch.countDown();
                        }

                        @Override
                        public void onError(Throwable error) {
                            failed.set(true);
                            String text = error == null ? "" : String.valueOf(error.getMessage());
                            String mapped = mapUpstreamError(text);
                            errorCode[0] = mapped;
                            errorMessage[0] = "GLEAN-3006".equals(mapped) ? "模型服务限流，请稍后重试"
                                    : "GLEAN-3007".equals(mapped) ? "提问上下文过长，请精简后重试" : "模型响应超时，请稍后重试";
                            latch.countDown();
                        }
                    });
            if (!latch.await(props.getAi().getDeepseek().getTimeout().toSeconds() + 30, TimeUnit.SECONDS)) {
                failed.set(true);
                errorCode[0] = "GLEAN-3005";
                errorMessage[0] = "模型响应超时，请稍后重试";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failed.set(true);
            errorCode[0] = "GLEAN-3005";
            errorMessage[0] = "模型响应超时，请稍后重试";
        } catch (RuntimeException e) {
            failed.set(true);
            errorCode[0] = mapUpstreamError(String.valueOf(e.getMessage()));
            errorMessage[0] = "模型响应超时，请稍后重试";
            log.warn("追问调用异常: {}", e.toString());
        }

        long latency = System.currentTimeMillis() - start;
        Integer tokensIn = usage[0] == null ? null : usage[0].inputTokenCount();
        Integer tokensOut = usage[0] == null ? null : usage[0].outputTokenCount();
        try {
            llmLogService.record(userId, sessionId, messageId, "FOLLOWUP", "deepseek",
                    props.getAi().getDeepseek().getModel(), tokensIn, tokensOut, (int) latency, !failed.get(),
                    errorCode[0]);
        } catch (RuntimeException e) {
            log.warn("写 llm_call_log 失败（不影响主流程）: {}", e.toString());
        }

        boolean clarify = false;
        String clarifyQuestion = null;
        List<String> options = new ArrayList<>();
        String text = full.toString();
        // A131：CHAT 会话永不进入 clarify 分支（契约 §5.3：CHAT 不得发 need_clarify）
        if (!chatMode && !failed.get() && text.trim().startsWith("{")) {
            try {
                JsonNode node = jsonMapper.readTree(stripFences(text));
                if (node != null && node.path("clarify").asBoolean(false)) {
                    clarify = true;
                    clarifyQuestion = node.path("question").asString(null);
                    JsonNode opts = node.path("options");
                    if (opts != null && opts.isArray()) {
                        for (JsonNode n : opts) {
                            if (n.isTextual()) {
                                options.add(n.asString());
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                log.debug("澄清 JSON 解析失败，按普通正文处理: {}", e.toString());
            }
        }
        if (clarify && excludeClarifyJson(text)) {
            text = "";
        }
        return new FollowupOutcome(failed.get(), errorCode[0], errorMessage[0], tokensIn, tokensOut, clarify,
                clarifyQuestion, options, text);
    }

    private boolean excludeClarifyJson(String text) {
        return text != null && text.trim().startsWith("{");
    }

    private String buildPrompt(String questionMd, String solutionMd, String content, JsonNode anchors,
            boolean chatMode) {
        if (chatMode) {
            // A131：无题面的 CHAT —— 只用 chat.md，不给题面/解析，也不允许模型反问
            StringBuilder sb = new StringBuilder(promptRepository.chatPrompt());
            sb.append("\n\n【学习者原话】\n").append(nullToEmpty(content));
            sb.append("\n\n【锚点 anchors】\n")
                    .append(anchors == null || anchors.isNull() ? "null" : anchors.toString());
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder(promptRepository.followupPrompt());
        sb.append("\n\n【题目】\n").append(nullToEmpty(questionMd));
        sb.append("\n\n【完整解析】\n").append(nullToEmpty(solutionMd));
        sb.append("\n\n【追问原文】\n").append(nullToEmpty(content));
        sb.append("\n\n【锚点 anchors】\n").append(anchors == null || anchors.isNull() ? "null" : anchors.toString());
        return sb.toString();
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String stripFences(String text) {
        String t = text.trim();
        if (t.startsWith("```")) {
            int firstBreak = t.indexOf('\n');
            if (firstBreak > 0) {
                t = t.substring(firstBreak + 1);
            }
            if (t.endsWith("```")) {
                t = t.substring(0, t.length() - 3);
            }
        }
        return t.trim();
    }

    private static String mapUpstreamError(String text) {
        String lower = text == null ? "" : text.toLowerCase();
        if (lower.contains("429") || lower.contains("rate limit") || lower.contains("rate_limit")) {
            return "GLEAN-3006";
        }
        if (lower.contains("context") || lower.contains("too long") || lower.contains("maximum") ) {
            return "GLEAN-3007";
        }
        return "GLEAN-3005";
    }
}