package com.glean.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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

/** 会话读取：解完的题要靠这里回看答案（api-spec §5.3 / §5.4）。 */
@Service
public class SessionService {

    private static final int MAX_PAGE_SIZE = 100;

    private final SessionMapper sessionMapper;

    private final MessageMapper messageMapper;

    private final ObjectMapper objectMapper;

    public SessionService(SessionMapper sessionMapper, MessageMapper messageMapper, ObjectMapper objectMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
    }

    public PagedResult<MessageResponse> messages(Long userId, Long sessionId, Long afterMessageId,
            Integer page, Integer size) {
        loadOwned(userId, sessionId);
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 50 : Math.min(size, MAX_PAGE_SIZE);
        LambdaQueryWrapper<Message> w = new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId);
        if (afterMessageId != null) {
            w.gt(Message::getId, afterMessageId);
        }
        w.orderByAsc(Message::getId);
        Page<Message> result = messageMapper.selectPage(new Page<>(p, s), w);
        List<MessageResponse> items = new ArrayList<>();
        for (Message m : result.getRecords()) {
            items.add(toResponse(m));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    public SessionResponse get(Long userId, Long sessionId) {
        Session session = loadOwned(userId, sessionId);
        long count = messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                .eq(Message::getSessionId, sessionId));
        return new SessionResponse(session.getId(), session.getMode(), session.getTitle(),
                session.getQuestionId(), session.getLastActiveAt(), session.getArchivedAt(), count);
    }

    /** GET /api/sessions：本人会话列表（mode / questionId 可选过滤）。 */
    public PagedResult<SessionSummary> list(Long userId, Integer page, Integer size, String mode, Long questionId) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 20 : Math.min(size, MAX_PAGE_SIZE);
        LambdaQueryWrapper<Session> w = new LambdaQueryWrapper<Session>()
                .eq(Session::getUserId, userId)
                .eq(mode != null && !mode.isBlank(), Session::getMode, mode)
                .eq(questionId != null, Session::getQuestionId, questionId)
                .orderByDesc(Session::getLastActiveAt);
        Page<Session> result = sessionMapper.selectPage(new Page<>(p, s), w);
        List<SessionSummary> items = new ArrayList<>();
        for (Session session : result.getRecords()) {
            long count = messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                    .eq(Message::getSessionId, session.getId()));
            items.add(new SessionSummary(session.getId(), session.getMode(), session.getTitle(),
                    session.getQuestionId(), session.getLastActiveAt(), (int) count));
        }
        return PagedResult.of(items, p, s, result.getTotal());
    }

    /** POST /api/sessions：通用会话（mode=CHAT，questionId 为空，api-spec §5.4）。 */
    public CreateSessionResponse create(Long userId, CreateSessionRequest request) {
        String mode = request == null || request.mode() == null || request.mode().isBlank()
                ? "CHAT" : request.mode().trim().toUpperCase();
        if (!"CHAT".equals(mode) && !"SOLVE".equals(mode) && !"FOLLOWUP".equals(mode)) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("mode", "mode 只能是 CHAT / SOLVE / FOLLOWUP")));
        }
        String title = request == null || request.title() == null || request.title().isBlank()
                ? "新会话" : request.title().trim();
        if (title.length() > 120) {
            title = title.substring(0, 120);
        }
        Session session = new Session();
        session.setUserId(userId);
        session.setMode(mode);
        session.setTitle(title);
        session.setLastActiveAt(java.time.OffsetDateTime.now());
        sessionMapper.insert(session);
        return new CreateSessionResponse(session.getId(), session.getMode(), session.getTitle());
    }
    /** 供 SolveService 复用会话（retry 已建好的 SOLVE 会话）。 */
    public Session loadOwned(Long userId, Long sessionId) {
        Session session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new GleanException(ErrorCode.SESSION_NOT_FOUND, Map.of("sessionId", sessionId));
        }
        if (!session.getUserId().equals(userId)) {
            throw new GleanException(ErrorCode.FORBIDDEN, null);
        }
        return session;
    }

    private MessageResponse toResponse(Message m) {
        return new MessageResponse(m.getId(), m.getSessionId(), m.getParentMessageId(), m.getRole(),
                m.getContentMd(), readJson(m.getAnchors(), true), readJson(m.getQuality(), false),
                readJson(m.getRefs(), true), m.getTokensIn(), m.getTokensOut(), m.getModel(),
                m.getStatus(), m.getCreatedAt());
    }

    private JsonNode readJson(String json, boolean arrayFallback) {
        if (json == null || json.isBlank()) {
            return arrayFallback ? objectMapper.createArrayNode() : objectMapper.nullNode();
        }
        return objectMapper.readTree(json);
    }
}