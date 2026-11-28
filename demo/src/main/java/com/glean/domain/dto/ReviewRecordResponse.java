package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** 提交自评后的复习项新状态。 */
public record ReviewRecordResponse(Long reviewItemId, OffsetDateTime dueAt, Integer intervalDays,
        Integer masteryBefore, Integer masteryAfter, Long knowledgePointId, SessionProgress session) {

    /** 本次会话进度。 */
    public record SessionProgress(Integer doneCount, Integer itemCount) {
    }
}