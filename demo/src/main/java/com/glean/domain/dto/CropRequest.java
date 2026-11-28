package com.glean.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 框选补题请求（页级与题级共用，api-spec §5.2）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CropRequest(BoxDto box, String stemMd) {
}
