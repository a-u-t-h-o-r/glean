package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** POST /api/reviews/sessions 请求。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReviewSessionCreateRequest(Integer limit, String subject) {
}