package com.glean.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.CardAddSedimentsRequest;
import com.glean.domain.dto.CardAddSedimentsResponse;
import com.glean.domain.dto.CardCreateRequest;
import com.glean.domain.dto.CardCreateResponse;
import com.glean.domain.dto.CardDetailResponse;
import com.glean.domain.dto.CardPatchRequest;
import com.glean.domain.dto.CardSuggestRequest;
import com.glean.domain.dto.CardSuggestResponse;
import com.glean.domain.dto.CardSummary;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.entity.Card;
import com.glean.domain.entity.CardSediment;
import com.glean.domain.entity.KnowledgePoint;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.CardMapper;
import com.glean.mapper.CardSedimentMapper;
import com.glean.mapper.KnowledgePointMapper;
import com.glean.mapper.SedimentMapper;

/** 卡片（api-spec §5.6）：卡片是视图不是新事实，删卡不删沉淀（PRD 铁律 2）。 */
@Service
public class CardService {

    private static final int MAX_PAGE_SIZE = 100;

    private static final int MAX_TYPICAL = 3;

    private final CardMapper cardMapper;

    private final CardSedimentMapper cardSedimentMapper;

    private final SedimentMapper sedimentMapper;

    private final KnowledgePointMapper knowledgePointMapper;

    private final CardSuggestionMemory suggestionMemory;

    public CardService(CardMapper cardMapper, CardSedimentMapper cardSedimentMapper, SedimentMapper sedimentMapper,
            KnowledgePointMapper knowledgePointMapper, CardSuggestionMemory suggestionMemory) {
        this.suggestionMemory = suggestionMemory;
        this.cardMapper = cardMapper;
        this.cardSedimentMapper = cardSedimentMapper;
        this.sedimentMapper = sedimentMapper;
        this.knowledgePointMapper = knowledgePointMapper;
    }

    public PagedResult<CardSummary> list(Long userId, Integer page, Integer size, Long knowledgePointId) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        Page<Card> result = cardMapper.selectPage(new Page<>(p, s), new LambdaQueryWrapper<Card>()
                .eq(Card::getUserId, userId)
                .eq(knowledgePointId != null, Card::getKnowledgePointId, knowledgePointId)
                .orderByDesc(Card::getUpdatedAt));
        List<CardSummary> items = new ArrayList<>();
        for (Card card : result.getRecords()) {
            items.add(new CardSummary(card.getId(), card.getTitle(), card.getKnowledgePointId(),
                    card.getSedimentCount(), card.getOrigin() == null ? "MANUAL" : card.getOrigin(),
                    card.getUpdatedAt()));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    @Transactional
    public CardCreateResponse create(Long userId, CardCreateRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", List.of("title")));
        }
        String title = request.title().trim();
        ensureTitleFree(userId, title, null);
        ensureKnowledgePoint(request.knowledgePointId());
        List<Long> sedimentIds = request.sedimentIds() == null ? List.of() : request.sedimentIds();
        ensureOwnedSediments(userId, sedimentIds);

        Card card = new Card();
        card.setUserId(userId);
        card.setTitle(title);
        card.setKnowledgePointId(request.knowledgePointId());
        card.setSummaryMd(request.summaryMd());
        card.setSedimentCount(sedimentIds.size());
        card.setOrigin(resolveOrigin(userId, request.knowledgePointId(), sedimentIds));
        cardMapper.insert(card);

        int order = 0;
        for (Long sedimentId : sedimentIds) {
            insertMember(card.getId(), sedimentId, "DETAIL", order++);
        }
        return new CardCreateResponse(card.getId(), card.getTitle(), sedimentIds.size());
    }

    public CardDetailResponse detail(Long userId, Long cardId) {
        Card card = loadOwned(userId, cardId);
        return toDetail(card);
    }

    @Transactional
    public CardDetailResponse patch(Long userId, Long cardId, CardPatchRequest request) {
        Card card = loadOwned(userId, cardId);
        if (request != null && request.title() != null && !request.title().isBlank()) {
            String title = request.title().trim();
            ensureTitleFree(userId, title, cardId);
            card.setTitle(title);
        }
        if (request != null && request.summaryMd() != null) {
            card.setSummaryMd(request.summaryMd());
        }
        if (request != null && request.knowledgePointId() != null) {
            ensureKnowledgePoint(request.knowledgePointId());
            card.setKnowledgePointId(request.knowledgePointId());
        }
        cardMapper.updateById(card);
        return toDetail(cardMapper.selectById(cardId));
    }

    @Transactional
    public void delete(Long userId, Long cardId) {
        Card card = loadOwned(userId, cardId);
        cardSedimentMapper.delete(new LambdaQueryWrapper<CardSediment>().eq(CardSediment::getCardId, card.getId()));
        cardMapper.deleteById(card.getId());
    }

    @Transactional
    public CardAddSedimentsResponse addSediments(Long userId, Long cardId, CardAddSedimentsRequest request) {
        Card card = loadOwned(userId, cardId);
        if (request == null || request.sedimentIds() == null || request.sedimentIds().isEmpty()) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", List.of("sedimentIds")));
        }
        String role = request.role() == null || request.role().isBlank() ? "DETAIL" : request.role().toUpperCase();
        ensureOwnedSediments(userId, request.sedimentIds());

        List<Long> existing = cardSedimentMapper.selectList(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, card.getId())).stream().map(CardSediment::getSedimentId).toList();
        List<CardSediment> current = cardSedimentMapper.selectList(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, card.getId()));
        long typicals = current.stream().filter(c -> "TYPICAL".equals(c.getRole())).count();
        List<Long> fresh = request.sedimentIds().stream().filter(id -> !existing.contains(id)).distinct().toList();
        if ("TYPICAL".equals(role) && typicals + fresh.size() > MAX_TYPICAL) {
            throw new GleanException(ErrorCode.CARD_TYPICAL_FULL, Map.of("reason",
                    "典型题最多 " + MAX_TYPICAL + " 个，请把其余标记为 DETAIL"));
        }

        int order = current.stream().map(CardSediment::getOrderIndex).filter(i -> i != null)
                .max(Integer::compareTo).orElse(-1) + 1;
        List<Long> added = new ArrayList<>();
        for (Long sedimentId : fresh) {
            insertMember(card.getId(), sedimentId, role, order++);
            added.add(sedimentId);
        }
        List<Long> skipped = request.sedimentIds().stream().filter(existing::contains).distinct().toList();
        refreshCount(card.getId());
        return new CardAddSedimentsResponse(card.getId(), added, skipped);
    }

    @Transactional
    public void removeSediment(Long userId, Long cardId, Long sedimentId) {
        Card card = loadOwned(userId, cardId);
        CardSediment member = cardSedimentMapper.selectOne(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, card.getId())
                .eq(CardSediment::getSedimentId, sedimentId)
                .last("limit 1"));
        if (member == null) {
            throw new GleanException(ErrorCode.CARD_NOT_FOUND, Map.of("sedimentId", sedimentId));
        }
        cardSedimentMapper.deleteById(member);
        refreshCount(card.getId());
    }

    public CardSuggestResponse suggest(Long userId, CardSuggestRequest request) {
        Long knowledgePointId = request == null ? null : request.knowledgePointId();
        int limit = request == null || request.limit() == null ? 5 : Math.min(Math.max(request.limit(), 1), 10);
        KnowledgePoint point = knowledgePointId == null ? null : knowledgePointMapper.selectById(knowledgePointId);
        String name = point == null ? "未挂载沉淀" : point.getName();

        List<Sediment> pool = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .eq(Sediment::getStatus, "confirmed")
                .isNull(Sediment::getDeletedAt)
                .orderByDesc(Sediment::getUpdatedAt)
                .last("limit 50"));
        List<Sediment> picked = new ArrayList<>();
        for (Sediment s : pool) {
            if (knowledgePointId == null || (s.getKnowledgePointIds() != null
                    && s.getKnowledgePointIds().contains(String.valueOf(knowledgePointId)))) {
                picked.add(s);
                if (picked.size() >= limit) {
                    break;
                }
            }
        }
        List<CardSuggestResponse.SuggestedItem> items = new ArrayList<>();
        List<Long> pickedIds = new ArrayList<>();
        for (Sediment s : picked) {
            pickedIds.add(s.getId());
        }
        // A120：记下这次建议的指纹，随后同指纹建卡即判 origin=SUGGEST（命中一次即消费）。
        suggestionMemory.remember(userId, knowledgePointId, pickedIds);
        for (int i = 0; i < picked.size(); i++) {
            Sediment s = picked.get(i);
            items.add(new CardSuggestResponse.SuggestedItem(s.getId(), i == 0 ? "TYPICAL" : "DETAIL",
                    i == 0 ? "方法最完整，可作为典型题" : "同知识点下的补充题"));
        }
        List<CardSuggestResponse.MergeablePair> pairs = new ArrayList<>();
        for (int i = 0; i + 1 < picked.size(); i++) {
            pairs.add(new CardSuggestResponse.MergeablePair(picked.get(i).getId(), picked.get(i + 1).getId(),
                    "题干标题相近，可考虑合并"));
        }
        String summary = picked.isEmpty() ? "当前没有可用于聚合的已确认沉淀"
                : "围绕「" + name + "」的 " + picked.size() + " 条沉淀可聚为一张卡片";
        return new CardSuggestResponse(new CardSuggestResponse.Suggestion(name + "的三类要点", knowledgePointId,
                summary, items, pairs));
    }

    /**
     * A120（api-spec v1.29 §3.11）：{@code card.origin} 由服务端按创建路径写入，前端只读。
     * 采纳聚合建议（{@code POST /api/cards/suggest} 之后用同一知识点与沉淀集合建卡）→ SUGGEST；
     * 从沉淀创建（请求带 sedimentIds）→ SEDIMENT；空白手建 → MANUAL。
     */
    private String resolveOrigin(Long userId, Long knowledgePointId, List<Long> sedimentIds) {
        if (suggestionMemory.consume(userId, knowledgePointId, sedimentIds)) {
            return "SUGGEST";
        }
        return sedimentIds.isEmpty() ? "MANUAL" : "SEDIMENT";
    }

    private Card loadOwned(Long userId, Long cardId) {
        Card card = cardMapper.selectById(cardId);
        if (card == null) {
            throw new GleanException(ErrorCode.CARD_NOT_FOUND, Map.of("cardId", cardId));
        }
        if (!card.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.FORBIDDEN, null);
        }
        return card;
    }

    private void ensureTitleFree(Long userId, String title, Long selfId) {
        Card exists = cardMapper.selectOne(new LambdaQueryWrapper<Card>()
                .eq(Card::getUserId, userId)
                .eq(Card::getTitle, title)
                .last("limit 1"));
        if (exists != null && !exists.getId().equals(selfId)) {
            throw new GleanException(ErrorCode.CARD_TITLE_DUPLICATED, Map.of("fields", List.of("title")));
        }
    }

    private void ensureKnowledgePoint(Long knowledgePointId) {
        if (knowledgePointId == null) {
            return;
        }
        KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
        if (point == null || Boolean.FALSE.equals(point.getIsActive())) {
            throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND,
                    Map.of("knowledgePointId", knowledgePointId));
        }
    }

    private void ensureOwnedSediments(Long userId, List<Long> sedimentIds) {
        if (sedimentIds == null || sedimentIds.isEmpty()) {
            return;
        }
        List<Sediment> found = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .in(Sediment::getId, sedimentIds)
                .isNull(Sediment::getDeletedAt));
        Map<Long, Sediment> byId = new LinkedHashMap<>();
        for (Sediment s : found) {
            byId.put(s.getId(), s);
        }
        for (Long id : sedimentIds) {
            Sediment s = byId.get(id);
            if (s == null) {
                throw new GleanException(ErrorCode.SEDIMENT_NOT_FOUND, Map.of("sedimentId", id));
            }
            if (!s.getUserId().equals(userId)) {
                throw new GleanException(ErrorCode.FOREIGN_SEDIMENT, Map.of("sedimentId", id));
            }
        }
    }

    private void insertMember(Long cardId, Long sedimentId, String role, int orderIndex) {
        CardSediment member = new CardSediment();
        member.setCardId(cardId);
        member.setSedimentId(sedimentId);
        member.setRole(role);
        member.setOrderIndex(orderIndex);
        cardSedimentMapper.insert(member);
    }

    private void refreshCount(Long cardId) {
        long count = cardSedimentMapper.selectCount(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, cardId));
        cardMapper.update(null, new LambdaUpdateWrapper<Card>()
                .eq(Card::getId, cardId)
                .set(Card::getSedimentCount, (int) count));
    }

    private CardDetailResponse toDetail(Card card) {
        List<CardSediment> members = cardSedimentMapper.selectList(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, card.getId())
                .orderByAsc(CardSediment::getOrderIndex));
        List<CardDetailResponse.Item> items = new ArrayList<>();
        for (CardSediment member : members) {
            Sediment s = sedimentMapper.selectById(member.getSedimentId());
            if (s == null || s.getDeletedAt() != null) {
                continue;
            }
            items.add(new CardDetailResponse.Item(s.getId(), member.getRole(), member.getOrderIndex(), s.getStemMd(),
                    s.getMethodMd(), s.getStatus()));
        }
        return new CardDetailResponse(card.getId(), card.getTitle(), card.getKnowledgePointId(), card.getSummaryMd(),
                items);
    }
}