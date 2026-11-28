package com.glean.domain.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;
import com.glean.common.util.VectorTypeHandler;

import lombok.Data;

@Data
@TableName(value = "sediment", autoResultMap = true)
public class Sediment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long questionId;

    private Long sessionId;

    private Long messageId;

    /** MATH | NETWORK */
    private String subject;

    private String stemMd;

    private String solutionMd;

    private String finalAnswer;

    private String methodMd;

    private String pitfallsMd;

    private String errorCauseMd;

    /** SYSTEM_GUESS | USER_EDIT */
    private String errorCauseSource;

    /** 知识点 id 数组（jsonb） */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String knowledgePointIds;

    /** P4 原始知识点名数组（jsonb，A37）：留着才能在规则变更后重算 knowledgePointIds */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String knowledgePointNames;

    /** 闸门报告（jsonb） */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String gateReport;

    /** draft | pending | confirmed */
    private String status;

    private BigDecimal confidence;

    /** vector(1024) */
    @TableField(typeHandler = VectorTypeHandler.class)
    private float[] embedding;

    private Integer version;

    private OffsetDateTime deletedAt;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}