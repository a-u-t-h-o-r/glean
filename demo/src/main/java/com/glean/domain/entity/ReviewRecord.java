package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("review_record")
public class ReviewRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private Long reviewItemId;

    /** AGAIN | HARD | GOOD | EASY */
    private String result;

    private Short masteryBefore;

    private Short masteryAfter;

    private Integer elapsedMs;

    private OffsetDateTime createdAt;
}