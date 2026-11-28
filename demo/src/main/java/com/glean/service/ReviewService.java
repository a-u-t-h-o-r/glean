package com.glean.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.util.UploadStorage;
import com.glean.domain.dto.ReviewDueItem;
import com.glean.domain.dto.ReviewDueResponse;
import com.glean.domain.dto.ReviewRecordRequest;
import com.glean.domain.dto.ReviewRecordResponse;
import com.glean.domain.dto.ReviewSessionCreateRequest;
import com.glean.domain.dto.ReviewSessionDetailResponse;
import com.glean.domain.dto.ReviewSessionStartResponse;
import com.glean.domain.dto.ReviewStatsResponse;
import com.glean.domain.entity.Mastery;
import com.glean.domain.entity.Page;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.ReviewItem;
import com.glean.domain.entity.ReviewRecord;
import com.glean.domain.entity.ReviewSession;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.MasteryMapper;
import com.glean.mapper.PageMapper;
import com.glean.mapper.QuestionMapper;
import com.glean.mapper.ReviewItemMapper;
import com.glean.mapper.ReviewRecordMapper;
import com.glean.mapper.ReviewSessionMapper;
import com.glean.mapper.SedimentMapper;

/** 复习 5 端点（api-spec §5.7）：到期清单、会话、自评、会话详情、统计。 */
@Service
public class ReviewService {

    private static final int DEFAULT_LIMIT = 20;

    private static final int MAX_LIMIT = 50;

    private final ReviewItemMapper reviewItemMapper;

    private final ReviewSessionMapper reviewSessionMapper;

    private final ReviewRecordMapper reviewRecordMapper;

    private final SedimentMapper sedimentMapper;

    private final MasteryMapper masteryMapper;

    private final QuestionMapper questionMapper;

    private final PageMapper pageMapper;

    private final UploadStorage uploadStorage;

    public ReviewService(ReviewItemMapper reviewItemMapper, ReviewSessionMapper reviewSessionMapper,
            ReviewRecordMapper reviewRecordMapper, SedimentMapper sedimentMapper, MasteryMapper masteryMapper,
            QuestionMapper questionMapper, PageMapper pageMapper, UploadStorage uploadStorage) {
        this.reviewItemMapper = reviewItemMapper;
        this.reviewSessionMapper = reviewSessionMapper;
        this.reviewRecordMapper = reviewRecordMapper;
        this.sedimentMapper = sedimentMapper;
        this.masteryMapper = masteryMapper;
        this.questionMapper = questionMapper;
        this.pageMapper = pageMapper;
        this.uploadStorage = uploadStorage;
    }

    public ReviewDueResponse due(Long userId, Integer limit, String subject) {
        List<ReviewDueItem> items = collectDue(userId, limit, subject);
        return new ReviewDueResponse(items, items.size());
    }

    @Transactional
    public ReviewSessionStartResponse startSession(Long userId, ReviewSessionCreateRequest request) {
        Integer limit = request == null ? null : request.limit();
        String subject = request == null ? null : request.subject();
        List<ReviewDueItem> items = collectDue(userId, limit, subject);
        ReviewSession session = new ReviewSession();
        session.setUserId(userId);
        session.setItemCount(items.size());
        session.setDoneCount(0);
        session.setStartedAt(OffsetDateTime.now());
        reviewSessionMapper.insert(session);
        return new ReviewSessionStartResponse(session.getId(), items.size(), items);
    }

    @Transactional
    public ReviewRecordResponse record(Long userId, Long sessionId, ReviewRecordRequest request) {
        ReviewSession session = reviewSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.REVIEW_ITEM_NOT_FOUND, Map.of("sessionId", sessionId));
        }
        if (session.getEndedAt() != null) {
            throw new GleanException(ErrorCode.REVIEW_SESSION_ENDED, Map.of("sessionId", sessionId));
        }
        if (request == null || request.reviewItemId() == null) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", List.of("reviewItemId")));
        }
        String result = request.result() == null ? "" : request.result().toUpperCase();
        if (!List.of("AGAIN", "HARD", "GOOD", "EASY").contains(result)) {
            throw new GleanException(ErrorCode.REVIEW_RESULT_INVALID, Map.of("fields", List.of("result")));
        }
        ReviewItem item = reviewItemMapper.selectById(request.reviewItemId());
        if (item == null || !item.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.REVIEW_ITEM_NOT_FOUND, Map.of("reviewItemId", request.reviewItemId()));
        }

        int masteryBefore = currentMastery(userId, item.getKnowledgePointId());
        int masteryAfter = masteryAfter(result, masteryBefore);
        int intervalDays = nextInterval(item, result);
        BigDecimal ease = nextEase(item.getEase(), result);
        int lapses = item.getLapses() == null ? 0 : item.getLapses();
        if ("AGAIN".equals(result)) {
            lapses++;
        }
        OffsetDateTime dueAt = OffsetDateTime.now().plusDays(intervalDays);

        reviewItemMapper.update(null, new LambdaUpdateWrapper<ReviewItem>()
                .eq(ReviewItem::getId, item.getId())
                .set(ReviewItem::getIntervalDays, intervalDays)
                .set(ReviewItem::getEase, ease)
                .set(ReviewItem::getLapses, lapses)
                .set(ReviewItem::getDueAt, dueAt)
                .set(ReviewItem::getLastReviewedAt, OffsetDateTime.now()));

        writeMastery(userId, item.getKnowledgePointId(), masteryAfter);

        ReviewRecord record = new ReviewRecord();
        record.setSessionId(sessionId);
        record.setReviewItemId(item.getId());
        record.setResult(result);
        record.setMasteryBefore((short) masteryBefore);
        record.setMasteryAfter((short) masteryAfter);
        record.setElapsedMs(request.elapsedMs());
        reviewRecordMapper.insert(record);

        int doneCount = (session.getDoneCount() == null ? 0 : session.getDoneCount()) + 1;
        reviewSessionMapper.update(null, new LambdaUpdateWrapper<ReviewSession>()
                .eq(ReviewSession::getId, sessionId)
                .set(ReviewSession::getDoneCount, doneCount));

        return new ReviewRecordResponse(item.getId(), dueAt, intervalDays, masteryBefore, masteryAfter,
                item.getKnowledgePointId(), new ReviewRecordResponse.SessionProgress(doneCount,
                        session.getItemCount()));
    }

    public ReviewSessionDetailResponse session(Long userId, Long sessionId) {
        ReviewSession session = reviewSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.REVIEW_ITEM_NOT_FOUND, Map.of("sessionId", sessionId));
        }
        List<ReviewRecord> records = reviewRecordMapper.selectList(new LambdaQueryWrapper<ReviewRecord>()
                .eq(ReviewRecord::getSessionId, sessionId)
                .orderByAsc(ReviewRecord::getId));
        List<ReviewSessionDetailResponse.RecordItem> items = new ArrayList<>();
        for (ReviewRecord r : records) {
            items.add(new ReviewSessionDetailResponse.RecordItem(r.getId(), r.getReviewItemId(), r.getResult(),
                    r.getMasteryBefore() == null ? null : r.getMasteryBefore().intValue(),
                    r.getMasteryAfter() == null ? null : r.getMasteryAfter().intValue(),
                    r.getElapsedMs(), r.getCreatedAt()));
        }
        return new ReviewSessionDetailResponse(session.getId(), session.getItemCount(), session.getDoneCount(),
                session.getStartedAt(), session.getEndedAt(), items);
    }

    public ReviewStatsResponse stats(Long userId) {
        OffsetDateTime now = OffsetDateTime.now();
        long dueToday = reviewItemMapper.selectCount(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getUserId, userId)
                .le(ReviewItem::getDueAt, now));
        long learnedTotal = reviewItemMapper.selectCount(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getUserId, userId));
        Map<String, Long> distribution = new LinkedHashMap<>();
        for (int i = 0; i <= 3; i++) {
            distribution.put(String.valueOf(i), 0L);
        }
        for (Mastery m : masteryMapper.selectList(new LambdaQueryWrapper<Mastery>()
                .eq(Mastery::getUserId, userId))) {
            int key = m.getMastery() == null ? 0 : m.getMastery();
            distribution.merge(String.valueOf(key), 1L, Long::sum);
        }
        ReviewItem next = reviewItemMapper.selectOne(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getUserId, userId)
                .orderByAsc(ReviewItem::getDueAt)
                .last("limit 1"));
        return new ReviewStatsResponse(dueToday, learnedTotal, distribution, streakDays(userId),
                next == null ? null : next.getDueAt());
    }

    private List<ReviewDueItem> collectDue(Long userId, Integer limit, String subject) {
        int size = limit == null ? DEFAULT_LIMIT : Math.min(Math.max(limit, 1), MAX_LIMIT);
        List<ReviewItem> items = reviewItemMapper.selectList(new LambdaQueryWrapper<ReviewItem>()
                .eq(ReviewItem::getUserId, userId)
                .le(ReviewItem::getDueAt, OffsetDateTime.now())
                .orderByAsc(ReviewItem::getDueAt)
                .last("limit " + size));
        List<ReviewDueItem> out = new ArrayList<>();
        for (ReviewItem item : items) {
            Sediment sediment = sedimentMapper.selectById(item.getSedimentId());
            if (sediment == null || sediment.getDeletedAt() != null) {
                continue;
            }
            if (subject != null && !subject.isBlank() && !subject.equalsIgnoreCase(sediment.getSubject())) {
                continue;
            }
            out.add(new ReviewDueItem(item.getId(), sediment.getId(), item.getKnowledgePointId(),
                    sediment.getStemMd(), sediment.getMethodMd(), item.getDueAt(), item.getIntervalDays(),
                    currentMastery(userId, item.getKnowledgePointId()), imageAvailable(sediment)));
        }
        return out;
    }

    /** 原图过保留期被清理时 stemMd 仍可读（PRD §5-F5），此处只报可用性，不下发 URL。 */
    private boolean imageAvailable(Sediment sediment) {
        Question question = sediment.getQuestionId() == null ? null : questionMapper.selectById(sediment.getQuestionId());
        if (question == null || question.getPageId() == null) {
            return false;
        }
        Page page = pageMapper.selectById(question.getPageId());
        if (page == null || page.getImagePath() == null || page.getImagePath().isBlank()) {
            return false;
        }
        return uploadStorage.exists(page.getImagePath());
    }

    private int currentMastery(Long userId, Long knowledgePointId) {
        if (knowledgePointId == null) {
            return 0;
        }
        Mastery m = masteryMapper.selectOne(new LambdaQueryWrapper<Mastery>()
                .eq(Mastery::getUserId, userId)
                .eq(Mastery::getKnowledgePointId, knowledgePointId)
                .last("limit 1"));
        return m == null || m.getMastery() == null ? 0 : m.getMastery();
    }

    private void writeMastery(Long userId, Long knowledgePointId, int mastery) {
        if (knowledgePointId == null) {
            return;
        }
        Mastery current = masteryMapper.selectOne(new LambdaQueryWrapper<Mastery>()
                .eq(Mastery::getUserId, userId)
                .eq(Mastery::getKnowledgePointId, knowledgePointId)
                .last("limit 1"));
        if (current == null) {
            Mastery created = new Mastery();
            created.setUserId(userId);
            created.setKnowledgePointId(knowledgePointId);
            created.setMastery((short) mastery);
            created.setSampleCount(1);
            masteryMapper.insert(created);
            return;
        }
        masteryMapper.update(null, new LambdaUpdateWrapper<Mastery>()
                .eq(Mastery::getUserId, userId)
                .eq(Mastery::getKnowledgePointId, knowledgePointId)
                .set(Mastery::getMastery, (short) mastery)
                .set(Mastery::getSampleCount, (current.getSampleCount() == null ? 0 : current.getSampleCount()) + 1));
    }
    private int masteryAfter(String result, int before) {
        int next = switch (result) {
            case "AGAIN" -> before - 1;
            case "HARD" -> before;
            case "GOOD" -> before + 1;
            default -> before + 1;
        };
        return Math.max(0, Math.min(3, next));
    }

    private int nextInterval(ReviewItem item, String result) {
        int interval = item.getIntervalDays() == null || item.getIntervalDays() < 1 ? 1 : item.getIntervalDays();
        BigDecimal ease = item.getEase() == null ? new BigDecimal("2.50") : item.getEase();
        return switch (result) {
            case "AGAIN" -> 1;
            case "HARD" -> Math.max(1, (int) Math.round(interval * 1.2));
            case "GOOD" -> Math.max(1, (int) Math.round(interval * ease.doubleValue()));
            default -> Math.max(1, (int) Math.round(interval * ease.doubleValue() * 1.3));
        };
    }

    private BigDecimal nextEase(BigDecimal ease, String result) {
        BigDecimal base = ease == null ? new BigDecimal("2.50") : ease;
        BigDecimal next = switch (result) {
            case "AGAIN" -> base.subtract(new BigDecimal("0.20"));
            case "HARD" -> base.subtract(new BigDecimal("0.05"));
            case "GOOD" -> base.add(new BigDecimal("0.05"));
            default -> base.add(new BigDecimal("0.15"));
        };
        next = next.setScale(2, RoundingMode.HALF_UP);
        if (next.compareTo(new BigDecimal("1.30")) < 0) {
            next = new BigDecimal("1.30");
        }
        if (next.compareTo(new BigDecimal("3.00")) > 0) {
            next = new BigDecimal("3.00");
        }
        return next;
    }

    /** 连续天数：从今天（或昨天）往回数有自评记录的自然日。 */
    private int streakDays(Long userId) {
        List<ReviewSession> sessions = reviewSessionMapper.selectList(new LambdaQueryWrapper<ReviewSession>()
                .eq(ReviewSession::getUserId, userId));
        if (sessions.isEmpty()) {
            return 0;
        }
        List<Long> sessionIds = sessions.stream().map(ReviewSession::getId).toList();
        List<ReviewRecord> records = reviewRecordMapper.selectList(new LambdaQueryWrapper<ReviewRecord>()
                .in(ReviewRecord::getSessionId, sessionIds));
        List<LocalDate> days = records.stream()
                .map(r -> r.getCreatedAt() == null ? null : r.getCreatedAt().toLocalDate())
                .filter(d -> d != null)
                .distinct()
                .sorted((a, b) -> b.compareTo(a))
                .toList();
        if (days.isEmpty()) {
            return 0;
        }
        LocalDate today = LocalDate.now();
        if (!days.get(0).equals(today) && !days.get(0).equals(today.minusDays(1))) {
            return 0;
        }
        int streak = 1;
        LocalDate cursor = days.get(0);
        for (int i = 1; i < days.size(); i++) {
            if (days.get(i).equals(cursor.minusDays(1))) {
                streak++;
                cursor = days.get(i);
            } else if (days.get(i).isBefore(cursor.minusDays(1))) {
                break;
            }
        }
        return streak;
    }
}