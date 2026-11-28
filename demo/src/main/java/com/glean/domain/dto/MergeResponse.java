package com.glean.domain.dto;

import java.util.List;

/** 合并响应（api-spec §5.2）：`{"question": {...}, "removedIds": [...]}`。 */
public record MergeResponse(QuestionResponse question, List<Long> removedIds) {
}
