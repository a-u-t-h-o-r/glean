package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.KnowledgePointDetailResponse;
import com.glean.domain.dto.LibraryTreeResponse;
import com.glean.service.LibraryService;

/** 个人库（api-spec §5.6）。 */
@RestController
@RequestMapping("/api/library")
public class LibraryController {

    private final LibraryService libraryService;

    public LibraryController(LibraryService libraryService) {
        this.libraryService = libraryService;
    }

    @GetMapping("/tree")
    public LibraryTreeResponse tree(@RequestParam(required = false) String subject) {
        return libraryService.tree(CurrentUser.id(), subject);
    }

    @GetMapping("/knowledge-points/{knowledgePointId}")
    public KnowledgePointDetailResponse knowledgePoint(@PathVariable Long knowledgePointId) {
        return libraryService.knowledgePoint(CurrentUser.id(), knowledgePointId);
    }
}