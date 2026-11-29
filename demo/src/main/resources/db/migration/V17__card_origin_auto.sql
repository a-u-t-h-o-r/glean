-- A104（api-spec v1.33 §3.11 / §4.1 cardOrigin）：新增第四值 AUTO
--   AUTO = 系统每日自动建的卡（CardAutoTask），落库持久，与 SUGGEST（进程内建议采纳指纹）不同义。
ALTER TABLE card DROP CONSTRAINT IF EXISTS card_origin_check;

ALTER TABLE card ADD CONSTRAINT card_origin_check
    CHECK (origin IN ('MANUAL', 'SEDIMENT', 'SUGGEST', 'AUTO'));

COMMENT ON COLUMN card.origin IS
    'MANUAL | SEDIMENT | SUGGEST | AUTO —— 服务端按创建路径写入，前端只读；AUTO 由每日任务建卡（A104）';
