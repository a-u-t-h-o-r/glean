package com.glean.domain.dto;

/** register / login 的响应体（api-spec §5.1）。 */
public record AuthResponse(
        Long userId,
        String username,
        String displayName,
        String accessToken,
        String refreshToken,
        long expiresIn) {
}
