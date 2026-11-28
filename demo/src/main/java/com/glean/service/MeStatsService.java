package com.glean.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.glean.domain.dto.MeStatsResponse;

/**
 * A121（api-spec v1.29 §5.9）：{@code GET /api/me/stats} —— 一次聚合六组统计。
 *
 * <p>纪律：**不建缓存表**；空账号返回全零对象（200，不是 404 也不是 null）。
 * {@code active.streakDays} 口径：连续有「解答 / 复习 / 沉淀」任一日活动的天数，断一天归零
 * （按 Asia/Shanghai 自然日切分，含今天；今天还没活动则从昨天往前数）。</p>
 */
@Service
public class MeStatsService {

    private final JdbcTemplate jdbc;

    public MeStatsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public MeStatsResponse stats(Long userId) {
        long questionTotal = count("SELECT count(*) FROM question WHERE user_id = ? AND deleted_at IS NULL", userId);
        long questionSolved = count("SELECT count(*) FROM question WHERE user_id = ? AND deleted_at IS NULL "
                + "AND solve_state = 'done'", userId);

        long sedimentTotal = count("SELECT count(*) FROM sediment WHERE user_id = ? AND deleted_at IS NULL", userId);
        long sedimentPending = count("SELECT count(*) FROM sediment WHERE user_id = ? AND deleted_at IS NULL "
                + "AND status = 'pending'", userId);
        long sedimentConfirmed = count("SELECT count(*) FROM sediment WHERE user_id = ? AND deleted_at IS NULL "
                + "AND status = 'confirmed'", userId);

        long cardTotal = count("SELECT count(*) FROM card WHERE user_id = ?", userId);

        // 注意：review_item 没有 deleted_at（删除即物理删），别照抄 sediment 的写法。
        long dueToday = count("SELECT count(*) FROM review_item WHERE user_id = ? AND due_at <= now()", userId);
        long completed7d = count("SELECT count(*) FROM review_record rr JOIN review_session rs "
                + "ON rs.id = rr.session_id WHERE rs.user_id = ? AND rr.result IS NOT NULL "
                + "AND rr.created_at >= now() - interval '7 days'", userId);

        long masteryTouched = count("SELECT count(*) FROM mastery WHERE user_id = ? AND sample_count > 0", userId);
        long masteryMastered = count("SELECT count(*) FROM mastery WHERE user_id = ? AND mastery >= 3", userId);

        List<LocalDate> activeDays = jdbc.query(
                "SELECT d FROM ("
                        + "  SELECT distinct (m.created_at AT TIME ZONE 'Asia/Shanghai')::date AS d "
                        + "    FROM message m JOIN session s ON s.id = m.session_id "
                        + "   WHERE s.user_id = ? AND m.role = 'ASSISTANT' AND m.status = 'done'"
                        + "  UNION SELECT distinct (rr.created_at AT TIME ZONE 'Asia/Shanghai')::date "
                        + "    FROM review_record rr JOIN review_session rs ON rs.id = rr.session_id "
                        + "   WHERE rs.user_id = ?"
                        + "  UNION SELECT distinct (sd.created_at AT TIME ZONE 'Asia/Shanghai')::date "
                        + "    FROM sediment sd WHERE sd.user_id = ? AND sd.deleted_at IS NULL"
                        + ") t ORDER BY d DESC",
                (rs, rowNum) -> rs.getDate("d").toLocalDate(),
                userId, userId, userId);

        Set<LocalDate> days = new HashSet<>(activeDays);
        long days7d = days.stream().filter(day -> !day.isBefore(LocalDate.now().minusDays(6))).count();
        long streakDays = streak(days);

        return new MeStatsResponse(
                new MeStatsResponse.Questions(questionTotal, questionSolved),
                new MeStatsResponse.Sediments(sedimentTotal, sedimentPending, sedimentConfirmed),
                new MeStatsResponse.Cards(cardTotal),
                new MeStatsResponse.Reviews(dueToday, completed7d),
                new MeStatsResponse.Mastery(masteryTouched, masteryMastered),
                new MeStatsResponse.Active(streakDays, days7d));
    }

    /** 连续活动天数：从今天（或昨天，若今天尚无活动）往前逐日检。 */
    private long streak(Set<LocalDate> days) {
        if (days.isEmpty()) {
            return 0;
        }
        LocalDate cursor = LocalDate.now();
        if (!days.contains(cursor)) {
            cursor = cursor.minusDays(1);
        }
        long streak = 0;
        while (days.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }
}
