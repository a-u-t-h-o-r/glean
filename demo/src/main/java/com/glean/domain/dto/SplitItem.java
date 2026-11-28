package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 拆题的一段题面（POST /api/questions/{questionId}/split）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SplitItem(String stemMd) {
}