package com.glean.m2;

import com.glean.TestDatabaseSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.glean.ai.SolvabilityChecker;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A66：一次性重算被误判的沉淀（口径 53）。
 *
 * <p>用法：{@code mvnw -B test -Dtest=RecomputeGateTest -Dglean.recompute=true}。
 * 默认不执行（避免混进常规测试）。规则与线上完全一致：复用 {@link SolvabilityChecker}。
 *
 * <p>只允许改 {@code status} 与 {@code gate_report}：不碰正文、置信度等内容字段。
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "glean.recompute", matches = "true")
class RecomputeGateTest extends TestDatabaseSupport {

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void recomputeDraftSediments() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, solution_md, status, gate_report::text AS report "
                        + "FROM sediment WHERE deleted_at IS NULL AND status = 'draft' ORDER BY id");

        System.out.println("[A66] draft 候选数=" + rows.size());
        int fixed = 0;
        int kept = 0;
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            String solution = row.get("solution_md") == null ? "" : row.get("solution_md").toString();
            String reportText = row.get("report") == null ? "[]" : row.get("report").toString();

            boolean stillTriggers = SolvabilityChecker.detectEscapeHatch(solution) != null;
            if (stillTriggers) {
                kept++;
                System.out.println("[A66] id=" + id + " 仍触发（保留 draft）");
                continue;
            }

            List<JsonNode> kept2 = new ArrayList<>();
            int removed = 0;
            JsonNode arr = mapper.readTree(reportText);
            if (arr != null && arr.isArray()) {
                for (JsonNode rule : arr) {
                    if ("solvability".equals(rule.path("rule").asString())) {
                        removed++;
                        continue;
                    }
                    kept2.add(rule);
                }
            }
            boolean allPass = !kept2.isEmpty()
                    && kept2.stream().allMatch(r -> "pass".equals(r.path("result").asString()));
            String newStatus = allPass ? "pending" : "draft";
            String newReport = mapper.writeValueAsString(kept2);

            int updated = jdbc.update(
                    "UPDATE sediment SET status = ?, gate_report = ?::jsonb WHERE id = ?",
                    newStatus, newReport, id);
            if (updated == 1) {
                fixed++;
            }
            System.out.println("[A66] id=" + id + " rows " + (kept2.size() + removed) + "->" + kept2.size()
                    + " removedSolvability=" + removed + " allPass=" + allPass
                    + " status draft->" + newStatus);
        }
        System.out.println("[A66] 处理完成：改动=" + fixed + " 保留=" + kept);

        List<Map<String, Object>> dist = jdbc.queryForList(
                "SELECT r->>'rule' AS rule, r->>'result' AS result, count(*) AS n "
                        + "FROM sediment s, LATERAL jsonb_array_elements(COALESCE(s.gate_report, '[]'::jsonb)) r "
                        + "WHERE s.deleted_at IS NULL GROUP BY 1, 2 ORDER BY 1, 2");
        System.out.println("[A66] 全库 gate_report 分布：");
        for (Map<String, Object> d : dist) {
            System.out.println("  " + d.get("rule") + " " + d.get("result") + " = " + d.get("n"));
        }
    }
}
