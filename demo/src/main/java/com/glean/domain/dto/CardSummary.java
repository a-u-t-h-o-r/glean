package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** 卡片列表项（api-spec §5.6 GET /api/cards）。 */
public record CardSummary(Long id, String title, Long knowledgePointId, Integer sedimentCount,
        OffsetDateTime updatedAt) {
}