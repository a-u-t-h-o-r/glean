package com.glean.mapper;

import lombok.Data;

@Data
public class SimilarRow {

    private Long id;

    private String stemMd;

    private Double similarity;
}