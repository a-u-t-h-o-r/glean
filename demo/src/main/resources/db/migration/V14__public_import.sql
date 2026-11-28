-- V14：公共库导入审计（refactor-consolidated-001 包 B / A110–A112）
CREATE TABLE IF NOT EXISTS public_import_batch (
    id            bigserial PRIMARY KEY,
    filename      varchar(200) NOT NULL,
    sha256        char(64)     NOT NULL,
    total_rows    int          NOT NULL,
    new_count     int          NOT NULL DEFAULT 0,
    update_count  int          NOT NULL DEFAULT 0,
    skip_count    int          NOT NULL DEFAULT 0,
    error_count   int          NOT NULL DEFAULT 0,
    status        varchar(16)  NOT NULL CHECK (status IN ('validated', 'applied', 'rolled_back', 'failed')),
    created_by    bigint       NOT NULL REFERENCES app_user(id),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    applied_at    timestamptz
);

CREATE TABLE IF NOT EXISTS public_import_row (
    id           bigserial PRIMARY KEY,
    batch_id     bigint NOT NULL REFERENCES public_import_batch(id) ON DELETE CASCADE,
    line_no      int    NOT NULL,
    action       varchar(12) NOT NULL CHECK (action IN ('insert', 'update', 'skip', 'error')),
    kp_code      varchar(64),
    question_id  bigint,
    before_jsonb jsonb,
    after_jsonb  jsonb,
    message      text
);

CREATE INDEX IF NOT EXISTS ix_import_row_batch ON public_import_row(batch_id);
CREATE INDEX IF NOT EXISTS ix_import_batch_sha ON public_import_batch(sha256, status);

COMMENT ON TABLE public_import_batch IS '公共库 CSV 导入批次（谁、何时、文件名 + sha256、结果计数）——口径 97 的批次级审计';
COMMENT ON TABLE public_import_row IS '导入逐行留痕：before/after 整行快照，供回滚与审计';