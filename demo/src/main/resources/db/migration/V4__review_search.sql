-- V4：复习、掌握度、public_question 的 HNSW 与 mastery 触发器（backend-guide §6.5）
-- 说明：V3 已建 sediment 的 HNSW、以及 app_user/sediment/knowledge_point/public_question/card 的 updated_at 触发器，
--       这里只补 public_question 向量索引与 mastery 的 updated_at 维护。
CREATE TABLE review_item (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  sediment_id bigint NOT NULL REFERENCES sediment(id), knowledge_point_id bigint REFERENCES knowledge_point(id),
  due_at timestamptz NOT NULL, interval_days int NOT NULL DEFAULT 1,
  ease numeric(4,2) NOT NULL DEFAULT 2.50, lapses int NOT NULL DEFAULT 0,
  last_reviewed_at timestamptz, created_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_review_item_sediment ON review_item (sediment_id);
CREATE INDEX ix_review_item_due ON review_item (user_id, due_at);

CREATE TABLE review_session (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  item_count int NOT NULL, done_count int NOT NULL DEFAULT 0,
  started_at timestamptz NOT NULL DEFAULT now(), ended_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now());

CREATE TABLE review_record (id bigserial PRIMARY KEY, session_id bigint NOT NULL REFERENCES review_session(id),
  review_item_id bigint NOT NULL REFERENCES review_item(id),
  result varchar(16) NOT NULL CHECK (result IN ('AGAIN','HARD','GOOD','EASY')),
  mastery_before smallint NOT NULL CHECK (mastery_before BETWEEN 0 AND 3),
  mastery_after smallint NOT NULL CHECK (mastery_after BETWEEN 0 AND 3),
  elapsed_ms int, created_at timestamptz NOT NULL DEFAULT now());

CREATE TABLE mastery (user_id bigint NOT NULL REFERENCES app_user(id),
  knowledge_point_id bigint NOT NULL REFERENCES knowledge_point(id),
  mastery smallint NOT NULL DEFAULT 0 CHECK (mastery BETWEEN 0 AND 3),
  sample_count int NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, knowledge_point_id));

CREATE INDEX ix_pubq_embedding ON public_question USING hnsw (embedding vector_cosine_ops)
  WITH (m = 16, ef_construction = 64) WHERE embedding IS NOT NULL;

CREATE TRIGGER trg_mastery_updated_at BEFORE UPDATE ON mastery FOR EACH ROW EXECUTE FUNCTION set_updated_at();