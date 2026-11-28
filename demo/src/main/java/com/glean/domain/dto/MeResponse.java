package com.glean.domain.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/**
 * GET /api/auth/me 的响应体（api-spec §5.1 / A113），不暴露 passwordHash。
 * role 读库（USER | ADMIN），仅供前端决定是否展示管理入口；**鉴权仍以 /api/admin/** 的 403 为准**。
 */
public record MeResponse(
        Long id,
        String username,
        String displayName,
        JsonNode profile,
        Boolean profileCompleted,
        OffsetDateTime createdAt,
        String role) {
}