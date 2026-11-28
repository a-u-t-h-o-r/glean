-- V1__init_account.sql  —  账号 / 令牌 / 幂等
-- 约定：状态与枚举列一律 varchar + CHECK（不用 PG enum）；时间 timestamptz；JSON 用 jsonb

CREATE EXTENSION IF NOT EXISTS vector;

CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ---------------------------------------------------------------- app_user
CREATE TABLE app_user (
    id               bigserial PRIMARY KEY,
    username         varchar(50)  NOT NULL,
    password_hash    varchar(100) NOT NULL,
    display_name     varchar(50),
    profile          jsonb,
    profile_completed boolean     NOT NULL DEFAULT false,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now()
);

-- 大小写不敏感唯一
CREATE UNIQUE INDEX ux_app_user_username ON app_user (lower(username));

CREATE TRIGGER trg_app_user_updated_at
    BEFORE UPDATE ON app_user
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ------------------------------------------------------------ refresh_token
CREATE TABLE refresh_token (
    id           bigserial PRIMARY KEY,
    user_id      bigint       NOT NULL REFERENCES app_user (id),
    token_hash   varchar(64)  NOT NULL,
    expires_at   timestamptz  NOT NULL,
    revoked_at   timestamptz,
    rotated_from bigint REFERENCES refresh_token (id),
    created_at   timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_refresh_hash ON refresh_token (token_hash);
CREATE INDEX ix_refresh_user ON refresh_token (user_id, created_at DESC);

-- ------------------------------------------------------- idempotency_record
CREATE TABLE idempotency_record (
    key           varchar(64) PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES app_user (id),
    endpoint      varchar(80) NOT NULL,
    response_json jsonb,
    status_code   smallint    NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_idem_created ON idempotency_record (created_at);
