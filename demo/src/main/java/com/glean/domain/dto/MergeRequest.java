package com.glean.domain.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 合并多题（api-spec §5.2）。confirmDiscard 缺省 false；含已解答原题且未确认 → GLEAN-2008。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MergeRequest(List<Long> questionIds, String strategy, Boolean keepOrder, Boolean confirmDiscard) {
}
