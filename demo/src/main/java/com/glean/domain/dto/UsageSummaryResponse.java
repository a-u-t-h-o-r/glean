package com.glean.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/** GET /api/usage/summary（只做成本观测，不做限额）。 */
public record UsageSummaryResponse(String from, String to, long totalCalls, Long totalTokensIn, Long totalTokensOut,
        BigDecimal estimatedCostCny, List<PurposeUsage> byPurpose) {

    public record PurposeUsage(String purpose, long calls, BigDecimal costCny) {
    }
}