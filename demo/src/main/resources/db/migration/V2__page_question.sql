-- V2__page_question.sql  —  页面 / 题目 / 会话 / 消息 / 调用日志 / 异步任务

-- -------------------------------------------------------------------- page
CREATE TABLE page (
    id             bigserial PRIMARY KEY,
    user_id        bigint      NOT NULL REFERENCES app_user (id),
    status         varchar(20) NOT NULL DEFAULT 'parsed'
                   CHECK (status IN ('parsed', 'needs_review')),
    source         varchar(20) NOT NULL
                   CHECK (source IN ('PASTE', 'UPLOAD', 'CAPTURE')),
    image_path     varchar(300) NOT NULL,
    image_width    int         NOT NULL,
    image_height   int         NOT NULL,
    image_bytes    int         NOT NULL,
    question_count int         NOT NULL DEFAULT 0,
    ocr_text       text,
    detect_note    varchar(200),
    created_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz
);

CREATE INDEX ix_page_user ON page (user_id, created_at DESC);

-- ---------------------------------------------------------------- question
CREATE TABLE question (
    id            bigserial PRIMARY KEY,
    page_id       bigint      NOT NULL REFERENCES page (id),
    user_id       bigint      NOT NULL REFERENCES app_user (id),
    order_index   int         NOT NULL,
    subject       varchar(10) NOT NULL
                  CHECK (subject IN ('MATH', 'NETWORK')),
    stem_md       text        NOT NULL,
    stem_blocks   jsonb       NOT NULL DEFAULT '[]'::jsonb,
    solve_state   varchar(10) NOT NULL DEFAULT 'pending'
                  CHECK (solve_state IN ('pending', 'running', 'done', 'skipped', 'failed')),
    error_message varchar(200),
    merged_from   jsonb,
    create_source varchar(20) NOT NULL
                  CHECK (create_source IN ('AUTO_SPLIT', 'MANUAL_CROP', 'MANUAL_SPLIT')),
    deleted_at    timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_question_page_order ON question (page_id, order_index) WHERE deleted_at IS NULL;
CREATE INDEX ix_question_user ON question (user_id, created_at DESC);

-- ----------------------------------------------------------------- session
CREATE TABLE session (
    id             bigserial PRIMARY KEY,
    user_id        bigint      NOT NULL REFERENCES app_user (id),
    question_id    bigint REFERENCES question (id),
    mode           varchar(10) NOT NULL CHECK (mode IN ('SOLVE', 'FOLLOWUP', 'CHAT')),
    title          varchar(120),
    last_active_at timestamptz NOT NULL DEFAULT now(),
    archived_at    timestamptz,
    created_at     timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_session_user ON session (user_id, last_active_at DESC);

-- ----------------------------------------------------------------- message
CREATE TABLE message (
    id                bigserial PRIMARY KEY,
    session_id        bigint      NOT NULL REFERENCES session (id),
    parent_message_id bigint REFERENCES message (id),
    role              varchar(12) NOT NULL CHECK (role IN ('USER', 'ASSISTANT', 'SYSTEM')),
    content_md        text        NOT NULL DEFAULT '',
    anchors           jsonb,
    quality           jsonb,
    refs              jsonb,
    tokens_in         int,
    tokens_out        int,
    model             varchar(60),
    status            varchar(16) NOT NULL DEFAULT 'streaming'
                      CHECK (status IN ('streaming', 'done', 'failed', 'clarify')),
    created_at        timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_message_session ON message (session_id, created_at);

-- ------------------------------------------------------------ llm_call_log
CREATE TABLE llm_call_log (
    id         bigserial PRIMARY KEY,
    user_id    bigint REFERENCES app_user (id),
    session_id bigint,
    message_id bigint,
    purpose    varchar(20) NOT NULL
               CHECK (purpose IN ('VISION', 'SPLIT', 'SOLVE', 'FOLLOWUP', 'SEDIMENT', 'SELFCHECK', 'KEYWORD', 'EMBED')),
    provider   varchar(20) NOT NULL CHECK (provider IN ('deepseek', 'bailian')),
    model      varchar(60) NOT NULL,
    tokens_in  int,
    tokens_out int,
    cost_cny   numeric(10, 4),
    latency_ms int,
    ok         boolean     NOT NULL,
    error_code varchar(40),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_llm_log_user_day ON llm_call_log (user_id, created_at DESC);

-- ---------------------------------------------------------------- async_job
CREATE TABLE async_job (
    id            bigserial PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES app_user (id),
    type          varchar(30) NOT NULL CHECK (type IN ('SEDIMENT_EXTRACT', 'EMBED_BACKFILL')),
    status        varchar(10) NOT NULL DEFAULT 'queued'
                  CHECK (status IN ('queued', 'running', 'done', 'failed')),
    payload       jsonb,
    result        jsonb,
    error_message varchar(300),
    attempts      int         NOT NULL DEFAULT 0,
    started_at    timestamptz,
    finished_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_async_job_user ON async_job (user_id, created_at DESC);
CREATE UNIQUE INDEX ux_async_job_active
    ON async_job (user_id, type, (payload ->> 'questionId'))
    WHERE status IN ('queued', 'running');
