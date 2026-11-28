package com.glean.domain.dto;

/**
 * A121（api-spec v1.29 §5.9）：`GET /api/me/stats` 响应。六组键固定，空账号返回全零对象。
 *
 * @param questions 题量：total=未删题数，solved=solveState=done 的题数
 * @param sediments 沉淀量：total/pending/confirmed（不含已软删）
 * @param cards     卡片数
 * @param reviews   复习：dueToday=今日到期数，completed7d=近 7 天完成记录数
 * @param mastery   掌握：touched=有样本的知识点数，mastered=mastery=3 的知识点数
 * @param active    活跃：streakDays=连续活动天数，days7d=近 7 天有活动的天数
 */
public record MeStatsResponse(
        Questions questions,
        Sediments sediments,
        Cards cards,
        Reviews reviews,
        Mastery mastery,
        Active active) {

    public record Questions(long total, long solved) {
    }

    public record Sediments(long total, long pending, long confirmed) {
    }

    public record Cards(long total) {
    }

    public record Reviews(long dueToday, long completed7d) {
    }

    public record Mastery(long touched, long mastered) {
    }

    public record Active(long streakDays, long days7d) {
    }
}
