package com.glean.domain.dto;

/** POST /api/cards 响应。 */
public record CardCreateResponse(Long id, String title, Integer sedimentCount) {
}