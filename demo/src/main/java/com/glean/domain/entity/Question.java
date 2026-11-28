package com.glean.domain.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "question", autoResultMap = true)
public class Question {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long pageId;

    private Long userId;

    private Integer orderIndex;

    /** MATH | NETWORK */
    private String subject;

    private String stemMd;

    /** jsonb 数组，M1 统一写 [] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String stemBlocks;

    /** pending | running | done | skipped | failed | invalid */
    private String solveState;

    /** 识图阶段自评置信度（0~1，两位小数），null = 未提供；只读、不参与判定（api-spec v1.23） */
    private BigDecimal splitConfidence;

    /** 识图阶段该题在原图上的相对位置 {x,y,w,h}，null = 未提供；只读（api-spec v1.23） */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String splitBbox;

    private String errorMessage;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String mergedFrom;

    /** AUTO_SPLIT | MANUAL_CROP | MANUAL_SPLIT */
    private String createSource;

    private OffsetDateTime deletedAt;

    private OffsetDateTime createdAt;
}
