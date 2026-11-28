package com.glean.domain.dto.admin;

import java.math.BigDecimal;
import java.util.List;

/** GET /api/admin/stats（A107）：跨用户聚合，成本口径为「估算·价目未校准」。 */
public record AdminStatsResponse(
        DateRange range,
        long totalCalls,
        long totalTokensIn,
        long totalTokensOut,
        BigDecimal estimatedCostCny,
        String costNote,
        List<PurposeRow> byPurpose,
        List<DayRow> byDay,
        UserSummary users) {

    public record DateRange(String from, String to) {
    }

    public record PurposeRow(String purpose, long calls, long tokensIn, long tokensOut, BigDecimal estimatedCostCny) {
    }

    public record DayRow(String date, long calls, long tokensIn, long tokensOut, BigDecimal estimatedCostCny) {
    }

    public record UserSummary(long total, long activeLast7d) {
    }
}