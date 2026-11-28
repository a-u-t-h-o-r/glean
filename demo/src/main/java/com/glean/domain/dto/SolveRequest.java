package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 求解请求（api-spec §5.3）：style 当前只允许 step_by_step；sessionId 在 M1 忽略。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SolveRequest(String subject, String style, String hint, Long sessionId) {
}
