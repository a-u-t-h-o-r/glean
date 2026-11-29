package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.databind.JsonNode;

/** POST /api/sessions/{sessionId}/messages 请求（SSE）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FollowupRequest(String content, JsonNode anchors, Long pageId) {
}