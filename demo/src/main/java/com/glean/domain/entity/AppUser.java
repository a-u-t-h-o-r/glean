package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.glean.common.util.JsonbTypeHandler;

import lombok.Data;

@Data
@TableName(value = "app_user", autoResultMap = true)
public class AppUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    private String passwordHash;

    private String displayName;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String profile;

    private Boolean profileCompleted;

    /** USER | ADMIN（A106）。 */
    private String role;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
