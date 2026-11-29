package com.glean.domain.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** 会话消息（api-spec §5.3 GET /api/sessions/{sessionId}/messages）。 */
public record MessageResponse(Long id, Long sessionId, Long parentMessageId, Long pageId, String role,
        String contentMd, JsonNode anchors, JsonNode quality, JsonNode refs, Integer tokensIn, Integer tokensOut,
        String model, String status, OffsetDateTime createdAt) {
}