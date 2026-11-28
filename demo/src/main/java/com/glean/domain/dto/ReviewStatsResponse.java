package com.glean.domain.dto;

import java.time.OffsetDateTime;
import java.util.Map;

/** GET /api/reviews/stats 响应。 */
public record ReviewStatsResponse(long dueToday, long learnedTotal, Map<String, Long> masteryDistribution,
        int streakDays, OffsetDateTime nextDueAt) {
}