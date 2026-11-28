package com.glean.domain.dto;

/** A122（api-spec v1.29 §5.9）：`GET /api/meta/subjects` 列表项。 */
public record SubjectOptionResponse(String code, String label, Integer questionCount, Integer sortOrder) {
}
