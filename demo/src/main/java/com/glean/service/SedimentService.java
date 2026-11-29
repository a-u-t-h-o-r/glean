package com.glean.service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.util.JsonbTypeHandler;
import com.glean.common.util.VectorTypeHandler;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.SedimentConfirmRequest;
import com.glean.domain.dto.SedimentConfirmResponse;
import com.glean.domain.dto.SedimentPatchRequest;
import com.glean.domain.dto.SedimentPendingItem;
import com.glean.domain.dto.SedimentResponse;
import com.glean.domain.dto.SedimentSummary;
import com.glean.domain.dto.SimilarResponse;
import com.glean.domain.entity.CardSediment;
import com.glean.domain.entity.KnowledgePoint;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Mastery;
import com.glean.domain.entity.ReviewItem;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.CardSedimentMapper;
import com.glean.mapper.KnowledgePointMapper;
import com.glean.mapper.MasteryMapper;
import com.glean.mapper.QuestionMapper;
import com.glean.mapper.ReviewItemMapper;
import com.glean.mapper.SedimentMapper;
import com.glean.mapper.SimilarRow;

import tools.jackson.databind.ObjectMapper;

/** 沉淀 8 端点（api-spec §5.5）。 */
@Service
public class SedimentService {

    private static final int MAX_PAGE_SIZE = 100;

    private final SedimentMapper sedimentMapper;

    private final KnowledgePointMapper knowledgePointMapper;

    private final ReviewItemMapper reviewItemMapper;

    private final MasteryMapper masteryMapper;

    private final CardSedimentMapper cardSedimentMapper;

    private final QuestionMapper questionMapper;

    private final ObjectMapper objectMapper;

    public SedimentService(SedimentMapper sedimentMapper, KnowledgePointMapper knowledgePointMapper,
            ReviewItemMapper reviewItemMapper, MasteryMapper masteryMapper,
            CardSedimentMapper cardSedimentMapper, QuestionMapper questionMapper, ObjectMapper objectMapper) {
        this.sedimentMapper = sedimentMapper;
        this.knowledgePointMapper = knowledgePointMapper;
        this.reviewItemMapper = reviewItemMapper;
        this.masteryMapper = masteryMapper;
        this.cardSedimentMapper = cardSedimentMapper;
        this.questionMapper = questionMapper;
        this.objectMapper = objectMapper;
    }

    public PagedResult<SedimentSummary> list(Long userId, Integer page, Integer size, String subject, String status,
            Long knowledgePointId, String q, String sort) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        LambdaQueryWrapper<Sediment> w = new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .isNull(Sediment::getDeletedAt);
        if (subject != null && !subject.isBlank()) {
            w.eq(Sediment::getSubject, subject);
        }
        if (status != null && !status.isBlank()) {
            w.eq(Sediment::getStatus, status);
        }
        if (knowledgePointId != null) {
            // MP 的 apply 只认 {0} 占位（对照 AuthService.findByUsername），裸 ? 会原样进 SQL 并抛
            // "sql not contains: {0}" → 500；jsonb 包含判断还需显式 ::jsonb 转型
            w.apply("knowledge_point_ids @> {0}::jsonb", "[" + knowledgePointId + "]");
        }
        if (q != null && !q.isBlank()) {
            w.and(x -> x.like(Sediment::getStemMd, q).or().like(Sediment::getMethodMd, q)
                    .or().like(Sediment::getPitfallsMd, q));
        }
        if ("createdAt_asc".equals(sort)) {
            w.orderByAsc(Sediment::getCreatedAt);
        } else {
            w.orderByDesc(Sediment::getCreatedAt);
        }
        Page<Sediment> result = sedimentMapper.selectPage(new Page<>(p, s), w);
        List<SedimentSummary> items = new ArrayList<>();
        for (Sediment d : result.getRecords()) {
            items.add(new SedimentSummary(d.getId(), d.getSubject(), d.getStemMd(), d.getMethodMd(), d.getStatus(),
                    d.getErrorCauseSource(), readJson(d.getKnowledgePointIds()), d.getConfidence(),
                    d.getCreatedAt(), d.getUpdatedAt()));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    public SedimentResponse get(Long userId, Long sedimentId) {
        return toResponse(loadOwned(userId, sedimentId));
    }

    @Transactional
    public SedimentResponse patch(Long userId, Long sedimentId, SedimentPatchRequest req) {
        Sediment s = loadOwned(userId, sedimentId);
        if (!"pending".equals(s.getStatus()) && !"draft".equals(s.getStatus())
                && !"confirmed".equals(s.getStatus())) {
            throw new GleanException(ErrorCode.SEDIMENT_STATUS_INVALID, Map.of("status", s.getStatus()));
        }
        checkVersion(s, req == null ? null : req.version());
        applyPatch(s, req);
        s.setVersion(s.getVersion() + 1);
        sedimentMapper.updateById(s);
        return toResponse(sedimentMapper.selectById(sedimentId));
    }

    @Transactional
    public SedimentConfirmResponse confirm(Long userId, Long sedimentId, SedimentConfirmRequest req) {
        Sediment s = loadOwned(userId, sedimentId);
        if ("confirmed".equals(s.getStatus())) {
            throw new GleanException(ErrorCode.SEDIMENT_STATUS_INVALID, Map.of("status", s.getStatus()));
        }
        checkVersion(s, req == null ? null : req.version());
        SedimentPatchRequest patch = req == null ? null : req.patch();
        boolean manualFixed = patch != null
                && (notBlank(patch.methodMd()) || notBlank(patch.pitfallsMd()) || notBlank(patch.errorCauseMd()));
        if (!"pending".equals(s.getStatus()) && !manualFixed) {
            throw new GleanException(ErrorCode.GATE_NOT_PASSED, Map.of("status", s.getStatus()));
        }
        applyPatch(s, patch);
        s.setStatus("confirmed");
        s.setVersion(s.getVersion() + 1);
        sedimentMapper.updateById(s);
        ReviewItem item = upsertReviewItem(userId, s);
        bumpMastery(userId, s);
        return new SedimentConfirmResponse(s.getId(), s.getStatus(), s.getVersion(), item.getId());
    }

    @Transactional
    public void reject(Long userId, Long sedimentId, String reason) {
        Sediment s = loadOwned(userId, sedimentId);
        s.setDeletedAt(OffsetDateTime.now());
        sedimentMapper.updateById(s);
    }

    @Transactional
    public void delete(Long userId, Long sedimentId) {
        Sediment s = loadOwned(userId, sedimentId);
        s.setDeletedAt(OffsetDateTime.now());
        sedimentMapper.updateById(s);
        cardSedimentMapper.delete(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getSedimentId, sedimentId));
        reviewItemMapper.delete(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getSedimentId, sedimentId));
    }

    public PagedResult<SedimentPendingItem> pending(Long userId, Integer page, Integer size, String subject) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        LambdaQueryWrapper<Sediment> w = new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .eq(Sediment::getStatus, "draft")
                .isNull(Sediment::getDeletedAt);
        if (subject != null && !subject.isBlank()) {
            w.eq(Sediment::getSubject, subject);
        }
        w.orderByDesc(Sediment::getCreatedAt);
        Page<Sediment> result = sedimentMapper.selectPage(new Page<>(p, s), w);
        // subject 以 question.subject 为准（api-spec v1.13 §5.5）；question 被删或缺失时回落 sediment.subject
        Map<Long, String> questionSubjects = new HashMap<>();
        List<Long> questionIds = result.getRecords().stream()
                .map(Sediment::getQuestionId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (!questionIds.isEmpty()) {
            for (Question q : questionMapper.selectBatchIds(questionIds)) {
                if (q.getSubject() != null) {
                    questionSubjects.put(q.getId(), q.getSubject());
                }
            }
        }
        List<SedimentPendingItem> items = new ArrayList<>();
        for (Sediment d : result.getRecords()) {
            String subjectValue = questionSubjects.get(d.getQuestionId());
            if (subjectValue == null) {
                subjectValue = d.getSubject();
            }
            if (subjectValue == null) {
                subjectValue = "MATH";
            }
            items.add(new SedimentPendingItem(d.getId(), d.getStemMd(), d.getStatus(), subjectValue, d.getConfidence(),
                    readJson(d.getGateReport())));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    public SimilarResponse similar(Long userId, Long sedimentId, Integer limit) {
        Sediment s = loadOwned(userId, sedimentId);
        int n = (limit == null || limit < 1) ? 5 : Math.min(limit, 10);
        if (s.getEmbedding() == null || s.getEmbedding().length == 0) {
            return new SimilarResponse(List.of());
        }
        String vec = VectorTypeHandler.toLiteral(s.getEmbedding());
        List<SimilarResponse.Item> items = new ArrayList<>();
        for (SimilarRow row : sedimentMapper.similar(userId, sedimentId, vec, n)) {
            items.add(new SimilarResponse.Item(row.getId(), row.getStemMd(),
                    row.getSimilarity() == null ? null : Math.round(row.getSimilarity() * 1000d) / 1000d));
        }
        return new SimilarResponse(items);
    }

    private Sediment loadOwned(Long userId, Long sedimentId) {
        Sediment s = sedimentMapper.selectById(sedimentId);
        if (s == null || s.getDeletedAt() != null) {
            throw new GleanException(ErrorCode.SEDIMENT_NOT_FOUND, null);
        }
        if (!s.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.FORBIDDEN, null);
        }
        return s;
    }

    private void checkVersion(Sediment s, Integer version) {
        if (version != null && !version.equals(s.getVersion())) {
            throw new GleanException(ErrorCode.OPTIMISTIC_LOCK, Map.of("version", s.getVersion()));
        }
    }

    private void applyPatch(Sediment s, SedimentPatchRequest req) {
        if (req == null) {
            return;
        }
        if (req.methodMd() != null) {
            s.setMethodMd(req.methodMd());
        }
        if (req.pitfallsMd() != null) {
            s.setPitfallsMd(req.pitfallsMd());
        }
        if (req.errorCauseMd() != null) {
            s.setErrorCauseMd(req.errorCauseMd());
            s.setErrorCauseSource("USER_EDIT");
        }
        if (req.knowledgePointIds() != null) {
            for (Long kp : req.knowledgePointIds()) {
                KnowledgePoint point = knowledgePointMapper.selectById(kp);
                if (point == null || Boolean.FALSE.equals(point.getIsActive())) {
                    throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND, Map.of("id", kp));
                }
            }
            s.setKnowledgePointIds(writeJson(req.knowledgePointIds()));
        }
    }

    private ReviewItem upsertReviewItem(Long userId, Sediment s) {
        ReviewItem existing = reviewItemMapper.selectOne(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getSedimentId, s.getId()));
        if (existing != null) {
            return existing;
        }
        ReviewItem item = new ReviewItem();
        item.setUserId(userId);
        item.setSedimentId(s.getId());
        item.setDueAt(OffsetDateTime.now());
        item.setIntervalDays(1);
        item.setEase(new BigDecimal("2.50"));
        item.setLapses(0);
        item.setCreatedAt(OffsetDateTime.now());
        if (s.getKnowledgePointIds() != null) {
            List<Long> ids = jsonIds(s.getKnowledgePointIds());
            if (!ids.isEmpty()) {
                item.setKnowledgePointId(ids.get(0));
            }
        }
        reviewItemMapper.insert(item);
        return reviewItemMapper.selectById(item.getId());
    }

    private void bumpMastery(Long userId, Sediment s) {
        List<Long> ids = jsonIds(s.getKnowledgePointIds());
        for (Long kp : ids) {
            int updated = masteryMapper.update(null, new LambdaUpdateWrapper<Mastery>()
                    .eq(Mastery::getUserId, userId)
                    .eq(Mastery::getKnowledgePointId, kp)
                    .setSql("sample_count = sample_count + 1"));
            if (updated == 0) {
                Mastery m = new Mastery();
                m.setUserId(userId);
                m.setKnowledgePointId(kp);
                m.setMastery((short) 0);
                m.setSampleCount(1);
                m.setUpdatedAt(OffsetDateTime.now());
                masteryMapper.insert(m);
            }
        }
    }

    private SedimentResponse toResponse(Sediment d) {
        return new SedimentResponse(d.getId(), d.getSubject(), d.getStemMd(), d.getSolutionMd(),
                d.getFinalAnswer(), d.getMethodMd(), d.getPitfallsMd(), d.getErrorCauseMd(),
                d.getErrorCauseSource(), readJson(d.getKnowledgePointIds()), readJson(d.getGateReport()),
                d.getStatus(), d.getConfidence(), d.getVersion(), d.getQuestionId(), d.getSessionId(),
                d.getCreatedAt(), d.getUpdatedAt());
    }

    private List<Long> jsonIds(String json) {
        List<Long> ids = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return ids;
        }
        for (var node : objectMapper.readTree(json)) {
            if (node.isNumber()) {
                ids.add(node.asLong());
            }
        }
        return ids;
    }

    private tools.jackson.databind.JsonNode readJson(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createArrayNode();
        }
        return objectMapper.readTree(json);
    }

    private String writeJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private static boolean notBlank(String v) {
        return v != null && !v.isBlank();
    }
}