package com.glean.domain.dto;

import java.time.OffsetDateTime;

/** 会话详情（api-spec §5.4）。 */
public record SessionResponse(Long id, String mode, String title, Long questionId,
        OffsetDateTime lastActiveAt, OffsetDateTime archivedAt, long messageCount) {
}