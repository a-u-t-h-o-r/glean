package com.glean.job;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.domain.entity.PublicQuestion;
import com.glean.mapper.PublicQuestionMapper;
import com.glean.service.EmbeddingService;

/**
 * A32 公共题向量回填：V5 种子入库后 public_question.embedding 全空，相似题召回对公共库恒空。
 *
 * <p>为什么不复用 EMBED_BACKFILL job：{@code async_job.user_id} 是 NOT NULL（V2 DDL），而公共题没有
 * owner —— 塞给某个真实用户会让「系统任务」出现在该用户的 GET /api/jobs 里、并把费用算到他头上。
 * 故公共题回填做成**无 job 的定时任务**，直接分批回填；个人沉淀仍走 EMBED_BACKFILL job（保留可观测性）。
 *
 * <p>单批 ≤20 条（百炼硬上限，21 条报 batch size is invalid）。
 */
@Component
public class PublicEmbeddingBackfillTask {

    private static final Logger log = LoggerFactory.getLogger(PublicEmbeddingBackfillTask.class);

    private static final int BATCH = 20;

    private final PublicQuestionMapper publicQuestionMapper;

    private final EmbeddingService embeddingService;

    public PublicEmbeddingBackfillTask(PublicQuestionMapper publicQuestionMapper,
            EmbeddingService embeddingService) {
        this.publicQuestionMapper = publicQuestionMapper;
        this.embeddingService = embeddingService;
    }

    @Scheduled(initialDelay = 45_000L, fixedDelay = 600_000L)
    public void tick() {
        try {
            backfillOnce();
        } catch (RuntimeException e) {
            log.warn("公共题向量回填失败 err={}", e.toString());
        }
    }

    /** 手动触发一次（运维与测试复用）：返回本次回填条数。 */
    public int backfillOnce() {
        List<PublicQuestion> pending = publicQuestionMapper.selectList(new LambdaQueryWrapper<PublicQuestion>()
                .isNull(PublicQuestion::getEmbedding)
                .eq(PublicQuestion::getIsActive, true)
                .orderByAsc(PublicQuestion::getId)
                .last("limit " + BATCH));
        if (pending.isEmpty()) {
            return 0;
        }
        List<String> texts = new ArrayList<>();
        for (PublicQuestion question : pending) {
            texts.add(embeddingTextOf(question));
        }
        List<float[]> vectors = embeddingService.embedAll(texts, null);
        int updated = 0;
        for (int i = 0; i < pending.size() && i < vectors.size(); i++) {
            float[] vector = vectors.get(i);
            if (vector == null) {
                continue;
            }
            PublicQuestion question = pending.get(i);
            question.setEmbedding(vector);
            publicQuestionMapper.updateById(question);
            updated++;
        }
        if (updated > 0) {
            log.info("公共题向量回填 updated={} remaining≈{}", updated, pending.size() - updated);
        }
        return updated;
    }

    private String embeddingTextOf(PublicQuestion question) {
        return (question.getStemMd() == null ? "" : question.getStemMd()) + "\n\n"
                + (question.getSolutionMd() == null ? "" : question.getSolutionMd());
    }
}
