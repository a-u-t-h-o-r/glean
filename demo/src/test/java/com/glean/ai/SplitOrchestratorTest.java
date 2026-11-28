package com.glean.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.glean.config.GleanProperties;
import com.glean.service.LlmLogService;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import tools.jackson.databind.ObjectMapper;

/**
 * backend-guide §16.4：围栏剥离、恰好重试 1 次、两次失败走降级。
 * 用脚本化 ChatModel + 记录型 LlmLogService（不依赖 Mockito）。
 */
class SplitOrchestratorTest {

    private static final byte[] JPEG = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};
    private static final String VALID_JSON = """
            {"subject":"MATH","detectNote":null,"questions":[
              {"orderIndex":0,"stemMd":"求 $1+1$","confidence":0.9,"bbox":{"x":0.1,"y":0.1,"w":0.5,"h":0.2}},
              {"orderIndex":1,"stemMd":"求 $2+2$","confidence":0.8,"bbox":{"x":0.1,"y":0.4,"w":0.5,"h":0.2}}
            ]}
            """;

    /** 记录一次 llm_call_log 的关键字段。 */
    record LogCall(String purpose, String provider, Integer tokensIn, Integer tokensOut, boolean ok, String errorCode) {
    }

    static final class RecordingLogService extends LlmLogService {
        private final List<LogCall> calls = new ArrayList<>();

        RecordingLogService(GleanProperties props) {
            super(null, props);
        }

        @Override
        public void record(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
                           Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode) {
            calls.add(new LogCall(purpose, provider, tokensIn, tokensOut, ok, errorCode));
        }
    }

    private static final class ScriptedChatModel implements ChatModel {
        private final Deque<Object> script = new ArrayDeque<>();
        private int calls;

        void thenReturn(String text) {
            script.add(text);
        }

        void thenThrow(RuntimeException error) {
            script.add(error);
        }

        @Override
        public ChatResponse chat(ChatRequest request) {
            calls += 1;
            Object next = script.isEmpty() ? "" : script.poll();
            if (next instanceof RuntimeException error) {
                throw error;
            }
            return ChatResponse.builder()
                    .aiMessage(AiMessage.from((String) next))
                    .tokenUsage(new TokenUsage(100, 50))
                    .build();
        }
    }

    private static SplitOrchestrator orchestrator(ScriptedChatModel model, RecordingLogService logs,
                                                  GleanProperties props) {
        return new SplitOrchestrator(model, new PromptRepository(), props, logs, new ObjectMapper());
    }

    @Test
    void stripsCodeFencesOnFirstTry() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("```json\n" + VALID_JSON + "\n```");
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, "MATH", null, 1L);

        assertThat(result.failed()).isFalse();
        assertThat(result.questions()).hasSize(2);
        assertThat(result.questions().get(0).stemMd()).isEqualTo("求 $1+1$");
        assertThat(result.questions().get(1).orderIndex()).isEqualTo(1);
        assertThat(model.calls).isEqualTo(1);
        assertThat(logs.calls).hasSize(1);
        assertThat(logs.calls.get(0).purpose()).isEqualTo("SPLIT");
        assertThat(logs.calls.get(0).provider()).isEqualTo("bailian");
        assertThat(logs.calls.get(0).tokensIn()).isEqualTo(100);
        assertThat(logs.calls.get(0).tokensOut()).isEqualTo(50);
        assertThat(logs.calls.get(0).ok()).isTrue();
    }

    @Test
    void retriesExactlyOnceAfterInvalidJson() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("这不是 JSON");
        model.thenReturn(VALID_JSON);
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 9L);

        assertThat(result.failed()).isFalse();
        assertThat(result.questions()).hasSize(2);
        assertThat(model.calls).isEqualTo(2);
    }

    @Test
    void degradesToFailureWhenBothAttemptsFail() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("nope");
        model.thenReturn("still nope");
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 3L);

        assertThat(result.failed()).isTrue();
        assertThat(model.calls).isEqualTo(2);
        assertThat(logs.calls).hasSize(2);
        assertThat(logs.calls).anyMatch(call -> !call.ok());
    }

    @Test
    void upstreamExceptionReturnsFailureWithoutRetry() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenThrow(new IllegalStateException("boom"));
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 5L);

        assertThat(result.failed()).isTrue();
        assertThat(model.calls).isEqualTo(1);
        assertThat(logs.calls).hasSize(1);
        assertThat(logs.calls.get(0).ok()).isFalse();
    }

    @Test
    void nonNetworkSubjectFallsBackToMath() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("""
                {"subject":"CHEMISTRY","detectNote":null,"questions":[
                  {"orderIndex":0,"stemMd":"求 $1+1$","confidence":0.9,"bbox":{"x":0.1,"y":0.1,"w":0.5,"h":0.2}}
                ]}
                """);
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 1L);

        assertThat(result.subject()).isEqualTo("MATH");
        assertThat(result.questions()).hasSize(1);
        assertThat(result.questions().get(0).subject()).isEqualTo("MATH");
    }

    @Test
    void parsesConfidenceAndBboxForEachQuestion() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn(VALID_JSON);
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 11L);

        SplitOrchestrator.SplitQuestion first = result.questions().get(0);
        assertThat(first.confidence()).isEqualTo(0.9d);
        assertThat(first.bboxX()).isEqualTo(0.1d);
        assertThat(first.bboxY()).isEqualTo(0.1d);
        assertThat(first.bboxW()).isEqualTo(0.5d);
        assertThat(first.bboxH()).isEqualTo(0.2d);
    }

    @Test
    void missingConfidenceAndBboxStayNull() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("""
                {"subject":"MATH","detectNote":null,"questions":[
                  {"orderIndex":0,"stemMd":"求 $1+1$"}
                ]}
                """);
        GleanProperties props = new GleanProperties();
        RecordingLogService logs = new RecordingLogService(props);

        SplitOrchestrator.SplitResult result = orchestrator(model, logs, props).split(JPEG, null, null, 12L);

        SplitOrchestrator.SplitQuestion only = result.questions().get(0);
        assertThat(only.confidence()).isNull();
        assertThat(only.bboxX()).isNull();
        assertThat(only.bboxH()).isNull();
    }
}