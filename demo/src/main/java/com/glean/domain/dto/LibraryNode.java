package com.glean.domain.dto;

import java.util.List;

/** 个人库树节点（api-spec §5.6 GET /api/library/tree）。 */
public record LibraryNode(Long knowledgePointId, String code, String name, Integer level, String source,
        long sedimentCount, Integer mastery, List<LibraryNode> children) {
}