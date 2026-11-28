package com.glean.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(min = 3, max = 50, message = "用户名长度需为 3–50 个字符")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 8, message = "密码至少 8 位")
        String password,

        String displayName) {
}
