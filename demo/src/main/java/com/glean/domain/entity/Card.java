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

    private String summaryMd;

    private Integer sedimentCount;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}