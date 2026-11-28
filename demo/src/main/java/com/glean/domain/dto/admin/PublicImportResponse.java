package com.glean.domain.dto.admin;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** 公共库 CSV 导入（A110–A112）。 */
public record PublicImportResponse(
        long batchId,
        String filename,
        String sha256,
        int totalRows,
        Map<String, Integer> summary,
        List<Row> rows,
        String status,
        OffsetDateTime appliedAt,
        Boolean reused) {

    public record Row(int lineNo, String action, String kpCode, Long questionId, String message) {
    }

    public record ApplyRequest(Long batchId) {
    }

    public record ApplyResponse(long batchId, String status, int inserted, int updated, int skipped,
            int errors, OffsetDateTime appliedAt) {
    }

    public record RollbackResponse(long batchId, String status, int deleted, int deactivated, int restored,
            boolean partial) {
    }
}