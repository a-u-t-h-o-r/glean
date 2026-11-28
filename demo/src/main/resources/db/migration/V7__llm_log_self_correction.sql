-- A53：P4 抽取观测字段。self_correction_detected 记录该次抽取的输入正文是否含自我纠错叙述
-- （口径 39：自我纠错属缺陷不是风格）。仅新增可空列，不改既有列与索引。
ALTER TABLE llm_call_log
    ADD COLUMN IF NOT EXISTS self_correction_detected boolean;

COMMENT ON COLUMN llm_call_log.self_correction_detected IS
    'A53：purpose=SEDIMENT 时记录输入正文是否含「等等/更正/此前表述有误」类自我纠错叙述；其他 purpose 为 NULL';
