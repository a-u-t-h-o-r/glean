package com.glean.domain.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** 单题详情（api-spec §5.2 GET /api/questions/{questionId}），null 键也下发。 */
public record QuestionResponse(
        Long id,
        Long pageId,
        Integer orderIndex,
        String subject,
        String stemMd,
        JsonNode stemBlocks,
        String solveState,
        String errorMessage,
        String createSource,
        JsonNode mergedFrom,
        Long latestSessionId,
        Long sedimentId,
        OffsetDateTime createdAt) {
}
