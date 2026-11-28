package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 重拆请求（api-spec §5.2 POST /api/pages/{pageId}/reparse）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReparseRequest(String hint, Boolean keepExisting) {
}
