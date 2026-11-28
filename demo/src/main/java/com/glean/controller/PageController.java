package com.glean.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.CreatePageResponse;
import com.glean.domain.dto.CropRequest;
import com.glean.domain.dto.CropResponse;
import com.glean.domain.dto.MergeRequest;
import com.glean.domain.dto.MergeResponse;
import com.glean.domain.dto.PageResponse;
import com.glean.domain.dto.ReparseRequest;
import com.glean.service.PageService;

/** 页与拆题（api-spec §5.2）。 */
@RestController
@RequestMapping("/api/pages")
public class PageController {

    private final PageService pageService;

    public PageController(PageService pageService) {
        this.pageService = pageService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatePageResponse create(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "text", required = false) String text,
            @RequestParam("source") String source,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "hint", required = false) String hint,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return pageService.createPage(CurrentUser.id(), file, text, source, subject, hint, idempotencyKey);
    }

    @GetMapping("/{pageId}")
    public PageResponse get(@PathVariable Long pageId) {
        return pageService.getPage(CurrentUser.id(), pageId);
    }

    @PostMapping("/{pageId}/reparse")
    public PageResponse reparse(@PathVariable Long pageId,
            @RequestBody(required = false) ReparseRequest request) {
        return pageService.reparse(CurrentUser.id(), pageId, request);
    }

    @PostMapping("/{pageId}/questions/merge")
    public MergeResponse merge(@PathVariable Long pageId, @RequestBody MergeRequest request) {
        return pageService.merge(CurrentUser.id(), pageId, request);
    }

    @PostMapping("/{pageId}/crop")
    @ResponseStatus(HttpStatus.CREATED)
    public CropResponse crop(@PathVariable Long pageId, @RequestBody CropRequest request) {
        return pageService.pageCrop(CurrentUser.id(), pageId, request);
    }
}
