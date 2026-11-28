package com.glean.domain.dto;

/** refresh 的响应体：accessToken / refreshToken / expiresIn。 */
public record RefreshResponse(String accessToken, String refreshToken, long expiresIn) {
}
