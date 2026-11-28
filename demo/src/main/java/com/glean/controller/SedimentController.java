package com.glean.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.SedimentConfirmRequest;
import com.glean.domain.dto.SedimentConfirmResponse;
import com.glean.domain.dto.SedimentPatchRequest;
import com.glean.domain.dto.SedimentPendingItem;
import com.glean.domain.dto.SedimentRejectRequest;
import com.glean.domain.dto.SedimentResponse;
import com.glean.domain.dto.SedimentSummary;
import com.glean.domain.dto.SimilarResponse;
import com.glean.service.SedimentService;

/** 沉淀：列表/详情/编辑/确认/忽略/删除/待定区/相近题（api-spec §5.5）。 */
@RestController
@RequestMapping("/api/sediments")
public class SedimentController {

    private final SedimentService sedimentService;

    public SedimentController(SedimentService sedimentService) {
        this.sedimentService = sedimentService;
    }

    @GetMapping
    public PagedResult<SedimentSummary> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long knowledgePointId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort) {
        return sedimentService.list(CurrentUser.id(), page, size, subject, status, knowledgePointId, q, sort);
    }

    @GetMapping("/pending")
    public PagedResult<SedimentPendingItem> pending(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String subject) {
        return sedimentService.pending(CurrentUser.id(), page, size, subject);
    }

    @GetMapping("/{sedimentId}")
    public SedimentResponse get(@PathVariable Long sedimentId) {
        return sedimentService.get(CurrentUser.id(), sedimentId);
    }

    @PatchMapping("/{sedimentId}")
    public SedimentResponse patch(@PathVariable Long sedimentId,
            @RequestBody(required = false) SedimentPatchRequest request) {
        return sedimentService.patch(CurrentUser.id(), sedimentId, request);
    }

    @PostMapping("/{sedimentId}/confirm")
    public SedimentConfirmResponse confirm(@PathVariable Long sedimentId,
            @RequestBody(required = false) SedimentConfirmRequest request) {
        return sedimentService.confirm(CurrentUser.id(), sedimentId, request);
    }

    @PostMapping("/{sedimentId}/reject")
    public ResponseEntity<Void> reject(@PathVariable Long sedimentId,
            @RequestBody(required = false) SedimentRejectRequest request) {
        sedimentService.reject(CurrentUser.id(), sedimentId, request == null ? null : request.reason());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{sedimentId}")
    public ResponseEntity<Void> delete(@PathVariable Long sedimentId) {
        sedimentService.delete(CurrentUser.id(), sedimentId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{sedimentId}/similar")
    public SimilarResponse similar(@PathVariable Long sedimentId,
            @RequestParam(required = false) Integer limit) {
        return sedimentService.similar(CurrentUser.id(), sedimentId, limit);
    }
}