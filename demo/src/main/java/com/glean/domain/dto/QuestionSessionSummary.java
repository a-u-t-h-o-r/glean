package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** GET /api/questions/{questionId}/sessions 的 items[]。 */
public record QuestionSessionSummary(Long id, String mode, String title, OffsetDateTime lastActiveAt) {
}