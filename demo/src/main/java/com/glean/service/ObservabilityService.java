package com.glean.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.TraceMessageResponse;
import com.glean.domain.dto.UsageSummaryResponse;
import com.glean.domain.entity.LlmCallLog;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.Session;
import com.glean.mapper.LlmCallLogMapper;
import com.glean.mapper.MessageMapper;
import com.glean.mapper.SessionMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 成本与来源可查（todos-004 A27）：GET /api/usage/summary / GET /api/trace/messages/{messageId}。
 * 只读取 llm_call_log 与 message，不改任何业务状态。
 */
@Service
public class ObservabilityService {

    private final LlmCallLogMapper llmCallLogMapper;
    private final MessageMapper messageMapper;
    private final SessionMapper sessionMapper;
    private final ObjectMapper objectMapper;

    public ObservabilityService(LlmCallLogMapper llmCallLogMapper, MessageMapper messageMapper,
            SessionMapper sessionMapper, ObjectMapper objectMapper) {
        this.llmCallLogMapper = llmCallLogMapper;
        this.messageMapper = messageMapper;
        this.sessionMapper = sessionMapper;
        this.objectMapper = objectMapper;
    }

    public UsageSummaryResponse usageSummary(Long userId, String from, String to) {
        // api-spec v1.16：默认窗口是近 30 天（含今天），此前实现是 7 天
        OffsetDateTime begin = parseDay(from, LocalDate.now(ZoneOffset.UTC).minusDays(29));
        OffsetDateTime end = parseDay(to, LocalDate.now(ZoneOffset.UTC)).plusDays(1);
        List<LlmCallLog> logs = llmCallLogMapper.selectList(new LambdaQueryWrapper<LlmCallLog>()
                .eq(LlmCallLog::getUserId, userId)
                .ge(LlmCallLog::getCreatedAt, begin)
                .lt(LlmCallLog::getCreatedAt, end));
        long totalCalls = logs.size();
        long tokensIn = 0L;
        long tokensOut = 0L;
        BigDecimal cost = BigDecimal.ZERO;
        Map<String, long[]> callsByPurpose = new LinkedHashMap<>();
        Map<String, BigDecimal> costByPurpose = new LinkedHashMap<>();
        for (LlmCallLog row : logs) {
            if (row.getTokensIn() != null) {
                tokensIn += row.getTokensIn();
            }
            if (row.getTokensOut() != null) {
                tokensOut += row.getTokensOut();
            }
            BigDecimal rowCost = row.getCostCny() == null ? BigDecimal.ZERO : row.getCostCny();
            cost = cost.add(rowCost);
            String purpose = row.getPurpose() == null ? "UNKNOWN" : row.getPurpose();
            callsByPurpose.computeIfAbsent(purpose, k -> new long[1])[0]++;
            costByPurpose.merge(purpose, rowCost, BigDecimal::add);
        }
        List<UsageSummaryResponse.PurposeUsage> byPurpose = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : callsByPurpose.entrySet()) {
            byPurpose.add(new UsageSummaryResponse.PurposeUsage(entry.getKey(), entry.getValue()[0],
                    costByPurpose.getOrDefault(entry.getKey(), BigDecimal.ZERO).setScale(4, java.math.RoundingMode.HALF_UP)));
        }
        BigDecimal total = cost.setScale(4, java.math.RoundingMode.HALF_UP);
        return new UsageSummaryResponse(begin.toLocalDate().toString(), end.minusDays(1).toLocalDate().toString(),
                totalCalls, tokensIn, tokensOut, total, byPurpose);
    }

    public TraceMessageResponse trace(Long userId, Long messageId) {
        Message message = messageMapper.selectById(messageId);
        if (message == null) {
            throw new GleanException(ErrorCode.NOT_FOUND, Map.of("messageId", messageId));
        }
        Session session = sessionMapper.selectById(message.getSessionId());
        if (session == null) {
            throw new GleanException(ErrorCode.SESSION_NOT_FOUND, Map.of("sessionId", message.getSessionId()));
        }
        if (!session.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.FORBIDDEN, null);
        }
        List<LlmCallLog> calls = llmCallLogMapper.selectList(new LambdaQueryWrapper<LlmCallLog>()
                .eq(LlmCallLog::getMessageId, messageId)
                .orderByDesc(LlmCallLog::getId)
                .last("LIMIT 1"));
        Integer latencyMs = calls.isEmpty() ? null : calls.get(0).getLatencyMs();
        List<JsonNode> sources = new ArrayList<>();
        if (message.getRefs() != null && !message.getRefs().isBlank()) {
            JsonNode refs = objectMapper.readTree(message.getRefs());
            if (refs != null && refs.isArray()) {
                for (JsonNode node : refs) {
                    sources.add(node);
                }
            }
        }
        JsonNode quality = message.getQuality() == null || message.getQuality().isBlank()
                ? null : objectMapper.readTree(message.getQuality());
        return new TraceMessageResponse(message.getId(), message.getModel(), message.getTokensIn(),
                message.getTokensOut(), latencyMs, sources, quality);
    }

    private OffsetDateTime parseDay(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) {
            return fallback.atStartOfDay().atOffset(ZoneOffset.UTC);
        }
        try {
            return LocalDate.parse(value.trim()).atStartOfDay().atOffset(ZoneOffset.UTC);
        } catch (RuntimeException e) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("date", "日期格式应为 yyyy-MM-dd")));
        }
    }
}
