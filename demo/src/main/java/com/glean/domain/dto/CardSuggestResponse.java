package com.glean.domain.dto;

import java.util.List;

/** 聚合建议；采纳由用户再调 POST /api/cards。 */
public record CardSuggestResponse(Suggestion suggestion) {

    /** 建议卡片。 */
    public record Suggestion(String title, Long knowledgePointId, String summaryMd, List<SuggestedItem> items,
            List<MergeablePair> mergeablePairs) {
    }

    /** 建议成员。 */
    public record SuggestedItem(Long sedimentId, String role, String reason) {
    }

    /** 可合并提示（仅提示，不执行）。 */
    public record MergeablePair(Long fromId, Long toId, String reason) {
    }
}