package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("card")
public class Card {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String title;

    private Long knowledgePointId;

    /** MANUAL | SEDIMENT | SUGGEST —— 服务端按创建路径写入，前端只读（api-spec v1.29 §3.11） */
    private String origin;

    private String summaryMd;

    private Integer sedimentCount;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}