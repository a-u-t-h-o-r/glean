package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** POST /api/reviews/sessions/{sessionId}/records 请求。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReviewRecordRequest(Long reviewItemId, String result, Integer elapsedMs) {
}