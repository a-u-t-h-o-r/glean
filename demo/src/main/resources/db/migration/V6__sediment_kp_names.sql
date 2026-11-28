-- A37：保存 P4 返回的原始知识点名，让以后规则变更时可以重算 knowledge_point_ids。
-- 背景：A34 修好「name 或 aliases」匹配后，历史沉淀仍挂不上——因为当时问的是哪些词没有被任何列记住。
-- 取舍：历史行该列为 NULL（无法反推），只有新抽取会写；这是有意取舍，不是缺陷。
ALTER TABLE sediment ADD COLUMN IF NOT EXISTS knowledge_point_names jsonb;

COMMENT ON COLUMN sediment.knowledge_point_names IS 'P4 原始知识点名数组（未归一去重前的原样），用于规则变更后重算 knowledge_point_ids';

-- 便于运维找出「有名字但没挂上」的行
CREATE INDEX IF NOT EXISTS ix_sediment_unmatched_kp
    ON sediment ((knowledge_point_names IS NOT NULL AND knowledge_point_ids IS NULL))
    WHERE deleted_at IS NULL;
