package com.glean.domain.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** 异步任务（api-spec §5.9 GET /api/jobs/{jobId}）。 */
public record JobResponse(
        Long id,
        String type,
        String status,
        JsonNode result,
        String errorMessage,
        Integer attempts,
        OffsetDateTime createdAt,
        OffsetDateTime finishedAt) {
}
