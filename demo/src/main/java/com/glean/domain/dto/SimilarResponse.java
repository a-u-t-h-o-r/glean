package com.glean.domain.dto;

import java.util.List;

public record SimilarResponse(List<Item> items) {

    public record Item(Long sedimentId, String stemMd, Double similarity) {
    }
}