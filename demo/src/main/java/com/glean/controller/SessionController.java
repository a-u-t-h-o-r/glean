package com.glean.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.CreateSessionRequest;
import com.glean.domain.dto.CreateSessionResponse;
import com.glean.domain.dto.FollowupRequest;
import com.glean.domain.dto.MessageResponse;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.SessionResponse;
import com.glean.domain.dto.SessionSummary;
import com.glean.service.FollowupService;
import com.glean.service.SessionService;

import jakarta.servlet.http.HttpServletResponse;

/** 会话：回看已解答的题 + 追问 + 通用会话（api-spec §5.3 / §5.4）。 */
@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final SessionService sessionService;
    private final FollowupService followupService;

    public SessionController(SessionService sessionService, FollowupService followupService) {
        this.sessionService = sessionService;
        this.followupService = followupService;
    }

    /** GET /api/sessions：本人会话列表（刷新后恢复入口）。 */
    @GetMapping
    public PagedResult<SessionSummary> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Long questionId) {
        return sessionService.list(CurrentUser.id(), page, size, mode, questionId);
    }

    /** POST /api/sessions：新建通用会话（mode=CHAT）。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateSessionResponse create(@RequestBody(required = false) CreateSessionRequest request) {
        return sessionService.create(CurrentUser.id(), request);
    }

    @GetMapping("/{sessionId}/messages")
    public PagedResult<MessageResponse> messages(@PathVariable Long sessionId,
            @RequestParam(required = false) Long afterMessageId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return sessionService.messages(CurrentUser.id(), sessionId, afterMessageId, page, size);
    }

    /** POST /api/sessions/{sessionId}/messages：追问（SSE，指代不明走 need_clarify）。
     *  与 solve 同口径（api-spec v1.21 §6.4）：首字节前的业务异常必须落成普通 4xx + JSON。 */
    @PostMapping("/{sessionId}/messages")
    public SseEmitter followup(@PathVariable Long sessionId,
            @RequestBody FollowupRequest request,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return followupService.followup(CurrentUser.id(), sessionId,
                request == null ? null : request.content(),
                request == null ? null : request.anchors(),
                request == null ? null : request.pageId());
    }

    @GetMapping("/{sessionId}")
    public SessionResponse get(@PathVariable Long sessionId) {
        return sessionService.get(CurrentUser.id(), sessionId);
    }
}
