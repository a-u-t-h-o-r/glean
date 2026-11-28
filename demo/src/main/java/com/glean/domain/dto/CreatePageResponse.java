package com.glean.domain.dto;

import java.util.List;

/** 建页响应（api-spec §5.2 POST /api/pages）：PageResponse 全键 + 顶层 replayed。 */
public record CreatePageResponse(
        Long pageId,
        String status,
        String source,
        Integer imageWidth,
        Integer imageHeight,
        Integer questionCount,
        String detectNote,
        List<QuestionSummary> questions,
        boolean replayed) {
}
