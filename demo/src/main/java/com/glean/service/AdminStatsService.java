package com.glean.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.glean.domain.dto.admin.AdminStatsResponse;

/**
 * A107：管理台看板数据（跨用户聚合）。
 * 成本一律「估算」：单价仍为 DeepSeek 官方价、实际走百炼（A41 未做），故输出必须带 costNote 标记。
 */
@Service
public class AdminStatsService {

    /** 口径：A41 未做前，所有成本输出都必须带这个标记。 */
    public static final String COST_NOTE = "估算·价目未校准";

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final JdbcTemplate jdbc;

    public AdminStatsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AdminStatsResponse stats(LocalDate fromParam, LocalDate toParam) {
        LocalDate to = toParam != null ? toParam : LocalDate.now(ZONE);
        LocalDate from = fromParam != null ? fromParam : to.minusDays(29);
        OffsetDateTime fromTs = from.atStartOfDay(ZONE).toOffsetDateTime();
        OffsetDateTime toTs = to.plusDays(1).atStartOfDay(ZONE).toOffsetDateTime();

        Map<String, Object> totals = jdbc.queryForMap("""
                SELECT coalesce(count(*), 0) AS calls,
                       coalesce(sum(tokens_in), 0) AS tin,
                       coalesce(sum(tokens_out), 0) AS tout,
                       coalesce(sum(cost_cny), 0) AS cost
                FROM llm_call_log
                WHERE created_at >= ? AND created_at < ?
                """, fromTs, toTs);

        List<AdminStatsResponse.PurposeRow> byPurpose = new ArrayList<>();
        jdbc.query("""
                SELECT purpose, count(*) AS calls, coalesce(sum(tokens_in), 0) AS tin,
                       coalesce(sum(tokens_out), 0) AS tout, coalesce(sum(cost_cny), 0) AS cost
                FROM llm_call_log
                WHERE created_at >= ? AND created_at < ?
                GROUP BY purpose
                ORDER BY count(*) DESC, purpose ASC
                """, rs -> {
                    byPurpose.add(new AdminStatsResponse.PurposeRow(
                            rs.getString("purpose"),
                            rs.getLong("calls"),
                            rs.getLong("tin"),
                            rs.getLong("tout"),
                            scale(rs.getBigDecimal("cost"))));
                }, fromTs, toTs);

        List<AdminStatsResponse.DayRow> byDay = new ArrayList<>();
        jdbc.query("""
                SELECT (created_at AT TIME ZONE 'Asia/Shanghai')::date AS day, count(*) AS calls,
                       coalesce(sum(tokens_in), 0) AS tin, coalesce(sum(tokens_out), 0) AS tout,
                       coalesce(sum(cost_cny), 0) AS cost
                FROM llm_call_log
                WHERE created_at >= ? AND created_at < ?
                GROUP BY day
                ORDER BY day ASC
                """, rs -> {
                    byDay.add(new AdminStatsResponse.DayRow(
                            rs.getDate("day").toLocalDate().toString(),
                            rs.getLong("calls"),
                            rs.getLong("tin"),
                            rs.getLong("tout"),
                            scale(rs.getBigDecimal("cost"))));
                }, fromTs, toTs);

        long userTotal = jdbc.queryForObject("SELECT count(*) FROM app_user", Long.class);
        long activeLast7d = jdbc.queryForObject("""
                SELECT count(DISTINCT user_id) FROM llm_call_log
                WHERE user_id IS NOT NULL AND created_at >= now() - interval '7 days'
                """, Long.class);

        return new AdminStatsResponse(
                new AdminStatsResponse.DateRange(from.toString(), to.toString()),
                ((Number) totals.get("calls")).longValue(),
                ((Number) totals.get("tin")).longValue(),
                ((Number) totals.get("tout")).longValue(),
                scale((BigDecimal) totals.get("cost")),
                COST_NOTE,
                byPurpose,
                byDay,
                new AdminStatsResponse.UserSummary(userTotal, activeLast7d));
    }

    private static BigDecimal scale(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(4, RoundingMode.HALF_UP);
    }
}