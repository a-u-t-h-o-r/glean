package com.glean.domain.dto;

/** 框选补题响应（api-spec §5.2）：`{"question": {...}}`。 */
public record CropResponse(QuestionResponse question) {
}
