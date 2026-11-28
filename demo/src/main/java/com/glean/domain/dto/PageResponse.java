package com.glean.domain.dto;

import java.util.List;

/** 页面结构（api-spec §5.2 GET /api/pages/{pageId}，不含 replayed）。 */
public record PageResponse(
        Long pageId,
        String status,
        String source,
        Integer imageWidth,
        Integer imageHeight,
        Integer questionCount,
        String detectNote,
        List<QuestionSummary> questions) {
}
