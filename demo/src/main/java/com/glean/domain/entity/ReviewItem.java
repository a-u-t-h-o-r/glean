package com.glean.domain.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("review_item")
public class ReviewItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long sedimentId;

    private Long knowledgePointId;

    private OffsetDateTime dueAt;

    private Integer intervalDays;

    private BigDecimal ease;

    private Integer lapses;

    private OffsetDateTime lastReviewedAt;

    private OffsetDateTime createdAt;
}