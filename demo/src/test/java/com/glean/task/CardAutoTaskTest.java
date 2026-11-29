package com.glean.task;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.glean.TestDatabaseSupport;

/**
 * A104 判据（api-spec v1.33 §3.11）：①≥3 条沉淀的用户跑一次后 `origin='AUTO'` ≥1；
 * ②同日重跑数量不变；③只有 2 条沉淀的用户不建卡。
 *
 * <p>用独立测试库（{@link TestDatabaseSupport}），需要 `GLEAN_DB_TESTS=true` 才跑。</p>
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")
class CardAutoTaskTest extends TestDatabaseSupport {

    @Autowired
    private CardAutoTask cardAutoTask;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void createsAtMostOneAutoCardPerUserPerDay() {
        long richUser = insertUser("auto_rich");
        long poorUser = insertUser("auto_poor");

        insertSediment(richUser, "A104 典型题一：求 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$", "confirmed");
        insertSediment(richUser, "A104 沉淀二：导数的定义", "pending");
        insertSediment(richUser, "A104 沉淀三：定积分换元", "confirmed");

        insertSediment(poorUser, "A104 少题用户一", "confirmed");
        insertSediment(poorUser, "A104 少题用户二", "pending");

        int first = cardAutoTask.runOnce();
        long richCards = countAutoCards(richUser);
        long poorCards = countAutoCards(poorUser);
        assertThat(first).isGreaterThanOrEqualTo(1);
        assertThat(richCards).isEqualTo(1L);
        assertThat(poorCards).isZero();

        int second = cardAutoTask.runOnce();
        assertThat(countAutoCards(richUser)).as("同日重跑不得再建卡（幂等）").isEqualTo(1L);
        assertThat(second).isLessThanOrEqualTo(first);

        Integer typical = jdbc.queryForObject(
                "SELECT count(*) FROM card_sediment cs JOIN card c ON c.id = cs.card_id "
                        + "WHERE c.user_id = ? AND c.origin = 'AUTO' AND cs.role = 'TYPICAL'",
                Integer.class, richUser);
        assertThat(typical).isEqualTo(1);
    }

    private long insertUser(String username) {
        String name = username + "_" + System.nanoTime();
        Long id = jdbc.queryForObject(
                "INSERT INTO app_user (username, password_hash, display_name) VALUES (?, 'x', ?) RETURNING id",
                Long.class, name, name);
        return id == null ? 0L : id;
    }

    private void insertSediment(long userId, String stemMd, String status) {
        jdbc.update("INSERT INTO sediment (user_id, subject, stem_md, solution_md, status) VALUES (?, 'MATH', ?, ?, ?)",
                userId, stemMd, "解答正文".repeat(60), status);
    }

    private long countAutoCards(long userId) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM card WHERE user_id = ? AND origin = 'AUTO'",
                Long.class, userId);
        return count == null ? 0L : count;
    }
}
