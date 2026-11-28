package com.glean.domain.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** POST /api/cards 请求。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardCreateRequest(String title, Long knowledgePointId, String summaryMd, List<Long> sedimentIds) {
}