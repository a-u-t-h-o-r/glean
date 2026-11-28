package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("refresh_token")
public class RefreshToken {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** sha256(明文 token)，明文只出现一次，永不入库。 */
    private String tokenHash;

    private OffsetDateTime expiresAt;

    private OffsetDateTime revokedAt;

    private Long rotatedFrom;

    private OffsetDateTime createdAt;
}
