-- V11: 识图阶段的两个只读信号（api-spec v1.23 §3 question 表）
--   split_confidence：P1 每题自评置信度 0~1 两位小数，null = 模型未提供
--   split_bbox：该题在原图上的相对位置 {x,y,w,h}（0~1 比例，x/y 为左上角），null = 未提供
-- 两个字段都不参与任何自动判定，只供前端提示「识别可能有误」与框选对话框初始区域（A83）。
ALTER TABLE question ADD COLUMN IF NOT EXISTS split_confidence numeric(3, 2);
ALTER TABLE question ADD COLUMN IF NOT EXISTS split_bbox jsonb;

COMMENT ON COLUMN question.split_confidence IS '识图阶段模型自评置信度 0~1（两位小数），null 表示未提供；不参与自动判定';
COMMENT ON COLUMN question.split_bbox IS '该题在原图上的相对位置 {x,y,w,h}，0~1 比例，null 表示未提供；不参与自动判定';
