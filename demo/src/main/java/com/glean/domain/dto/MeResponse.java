package com.glean.domain.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** GET /api/auth/me 的响应体（api-spec §5.1），不暴露 passwordHash。 */
public record MeResponse(
        Long id,
        String username,
        String displayName,
        JsonNode profile,
        Boolean profileCompleted,
        OffsetDateTime createdAt) {
}
