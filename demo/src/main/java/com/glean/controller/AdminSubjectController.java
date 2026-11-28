package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.domain.dto.admin.AdminSubjectResponse;
import com.glean.service.AdminSubjectService;

/** 学科词表管理（A96）：/api/admin/** 已在 SecurityConfig 限定 hasRole('ADMIN')。 */
@RestController
@RequestMapping("/api/admin/subjects")
public class AdminSubjectController {

    private final AdminSubjectService adminSubjectService;

    public AdminSubjectController(AdminSubjectService adminSubjectService) {
        this.adminSubjectService = adminSubjectService;
    }

    @GetMapping
    public AdminSubjectResponse.ListResponse list(@RequestParam(required = false) String status) {
        return adminSubjectService.list(status);
    }

    @PostMapping("/{code}/activate")
    public AdminSubjectResponse activate(@PathVariable String code) {
        return adminSubjectService.activate(code);
    }

    @PostMapping("/{code}/disable")
    public AdminSubjectResponse disable(@PathVariable String code) {
        return adminSubjectService.disable(code);
    }

    @PostMapping("/{code}/merge")
    public AdminSubjectResponse.MergeResponse merge(@PathVariable String code,
            @RequestBody AdminSubjectResponse.MergeRequest request) {
        return adminSubjectService.merge(code, request == null ? null : request.into());
    }
}