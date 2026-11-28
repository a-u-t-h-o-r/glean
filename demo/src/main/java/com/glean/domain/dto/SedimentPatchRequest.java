package com.glean.domain.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SedimentPatchRequest(String methodMd, String pitfallsMd, String errorCauseMd,
        List<Long> knowledgePointIds, Integer version) {
}