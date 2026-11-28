package com.glean.domain.dto;

/** logout 的请求体可省略，refreshToken 也可省略（省略即吊销该用户全部刷新令牌）。 */
public record LogoutRequest(String refreshToken) {
}
