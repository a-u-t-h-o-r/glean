package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "message", autoResultMap = true)
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private Long parentMessageId;

    /** USER | ASSISTANT | SYSTEM */
    private String role;

    private String contentMd;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String anchors;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String quality;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String refs;

    private Integer tokensIn;

    private Integer tokensOut;

    private String model;

    /** streaming | done | failed | clarify */
    private String status;

    private OffsetDateTime createdAt;
}
