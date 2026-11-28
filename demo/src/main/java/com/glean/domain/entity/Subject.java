package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 学科词表（A96）：ACTIVE 进筛选下拉，PENDING 待管理员确认，DISABLED 停用。 */
@Data
@TableName("subject")
public class Subject {

    @TableId
    private String code;

    private String label;

    private String origin;

    private String status;

    private Integer sortOrder;

    private OffsetDateTime createdAt;
}