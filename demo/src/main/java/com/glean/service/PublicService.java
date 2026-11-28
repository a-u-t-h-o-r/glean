package com.glean.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.KnowledgePointDetailResponse;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.PublicQuestionDetail;
import com.glean.domain.entity.KnowledgePoint;
import com.glean.domain.entity.PublicQuestion;
import com.glean.mapper.KnowledgePointEdgeMapper;
import com.glean.mapper.KnowledgePointMapper;
import com.glean.mapper.PublicQuestionMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 公共库只读 3 端点（api-spec §5.8）：空库返回空列表，不报错。 */
@Service
public class PublicService {

    private static final int MAX_PAGE_SIZE = 100;

    private final KnowledgePointMapper knowledgePointMapper;

    private final PublicQuestionMapper publicQuestionMapper;

    private final KnowledgePointEdgeMapper edgeMapper;

    private final ObjectMapper objectMapper;

    public PublicService(KnowledgePointMapper knowledgePointMapper, PublicQuestionMapper publicQuestionMapper,
            KnowledgePointEdgeMapper edgeMapper, ObjectMapper objectMapper) {
        this.knowledgePointMapper = knowledgePointMapper;
        this.publicQuestionMapper = publicQuestionMapper;
        this.edgeMapper = edgeMapper;
        this.objectMapper = objectMapper;
    }

    public PagedResult<KnowledgePointDetailResponse.PublicKnowledgePoint> knowledgePoints(String subject, Integer level,
            Long parentId, Integer page, Integer size) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 50 : Math.min(size, MAX_PAGE_SIZE);
        QueryWrapper<KnowledgePoint> wrapper = new QueryWrapper<KnowledgePoint>().eq("is_active", true);
        if (subject != null && !subject.isBlank()) {
            wrapper.eq("subject", subject);
        }
        if (level != null) {
            wrapper.eq("level", level);
        }
        if (parentId != null) {
            wrapper.eq("parent_id", parentId);
        }
        wrapper.orderByAsc("code");
        Page<KnowledgePoint> result = knowledgePointMapper.selectPage(new Page<>(p, s), wrapper);
        List<KnowledgePointDetailResponse.PublicKnowledgePoint> items = new ArrayList<>();
        for (KnowledgePoint point : result.getRecords()) {
            items.add(new KnowledgePointDetailResponse.PublicKnowledgePoint(point.getId(), point.getCode(),
                    point.getName(), point.getSubject(), point.getLevel() == null ? null : point.getLevel().intValue(),
                    point.getParentId()));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    public KnowledgePointDetailResponse.PublicKnowledgePointDetail knowledgePoint(Long knowledgePointId) {
        KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
        if (point == null || Boolean.FALSE.equals(point.getIsActive())) {
            throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND,
                    Map.of("knowledgePointId", knowledgePointId));
        }
        long questions = publicQuestionMapper.selectCount(new LambdaQueryWrapper<PublicQuestion>()
                .eq(PublicQuestion::getKnowledgePointId, knowledgePointId)
                .eq(PublicQuestion::getIsActive, true));
        return new KnowledgePointDetailResponse.PublicKnowledgePointDetail(point.getId(), point.getCode(),
                point.getName(), point.getSubject(), point.getLevel() == null ? null : point.getLevel().intValue(),
                point.getDescriptionMd(), readJson(point.getAliases()), edgeMapper.prereqIds(knowledgePointId),
                edgeMapper.relatedIds(knowledgePointId), questions);
    }

    public PublicQuestionDetail question(Long publicQuestionId) {
        PublicQuestion question = publicQuestionMapper.selectById(publicQuestionId);
        if (question == null || Boolean.FALSE.equals(question.getIsActive())) {
            throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND,
                    Map.of("publicQuestionId", publicQuestionId));
        }
        return new PublicQuestionDetail(question.getId(), question.getKnowledgePointId(), question.getSubject(),
                question.getStemMd(), question.getSolutionMd(), question.getAnswer(), question.getMethodMd(),
                question.getPitfallsMd(),
                question.getDifficulty() == null ? null : question.getDifficulty().intValue(),
                readJson(question.getProvenance()));
    }

    private JsonNode readJson(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.nullNode();
        }
        return objectMapper.readTree(json);
    }
}