package com.glean.domain.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** 沉淀完整对象：embedding 不下发。 */
public record SedimentResponse(Long id, String subject, String stemMd, String solutionMd, String finalAnswer,
        String methodMd, String pitfallsMd, String errorCauseMd, String errorCauseSource,
        JsonNode knowledgePointIds, JsonNode gateReport, String status, BigDecimal confidence,
        Integer version, Long questionId, Long sessionId, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}