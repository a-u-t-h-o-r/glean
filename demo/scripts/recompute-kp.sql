-- A37 运维脚本（非端点、非迁移）：用 sediment.knowledge_point_names 重算 knowledge_point_ids。
-- 用途：知识点对齐规则变更后（例如又加了别名来源），把「有名字但没挂上」的沉淀批量重算一遍。
-- 用法：
--   docker cp demo/scripts/recompute-kp.sql glean-db:/tmp/recompute-kp.sql
--   docker exec glean-db psql -U glean -d glean -f /tmp/recompute-kp.sql
-- 参数：默认只处理 knowledge_point_names 非空的行；加 `, ALL` 无意义，故提供两段：
--   第 1 段 = 试算（只 SELECT，看清会改成什么）
--   第 2 段 = 落库（UPDATE），默认注释掉，确认后再放开。
--
-- 口径与 Java 实现一致（demo/src/main/java/com/glean/mapper/KnowledgePointMapper.java）：
--   · is_active = true
--   · subject 相同（沉淀 subject 为空则不限）
--   · lower(name) = lower(term) 或 aliases 里有元素 lower(a) = lower(term)（等值，不做包含匹配）
--   · 同名词多层级时取 level 最大（最具体）的一个

-- ── 第 1 段：试算 ────────────────────────────────────────────────
WITH asked AS (
    SELECT s.id AS sediment_id,
           s.subject,
           lower(btrim(t.term)) AS term
    FROM sediment s
    CROSS JOIN LATERAL jsonb_array_elements_text(s.knowledge_point_names) AS t(term)
    WHERE s.knowledge_point_names IS NOT NULL
      AND s.deleted_at IS NULL
      AND btrim(t.term) <> ''
),
matched AS (
    SELECT a.sediment_id,
           a.term,
           (SELECT kp.id
              FROM knowledge_point kp
             WHERE kp.is_active = true
               AND (a.subject IS NULL OR kp.subject = a.subject)
               AND (lower(kp.name) = a.term
                    OR EXISTS (SELECT 1
                                 FROM jsonb_array_elements_text(kp.aliases) AS x(a)
                                WHERE lower(x.a) = a.term))
             ORDER BY kp.level DESC
             LIMIT 1) AS kp_id
      FROM asked a
)
SELECT m.sediment_id,
       jsonb_agg(DISTINCT m.kp_id) FILTER (WHERE m.kp_id IS NOT NULL) AS new_ids,
       count(*) AS asked_terms,
       count(m.kp_id) AS matched_terms,
       (SELECT knowledge_point_ids FROM sediment WHERE id = m.sediment_id) AS old_ids
FROM matched m
GROUP BY m.sediment_id
ORDER BY m.sediment_id;

-- ── 第 2 段：落库（确认试算无误后再放开） ──────────────────────────
-- WITH asked AS (
--     SELECT s.id AS sediment_id, s.subject, lower(btrim(t.term)) AS term
--     FROM sediment s
--     CROSS JOIN LATERAL jsonb_array_elements_text(s.knowledge_point_names) AS t(term)
--     WHERE s.knowledge_point_names IS NOT NULL AND s.deleted_at IS NULL AND btrim(t.term) <> ''
-- ),
-- matched AS (
--     SELECT a.sediment_id, a.term,
--            (SELECT kp.id FROM knowledge_point kp
--              WHERE kp.is_active = true
--                AND (a.subject IS NULL OR kp.subject = a.subject)
--                AND (lower(kp.name) = a.term
--                     OR EXISTS (SELECT 1 FROM jsonb_array_elements_text(kp.aliases) AS x(a)
--                                 WHERE lower(x.a) = a.term))
--              ORDER BY kp.level DESC LIMIT 1) AS kp_id
--       FROM asked a
-- ),
-- agg AS (
--     SELECT sediment_id, jsonb_agg(DISTINCT kp_id) FILTER (WHERE kp_id IS NOT NULL) AS ids
--       FROM matched GROUP BY sediment_id
-- )
-- UPDATE sediment s
--    SET knowledge_point_ids = COALESCE(a.ids, s.knowledge_point_ids),
--        updated_at = now()
--   FROM agg a
--  WHERE s.id = a.sediment_id
--    AND a.ids IS NOT NULL;
