package com.glean.domain.dto.admin;

import java.time.OffsetDateTime;
import java.util.List;

/** 学科词表管理（A96）。 */
public record AdminSubjectResponse(
        String code,
        String label,
        String origin,
        String status,
        Integer sortOrder,
        long questionCount,
        long sedimentCount,
        OffsetDateTime createdAt) {

    public record ListResponse(List<AdminSubjectResponse> items, long total) {
    }

    public record MergeRequest(String into) {
    }

    public record MergeResponse(String code, String status, String into, long questionsRewritten, long sedimentsRewritten) {
    }
}