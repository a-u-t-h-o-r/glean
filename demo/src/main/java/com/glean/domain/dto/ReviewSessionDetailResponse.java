package com.glean.domain.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** GET /api/reviews/sessions/{sessionId} 响应。 */
public record ReviewSessionDetailResponse(Long id, Integer itemCount, Integer doneCount,
        OffsetDateTime startedAt, OffsetDateTime endedAt, List<RecordItem> records) {

    /** 单条自评记录。 */
    public record RecordItem(Long id, Long reviewItemId, String result, Integer masteryBefore,
            Integer masteryAfter, Integer elapsedMs, OffsetDateTime createdAt) {
    }
}