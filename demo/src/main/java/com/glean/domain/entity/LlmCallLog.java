package com.glean.domain.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("llm_call_log")
public class LlmCallLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long sessionId;

    private Long messageId;

    /** VISION | SPLIT | SOLVE | FOLLOWUP | SEDIMENT | SELFCHECK | KEYWORD | EMBED */
    private String purpose;

    /** deepseek | bailian */
    private String provider;

    private String model;

    private Integer tokensIn;

    private Integer tokensOut;

    private BigDecimal costCny;

    private Integer latencyMs;

    private Boolean ok;

    private String errorCode;

    /** A53：purpose=SEDIMENT 时记录输入正文是否含自我纠错叙述。 */
    private Boolean selfCorrectionDetected;

    private OffsetDateTime createdAt;
}
