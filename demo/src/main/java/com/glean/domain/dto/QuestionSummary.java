package com.glean.domain.dto;

import java.math.BigDecimal;

import tools.jackson.databind.JsonNode;

/**
 * 建页/取页响应里的题目摘要（api-spec §5.2 questions[]）。
 *
 * <p>splitConfidence / splitBbox 是 v1.23 的只读信号：前者为识图阶段模型自评置信度（null=未提供），
 * 后者为该题在原图上的相对位置 {x,y,w,h}（null=未提供）；两者都不参与任何自动判定。
 */
public record QuestionSummary(
        Long id,
        Integer orderIndex,
        String subject,
        String stemMd,
        JsonNode stemBlocks,
        BigDecimal splitConfidence,
        JsonNode splitBbox,
        String solveState,
        /** A134（契约 v1.37 §5.2）：done 时的答案首句（≤200 字），其余状态为 null；前端不得为看答案逐题拉详情。 */
        String shortAnswer) {
}