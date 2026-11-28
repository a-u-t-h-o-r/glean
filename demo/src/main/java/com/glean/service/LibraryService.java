package com.glean.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.KnowledgePointDetailResponse;
import com.glean.domain.dto.KnowledgePointDetailResponse.PublicQuestionBrief;
import com.glean.domain.dto.KnowledgePointDetailResponse.SedimentBrief;
import com.glean.domain.dto.LibraryNode;
import com.glean.domain.dto.LibraryTreeResponse;
import com.glean.domain.entity.KnowledgePoint;
import com.glean.domain.entity.Mastery;
import com.glean.domain.entity.PublicQuestion;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.KnowledgePointMapper;
import com.glean.mapper.MasteryMapper;
import com.glean.mapper.PublicQuestionMapper;
import com.glean.mapper.SedimentMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 个人库树与知识点详情（api-spec §5.6 前两个端点）。冷启动空库返回空树，不报错。 */
@Service
public class LibraryService {

    private final KnowledgePointMapper knowledgePointMapper;

    private final SedimentMapper sedimentMapper;

    private final MasteryMapper masteryMapper;

    private final PublicQuestionMapper publicQuestionMapper;

    private final ObjectMapper objectMapper;

    public LibraryService(KnowledgePointMapper knowledgePointMapper, SedimentMapper sedimentMapper,
            MasteryMapper masteryMapper, PublicQuestionMapper publicQuestionMapper, ObjectMapper objectMapper) {
        this.knowledgePointMapper = knowledgePointMapper;
        this.sedimentMapper = sedimentMapper;
        this.masteryMapper = masteryMapper;
        this.publicQuestionMapper = publicQuestionMapper;
        this.objectMapper = objectMapper;
    }

    public LibraryTreeResponse tree(Long userId, String subject) {
        List<KnowledgePoint> points = knowledgePointMapper.selectList(new LambdaQueryWrapper<KnowledgePoint>()
                .eq(KnowledgePoint::getIsActive, true)
                .eq(subject != null && !subject.isBlank(), KnowledgePoint::getSubject, subject)
                .orderByAsc(KnowledgePoint::getCode));
        List<Sediment> sediments = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .in(Sediment::getStatus, "pending", "confirmed")
                .isNull(Sediment::getDeletedAt));
        Map<Long, Long> counts = new HashMap<>();
        long unmounted = 0;
        for (Sediment s : sediments) {
            List<Long> ids = readIds(s.getKnowledgePointIds());
            if (ids.isEmpty()) {
                unmounted++;
                continue;
            }
            for (Long id : ids) {
                counts.merge(id, 1L, Long::sum);
            }
        }
        Map<Long, Mastery> mastery = new HashMap<>();
        for (Mastery m : masteryMapper.selectList(new LambdaQueryWrapper<Mastery>()
                .eq(Mastery::getUserId, userId))) {
            mastery.put(m.getKnowledgePointId(), m);
        }
        Map<Long, List<KnowledgePoint>> byParent = new LinkedHashMap<>();
        for (KnowledgePoint p : points) {
            byParent.computeIfAbsent(p.getParentId(), k -> new ArrayList<>()).add(p);
        }
        List<LibraryNode> roots = new ArrayList<>();
        for (KnowledgePoint p : byParent.getOrDefault(null, List.of())) {
            roots.add(toNode(p, byParent, counts, mastery));
        }
        String treeSubject = subject != null && !subject.isBlank() ? subject
                : (points.isEmpty() ? null : points.get(0).getSubject());
        return new LibraryTreeResponse(treeSubject, roots, unmounted);
    }

    public KnowledgePointDetailResponse knowledgePoint(Long userId, Long knowledgePointId) {
        KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
        if (point == null || Boolean.FALSE.equals(point.getIsActive())) {
            throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND, Map.of("knowledgePointId", knowledgePointId));
        }
        List<Sediment> sediments = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .in(Sediment::getStatus, "pending", "confirmed")
                .isNull(Sediment::getDeletedAt)
                .last("limit 200"));
        List<SedimentBrief> briefs = new ArrayList<>();
        for (Sediment s : sediments) {
            if (readIds(s.getKnowledgePointIds()).contains(knowledgePointId)) {
                briefs.add(new SedimentBrief(s.getId(), s.getStemMd(), s.getMethodMd()));
            }
        }
        List<PublicQuestion> questions = publicQuestionMapper.selectList(new LambdaQueryWrapper<PublicQuestion>()
                .eq(PublicQuestion::getKnowledgePointId, knowledgePointId)
                .eq(PublicQuestion::getIsActive, true)
                .last("limit 50"));
        List<PublicQuestionBrief> questionBriefs = new ArrayList<>();
        for (PublicQuestion q : questions) {
            questionBriefs.add(new PublicQuestionBrief(q.getId(), q.getStemMd(),
                    q.getDifficulty() == null ? null : q.getDifficulty().intValue()));
        }
        Mastery mastery = masteryMapper.selectOne(new LambdaQueryWrapper<Mastery>()
                .eq(Mastery::getUserId, userId)
                .eq(Mastery::getKnowledgePointId, knowledgePointId)
                .last("limit 1"));
        return new KnowledgePointDetailResponse(point.getId(), point.getCode(), point.getName(), point.getSubject(),
                point.getDescriptionMd(), mastery == null || mastery.getMastery() == null ? null
                        : mastery.getMastery().intValue(),
                mastery == null ? 0 : mastery.getSampleCount(), briefs, questionBriefs);
    }

    private LibraryNode toNode(KnowledgePoint point, Map<Long, List<KnowledgePoint>> byParent,
            Map<Long, Long> counts, Map<Long, Mastery> mastery) {
        List<LibraryNode> children = new ArrayList<>();
        for (KnowledgePoint child : byParent.getOrDefault(point.getId(), List.of())) {
            children.add(toNode(child, byParent, counts, mastery));
        }
        Mastery m = mastery.get(point.getId());
        return new LibraryNode(point.getId(), point.getCode(), point.getName(), point.getLevel() == null ? null
                : point.getLevel().intValue(), "PUBLIC", counts.getOrDefault(point.getId(), 0L),
                m == null || m.getMastery() == null ? null : m.getMastery().intValue(), children);
    }

    private List<Long> readIds(String json) {
        List<Long> ids = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return ids;
        }
        JsonNode node = objectMapper.readTree(json);
        if (node != null && node.isArray()) {
            for (JsonNode n : node) {
                if (n.isNumber()) {
                    ids.add(n.asLong());
                }
            }
        }
        return ids;
    }
}