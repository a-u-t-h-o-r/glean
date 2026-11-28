package com.glean.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.admin.AdminPublicQuestionRow;

/**
 * A109：管理台公共库列表 + 停用/恢复。
 * 口径 96：删除一律实现为停用（is_active=false），本类不做物理删除。
 */
@Service
public class AdminPublicQuestionService {

    private final JdbcTemplate jdbc;

    public AdminPublicQuestionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PagedResult<AdminPublicQuestionRow> list(int page, int size, String subject, Long knowledgePointId,
            String q, Boolean isActive, String verifiedBy) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 1);
        long offset = (long) (safePage - 1) * safeSize;

        List<Object> args = new ArrayList<>();
        String where = buildWhere(subject, knowledgePointId, q, isActive, verifiedBy, args);

        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM public_question pq JOIN knowledge_point k ON k.id = pq.knowledge_point_id" + where,
                Long.class, args.toArray());
        long totalRows = total == null ? 0L : total;

        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(offset);
        List<AdminPublicQuestionRow> rows = new ArrayList<>();
        jdbc.query("""
                SELECT pq.id, pq.knowledge_point_id, k.code AS kp_code, pq.subject, pq.stem_md, pq.answer,
                       pq.difficulty, pq.is_active, pq.provenance,
                       pq.provenance ->> 'verifiedBy' AS verified_by, pq.updated_at
                FROM public_question pq
                JOIN knowledge_point k ON k.id = pq.knowledge_point_id
                """ + where + " ORDER BY pq.id ASC LIMIT ? OFFSET ?", rs -> {
            long id = rs.getLong("id");
            rows.add(new AdminPublicQuestionRow(
                    id,
                    rs.getLong("knowledge_point_id"),
                    rs.getString("kp_code"),
                    rs.getString("subject"),
                    rs.getString("stem_md"),
                    rs.getString("answer"),
                    (Integer) (int) rs.getShort("difficulty"),
                    rs.getBoolean("is_active"),
                    rs.getString("verified_by"),
                    rs.getString("provenance"),
                    sedimentRefCount(id),
                    rs.getObject("updated_at", java.time.OffsetDateTime.class)));
        }, pageArgs.toArray());

        return PagedResult.of(rows, safePage, safeSize, totalRows);
    }

    /** 停用/恢复：同值重复调用幂等返回 200 与原值。 */
    public AdminPublicQuestionRow patch(long publicQuestionId, Boolean isActive) {
        AdminPublicQuestionRow current = get(publicQuestionId);
        if (isActive == null) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED,
                    Map.of("fields", Map.of("isActive", "布尔值必填")));
        }
        if (current.isActive() != isActive) {
            jdbc.update("UPDATE public_question SET is_active = ?, updated_at = now() WHERE id = ?",
                    isActive, publicQuestionId);
        }
        return get(publicQuestionId);
    }

    public AdminPublicQuestionRow get(long publicQuestionId) {
        List<AdminPublicQuestionRow> rows = new ArrayList<>();
        jdbc.query("""
                SELECT pq.id, pq.knowledge_point_id, k.code AS kp_code, pq.subject, pq.stem_md, pq.answer,
                       pq.difficulty, pq.is_active, pq.provenance,
                       pq.provenance ->> 'verifiedBy' AS verified_by, pq.updated_at
                FROM public_question pq
                JOIN knowledge_point k ON k.id = pq.knowledge_point_id
                WHERE pq.id = ?
                """, rs -> {
            long id = rs.getLong("id");
            rows.add(new AdminPublicQuestionRow(
                    id,
                    rs.getLong("knowledge_point_id"),
                    rs.getString("kp_code"),
                    rs.getString("subject"),
                    rs.getString("stem_md"),
                    rs.getString("answer"),
                    (Integer) (int) rs.getShort("difficulty"),
                    rs.getBoolean("is_active"),
                    rs.getString("verified_by"),
                    rs.getString("provenance"),
                    sedimentRefCount(id),
                    rs.getObject("updated_at", java.time.OffsetDateTime.class)));
        }, publicQuestionId);
        if (rows.isEmpty()) {
            throw new GleanException(ErrorCode.KNOWLEDGE_POINT_NOT_FOUND,
                    Map.of("publicQuestionId", publicQuestionId));
        }
        return rows.get(0);
    }

    /**
     * 引用计数：公共题没有外键指向 sediment，靠「沉淀正文里的引用标记 [公共题#id]」统计（与 §6.7 规则 6 同一口径）。
     */
    private long sedimentRefCount(long publicQuestionId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM sediment WHERE deleted_at IS NULL AND solution_md LIKE ?",
                Long.class, "%[公共题#" + publicQuestionId + "]%");
        return count == null ? 0L : count;
    }

    private String buildWhere(String subject, Long knowledgePointId, String q, Boolean isActive, String verifiedBy,
            List<Object> args) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (subject != null && !subject.isBlank()) {
            where.append(" AND pq.subject = ?");
            args.add(subject.trim().toUpperCase());
        }
        if (knowledgePointId != null) {
            where.append(" AND pq.knowledge_point_id = ?");
            args.add(knowledgePointId);
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND pq.stem_md ILIKE ?");
            args.add("%" + q.trim() + "%");
        }
        if (isActive != null) {
            where.append(" AND pq.is_active = ?");
            args.add(isActive);
        }
        if (verifiedBy != null && !verifiedBy.isBlank()) {
            where.append(" AND pq.provenance ->> 'verifiedBy' = ?");
            args.add(verifiedBy.trim());
        }
        return where.toString();
    }
}