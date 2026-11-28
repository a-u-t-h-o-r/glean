package com.glean.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.admin.PublicImportResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A110–A112：公共库 CSV 导入（预检 / 执行 / 批次回滚）。
 *
 * 纪律：
 * - 预检不落库（只写审计表 public_import_batch / public_import_row，status=validated）；
 * - 执行只接受 error_count=0 的 validated 批次，单事务 upsert，同 sha256 幂等短路（口径 100）；
 * - 回滚只对 applied 且 24h 内的批次生效，逐行判引用：未被引用才物理删，否则停用并标 partial（口径 96/99）；
 * - 校验是 docs/public-library/tools/verify.mjs 的规则子集，避免「离线过、线上不过」（口径 98）。
 */
@Service
public class PublicImportService {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_ROWS = 2000;
    private static final Pattern LATEX_PAREN = Pattern.compile("\\\\[()\\[\\]]");
    private static final Pattern OPTION_LETTER = Pattern
            .compile("[(（]\\s*([A-Z])\\s*[)）]|(?:^|[\\n\\s])([A-Z])\\s*[.、．]");
    private static final Pattern VERBATIM_ANSWER = Pattern
            .compile("选\\s*\\**\\s*[（(]?\\s*([A-Z])\\s*[)）]?\\s*[：:]\\s*(.+)");
    private static final Set<String> VERIFIED_STATES = Set.of("pending", "assumed", "verified");
    private static final List<String> PROVENANCE_KEYS = List.of("source", "url", "page", "year", "verifiedBy");
    private static final List<String> REQUIRED_COLUMNS = List.of("knowledge_point_code", "stem_md", "solution_md",
            "difficulty", "provenance");

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public PublicImportService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ A110 预检

    @Transactional
    public PublicImportResponse preview(long userId, String filename, byte[] content) {
        if (content == null || content.length == 0) {
            throw invalid("file", "文件为空");
        }
        if (content.length > MAX_BYTES) {
            throw new GleanException(ErrorCode.IMPORT_INVALID,
                    Map.of("reason", "文件超过 5 MB（实际 " + content.length + " 字节）"));
        }
        String text = new String(content, StandardCharsets.UTF_8).replace("\uFEFF", "");
        String sha = sha256(content);

        Map<String, Object> applied = findAppliedBySha(sha);
        if (applied != null) {
            return batchView(((Number) applied.get("id")).longValue(), true);
        }

        List<CsvRow> rows = parseCsv(text);
        if (rows.isEmpty()) {
            throw invalid("file", "除表头外没有数据行");
        }
        if (rows.size() > MAX_ROWS) {
            throw new GleanException(ErrorCode.IMPORT_INVALID,
                    Map.of("reason", "行数超过 2000（实际 " + rows.size() + "）"));
        }

        List<PlanRow> plan = plan(rows);
        int insert = 0, update = 0, skip = 0, conflict = 0, error = 0;
        for (PlanRow row : plan) {
            switch (row.action()) {
                case "insert" -> insert += 1;
                case "update" -> update += 1;
                case "skip" -> skip += 1;
                case "conflict" -> conflict += 1;
                default -> error += 1;
            }
        }

        // A117：同一份 CSV 反复预检时，旧的 validated 批次被本次覆盖（否则每点一次预览就多一条草稿批次）。
        // applied / rolled_back 是历史证据，一律不删。
        supersedeValidated(sha);

        long batchId = insertBatch(filename, sha, plan.size(), insert, update, skip, error + conflict, userId);
        insertRows(batchId, plan);
        return new PublicImportResponse(batchId, filename, sha, plan.size(),
                summary(insert, update, skip, conflict, error), viewRows(plan), "validated", null, false);
    }

    // ------------------------------------------------------------------ A111 执行

    @Transactional
    public PublicImportResponse.ApplyResponse apply(long batchId) {
        Map<String, Object> batch = loadBatch(batchId);
        String status = (String) batch.get("status");
        int errorCount = ((Number) batch.get("error_count")).intValue();
        String sha = ((String) batch.get("sha256")).trim();

        if ("applied".equals(status)) {
            return new PublicImportResponse.ApplyResponse(batchId, "applied", 0, 0, 0, 0,
                    ts(batch.get("applied_at")));
        }
        if (!"validated".equals(status)) {
            throw new GleanException(ErrorCode.IMPORT_STATE_INVALID,
                    Map.of("reason", "批次状态为 " + status + "，只有 validated 可执行"));
        }
        if (errorCount > 0) {
            throw new GleanException(ErrorCode.IMPORT_STATE_INVALID,
                    Map.of("reason", "批次仍有 " + errorCount + " 条 error/conflict 行，请修 CSV 后重新预检"));
        }
        Map<String, Object> alreadyApplied = findAppliedBySha(sha);
        if (alreadyApplied != null && ((Number) alreadyApplied.get("id")).longValue() != batchId) {
            long other = ((Number) alreadyApplied.get("id")).longValue();
            return new PublicImportResponse.ApplyResponse(other, "applied", 0, 0, 0, 0,
                    ts(alreadyApplied.get("applied_at")));
        }

        int inserted = 0, updated = 0, skipped = 0;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, action, kp_code, after_jsonb::text AS after_json FROM public_import_row "
                        + "WHERE batch_id = ? ORDER BY line_no",
                batchId);
        // 单事务：任一行抛错即整批回滚（批次保持 validated，修完可重试）——逐行 try/catch 在事务里无意义
        for (Map<String, Object> row : rows) {
            String action = (String) row.get("action");
            long rowId = ((Number) row.get("id")).longValue();
            String afterJson = (String) row.get("after_json");
            switch (action) {
                case "insert" -> {
                    long questionId = insertQuestion(afterJson);
                    jdbc.update("UPDATE public_import_row SET question_id = ? WHERE id = ?", questionId, rowId);
                    inserted += 1;
                }
                case "update" -> {
                    Long existingId = existingQuestionId((String) row.get("kp_code"), afterJson);
                    if (existingId == null) {
                        long questionId = insertQuestion(afterJson);
                        jdbc.update("UPDATE public_import_row SET question_id = ? WHERE id = ?", questionId, rowId);
                        inserted += 1;
                    } else {
                        updateQuestion(existingId, afterJson);
                        jdbc.update("UPDATE public_import_row SET question_id = ? WHERE id = ?", existingId, rowId);
                        updated += 1;
                    }
                }
                case "skip" -> skipped += 1;
                default -> {
                }
            }
        }

        OffsetDateTime appliedAt = OffsetDateTime.now();
        jdbc.update("UPDATE public_import_batch SET status = 'applied', applied_at = ? WHERE id = ?",
                appliedAt, batchId);
        return new PublicImportResponse.ApplyResponse(batchId, "applied", inserted, updated, skipped, 0, appliedAt);
    }

    // ------------------------------------------------------------------ A112 回滚

    @Transactional
    public PublicImportResponse.RollbackResponse rollback(long batchId, boolean force) {
        Map<String, Object> batch = loadBatch(batchId);
        String status = (String) batch.get("status");
        if (!"applied".equals(status)) {
            throw new GleanException(ErrorCode.IMPORT_STATE_INVALID,
                    Map.of("reason", "批次状态为 " + status + "，只有 applied 可回滚"));
        }
        OffsetDateTime appliedAt = ts(batch.get("applied_at"));
        if (!force && appliedAt != null && appliedAt.isBefore(OffsetDateTime.now().minusHours(24))) {
            throw new GleanException(ErrorCode.IMPORT_STATE_INVALID,
                    Map.of("reason", "批次已应用超过 24 小时，回滚需显式 ?force=true"));
        }

        int deleted = 0, deactivated = 0, restored = 0;
        boolean partial = false;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT action, question_id, before_jsonb::text AS before_json FROM public_import_row "
                        + "WHERE batch_id = ? ORDER BY line_no DESC",
                batchId);
        for (Map<String, Object> row : rows) {
            String action = (String) row.get("action");
            Long questionId = row.get("question_id") == null ? null : ((Number) row.get("question_id")).longValue();
            if ("insert".equals(action) && questionId != null) {
                if (referenced(questionId)) {
                    jdbc.update("UPDATE public_question SET is_active = false, updated_at = now() WHERE id = ?",
                            questionId);
                    deactivated += 1;
                    partial = true;
                } else {
                    jdbc.update("DELETE FROM public_question WHERE id = ?", questionId);
                    deleted += 1;
                }
            } else if ("update".equals(action) && questionId != null && row.get("before_json") != null) {
                updateQuestion(questionId, (String) row.get("before_json"));
                restored += 1;
            }
        }

        jdbc.update("UPDATE public_import_batch SET status = 'rolled_back' WHERE id = ?", batchId);
        return new PublicImportResponse.RollbackResponse(batchId, "rolled_back", deleted, deactivated, restored,
                partial);
    }

    // ------------------------------------------------------------------ CSV 解析

    private record CsvRow(int lineNo, Map<String, String> fields, String structuralError) {
    }

    private record PlanRow(int lineNo, String action, String kpCode, Long questionId, String afterJson,
            String beforeJson, String message) {
    }

    private List<CsvRow> parseCsv(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 1;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                current.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i += 1;
                }
                current.add(field.toString());
                field.setLength(0);
                records.add(new ArrayList<>(current));
                current.clear();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            records.add(new ArrayList<>(current));
        }
        if (records.isEmpty()) {
            return List.of();
        }

        List<String> header = new ArrayList<>();
        for (String cell : records.get(0)) {
            header.add(cell.trim());
        }
        List<CsvRow> rows = new ArrayList<>();
        int lineNo = 1;
        for (int r = 1; r < records.size(); r++) {
            lineNo += 1;
            List<String> values = records.get(r);
            if (values.stream().allMatch((v) -> v == null || v.isBlank())) {
                continue;
            }
            if (values.size() != header.size()) {
                rows.add(new CsvRow(lineNo, Map.of(), "列数 " + values.size() + " 与表头 " + header.size() + " 不一致"));
                continue;
            }
            Map<String, String> map = new LinkedHashMap<>();
            for (int c = 0; c < header.size(); c++) {
                map.put(header.get(c), values.get(c));
            }
            rows.add(new CsvRow(lineNo, map, null));
        }
        return rows;
    }

    private List<PlanRow> plan(List<CsvRow> rows) {
        List<PlanRow> plan = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Map<String, Map<String, Object>> kpCache = new HashMap<>();

        for (CsvRow row : rows) {
            if (row.structuralError() != null) {
                plan.add(new PlanRow(row.lineNo(), "error", null, null, null, null, row.structuralError()));
                continue;
            }
            Map<String, String> f = row.fields();
            if (!f.containsKey("answer") && !f.containsKey("final_answer")) {
                plan.add(new PlanRow(row.lineNo(), "error", trim(f.get("knowledge_point_code")), null, null, null,
                        "缺少列 answer（或别名 final_answer）"));
                continue;
            }
            List<String> missing = new ArrayList<>();
            for (String column : REQUIRED_COLUMNS) {
                if (!f.containsKey(column)) {
                    missing.add(column);
                }
            }
            if (!missing.isEmpty()) {
                plan.add(new PlanRow(row.lineNo(), "error", trim(f.get("knowledge_point_code")), null, null, null,
                        "缺少列 " + String.join(",", missing)));
                continue;
            }

            String kpCode = trim(f.get("knowledge_point_code"));
            String stem = trim(f.get("stem_md"));
            String solution = trim(f.get("solution_md"));
            String answer = trim(f.get("answer") != null ? f.get("answer") : f.get("final_answer"));
            String method = trim(f.get("method_md"));
            String pitfalls = trim(f.get("pitfalls_md"));
            String difficultyRaw = trim(f.get("difficulty"));
            String provenanceRaw = trim(f.get("provenance"));
            String subjectCsv = trim(f.get("subject"));
            boolean isActive = f.get("is_active") == null || !"false".equalsIgnoreCase(trim(f.get("is_active")));

            List<String> problems = new ArrayList<>();
            Map<String, Object> kp = kpCode == null || kpCode.isBlank() ? null
                    : kpCache.computeIfAbsent(kpCode, this::findKp);
            if (kp == null) {
                problems.add("知识点不存在或已下架：" + kpCode);
            } else {
                int level = ((Number) kp.get("level")).intValue();
                if (level != 3) {
                    problems.add("知识点 " + kpCode + " 不是 level=3（实际 " + level + "）");
                }
                String kpSubject = (String) kp.get("subject");
                if (subjectCsv != null && !subjectCsv.isBlank() && !subjectCsv.equalsIgnoreCase(kpSubject)) {
                    problems.add("subject 与知识点不一致：" + subjectCsv + " vs " + kpSubject);
                }
            }
            if (stem == null || stem.length() < 10 || stem.length() > 2000) {
                problems.add("stem_md 长度需 10–2000（实际 " + (stem == null ? 0 : stem.length()) + "）");
            } else if (LATEX_PAREN.matcher(stem).find()) {
                problems.add("stem_md 含 \\( \\) 或 \\[ \\]，请统一为 $...$ / $$...$$");
            }
            if (solution == null || solution.length() < 40) {
                problems.add("solution_md 长度需 ≥40（实际 " + (solution == null ? 0 : solution.length()) + "）");
            }
            if (answer == null || answer.isBlank()) {
                problems.add("answer 必填");
            }
            if (method != null && method.length() > 300) {
                problems.add("method_md 超 300 字（实际 " + method.length() + "）");
            }
            if (pitfalls != null && pitfalls.length() > 120) {
                problems.add("pitfalls_md 超 120 字（实际 " + pitfalls.length() + "）");
            }
            int difficulty = 0;
            try {
                difficulty = Integer.parseInt(difficultyRaw == null ? "" : difficultyRaw);
                if (difficulty < 1 || difficulty > 5) {
                    problems.add("difficulty 需 1–5（实际 " + difficulty + "）");
                }
            } catch (NumberFormatException e) {
                problems.add("difficulty 不是整数：" + difficultyRaw);
            }
            String verifiedBy = null;
            if (provenanceRaw == null || provenanceRaw.isBlank()) {
                problems.add("provenance 必填");
            } else {
                try {
                    JsonNode node = objectMapper.readTree(provenanceRaw);
                    for (String key : PROVENANCE_KEYS) {
                        if (!node.has(key)) {
                            problems.add("provenance 缺键 " + key);
                        }
                    }
                    JsonNode source = node.get("source");
                    if (source == null || source.isNull() || source.asString().isBlank()) {
                        problems.add("provenance.source 必填");
                    }
                    JsonNode vb = node.get("verifiedBy");
                    verifiedBy = vb == null || vb.isNull() ? null : vb.asString();
                    if (verifiedBy == null || !VERIFIED_STATES.contains(verifiedBy)) {
                        problems.add("provenance.verifiedBy 需在 {pending, assumed, verified}（实际 " + verifiedBy + "）");
                    }
                } catch (RuntimeException e) {
                    problems.add("provenance 不是合法 JSON");
                }
            }
            if (stem != null && answer != null) {
                Set<String> letters = optionLetters(stem);
                if (letters.size() >= 2) {
                    Matcher m = VERBATIM_ANSWER.matcher(answer);
                    if (!m.find()) {
                        problems.add("选择题的 answer 必须是「选 X：<选项原文>」");
                    } else if (!letters.contains(m.group(1))) {
                        problems.add("answer 的字母 " + m.group(1) + " 不在题面选项 " + letters + " 内");
                    }
                }
            }
            if (!problems.isEmpty()) {
                plan.add(new PlanRow(row.lineNo(), "error", kpCode, null, null, null, String.join("；", problems)));
                continue;
            }

            String dedupeKey = kpCode + "#" + md5(stem);
            if (!seen.add(dedupeKey)) {
                plan.add(new PlanRow(row.lineNo(), "error", kpCode, null, null, null,
                        "同一知识点下出现完全相同的题干（与前面行重复）"));
                continue;
            }

            long kpId = ((Number) kp.get("id")).longValue();
            String subject = subjectCsv == null || subjectCsv.isBlank() ? (String) kp.get("subject") : subjectCsv;
            String afterJson = rowJson(kpId, subject, stem, solution, answer, method, pitfalls, difficulty,
                    provenanceRaw, isActive);

            Map<String, Object> existing = findQuestionByStem(kpId, stem);
            if (existing == null) {
                plan.add(new PlanRow(row.lineNo(), "insert", kpCode, null, afterJson, null, null));
                continue;
            }
            long existingId = ((Number) existing.get("id")).longValue();
            String existingVerified = (String) existing.get("verified_by");
            if ("verified".equals(existingVerified) && !"verified".equals(verifiedBy)) {
                plan.add(new PlanRow(row.lineNo(), "conflict", kpCode, existingId, afterJson, null,
                        "库内已是 verified，不得降级为 " + verifiedBy));
                continue;
            }
            if (sameQuestion(existing, subject, stem, solution, answer, method, pitfalls, difficulty, isActive)) {
                plan.add(new PlanRow(row.lineNo(), "skip", kpCode, existingId, afterJson, null, "内容完全相同"));
            } else {
                String beforeJson = rowJson(existingId, (String) existing.get("subject"),
                        (String) existing.get("stem_md"), (String) existing.get("solution_md"),
                        (String) existing.get("answer"), (String) existing.get("method_md"),
                        (String) existing.get("pitfalls_md"), ((Number) existing.get("difficulty")).intValue(),
                        (String) existing.get("provenance"), Boolean.TRUE.equals(existing.get("is_active")));
                plan.add(new PlanRow(row.lineNo(), "update", kpCode, existingId, afterJson, beforeJson, null));
            }
        }
        return plan;
    }

    // ------------------------------------------------------------------ 落库

    private long insertBatch(String filename, String sha, int total, int newCount, int updateCount, int skipCount,
            int errorCount, long userId) {
        Long id = jdbc.queryForObject("""
                INSERT INTO public_import_batch (filename, sha256, total_rows, new_count, update_count, skip_count,
                        error_count, status, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'validated', ?, now())
                RETURNING id
                """, Long.class, filename, sha, total, newCount, updateCount, skipCount, errorCount, userId);
        return id == null ? 0L : id;
    }

    private void insertRows(long batchId, List<PlanRow> plan) {
        for (PlanRow row : plan) {
            String action = "conflict".equals(row.action()) ? "error" : row.action();
            jdbc.update("""
                    INSERT INTO public_import_row (batch_id, line_no, action, kp_code, question_id, before_jsonb,
                            after_jsonb, message)
                    VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)
                    """, batchId, row.lineNo(), action, row.kpCode(), row.questionId(), row.beforeJson(),
                    row.afterJson(), row.message());
        }
    }

    private long insertQuestion(String afterJson) {
        if (afterJson == null) {
            throw new IllegalStateException("缺少 after_jsonb，无法插入");
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO public_question (knowledge_point_id, subject, stem_md, solution_md, answer, method_md,
                        pitfalls_md, difficulty, provenance, is_active, created_at, updated_at)
                SELECT (j->>'knowledgePointId')::bigint, j->>'subject', j->>'stemMd', j->>'solutionMd', j->>'answer',
                       nullif(j->>'methodMd', ''), nullif(j->>'pitfallsMd', ''), (j->>'difficulty')::int,
                       (j->>'provenanceRaw')::jsonb, coalesce((j->>'isActive')::boolean, true), now(), now()
                FROM (SELECT ?::jsonb AS j) t
                RETURNING id
                """, Long.class, afterJson);
        return id == null ? 0L : id;
    }

    private void updateQuestion(long questionId, String json) {
        jdbc.update("""
                UPDATE public_question pq SET
                    subject = j->>'subject',
                    solution_md = j->>'solutionMd',
                    answer = j->>'answer',
                    method_md = nullif(j->>'methodMd', ''),
                    pitfalls_md = nullif(j->>'pitfallsMd', ''),
                    difficulty = (j->>'difficulty')::int,
                    provenance = (j->>'provenanceRaw')::jsonb,
                    is_active = coalesce((j->>'isActive')::boolean, true),
                    updated_at = now()
                FROM (SELECT ?::jsonb AS j) t
                WHERE pq.id = ?
                """, json, questionId);
    }

    private boolean referenced(long questionId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM sediment WHERE deleted_at IS NULL AND solution_md LIKE ?",
                Long.class, "%[公共题#" + questionId + "]%");
        return count != null && count > 0;
    }

    private Map<String, Object> findKp(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, code, level, subject FROM knowledge_point WHERE code = ? AND is_active = true", code);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> findQuestionByStem(long kpId, String stem) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, subject, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty,
                       is_active, provenance::text AS provenance, provenance ->> 'verifiedBy' AS verified_by
                FROM public_question
                WHERE knowledge_point_id = ? AND md5(stem_md) = md5(?)
                LIMIT 1
                """, kpId, stem);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean sameQuestion(Map<String, Object> existing, String subject, String stem, String solution,
            String answer, String method, String pitfalls, int difficulty, boolean isActive) {
        return eq((String) existing.get("subject"), subject)
                && eq((String) existing.get("stem_md"), stem)
                && eq((String) existing.get("solution_md"), solution)
                && eq((String) existing.get("answer"), answer)
                && eq((String) existing.get("method_md"), method)
                && eq((String) existing.get("pitfalls_md"), pitfalls)
                && ((Number) existing.get("difficulty")).intValue() == difficulty
                && Boolean.TRUE.equals(existing.get("is_active")) == isActive;
    }

    private Long existingQuestionId(String kpCode, String afterJson) {
        if (kpCode == null || afterJson == null) {
            return null;
        }
        Map<String, Object> kp = findKp(kpCode);
        if (kp == null) {
            return null;
        }
        String stem = jsonString(afterJson, "stemMd");
        Map<String, Object> found = stem == null ? null : findQuestionByStem(((Number) kp.get("id")).longValue(), stem);
        return found == null ? null : ((Number) found.get("id")).longValue();
    }

    private String jsonString(String json, String field) {
        try {
            JsonNode node = objectMapper.readTree(json).get(field);
            return node == null || node.isNull() ? null : node.asString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, Object> loadBatch(long batchId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM public_import_batch WHERE id = ?", batchId);
        if (rows.isEmpty()) {
            throw new GleanException(ErrorCode.NOT_FOUND, Map.of("batchId", batchId));
        }
        return rows.get(0);
    }

    private Map<String, Object> findAppliedBySha(String sha) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, applied_at FROM public_import_batch WHERE sha256 = ? AND status = 'applied' "
                        + "ORDER BY id DESC LIMIT 1",
                sha);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * A117：同一份内容（sha256）反复预检时，旧的 `validated` 批次被本次覆盖——
     * 否则用户在导入页每点一次「预检」就留一条草稿批次，垃圾桶会一直长。
     *
     * <p>`applied`（已生效）与 `rolled_back`（已回滚的历史）一律保留，作为可追溯证据。</p>
     */
    private void supersedeValidated(String sha) {
        List<Map<String, Object>> batches = jdbc.queryForList(
                "SELECT id, status FROM public_import_batch WHERE sha256 = ? ORDER BY id", sha);
        for (Map<String, Object> batch : batches) {
            if (!isSupersedable((String) batch.get("status"))) {
                continue;
            }
            long batchId = ((Number) batch.get("id")).longValue();
            jdbc.update("DELETE FROM public_import_row WHERE batch_id = ?", batchId);
            jdbc.update("DELETE FROM public_import_batch WHERE id = ?", batchId);
        }
    }

    /**
     * A117 的唯一判定点：只有 `validated`（预检草稿）可被同内容的新预检覆盖。
     * `applied`（已生效）与 `rolled_back`（已回滚）是历史证据，`failed` 留作排查依据，一律不删。
     */
    public static boolean isSupersedable(String status) {
        return "validated".equals(status);
    }

    private PublicImportResponse batchView(long batchId, boolean reused) {
        Map<String, Object> batch = loadBatch(batchId);
        List<PublicImportResponse.Row> rows = new ArrayList<>();
        jdbc.query(
                "SELECT line_no, action, kp_code, question_id, message FROM public_import_row WHERE batch_id = ? "
                        + "ORDER BY line_no",
                rs -> {
                    rows.add(new PublicImportResponse.Row(rs.getInt("line_no"), rs.getString("action"),
                            rs.getString("kp_code"), (Long) rs.getObject("question_id"), rs.getString("message")));
                }, batchId);
        return new PublicImportResponse(batchId, (String) batch.get("filename"),
                ((String) batch.get("sha256")).trim(), ((Number) batch.get("total_rows")).intValue(),
                summary(((Number) batch.get("new_count")).intValue(),
                        ((Number) batch.get("update_count")).intValue(),
                        ((Number) batch.get("skip_count")).intValue(), 0,
                        ((Number) batch.get("error_count")).intValue()),
                rows, (String) batch.get("status"), ts(batch.get("applied_at")), reused);
    }

    // ------------------------------------------------------------------ 工具

    private static Map<String, Integer> summary(int insert, int update, int skip, int conflict, int error) {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("new", insert);
        map.put("update", update);
        map.put("unchanged", skip);
        map.put("conflict", conflict);
        map.put("error", error);
        return map;
    }

    private static List<PublicImportResponse.Row> viewRows(List<PlanRow> plan) {
        List<PublicImportResponse.Row> rows = new ArrayList<>();
        for (PlanRow row : plan) {
            rows.add(new PublicImportResponse.Row(row.lineNo(), row.action(), row.kpCode(), row.questionId(),
                    row.message()));
        }
        return rows;
    }

    private String rowJson(long kpId, String subject, String stem, String solution, String answer, String method,
            String pitfalls, int difficulty, String provenanceJson, boolean isActive) {
        try {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("knowledgePointId", kpId);
            node.put("subject", subject);
            node.put("stemMd", stem);
            node.put("solutionMd", solution);
            node.put("answer", answer);
            node.put("methodMd", method);
            node.put("pitfallsMd", pitfalls);
            node.put("difficulty", difficulty);
            node.put("isActive", isActive);
            node.put("provenanceRaw", provenanceJson);
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            throw new IllegalStateException("行快照序列化失败", e);
        }
    }

    private static Set<String> optionLetters(String stem) {
        Set<String> letters = new LinkedHashSet<>();
        Matcher m = OPTION_LETTER.matcher(stem);
        while (m.find()) {
            String letter = m.group(1) != null ? m.group(1) : m.group(2);
            if (letter != null) {
                letters.add(letter);
            }
        }
        return letters;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    /** JdbcTemplate 对 timestamptz 返回 java.sql.Timestamp（不是 OffsetDateTime），统一在这里转换。 */
    private static OffsetDateTime ts(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant().atOffset(java.time.ZoneOffset.ofHours(8));
        }
        if (value instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.atOffset(java.time.ZoneOffset.ofHours(8));
        }
        return null;
    }

    private static GleanException invalid(String field, String message) {
        return new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of(field, message)));
    }

    private static String sha256(byte[] content) {
        return digest("SHA-256", content);
    }

    private static String md5(String text) {
        return digest("MD5", text.getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(String algorithm, byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest(content)) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(algorithm + " 不可用", e);
        }
    }
}
