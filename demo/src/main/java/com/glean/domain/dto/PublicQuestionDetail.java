package com.glean.domain.dto;

import tools.jackson.databind.JsonNode;

/** 公共题详情（api-spec §5.8，只读）。 */
public record PublicQuestionDetail(Long id, Long knowledgePointId, String subject, String stemMd, String solutionMd,
        String answer, String methodMd, String pitfallsMd, Integer difficulty, JsonNode provenance) {
}