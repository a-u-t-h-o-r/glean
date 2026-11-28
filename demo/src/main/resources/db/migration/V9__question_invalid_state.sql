-- A62（api-spec v1.16 §4.3）：question.solve_state 增加 invalid（题面疑似不完整，求解时被复核判定）
-- V2 建表时的 CHECK 只含五值（pending|running|done|skipped|failed），这里换成六值。
-- 幂等：先 DROP IF EXISTS 再 ADD，重复执行安全。

ALTER TABLE question DROP CONSTRAINT IF EXISTS question_solve_state_check;

ALTER TABLE question ADD CONSTRAINT question_solve_state_check
    CHECK (solve_state IN ('pending', 'running', 'done', 'skipped', 'failed', 'invalid'));

COMMENT ON COLUMN question.solve_state IS
    'pending|running|done|skipped|invalid|failed（invalid = 题面疑似不完整，需 crop 换题面后回 pending）';
