package com.glean.mapper;

/** A59 取数行：公共题 id + 知识点 code + 方法摘要 + 常见错（可选，注入时取前 120 字）。 */
public record MethodCandidateRow(Long id, String code, String methodMd, String pitfallsMd) {
}
