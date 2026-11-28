package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SedimentConfirmRequest(SedimentPatchRequest patch, Integer version) {
}