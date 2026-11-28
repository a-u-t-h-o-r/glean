package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 联合主键 (user_id, knowledge_point_id)：用 Mapper 的原生 SQL / Wrapper 读写。 */
@Data
@TableName("mastery")
public class Mastery {

    private Long userId;

    private Long knowledgePointId;

    private Short mastery;

    private Integer sampleCount;

    private OffsetDateTime updatedAt;
}