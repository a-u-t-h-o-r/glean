package com.glean.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.CropRequest;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.QuestionSessionSummary;
import com.glean.domain.dto.QuestionSummary;
import com.glean.domain.dto.RetryRequest;
import com.glean.domain.dto.RetryResponse;
import com.glean.domain.dto.SkipResponse;
import com.glean.domain.dto.SplitRequest;
import com.glean.domain.dto.SplitResponse;
import com.glean.domain.dto.CropResponse;
import com.glean.domain.dto.QuestionResponse;
import com.glean.domain.dto.QuestionSubjectRequest;
import com.glean.domain.dto.QuestionSubjectResponse;
import com.glean.domain.dto.SolveRequest;
import com.glean.service.PageService;
import com.glean.service.SolveService;

import jakarta.servlet.http.HttpServletResponse;

/** 单题（api-spec §5.2 / §5.3）。 */
@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final PageService pageService;
    private final SolveService solveService;

    public QuestionController(PageService pageService, SolveService solveService) {
        this.pageService = pageService;
        this.solveService = solveService;
    }

    /** GET /api/questions（api-spec §5.2）：本人题目分页。 */
    @GetMapping
    public PagedResult<QuestionSummary> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) String solveState,
            @RequestParam(required = false) Long pageId,
            @RequestParam(required = false) String sort) {
        return pageService.listQuestions(CurrentUser.id(), page, size, subject, solveState, pageId, sort);
    }

    /** GET /api/questions/{questionId}/sessions：该题历史会话（旧解答可回看）。 */
    @GetMapping("/{questionId}/sessions")
    public PagedResult<QuestionSessionSummary> sessions(@PathVariable Long questionId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return pageService.listQuestionSessions(CurrentUser.id(), questionId, page, size);
    }

    /** POST /api/questions/{questionId}/split：人工拆题（原题软删，新题插回原位置）。 */
    @PostMapping("/{questionId}/split")
    public SplitResponse split(@PathVariable Long questionId, @RequestBody SplitRequest request) {
        return pageService.split(CurrentUser.id(), questionId, request);
    }

    /** POST /api/questions/{questionId}/skip：批量队列里「先放着」。 */
    @PostMapping("/{questionId}/skip")
    public SkipResponse skip(@PathVariable Long questionId) {
        return pageService.skip(CurrentUser.id(), questionId);
    }

    /** POST /api/questions/{questionId}/retry：done/failed 后重解，新建 SOLVE 会话。 */
    @PostMapping("/{questionId}/retry")
    public RetryResponse retry(@PathVariable Long questionId,
            @RequestBody(required = false) RetryRequest request) {
        return pageService.retry(CurrentUser.id(), questionId, request);
    }
    @GetMapping("/{questionId}")
    public QuestionResponse get(@PathVariable Long questionId) {
        return pageService.getQuestion(CurrentUser.id(), questionId);
    }

    /** A122（api-spec v1.29 §5.2）：用户手改学科；幂等，不重算已完成的解答。 */
    @PatchMapping("/{questionId}/subject")
    public QuestionSubjectResponse updateSubject(@PathVariable Long questionId,
            @RequestBody QuestionSubjectRequest request) {
        return pageService.updateSubject(CurrentUser.id(), questionId, request);
    }

    @PostMapping("/{questionId}/crop")
    @ResponseStatus(HttpStatus.CREATED)
    public CropResponse crop(@PathVariable Long questionId, @RequestBody CropRequest request) {
        return pageService.questionCrop(CurrentUser.id(), questionId, request);
    }

    /**
     * 流式求解（api-spec §6 / v1.21 §6.4）：首字节前的业务异常必须落成普通 4xx + JSON 错误包。
     * 所以这里不声明 produces、也不手工 setContentType：成功路径由 SseEmitter 设 text/event-stream，
     * 失败路径由 GlobalExceptionHandler 协商成 application/json。
     */
    @PostMapping("/{questionId}/solve")
    public SseEmitter solve(@PathVariable Long questionId,
            @RequestBody(required = false) SolveRequest request,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return solveService.solve(CurrentUser.id(), questionId, request);
    }
}
