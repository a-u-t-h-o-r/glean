package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** PATCH /api/questions/{questionId}/subject 响应（api-spec v1.29 §5.2）。 */
public record QuestionSubjectResponse(Long id, String subject, OffsetDateTime updatedAt) {
}