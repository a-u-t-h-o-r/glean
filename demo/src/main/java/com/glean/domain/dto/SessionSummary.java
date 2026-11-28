package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** GET /api/sessions 的 items[]。 */
public record SessionSummary(Long id, String mode, String title, Long questionId, OffsetDateTime lastActiveAt,
        Integer messageCount) {
}