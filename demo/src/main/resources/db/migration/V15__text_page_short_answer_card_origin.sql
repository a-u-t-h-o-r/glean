-- V15__text_page_short_answer_card_origin.sql
-- v1.29 三件事（docs/agent-todos-026.md §0，一个迁移装齐）：
--   1) page.image_path / image_width / image_height / image_bytes 放宽为可空 —— 纯文本建页（source=PASTE，无配图）
--   2) question.short_answer —— 短答，供卡片/复习正面展示（§3.4）
--   3) card.origin —— 卡片来源，服务端写、前端只读（§3.11 / cardOrigin 枚举）
-- 幂等：全部用 IF NOT EXISTS / IF EXISTS 包裹，可重复执行。

-- ---------------------------------------------------------------- 1) page
ALTER TABLE page ALTER COLUMN image_path DROP NOT NULL;
ALTER TABLE page ALTER COLUMN image_width DROP NOT NULL;
ALTER TABLE page ALTER COLUMN image_height DROP NOT NULL;
ALTER TABLE page ALTER COLUMN image_bytes DROP NOT NULL;

COMMENT ON COLUMN page.image_path IS
    '落盘相对路径，不下发给前端；文本建页（source=PASTE 且无图）时为 NULL（v1.29）';

-- ------------------------------------------------------------ 2) question
ALTER TABLE question ADD COLUMN IF NOT EXISTS short_answer varchar(200);

COMMENT ON COLUMN question.short_answer IS
    'v1.29：短答，供卡片/复习正面展示；solveState=done 时由服务端从 final_answer 抽取首句，抽不出即 NULL（不猜、不再调模型）';

-- ---------------------------------------------------------------- 3) card
ALTER TABLE card ADD COLUMN IF NOT EXISTS origin varchar(16) NOT NULL DEFAULT 'MANUAL';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'card_origin_check'
    ) THEN
        ALTER TABLE card
            ADD CONSTRAINT card_origin_check CHECK (origin IN ('MANUAL', 'SEDIMENT', 'SUGGEST'));
    END IF;
END
$$;

COMMENT ON COLUMN card.origin IS
    'v1.29：卡片来源 MANUAL/SEDIMENT/SUGGEST，由服务端按创建路径写入，缺省 MANUAL；前端只读';
