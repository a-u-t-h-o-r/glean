package com.glean.service;

import org.springframework.stereotype.Service;

import com.glean.common.error.GleanException;
import com.glean.domain.dto.JobResponse;
import com.glean.domain.entity.AsyncJob;
import com.glean.mapper.AsyncJobMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 异步任务查询（api-spec §5.9）。M1 只读，由求解流结束时插入的占位任务产生。 */
@Service
public class JobService {

    private final AsyncJobMapper asyncJobMapper;
    private final ObjectMapper objectMapper;

    public JobService(AsyncJobMapper asyncJobMapper, ObjectMapper objectMapper) {
        this.asyncJobMapper = asyncJobMapper;
        this.objectMapper = objectMapper;
    }

    public JobResponse get(Long userId, Long jobId) {
        AsyncJob job = asyncJobMapper.selectById(jobId);
        if (job == null) {
            throw GleanException.notFound();
        }
        if (!job.getUserId().equals(userId)) {
            throw GleanException.forbidden();
        }
        return new JobResponse(job.getId(), job.getType(), job.getStatus(), json(job.getResult()),
                job.getErrorMessage(), job.getAttempts(), job.getCreatedAt(), job.getFinishedAt());
    }

    private JsonNode json(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(value);
        } catch (Exception e) {
            return null;
        }
    }
}
