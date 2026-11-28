package com.glean.job;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.glean.common.util.UploadStorage;
import com.glean.config.GleanProperties;

/**
 * A39 生命周期清理（PRD §4-M14 / backend-guide §13）：
 *
 * <ol>
 *   <li><b>原图保留 10 天</b>：超过保留期且该页没有 confirmed（未删）沉淀的，删磁盘文件、保留 page 行与
 *       imagePath —— 之后 GET /api/files/page/{id} 走 GLEAN-2001 + details.expired=true。</li>
 *   <li><b>软删 7 天物理清除</b>：page / question / sediment 上 deleted_at 早于保留期的行连同其从属行
 *       （review_record、review_item、card_sediment、message、session）一并物理删除。</li>
 * </ol>
 *
 * <p>两个任务都只删「确定过期」的东西：没有 confirmed 沉淀钉住的页面不动图；清理顺序按外键从子到父。
 * 任务失败只 WARN，不影响请求线程。
 */
@Component
public class RetentionTask {

    private static final Logger log = LoggerFactory.getLogger(RetentionTask.class);

    private final JdbcTemplate jdbc;

    private final UploadStorage storage;

    private final GleanProperties props;

    public RetentionTask(JdbcTemplate jdbc, UploadStorage storage, GleanProperties props) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.props = props;
    }

    /** 每天 03:10：删超期原图（含裁切图），保留 page 行。 */
    @Scheduled(cron = "0 10 3 * * *")
    public void purgeExpiredImages() {
        try {
            int days = props.getUpload().getPageRetentionDays();
            List<java.util.Map<String, Object>> pages = jdbc.queryForList("""
                    SELECT p.id AS page_id, p.image_path AS image_path
                      FROM page p
                     WHERE p.deleted_at IS NULL
                       AND p.created_at < now() - make_interval(days => ?)
                       AND NOT EXISTS (
                            SELECT 1
                              FROM sediment s
                              JOIN question q ON q.id = s.question_id
                             WHERE q.page_id = p.id
                               AND s.status = 'confirmed'
                               AND s.deleted_at IS NULL)
                    """, days);
            int removed = 0;
            for (java.util.Map<String, Object> row : pages) {
                Long pageId = ((Number) row.get("page_id")).longValue();
                String imagePath = (String) row.get("image_path");
                if (deleteQuietly(storage.resolve(imagePath))) {
                    removed++;
                }
                // 该页各题的裁切图一起过期
                List<Long> questionIds = jdbc.queryForList(
                        "SELECT id FROM question WHERE page_id = ? AND deleted_at IS NULL", Long.class, pageId);
                for (Long questionId : questionIds) {
                    deleteQuietly(storage.resolve(storage.cropPath(questionId)));
                }
            }
            if (removed > 0) {
                log.info("原图清理完成 pages={} filesRemoved={} retentionDays={}", pages.size(), removed, days);
            }
        } catch (RuntimeException e) {
            log.warn("原图清理失败 err={}", e.toString());
        }
    }

    /** 每天 03:20：软删超过保留期的行物理删除（按外键从子到父）。 */
    @Scheduled(cron = "0 20 3 * * *")
    @Transactional
    public void purgeSoftDeleted() {
        try {
            int days = props.getUpload().getSoftDeleteRetentionDays();
            String window = "now() - make_interval(days => ?)";

            int reviewRecords = jdbc.update("""
                    DELETE FROM review_record r
                     WHERE r.review_item_id IN (SELECT id FROM review_item WHERE sediment_id IN (
                               SELECT id FROM sediment WHERE deleted_at < %s))
                        OR r.session_id IN (SELECT id FROM review_session WHERE user_id IN (
                               SELECT user_id FROM page WHERE deleted_at < %s))
                    """.formatted(window, window), days, days);

            int cardLinks = jdbc.update("""
                    DELETE FROM card_sediment cs
                     WHERE cs.sediment_id IN (SELECT id FROM sediment WHERE deleted_at < %s)
                    """.formatted(window), days);

            int reviewItems = jdbc.update("""
                    DELETE FROM review_item
                     WHERE sediment_id IN (SELECT id FROM sediment WHERE deleted_at < %s)
                    """.formatted(window), days);

            int sediments = jdbc.update(
                    "DELETE FROM sediment WHERE deleted_at < " + window, days);

            int messages = jdbc.update("""
                    DELETE FROM message m
                     WHERE m.session_id IN (
                            SELECT s.id FROM session s
                             WHERE s.question_id IN (SELECT id FROM question WHERE deleted_at < %s))
                    """.formatted(window), days);

            int sessions = jdbc.update("""
                    DELETE FROM session s
                     WHERE s.question_id IN (SELECT id FROM question WHERE deleted_at < %s)
                    """.formatted(window), days);

            int questions = jdbc.update(
                    "DELETE FROM question WHERE deleted_at < " + window, days);

            int pages = jdbc.update("DELETE FROM page WHERE deleted_at < " + window, days);

            if (pages + questions + sediments > 0) {
                log.info("软删物理清除完成 pages={} questions={} sediments={} sessions={} messages={} "
                        + "reviewItems={} reviewRecords={} cardLinks={} retentionDays={}",
                        pages, questions, sediments, sessions, messages, reviewItems, reviewRecords, cardLinks,
                        days);
            }
        } catch (RuntimeException e) {
            log.warn("软删物理清除失败 err={}", e.toString());
        }
    }


    private boolean deleteQuietly(Path path) {
        try {
            return path != null && Files.deleteIfExists(path);
        } catch (Exception e) {
            log.warn("删除文件失败 path={} err={}", path, e.toString());
            return false;
        }
    }
}
