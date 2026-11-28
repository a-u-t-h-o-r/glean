package com.glean.domain.dto;

import java.util.List;

/** POST /api/reviews/sessions 响应（会话开始时快照题目集合）。 */
public record ReviewSessionStartResponse(Long id, Integer itemCount, List<ReviewDueItem> items) {
}