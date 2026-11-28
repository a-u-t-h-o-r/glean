package com.glean.domain.dto;

/** 200 { questionId, solveState, sessionId }（retry 新建 SOLVE 会话，旧解答保留）。 */
public record RetryResponse(Long questionId, String solveState, Long sessionId) {
}