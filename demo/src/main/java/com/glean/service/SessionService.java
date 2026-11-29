package com.glean.service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.CreateSessionRequest;
import com.glean.domain.dto.CreateSessionResponse;
import com.glean.domain.dto.MessageResponse;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.SessionResponse;
import com.glean.domain.dto.SessionSummary;
import com.glean.domain.entity.Message;
import com.glean.domain.entity.Session;
import com.glean.mapper.MessageMapper;
import com.glean.mapper.SessionMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 会话与消息（api-spec §5.3 / §5.4）：回看已解答的题、会话列表、通用会话。
 *
 * <p>归属校验口径（backend-guide §10）：不存在 → 3001（带 sessionId），非本人 → 1006。</p>
 */
@Service
public class SessionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int DEFAULT_MESSAGE_PAGE_SIZE = 50;
    private static final int DEFAULT_SESSION_PAGE_SIZE = 20;
    private static final String DEFAULT_TITLE = "新会话";
    private static final int MAX_TITLE_LENGTH = 120;
    private static final List<String> MODES = List.of("CHAT", "SOLVE", "FOLLOWUP");

    private final SessionMapper sessionMapper;
    private final MessageMapper messageMapper;
    private final ObjectMapper objectMapper;

    public SessionService(SessionMapper sessionMapper, MessageMapper messageMapper, ObjectMapper objectMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ 查询

    /** GET /api/sessions/{sessionId}/messages：按 id 升序；`afterMessageId` 走 `>`（增量拉取）。 */
    public PagedResult<MessageResponse> messages(Long userId, Long sessionId, Long afterMessageId,
            Integer page, Integer size) {
        loadOwned(userId, sessionId);
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? DEFAULT_MESSAGE_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        long total = messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId)
                .gt(afterMessageId != null, Message::getId, afterMessageId));

        List<Message> rows = messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId)
                .gt(afterMessageId != null, Message::getId, afterMessageId)
                .orderByAsc(Message::getId)
                .last("LIMIT " + pageSize + " OFFSET " + (long) (pageNo - 1) * pageSize));

        List<MessageResponse> items = new ArrayList<>(rows.size());
        for (Message row : rows) {
            items.add(toResponse(row));
        }
        return PagedResult.of(items, pageNo, pageSize, total);
    }

    /** GET /api/sessions：本人会话列表，按 `lastActiveAt` 降序，每行带 messageCount。 */
    public PagedResult<SessionSummary> list(Long userId, Integer page, Integer size, String mode, Long questionId) {
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? DEFAULT_SESSION_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        long total = sessionMapper.selectCount(new LambdaQueryWrapper<Session>()
                .eq(Session::getUserId, userId)
                .eq(mode != null && !mode.isBlank(), Session::getMode, mode)
                .eq(questionId != null, Session::getQuestionId, questionId));

        List<Session> rows = sessionMapper.selectList(new LambdaQueryWrapper<Session>()
                .eq(Session::getUserId, userId)
                .eq(mode != null && !mode.isBlank(), Session::getMode, mode)
                .eq(questionId != null, Session::getQuestionId, questionId)
                .orderByDesc(Session::getLastActiveAt)
                .orderByDesc(Session::getId)
                .last("LIMIT " + pageSize + " OFFSET " + (long) (pageNo - 1) * pageSize));

        List<SessionSummary> items = new ArrayList<>(rows.size());
        for (Session row : rows) {
            long count = messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                    .eq(Message::getSessionId, row.getId()));
            items.add(new SessionSummary(row.getId(), row.getMode(), row.getTitle(), row.getQuestionId(),
                    row.getLastActiveAt(), (int) count));
        }
        return PagedResult.of(items, pageNo, pageSize, total);
    }

    /** GET /api/sessions/{sessionId}。 */
    public SessionResponse get(Long userId, Long sessionId) {
        Session session = loadOwned(userId, sessionId);
        long count = messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId));
        return new SessionResponse(session.getId(), session.getMode(), session.getTitle(), session.getQuestionId(),
                session.getLastActiveAt(), session.getArchivedAt(), count);
    }

    // ------------------------------------------------------------------ 写

    /** POST /api/sessions：新建通用会话（mode 缺省 CHAT）。 */
    public CreateSessionResponse create(Long userId, CreateSessionRequest request) {
        String mode = request == null || request.mode() == null || request.mode().isBlank()
                ? "CHAT"
                : request.mode().trim();
        if (!MODES.contains(mode)) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("mode", "mode 只支持 CHAT / SOLVE / FOLLOWUP")));
        }
        String title = request == null || request.title() == null || request.title().isBlank()
                ? DEFAULT_TITLE
                : truncate(request.title().trim(), MAX_TITLE_LENGTH);

        Session session = new Session();
        session.setUserId(userId);
        session.setMode(mode);
        session.setTitle(title);
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.insert(session);
        return new CreateSessionResponse(session.getId(), session.getMode(), session.getTitle());
    }

    // ------------------------------------------------------------------ 归属

    /** 会话归属校验：不存在 → 3001（带 sessionId），非本人 → 1006。 */
    public Session loadOwned(Long userId, Long sessionId) {
        Session session = sessionId == null ? null : sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new GleanException(ErrorCode.SESSION_NOT_FOUND, Map.of("sessionId", sessionId));
        }
        if (userId != null && !userId.equals(session.getUserId())) {
            throw new GleanException(ErrorCode.FORBIDDEN);
        }
        return session;
    }

    // ------------------------------------------------------------------ 映射

    private MessageResponse toResponse(Message m) {
        return new MessageResponse(m.getId(), m.getSessionId(), m.getParentMessageId(), m.getPageId(), m.getRole(),
                m.getContentMd(), readJson(m.getAnchors(), true), readJson(m.getQuality(), false),
                readJson(m.getRefs(), true), m.getTokensIn(), m.getTokensOut(), m.getModel(),
                m.getStatus(), m.getCreatedAt());
    }

    private JsonNode readJson(String json, boolean arrayFallback) {
        if (json == null || json.isBlank()) {
            return arrayFallback ? objectMapper.createArrayNode() : null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (RuntimeException e) {
            return arrayFallback ? objectMapper.createArrayNode() : null;
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
