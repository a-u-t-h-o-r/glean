package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** PATCH /api/cards/{cardId} 请求。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardPatchRequest(String title, String summaryMd, Long knowledgePointId) {
}