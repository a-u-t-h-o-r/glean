package com.glean.ai;

import java.time.Duration;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.glean.config.GleanProperties;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;

/**
 * 四个手写 Bean（backend-guide §9）：不用 langchain4j-spring-boot-starter，禁止 @Primary，
 * 注入一律用参数名 / @Qualifier。M1 只用到 deepSeekChatModel、deepSeekStreamingModel、qwenVisionModel。
 */
@Configuration
public class LlmConfig {

    /**
     * DeepSeek 默认开启深度思考（首个 reasoning_content 比正文早约 600ms，首字节 1425ms vs 237ms）。
     * 求解/追问要求快速出字，故显式关闭；参数名以真实上游实测为准（docs/backend-ai-probe-001 §1④、002 §1B）。
     */
    private static final Map<String, Object> THINKING_DISABLED = Map.of("thinking", Map.of("type", "disabled"));

    @Bean
    public ChatModel deepSeekChatModel(GleanProperties props) {
        GleanProperties.DeepSeek cfg = props.getAi().getDeepseek();
        return OpenAiChatModel.builder()
                .baseUrl(cfg.getBaseUrl())
                .apiKey(cfg.getApiKey())
                .modelName(cfg.getModel())
                .timeout(cfg.getTimeout())
                .maxRetries(1)
                .logRequests(false)
                .logResponses(false)
                .customParameters(THINKING_DISABLED)
                .build();
    }

    @Bean
    public StreamingChatModel deepSeekStreamingModel(GleanProperties props) {
        GleanProperties.DeepSeek cfg = props.getAi().getDeepseek();
        return OpenAiStreamingChatModel.builder()
                .baseUrl(cfg.getBaseUrl())
                .apiKey(cfg.getApiKey())
                .modelName(cfg.getModel())
                .timeout(cfg.getTimeout())
                .logRequests(false)
                .logResponses(false)
                .customParameters(THINKING_DISABLED)
                .build();
    }

    /**
     * 向量化模型（M2 起使用）：百炼兼容模式，dimensions 固定 1024（实测确实返回 1024 维，
     * 见 docs/backend-ai-probe-001 §1⑤）。
     */
    @Bean
    public EmbeddingModel qwenEmbeddingModel(GleanProperties props) {
        GleanProperties.Bailian cfg = props.getAi().getBailian();
        return OpenAiEmbeddingModel.builder()
                .baseUrl(cfg.getBaseUrl())
                .apiKey(cfg.getApiKey())
                .modelName(cfg.getEmbeddingModel())
                .dimensions(cfg.getEmbeddingDimension())
                .timeout(Duration.ofSeconds(60))
                .maxRetries(1)
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    @Bean
    public ChatModel qwenVisionModel(GleanProperties props) {
        GleanProperties.Bailian cfg = props.getAi().getBailian();
        return OpenAiChatModel.builder()
                .baseUrl(cfg.getBaseUrl())
                .apiKey(cfg.getApiKey())
                .modelName(cfg.getVisionModel())
                .timeout(Duration.ofSeconds(90))
                .maxRetries(1)
                .logRequests(false)
                .logResponses(false)
                .build();
    }
}
