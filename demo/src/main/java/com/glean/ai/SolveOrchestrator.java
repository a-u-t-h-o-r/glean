package com.glean.ai;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.glean.config.GleanProperties;
import com.glean.mapper.MethodCandidateRow;
import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.TokenUsage;

/**
 * P2 单题求解（backend-guide §9.2）：流式透传模型输出，来源标记原样保留（api-spec §6.7 规则 6）。
 */
@Component
public class SolveOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(SolveOrchestrator.class);

    private final StreamingChatModel streamingModel;
    private final PromptRepository promptRepository;
    private final LlmLogService llmLogService;
    private final GleanProperties props;

    public SolveOrchestrator(StreamingChatModel deepSeekStreamingModel, PromptRepository promptRepository,
            LlmLogService llmLogService, GleanProperties props) {
        this.streamingModel = deepSeekStreamingModel;
        this.promptRepository = promptRepository;
        this.llmLogService = llmLogService;
        this.props = props;
    }

    /** 流内错误：code 为 GLEAN-3005/3006/3007。 */
    public record StreamOutcome(boolean failed, String errorCode, String errorMessage, Integer tokensIn,
            Integer tokensOut) {
    }

    public interface DeltaSink {
        void onDelta(String text);
    }

    /**
     * 同步等流结束（调用方在 sse- 线程里跑），每个 delta 回调一次。
     * 每次调用（含失败）写 1 条 llm_call_log，purpose=SOLVE。
     */
    public StreamOutcome stream(String questionMd, String subject, String hint, List<MethodCandidateRow> methods,
            Long userId, Long sessionId,
            Long messageId, DeltaSink sink) {
        String prompt = buildPrompt(questionMd, subject, hint, methods);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean failed = new AtomicBoolean(false);
        AtomicBoolean sinkBroken = new AtomicBoolean(false);
        String[] errorCode = new String[1];
        String[] errorMessage = new String[1];
        TokenUsage[] usage = new TokenUsage[1];
        long start = System.currentTimeMillis();

        try {
            streamingModel.chat(java.util.List.<dev.langchain4j.data.message.ChatMessage>of(UserMessage.from(prompt)), new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(String partialResponse) {
                    if (sinkBroken.get() || partialResponse == null || partialResponse.isEmpty()) {
                        return;
                    }
                    try {
                        sink.onDelta(partialResponse);
                    } catch (Exception e) {
                        // 客户端已断开：不再往外写，但让模型继续跑完以便落库
                        sinkBroken.set(true);
                        log.debug("delta 下发失败，标记客户端断开: {}", e.toString());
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
                    errorMessage[0] = mapped.equals("GLEAN-3006") ? "模型服务限流，请稍后重试"
                            : mapped.equals("GLEAN-3007") ? "题目上下文过长，请补充提示后重试" : "模型响应超时，请稍后重试";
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
        } catch (Exception e) {
            failed.set(true);
            errorCode[0] = mapUpstreamError(String.valueOf(e.getMessage()));
            errorMessage[0] = "模型服务暂时不可用，请稍后重试";
        }

        Integer tokensIn = usage[0] == null ? null : usage[0].inputTokenCount();
        Integer tokensOut = usage[0] == null ? null : usage[0].outputTokenCount();
        llmLogService.record(userId, sessionId, messageId, "SOLVE", "deepseek",
                props.getAi().getDeepseek().getModel(), tokensIn, tokensOut,
                (int) (System.currentTimeMillis() - start), !failed.get(), failed.get() ? errorCode[0] : null);
        return new StreamOutcome(failed.get(), errorCode[0], errorMessage[0], tokensIn, tokensOut);
    }

    /**
     * A60：提示词四段——solve.md + 【题目】+【学科】+【用户提示】+（可选）【参考方法】。
     * 参考方法为空时整段省略（不得输出空标题）；注入内容只有方法摘要与常见错，不含参考题答案。
     */
    private String buildPrompt(String questionMd, String subject, String hint, List<MethodCandidateRow> methods) {
        StringBuilder prompt = new StringBuilder(promptRepository.solvePrompt());
        prompt.append("\n\n【题目】\n").append(questionMd);
        if (subject != null && !subject.isBlank()) {
            prompt.append("\n\n【学科】").append(subject);
        }
        if (hint != null && !hint.isBlank()) {
            prompt.append("\n\n【用户提示】").append(hint);
        }
        if (methods != null && !methods.isEmpty()) {
            prompt.append("\n\n【参考方法】（仅供参考，不得照抄结论或条件）");
            int index = 1;
            for (MethodCandidateRow method : methods) {
                prompt.append("\n").append(index++).append(") [").append(method.code()).append("] ")
                        .append(truncate(method.methodMd(), 300));
                String pitfalls = truncate(method.pitfallsMd(), 120);
                if (pitfalls != null && !pitfalls.isBlank()) {
                    prompt.append("\n   常见错：").append(pitfalls);
                }
            }
        }
        return prompt.toString();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String mapUpstreamError(String text) {
        String lower = text == null ? "" : text.toLowerCase();
        if (lower.contains("429") || lower.contains("rate limit")) {
            return "GLEAN-3006";
        }
        if (lower.contains("context_length") || lower.contains("context length") || lower.contains("too long")) {
            return "GLEAN-3007";
        }
        return "GLEAN-3005";
    }
}
