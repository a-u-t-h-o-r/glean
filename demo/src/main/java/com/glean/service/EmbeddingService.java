package com.glean.service;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.glean.config.GleanProperties;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;

/**
 * 向量化（backend-guide §9：qwen3.7-text-embedding，dimensions=1024）。
 * 真实上游实测：单次请求最多 20 条，超过报 400 "batch size is invalid ... not be larger than 20"
 * （docs/backend-ai-probe-001 §1⑤），故按 20 条分批。
 * 每次调用（含失败）写一条 llm_call_log，purpose=EMBED、provider=bailian，只计输入 token。
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    static final int BATCH_SIZE = 20;

    private final EmbeddingModel qwenEmbeddingModel;
    private final LlmLogService llmLogService;
    private final GleanProperties props;

    public EmbeddingService(EmbeddingModel qwenEmbeddingModel, LlmLogService llmLogService, GleanProperties props) {
        this.qwenEmbeddingModel = qwenEmbeddingModel;
        this.llmLogService = llmLogService;
        this.props = props;
    }

    /** 单条向量化；失败返回 null 并已记日志（调用方决定是否降级）。 */
    public float[] embed(String text, Long userId) {
        List<float[]> vectors = embedAll(List.of(text == null ? "" : text), userId);
        return vectors.isEmpty() ? null : vectors.get(0);
    }

    /** 批量向量化，按 20 条分批；任一批失败则整体返回已成功的部分（长度可能小于入参）。 */
    public List<float[]> embedAll(List<String> texts, Long userId) {
        List<float[]> vectors = new ArrayList<>(texts.size());
        if (texts.isEmpty()) {
            return vectors;
        }
        int dimension = props.getAi().getBailian().getEmbeddingDimension();
        String model = props.getAi().getBailian().getEmbeddingModel();
        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            List<String> batch = texts.subList(start, Math.min(start + BATCH_SIZE, texts.size()));
            List<TextSegment> segments = new ArrayList<>(batch.size());
            for (String text : batch) {
                segments.add(TextSegment.from(text == null ? "" : text));
            }
            long begin = System.currentTimeMillis();
            try {
                Response<List<Embedding>> response = qwenEmbeddingModel.embedAll(segments);
                int latencyMs = (int) (System.currentTimeMillis() - begin);
                TokenUsage usage = response.tokenUsage();
                Integer tokensIn = usage == null || usage.inputTokenCount() == null ? null : usage.inputTokenCount();
                for (Embedding embedding : response.content()) {
                    float[] vector = embedding.vector();
                    if (vector.length != dimension) {
                        log.warn("embedding 维度与配置不一致 expected={} actual={} model={}", dimension, vector.length,
                                model);
                    }
                    vectors.add(vector);
                }
                llmLogService.recordEmbedding(userId, model, tokensIn, latencyMs, true, null);
            } catch (RuntimeException e) {
                int latencyMs = (int) (System.currentTimeMillis() - begin);
                log.warn("embedding 调用失败 model={} batch={} err={}", model, batch.size(), e.toString());
                llmLogService.recordEmbedding(userId, model, null, latencyMs, false, "GLEAN-9002");
                break;
            }
        }
        return vectors;
    }

}
