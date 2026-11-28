package com.glean.domain.dto;

import java.util.List;

/** 卡片详情（卡片是视图，删除卡片不删沉淀）。 */
public record CardDetailResponse(Long id, String title, Long knowledgePointId, String summaryMd,
        List<Item> items) {

    /** 卡片成员：只引用沉淀，不复制正文之外的结论。 */
    public record Item(Long sedimentId, String role, Integer orderIndex, String stemMd, String methodMd,
            String status) {
    }
}