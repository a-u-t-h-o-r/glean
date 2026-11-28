package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 相对原图的比例框（0–1，api-spec §5.2 crop）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BoxDto(Double x, Double y, Double w, Double h) {
}
