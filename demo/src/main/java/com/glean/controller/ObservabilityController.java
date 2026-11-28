package com.glean.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.TraceMessageResponse;
import com.glean.domain.dto.UsageSummaryResponse;
import com.glean.service.ExportService;
import com.glean.service.ObservabilityService;

/** 可观测 3 端点（todos-004 A28）：usage/summary、trace/messages/{id}、export。 */
@RestController
public class ObservabilityController {

    private final ObservabilityService observabilityService;
    private final ExportService exportService;

    public ObservabilityController(ObservabilityService observabilityService, ExportService exportService) {
        this.observabilityService = observabilityService;
        this.exportService = exportService;
    }

    /** GET /api/usage/summary?from=yyyy-MM-dd&to=yyyy-MM-dd：本人近 7 天默认区间。 */
    @GetMapping("/api/usage/summary")
    public UsageSummaryResponse usage(@RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return observabilityService.usageSummary(CurrentUser.id(), from, to);
    }

    /** GET /api/trace/messages/{messageId}：某条回答的来源、质量与耗时。 */
    @GetMapping("/api/trace/messages/{messageId}")
    public TraceMessageResponse trace(@PathVariable Long messageId) {
        return observabilityService.trace(CurrentUser.id(), messageId);
    }

    /** GET /api/export?format=json|md&subject=MATH：导出沉淀 + 卡片，不含原图。 */
    @GetMapping("/api/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
            @RequestParam(required = false) String subject) {
        ExportService.ExportPayload payload = exportService.export(CurrentUser.id(), format, subject);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.fileName() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.body());
    }
}
