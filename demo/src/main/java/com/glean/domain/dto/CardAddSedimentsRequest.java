package com.glean.domain.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** POST /api/cards/{cardId}/sediments 请求。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CardAddSedimentsRequest(List<Long> sedimentIds, String role) {
}