package com.glean.domain.dto;

import java.util.List;

import tools.jackson.databind.JsonNode;

/** 知识点详情（api-spec §5.6 GET /api/library/knowledge-points/{id}）。 */
public record KnowledgePointDetailResponse(Long id, String code, String name, String subject, String descriptionMd,
        Integer mastery, Integer sampleCount, List<SedimentBrief> sediments, List<PublicQuestionBrief> publicQuestions) {

    /** 沉淀摘要。 */
    public record SedimentBrief(Long id, String stemMd, String methodMd) {
    }

    /** 公共题摘要。 */
    public record PublicQuestionBrief(Long id, String stemMd, Integer difficulty) {
    }

    /** 公共库列表项。 */
    public record PublicKnowledgePoint(Long id, String code, String name, String subject, Integer level, Long parentId) {
    }

    /** 公共知识点详情。 */
    public record PublicKnowledgePointDetail(Long id, String code, String name, String subject, Integer level,
            String descriptionMd, JsonNode aliases, List<Long> prereqIds, List<Long> relatedIds,
            long publicQuestionCount) {
    }
}