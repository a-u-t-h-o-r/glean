package com.glean.job;

import com.glean.TestDatabaseSupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.glean.common.util.UploadStorage;

/**
 * A39 验收：两条清理任务的真实库行为（backend-guide §13）。
 *
 * <p>用真库 + 真磁盘文件跑，不用 mock：
 * <ul>
 *   <li>原图超 10 天且该页无 confirmed 沉淀 → 文件被删、page 行保留（之后取图走 2001 + expired）；</li>
 *   <li>原图超 10 天但存在 confirmed 沉淀 → 文件保留（钉住免清理）；</li>
 *   <li>软删超 7 天 → page/question/sediment 行物理消失。</li>
 * </ul>
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")
class RetentionTaskTest extends TestDatabaseSupport {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UploadStorage storage;

    @Autowired
    private RetentionTask retentionTask;

    private Long userId;

    @AfterEach
    void cleanup() {
        if (userId == null) {
            return;
        }
        jdbc.update("DELETE FROM sediment WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM question WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM page WHERE user_id = ?", userId);
        userId = null;
    }

    @Test
    void expiredPageImageIsDeletedButPageRowStays() {
        userId = ensureUser();
        Long pageId = insertPage(userId, "test-retention/expired-" + System.nanoTime() + ".jpg", 11);
        String path = jdbc.queryForObject("SELECT image_path FROM page WHERE id = ?", String.class, pageId);
        storage.save(path, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3});
        assertThat(storage.exists(path)).isTrue();

        retentionTask.purgeExpiredImages();

        assertThat(storage.exists(path)).as("超期原图应被删除").isFalse();
        Integer stillThere = jdbc.queryForObject("SELECT count(*) FROM page WHERE id = ?", Integer.class, pageId);
        assertThat(stillThere).as("page 行保留（契约靠 image_path 判过期）").isEqualTo(1);
    }

    @Test
    void confirmedSedimentPinsImage() {
        userId = ensureUser();
        Long pageId = insertPage(userId, "test-retention/pinned-" + System.nanoTime() + ".jpg", 11);
        Long questionId = insertQuestion(pageId, userId, "钉住的题");
        jdbc.update("""
                INSERT INTO sediment (user_id, question_id, subject, stem_md, solution_md, status, confidence)
                VALUES (?, ?, 'MATH', '钉住的题', '解析', 'confirmed', 0.9)
                """, userId, questionId);
        String path = jdbc.queryForObject("SELECT image_path FROM page WHERE id = ?", String.class, pageId);
        storage.save(path, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 9});

        retentionTask.purgeExpiredImages();

        assertThat(storage.exists(path)).as("有 confirmed 沉淀的页面不清理原图").isTrue();
    }

    @Test
    void softDeletedRowsArePurgedAfterRetention() {
        userId = ensureUser();
        Long pageId = insertPage(userId, "test-retention/soft-" + System.nanoTime() + ".jpg", 1);
        Long questionId = insertQuestion(pageId, userId, "将被物理删除的题");
        jdbc.update("""
                INSERT INTO sediment (user_id, question_id, subject, stem_md, solution_md, status, confidence)
                VALUES (?, ?, 'MATH', '将被物理删除的题', '解析', 'draft', 0.4)
                """, userId, questionId);

        OffsetDateTime old = OffsetDateTime.now().minusDays(8);
        jdbc.update("UPDATE sediment SET deleted_at = ? WHERE question_id = ?", old, questionId);
        jdbc.update("UPDATE question SET deleted_at = ? WHERE id = ?", old, questionId);
        jdbc.update("UPDATE page SET deleted_at = ? WHERE id = ?", old, pageId);

        retentionTask.purgeSoftDeleted();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM page WHERE id = ?", Integer.class, pageId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM question WHERE id = ?", Integer.class, questionId))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sediment WHERE question_id = ?", Integer.class,
                questionId)).isZero();
    }

    private Long ensureUser() {
        Long existing = jdbc.query("SELECT id FROM app_user ORDER BY id LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
        if (existing != null) {
            return existing;
        }
        return jdbc.queryForObject("""
                INSERT INTO app_user (username, password_hash, display_name, profile_completed)
                VALUES ('retention-test', 'x', 'retention-test', false) RETURNING id
                """, Long.class);
    }

    private Long insertPage(Long ownerId, String imagePath, int ageDays) {
        return jdbc.queryForObject("""
                INSERT INTO page (user_id, status, source, image_path, image_width, image_height, image_bytes,
                                  question_count, created_at)
                VALUES (?, 'parsed', 'UPLOAD', ?, 800, 1200, 1000, 1, now() - make_interval(days => ?))
                RETURNING id
                """, Long.class, ownerId, imagePath, ageDays);
    }

    private Long insertQuestion(Long pageId, Long ownerId, String stem) {
        return jdbc.queryForObject("""
                INSERT INTO question (page_id, user_id, order_index, subject, stem_md, create_source)
                VALUES (?, ?, 0, 'MATH', ?, 'AUTO_SPLIT')
                RETURNING id
                """, Long.class, pageId, ownerId, stem);
    }
}
