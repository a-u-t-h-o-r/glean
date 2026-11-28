package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "knowledge_point", autoResultMap = true)
public class KnowledgePoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    /** MATH | NETWORK */
    private String subject;

    private Long parentId;

    private Short level;

    private String descriptionMd;

    /** 别名数组（jsonb） */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String aliases;

    private Boolean isActive;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}