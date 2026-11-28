package com.glean.domain.dto;

import java.util.List;

import tools.jackson.databind.JsonNode;

/** GET /api/trace/messages/{messageId}（来源可查的最小实现）。 */
public record TraceMessageResponse(Long messageId, String model, Integer tokensIn, Integer tokensOut, Integer latencyMs,
        List<JsonNode> sources, JsonNode quality) {
}