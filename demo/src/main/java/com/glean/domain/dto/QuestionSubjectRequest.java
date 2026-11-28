package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** PATCH /api/questions/{questionId}/subject 请求（api-spec v1.29 §5.2）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record QuestionSubjectRequest(String subject) {
}