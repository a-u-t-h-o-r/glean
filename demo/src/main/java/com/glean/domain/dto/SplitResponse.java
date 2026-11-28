package com.glean.domain.dto;

import java.util.List;

/** 200 { questions: [...] }（原题软删，新题按原位置插入）。 */
public record SplitResponse(List<QuestionResponse> questions) {
}