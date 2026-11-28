package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** POST /api/cards/suggest 请求（只建议、不落库）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardSuggestRequest(Long knowledgePointId, Integer limit) {
}