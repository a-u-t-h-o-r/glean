package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** 卡片列表项（api-spec §5.6 GET /api/cards；v1.29 增 origin，服务端写前端只读）。 */
public record CardSummary(Long id, String title, Long knowledgePointId, Integer sedimentCount,
        String origin, OffsetDateTime updatedAt) {
}