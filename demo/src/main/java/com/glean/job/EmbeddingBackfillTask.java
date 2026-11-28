package com.glean.job;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.domain.entity.AsyncJob;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.AsyncJobMapper;
import com.glean.mapper.SedimentMapper;
import com.glean.service.SedimentPipeline;

import tools.jackson.databind.json.JsonMapper;

/**
 * A21 EMBED_BACKFILL：历史沉淀（embedding is null）永远进不了 similar，这里按批回填。
 *
 * <p>单批 ≤20 条（百炼硬上限，21 条报 batch size is invalid）；已有排队/运行中的回填任务时不再新建，
 * 避免重复消耗额度。不外露新端点，纯后台任务。
 */
@Component
public class EmbeddingBackfillTask {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingBackfillTask.class);

    private static final int BATCH = 20;

    private final SedimentMapper sedimentMapper;


    private final AsyncJobMapper asyncJobMapper;

    private final SedimentPipeline pipeline;

    private final JsonMapper jsonMapper;

    public EmbeddingBackfillTask(SedimentMapper sedimentMapper, AsyncJobMapper asyncJobMapper,
            SedimentPipeline pipeline, JsonMapper jsonMapper) {
        this.sedimentMapper = sedimentMapper;
        this.asyncJobMapper = asyncJobMapper;
        this.pipeline = pipeline;
        this.jsonMapper = jsonMapper;
    }

    @Scheduled(initialDelay = 60_000L, fixedDelay = 600_000L)
    public void tick() {
        try {
            enqueueOnce();
        } catch (RuntimeException e) {
            log.warn("回填任务排队失败 err={}", e.toString());
        }
    }

    /** 手动触发一次（测试与运维复用）；返回新建的 jobId，无待回填数据时返回 null。 */
    public Long enqueueOnce() {
        Long active = asyncJobMapper.selectCount(new LambdaQueryWrapper<AsyncJob>()
                .eq(AsyncJob::getType, "EMBED_BACKFILL")
                .in(AsyncJob::getStatus, List.of("queued", "running")));
        if (active != null && active > 0) {
            return null;
        }
        List<Sediment> pending = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .isNull(Sediment::getEmbedding)
                .isNull(Sediment::getDeletedAt)
                .orderByAsc(Sediment::getId)
                .last("limit " + BATCH));
        List<Long> ids = new ArrayList<>();
        for (Sediment s : pending) {
            ids.add(s.getId());
        }
        if (ids.isEmpty()) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sedimentIds", ids);
        AsyncJob job = new AsyncJob();
        job.setUserId(pending.get(0).getUserId());
        job.setType("EMBED_BACKFILL");
        job.setStatus("queued");
        job.setPayload(jsonMapper.writeValueAsString(payload));
        job.setAttempts(0);
        asyncJobMapper.insert(job);
        pipeline.dispatch(job.getId());
        return job.getId();
    }
}