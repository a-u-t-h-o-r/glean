package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "idempotency_record", autoResultMap = true)
public class IdempotencyRecord {

    /** 幂等键（varchar(64) 主键），不是自增 id。 */
    @TableId(type = IdType.INPUT)
    private String key;

    private Long userId;

    private String endpoint;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String responseJson;

    private Integer statusCode;

    private OffsetDateTime createdAt;
}
