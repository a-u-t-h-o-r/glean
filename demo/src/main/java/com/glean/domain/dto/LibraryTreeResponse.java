package com.glean.domain.dto;

import java.util.List;

/** 库树响应；unmountedCount 为未挂到任何知识点的已确认沉淀数。 */
public record LibraryTreeResponse(String subject, List<LibraryNode> nodes, long unmountedCount) {
}