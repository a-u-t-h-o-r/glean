package com.glean.domain.dto;

/** 201 { id, mode, title }。 */
public record CreateSessionResponse(Long id, String mode, String title) {
}