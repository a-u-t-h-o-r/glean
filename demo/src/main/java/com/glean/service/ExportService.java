package com.glean.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.domain.entity.Card;
import com.glean.domain.entity.CardSediment;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.CardMapper;
import com.glean.mapper.CardSedimentMapper;
import com.glean.mapper.SedimentMapper;

import tools.jackson.databind.ObjectMapper;

/**
 * GET /api/export（api-spec §5.9）：导出个人沉淀 + 卡片，format=json|md，**不含原图**。
 */
@Service
public class ExportService {

    private final SedimentMapper sedimentMapper;
    private final CardMapper cardMapper;
    private final CardSedimentMapper cardSedimentMapper;
    private final ObjectMapper objectMapper;

    public ExportService(SedimentMapper sedimentMapper, CardMapper cardMapper,
            CardSedimentMapper cardSedimentMapper, ObjectMapper objectMapper) {
        this.sedimentMapper = sedimentMapper;
        this.cardMapper = cardMapper;
        this.cardSedimentMapper = cardSedimentMapper;
        this.objectMapper = objectMapper;
    }

    public record ExportPayload(String format, String contentType, String fileName, byte[] body) {
    }

    public ExportPayload export(Long userId, String format, String subject) {
        String normalized = format == null || format.isBlank() ? "json" : format.trim().toLowerCase();
        if (!"json".equals(normalized) && !"md".equals(normalized)) {
            throw new com.glean.common.error.GleanException(
                    com.glean.common.error.ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("format", "只支持 json 或 md")));
        }
        List<Sediment> sediments = sedimentMapper.selectList(new LambdaQueryWrapper<Sediment>()
                .eq(Sediment::getUserId, userId)
                .isNull(Sediment::getDeletedAt)
                .eq(subject != null && !subject.isBlank(), Sediment::getSubject, subject)
                .orderByDesc(Sediment::getId));
        List<Card> cards = cardMapper.selectList(new LambdaQueryWrapper<Card>()
                .eq(Card::getUserId, userId)
                .orderByDesc(Card::getId));

        String stamp = OffsetDateTime.now(ZoneOffset.UTC).toLocalDate().toString();
        if ("md".equals(normalized)) {
            String md = toMarkdown(sediments, cards);
            return new ExportPayload("md", "text/markdown; charset=utf-8",
                    "glean-export-" + stamp + ".md", md.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("exportedAt", OffsetDateTime.now(ZoneOffset.UTC).withNano(0).toString());
        root.put("subject", subject == null || subject.isBlank() ? null : subject);
        root.put("sediments", sediments.stream().map(this::sedimentNode).toList());
        root.put("cards", cards.stream().map(this::cardNode).toList());
        byte[] body = objectMapper.writeValueAsBytes(root);
        return new ExportPayload("json", "application/json",
                "glean-export-" + stamp + ".json", body);
    }

    private Map<String, Object> sedimentNode(Sediment sediment) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", sediment.getId());
        node.put("subject", sediment.getSubject());
        node.put("status", sediment.getStatus());
        node.put("stemMd", sediment.getStemMd());
        node.put("solutionMd", sediment.getSolutionMd());
        node.put("finalAnswer", sediment.getFinalAnswer());
        node.put("methodMd", sediment.getMethodMd());
        node.put("pitfallsMd", sediment.getPitfallsMd());
        node.put("errorCauseMd", sediment.getErrorCauseMd());
        node.put("knowledgePointIds", jsonOrNull(sediment.getKnowledgePointIds()));
        node.put("confidence", sediment.getConfidence());
        node.put("createdAt", sediment.getCreatedAt() == null ? null
                : sediment.getCreatedAt().withNano(0).toString());
        return node;
    }

    private Map<String, Object> cardNode(Card card) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", card.getId());
        node.put("title", card.getTitle());
        node.put("knowledgePointId", card.getKnowledgePointId());
        node.put("summaryMd", card.getSummaryMd());
        List<CardSediment> items = cardSedimentMapper.selectList(new LambdaQueryWrapper<CardSediment>()
                .eq(CardSediment::getCardId, card.getId())
                .orderByAsc(CardSediment::getOrderIndex));
        List<Map<String, Object>> itemNodes = new ArrayList<>();
        for (CardSediment item : items) {
            Map<String, Object> node2 = new LinkedHashMap<>();
            node2.put("sedimentId", item.getSedimentId());
            node2.put("role", item.getRole());
            node2.put("orderIndex", item.getOrderIndex());
            itemNodes.add(node2);
        }
        node.put("items", itemNodes);
        return node;
    }

    private Object jsonOrNull(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return objectMapper.readTree(json);
    }

    private String toMarkdown(List<Sediment> sediments, List<Card> cards) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Glean 导出\n\n");
        sb.append("- 导出时间：").append(OffsetDateTime.now(ZoneOffset.UTC).withNano(0)).append('\n');
        sb.append("- 沉淀数：").append(sediments.size()).append("\n");
        sb.append("- 卡片数：").append(cards.size()).append("\n\n");
        sb.append("## 沉淀\n\n");
        for (Sediment s : sediments) {
            sb.append("### #").append(s.getId()).append(' ').append(oneLine(s.getStemMd())).append("\n\n");
            sb.append("- 学科：").append(s.getSubject()).append('\n');
            sb.append("- 状态：").append(s.getStatus()).append("\n\n");
            appendSection(sb, "题目", s.getStemMd());
            appendSection(sb, "解答", s.getSolutionMd());
            appendSection(sb, "最终答案", s.getFinalAnswer());
            appendSection(sb, "方法", s.getMethodMd());
            appendSection(sb, "易错点", s.getPitfallsMd());
            appendSection(sb, "错因", s.getErrorCauseMd());
        }
        sb.append("## 卡片\n\n");
        for (Card c : cards) {
            sb.append("### #").append(c.getId()).append(' ').append(c.getTitle()).append("\n\n");
            appendSection(sb, "摘要", c.getSummaryMd());
        }
        return sb.toString();
    }

    private void appendSection(StringBuilder sb, String title, String body) {
        if (body == null || body.isBlank()) {
            return;
        }
        sb.append("#### ").append(title).append("\n\n").append(body.trim()).append("\n\n");
    }

    private String oneLine(String text) {
        if (text == null) {
            return "(空)";
        }
        String flat = text.replace('\n', ' ').trim();
        return flat.length() > 60 ? flat.substring(0, 60) + "…" : flat;
    }
}
