-- V12：管理员角色（refactor-consolidated-001 §3 包 B / A106）
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS role varchar(16) NOT NULL DEFAULT 'USER';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'app_user_role_check'
    ) THEN
        ALTER TABLE app_user
            ADD CONSTRAINT app_user_role_check CHECK (role IN ('USER', 'ADMIN'));
    END IF;
END
$$;

COMMENT ON COLUMN app_user.role IS '角色：USER | ADMIN；/api/admin/** 仅 ADMIN 可访问（A106）';