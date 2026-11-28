package com.glean.domain.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.JsonNode;

/** 列表摘要：不含 solutionMd 全文（api-spec §5.5）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SedimentSummary(Long id, String subject, String stemMd, String methodMd, String status,
        String errorCauseSource, JsonNode knowledgePointIds, BigDecimal confidence,
        OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}