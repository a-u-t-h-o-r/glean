package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "async_job", autoResultMap = true)
public class AsyncJob {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** SEDIMENT_EXTRACT | EMBED_BACKFILL */
    private String type;

    /** queued | running | done | failed */
    private String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String payload;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String result;

    private String errorMessage;

    private Integer attempts;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;

    private OffsetDateTime createdAt;
}
