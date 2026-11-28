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
import tools.jackson.databind.json.JsonMapper;

/**
 * P4 沉淀抽取的契约校验（backend-guide §9.4 输出格式 + §9.5 一次重试 → 降级）。
 */
class SedimentExtractorTest {

    private static final String VALID_JSON = """
            {"stemMd":"求 $\\\\lim_{x\\\\to 0}\\\\frac{\\\\sin x}{x}$","solutionMd":"## 分步解析\\n### 1 直接代入","finalAnswer":"$1$","methodMd":"先代入再变形","pitfallsMd":null,"errorCauseMd":null,"knowledgePointNames":["极限·等价无穷小"],"confidence":0.86}
            """;

    static class ScriptedChatModel implements ChatModel {
        private final Deque<Object> script = new ArrayDeque<>();
        private int calls;

        void thenReturn(String text) {
            script.add(text);
        }

        @Override
        public ChatResponse chat(ChatRequest request) {
            calls += 1;
            Object next = script.isEmpty() ? "" : script.poll();
            return ChatResponse.builder()
                    .aiMessage(AiMessage.from((String) next))
                    .tokenUsage(new TokenUsage(120, 60))
                    .build();
        }
    }

    static class RecordingLogService extends LlmLogService {
        private int calls;
        private final List<Boolean> selfCorrections = new ArrayList<>();

        RecordingLogService(GleanProperties props) {
            super(null, props);
        }

        @Override
        public void record(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
                Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode) {
            calls += 1;
        }

        /** A53：抽取器走 12 参重载（带 selfCorrectionDetected），必须一并拦下。 */
        @Override
        public void record(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
                Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode,
                Boolean selfCorrectionDetected) {
            calls += 1;
            selfCorrections.add(selfCorrectionDetected);
        }
    }

    private static SedimentExtractor extractor(ScriptedChatModel model, RecordingLogService logs) {
        return new SedimentExtractor(model, new PromptRepository(), logs, new JsonMapper());
    }

    @Test
    void parsesPureJsonOnFirstTry() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn(VALID_JSON);
        RecordingLogService logs = new RecordingLogService(new GleanProperties());

        SedimentExtractor.SedimentResult result = extractor(model, logs).extract("题面", "解析", null, 1L, 2L, 3L);

        assertThat(result.failed()).isFalse();
        SedimentExtractor.SedimentDraft draft = result.draft();
        assertThat(draft.stemMd()).contains("sin x");
        assertThat(draft.finalAnswer()).isEqualTo("$1$");
        assertThat(draft.pitfallsMd()).isNull();
        assertThat(draft.errorCauseMd()).isNull();
        assertThat(draft.knowledgePointNames()).containsExactly("极限·等价无穷小");
        assertThat(draft.confidence()).isNotNull();
        assertThat(draft.confidence().doubleValue()).isEqualTo(0.86);
        assertThat(model.calls).isEqualTo(1);
        assertThat(logs.calls).isEqualTo(1);
        assertThat(logs.selfCorrections).containsExactly(Boolean.FALSE);
    }

    @Test
    void flagsSelfCorrectionWhenModelReportsIt() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn(VALID_JSON.replace("\"confidence\":0.86", "\"confidence\":0.86,\"selfCorrectionDetected\":true"));
        RecordingLogService logs = new RecordingLogService(new GleanProperties());

        SedimentExtractor.SedimentResult result = extractor(model, logs).extract("题面", "解析", null, 1L, null, null);

        assertThat(result.failed()).isFalse();
        assertThat(result.draft().selfCorrectionDetected()).isTrue();
        assertThat(logs.selfCorrections).containsExactly(Boolean.TRUE);
    }

    @Test
    void retriesExactlyOnceAfterNonJson() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("好的，已为你整理：题面如下");
        model.thenReturn("```json\n" + VALID_JSON + "\n```");
        RecordingLogService logs = new RecordingLogService(new GleanProperties());

        SedimentExtractor.SedimentResult result = extractor(model, logs).extract("题面", "解析", "学生问：为什么这里取极限", 1L,
                null, null);

        assertThat(result.failed()).isFalse();
        assertThat(model.calls).isEqualTo(2);
        assertThat(logs.calls).isEqualTo(2);
    }

    @Test
    void failsAfterSecondBadJson() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.thenReturn("not json at all");
        model.thenReturn("{\"solutionMd\":\"有解析但没题面\"}");
        RecordingLogService logs = new RecordingLogService(new GleanProperties());

        SedimentExtractor.SedimentResult result = extractor(model, logs).extract("题面", "解析", null, 1L, null, null);

        assertThat(result.failed()).isTrue();
        assertThat(result.draft()).isNull();
        assertThat(model.calls).isEqualTo(2);
        assertThat(logs.calls).isEqualTo(2);
    }

    @Test
    void stripFencesHandlesPlainJson() {
        assertThat(SedimentExtractor.stripFences("  {\"a\":1}  ")).isEqualTo("{\"a\":1}");
        assertThat(SedimentExtractor.stripFences("```json\n{\"a\":1}\n```")).isEqualTo("{\"a\":1}");
        assertThat(SedimentExtractor.stripFences("没有 JSON")).isNull();
    }
}