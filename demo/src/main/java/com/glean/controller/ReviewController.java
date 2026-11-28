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

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.ReviewDueResponse;
import com.glean.domain.dto.ReviewRecordRequest;
import com.glean.domain.dto.ReviewRecordResponse;
import com.glean.domain.dto.ReviewSessionCreateRequest;
import com.glean.domain.dto.ReviewSessionDetailResponse;
import com.glean.domain.dto.ReviewSessionStartResponse;
import com.glean.domain.dto.ReviewStatsResponse;
import com.glean.service.ReviewService;

/** 复习 5 端点（api-spec §5.7）。 */
@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/due")
    public ReviewDueResponse due(@RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String subject) {
        return reviewService.due(CurrentUser.id(), limit, subject);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewSessionStartResponse startSession(@RequestBody(required = false) ReviewSessionCreateRequest request) {
        return reviewService.startSession(CurrentUser.id(), request);
    }

    @PostMapping("/sessions/{sessionId}/records")
    public ReviewRecordResponse record(@PathVariable Long sessionId,
            @RequestBody ReviewRecordRequest request) {
        return reviewService.record(CurrentUser.id(), sessionId, request);
    }

    @GetMapping("/sessions/{sessionId}")
    public ReviewSessionDetailResponse session(@PathVariable Long sessionId) {
        return reviewService.session(CurrentUser.id(), sessionId);
    }

    @GetMapping("/stats")
    public ReviewStatsResponse stats() {
        return reviewService.stats(CurrentUser.id());
    }
}