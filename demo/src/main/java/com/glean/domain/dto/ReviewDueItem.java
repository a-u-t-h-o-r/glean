package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** 复习到期项（api-spec §5.7 GET /api/reviews/due）。 */
public record ReviewDueItem(Long reviewItemId, Long sedimentId, Long knowledgePointId, String stemMd,
        String methodMd, OffsetDateTime dueAt, Integer intervalDays, Integer lastMastery, boolean imageAvailable) {
}