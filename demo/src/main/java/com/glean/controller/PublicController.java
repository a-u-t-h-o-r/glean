package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.glean.domain.dto.KnowledgePointDetailResponse;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.PublicQuestionDetail;
import com.glean.service.PublicService;

/** 公共库只读（api-spec §5.8）：无任何写端点。 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final PublicService publicService;

    public PublicController(PublicService publicService) {
        this.publicService = publicService;
    }

    @GetMapping("/knowledge-points")
    public PagedResult<KnowledgePointDetailResponse.PublicKnowledgePoint> knowledgePoints(
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) Long parentId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return publicService.knowledgePoints(subject, level, parentId, page, size);
    }

    @GetMapping("/knowledge-points/{knowledgePointId}")
    public KnowledgePointDetailResponse.PublicKnowledgePointDetail knowledgePoint(@PathVariable Long knowledgePointId) {
        return publicService.knowledgePoint(knowledgePointId);
    }

    @GetMapping("/questions/{publicQuestionId}")
    public PublicQuestionDetail question(@PathVariable Long publicQuestionId) {
        return publicService.question(publicQuestionId);
    }
}