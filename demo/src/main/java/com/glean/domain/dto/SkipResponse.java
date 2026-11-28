package com.glean.domain.dto;

/** 200 { id, solveState }（api-spec §5.2 skip）。 */
public record SkipResponse(Long id, String solveState) {
}