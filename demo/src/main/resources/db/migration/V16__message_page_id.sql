-- A127：消息内题目卡（api-spec v1.33 §5.3）
-- 同一次追问请求的 USER 与 ASSISTANT 两行 page_id 写同值；未挂页的会话保持 NULL。
ALTER TABLE message ADD COLUMN IF NOT EXISTS page_id bigint REFERENCES page (id);

CREATE INDEX IF NOT EXISTS ix_message_page ON message (page_id) WHERE page_id IS NOT NULL;

COMMENT ON COLUMN message.page_id IS
    'A127：该消息关联的题面页（消息内题目卡用）；USER 与 ASSISTANT 两行同值，未挂页为 NULL';
