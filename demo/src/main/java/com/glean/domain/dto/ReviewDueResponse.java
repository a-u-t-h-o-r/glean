package com.glean.domain.dto;

import java.util.List;

/** GET /api/reviews/due 响应。 */
public record ReviewDueResponse(List<ReviewDueItem> items, long totalDue) {
}