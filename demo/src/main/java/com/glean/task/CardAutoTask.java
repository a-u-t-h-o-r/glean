package com.glean.task;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.glean.domain.entity.Card;
import com.glean.domain.entity.CardSediment;
import com.glean.mapper.CardMapper;
import com.glean.mapper.CardSedimentMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A104（api-spec v1.33 §3.11 / §4.1 cardOrigin）：每日自动整理卡片。
 *
 * <p>口径：只对「pending + confirmed 沉淀 ≥ 3 条」的用户建卡；每天最多一张（`origin='AUTO'`，
 * 按 Asia/Shanghai 的当日判重，同日重跑幂等）；取最近一条 confirmed 沉淀作典型题
 * （`role='TYPICAL'`）；不足 3 条不建卡；任何失败只 WARN，不影响其它用户。</p>
 */
@Component
public class CardAutoTask {

    private static final Logger log = LoggerFactory.getLogger(CardAutoTask.class);

    private static final int MIN_SEDIMENTS = 3;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TITLE_DATE = DateTimeFormatter.ofPattern("MM-dd");

    private final JdbcTemplate jdbc;
    private final CardMapper cardMapper;
    private final CardSedimentMapper cardSedimentMapper;
    private final ObjectMapper objectMapper;

    public CardAutoTask(JdbcTemplate jdbc, CardMapper cardMapper, CardSedimentMapper cardSedimentMapper,
            ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.cardMapper = cardMapper;
        this.cardSedimentMapper = cardSedimentMapper;
        this.objectMapper = objectMapper;
    }

    /** 每日 04:30（Asia/Shanghai，见 application.yml 的 time-zone）。 */
    @Scheduled(cron = "0 30 4 * * *")
    public void scheduledRun() {
        int created = runOnce();
        log.info("card auto task done: users={}, created={}", eligibleUserCount(), created);
    }

    /** 返回本次实际建卡数（同日重跑为 0）。 */
    @Transactional
    public int runOnce() {
        List<Long> userIds = jdbc.queryForList(
                "SELECT user_id FROM sediment WHERE deleted_at IS NULL AND status IN ('pending','confirmed') "
                        + "GROUP BY user_id HAVING count(*) >= ?",
                Long.class, MIN_SEDIMENTS);

        int created = 0;
        for (Long userId : userIds) {
            try {
                if (createIfAbsent(userId)) {
                    created++;
                }
            } catch (RuntimeException e) {
                // 单用户失败不影响其他人（api-spec §9.5 降级口径）
                log.warn("card auto task skipped: userId={}, reason={}", userId, e.toString());
            }
        }
        return created;
    }

    private long eligibleUserCount() {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM (SELECT user_id FROM sediment WHERE deleted_at IS NULL "
                        + "AND status IN ('pending','confirmed') GROUP BY user_id HAVING count(*) >= ?) t",
                Long.class, MIN_SEDIMENTS);
        return count == null ? 0L : count;
    }

    private boolean createIfAbsent(Long userId) {
        Long today = jdbc.queryForObject(
                "SELECT count(*) FROM card WHERE user_id = ? AND origin = 'AUTO' "
                        + "AND created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Shanghai') AT TIME ZONE 'Asia/Shanghai'",
                Long.class, userId);
        if (today != null && today > 0) {
            return false;
        }

        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, stem_md, knowledge_point_ids FROM sediment WHERE user_id = ? AND deleted_at IS NULL "
                        + "AND status = 'confirmed' ORDER BY created_at DESC LIMIT 1",
                userId);
        if (rows.isEmpty()) {
            // 只有 pending 沉淀时先不建卡：典型题必须来自已确认沉淀
            return false;
        }

        Long sedimentId = ((Number) rows.get(0).get("id")).longValue();
        String stemMd = (String) rows.get(0).get("stem_md");
        Long knowledgePointId = firstKnowledgePointId((String) rows.get(0).get("knowledge_point_ids"));

        OffsetDateTime now = OffsetDateTime.now(ZONE);
        Card card = new Card();
        card.setUserId(userId);
        card.setTitle("自动整理·" + TITLE_DATE.format(now));
        card.setKnowledgePointId(knowledgePointId);
        card.setOrigin("AUTO");
        card.setSummaryMd("系统按你最近确认的沉淀自动整理的卡片；可随时改标题、调整成员或删除。");
        card.setSedimentCount(1);
        card.setCreatedAt(now);
        card.setUpdatedAt(now);
        cardMapper.insert(card);

        CardSediment member = new CardSediment();
        member.setCardId(card.getId());
        member.setSedimentId(sedimentId);
        member.setRole("TYPICAL");
        member.setOrderIndex(0);
        cardSedimentMapper.insert(member);

        log.info("card auto created: userId={}, cardId={}, sedimentId={}, stemPrefix={}",
                userId, card.getId(), sedimentId, shorten(stemMd));
        return true;
    }

    private Long firstKnowledgePointId(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node.isArray() && !node.isEmpty() && node.get(0).isNumber()) {
                return node.get(0).asLong();
            }
        } catch (RuntimeException e) {
            log.debug("card auto task: 无法解析 knowledge_point_ids: {}", json);
        }
        return null;
    }

    private static String shorten(String stemMd) {
        if (stemMd == null) {
            return "";
        }
        String flat = stemMd.replaceAll("\\s+", " ").trim();
        return flat.length() <= 40 ? flat : flat.substring(0, 40);
    }
}
