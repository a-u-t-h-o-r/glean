package com.glean.domain.dto;

import java.util.List;

/** POST /api/cards/{cardId}/sediments 响应。 */
public record CardAddSedimentsResponse(Long cardId, List<Long> added, List<Long> skipped) {
}