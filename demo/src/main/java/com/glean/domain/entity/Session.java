package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("session")
public class Session {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long questionId;

    /** SOLVE | FOLLOWUP | CHAT */
    private String mode;

    private String title;

    private OffsetDateTime lastActiveAt;

    private OffsetDateTime archivedAt;

    private OffsetDateTime createdAt;
}
