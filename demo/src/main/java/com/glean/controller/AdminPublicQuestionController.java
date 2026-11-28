package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.admin.AdminPublicQuestionRow;
import com.glean.service.AdminPublicQuestionService;

/** 公共库管理（A109）：/api/admin/** 已在 SecurityConfig 限定 hasRole('ADMIN')。 */
@RestController
@RequestMapping("/api/admin/public-questions")
public class AdminPublicQuestionController {

    private final AdminPublicQuestionService service;

    public AdminPublicQuestionController(AdminPublicQuestionService service) {
        this.service = service;
    }

    @GetMapping
    public PagedResult<AdminPublicQuestionRow> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) Long knowledgePointId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) String verifiedBy) {
        return service.list(page, size, subject, knowledgePointId, q, isActive, verifiedBy);
    }

    @PatchMapping("/{publicQuestionId}")
    public AdminPublicQuestionRow patch(@PathVariable long publicQuestionId,
            @RequestBody(required = false) AdminPublicQuestionRow.PatchRequest request) {
        return service.patch(publicQuestionId, request == null ? null : request.isActive());
    }
}