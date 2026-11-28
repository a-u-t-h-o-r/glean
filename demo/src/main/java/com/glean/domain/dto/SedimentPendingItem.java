package com.glean.domain.dto;

import java.math.BigDecimal;

import tools.jackson.databind.JsonNode;

/**
 * 待定区条目（api-spec v1.13 §5.5）：精简 DTO，只下发 6 个字段。
 *
 * <p>字段顺序：id / stemMd / status / subject / confidence / gateReport。
 * subject 取自 question.subject（缺失时回落 sediment.subject，再回落 "MATH"），
 * 供待定区显示科目标签。
 */
public record SedimentPendingItem(Long id, String stemMd, String status, String subject, BigDecimal confidence,
        JsonNode gateReport) {
}