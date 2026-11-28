package com.glean.domain.dto.admin;

import java.time.OffsetDateTime;

import com.glean.common.util.JsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;

/** 管理台「公共库」列表行（A109）。 */
public record AdminPublicQuestionRow(
        long id,
        Long knowledgePointId,
        String knowledgePointCode,
        String subject,
        String stemMd,
        String finalAnswer,
        Integer difficulty,
        boolean isActive,
        String verifiedBy,
        String provenance,
        long sedimentRefCount,
        OffsetDateTime updatedAt) {

    public record PatchRequest(Boolean isActive) {
    }
}