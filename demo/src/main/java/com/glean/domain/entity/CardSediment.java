package com.glean.domain.entity;

import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 联合主键表：不走 MP 的单主键 CRUD，仅用 Mapper 的原生 SQL / Wrapper 读写。 */
@Data
@TableName("card_sediment")
public class CardSediment {

    private Long cardId;

    private Long sedimentId;

    /** TYPICAL | DETAIL */
    private String role;

    private Integer orderIndex;
}