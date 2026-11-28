-- V13：学科词表（refactor-consolidated-001 §2 v1.29 / A96）
CREATE TABLE IF NOT EXISTS subject (
    code        varchar(32) PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    label       varchar(64) NOT NULL,
    origin      varchar(8)  NOT NULL CHECK (origin IN ('SEED', 'MODEL', 'ADMIN')),
    status      varchar(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('ACTIVE', 'PENDING', 'DISABLED')),
    sort_order  int         NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now()
);

COMMENT ON TABLE subject IS '学科词表：ACTIVE 进筛选下拉；PENDING 是模型新建待管理员确认；DISABLED 停用但历史数据保留（A96）';
COMMENT ON COLUMN subject.origin IS 'SEED 内置 / MODEL 模型自造 / ADMIN 管理员新建';

-- 现有契约学科作为内置项
INSERT INTO subject (code, label, origin, status, sort_order) VALUES
    ('MATH', '数学', 'SEED', 'ACTIVE', 10),
    ('NETWORK', '计算机网络', 'SEED', 'ACTIVE', 20)
ON CONFLICT (code) DO NOTHING;

-- 四处 subject 列的 CHECK 放宽到词表 code 形态（合并/模型造词需要）
DO $$
DECLARE
    target record;
BEGIN
    FOR target IN
        SELECT conrelid::regclass AS tbl, conname
        FROM pg_constraint
        WHERE contype = 'c' AND pg_get_constraintdef(oid) ILIKE '%subject%'
          AND conname IN ('question_subject_check', 'sediment_subject_check',
                          'knowledge_point_subject_check', 'public_question_subject_check')
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', target.tbl, target.conname);
    END LOOP;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'question_subject_check') THEN
        ALTER TABLE question ADD CONSTRAINT question_subject_check
            CHECK (subject ~ '^[A-Z][A-Z0-9_]{0,31}$');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'sediment_subject_check') THEN
        ALTER TABLE sediment ADD CONSTRAINT sediment_subject_check
            CHECK (subject ~ '^[A-Z][A-Z0-9_]{0,31}$');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'knowledge_point_subject_check') THEN
        ALTER TABLE knowledge_point ADD CONSTRAINT knowledge_point_subject_check
            CHECK (subject ~ '^[A-Z][A-Z0-9_]{0,31}$');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'public_question_subject_check') THEN
        ALTER TABLE public_question ADD CONSTRAINT public_question_subject_check
            CHECK (subject ~ '^[A-Z][A-Z0-9_]{0,31}$');
    END IF;
END
$$;