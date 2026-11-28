package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;
import com.glean.common.util.VectorTypeHandler;

import lombok.Data;

@Data
@TableName(value = "public_question", autoResultMap = true)
public class PublicQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long knowledgePointId;

    /** MATH | NETWORK */
    private String subject;

    private String stemMd;

    private String solutionMd;

    private String answer;

    private String methodMd;

    private String pitfallsMd;

    private Short difficulty;

    /** 出处（jsonb，NOT NULL） */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String provenance;

    /** vector(1024) */
    @TableField(typeHandler = VectorTypeHandler.class)
    private float[] embedding;

    private Boolean isActive;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}