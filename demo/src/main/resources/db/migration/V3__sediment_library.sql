-- V3：沉淀与公共库（backend-guide §6.4 + §6.5 的 sediment 向量索引）
-- 说明：本迁移按 docs/m2-real-upstream-backend.md §5 第 1 步，把 sediment 的 HNSW 索引与
--       pgvector 扩展一并放进 V3（guide 原先把 HNSW 放在 V4）；public_question 的 HNSW 仍留 V4。
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE sediment (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  question_id bigint REFERENCES question(id), session_id bigint REFERENCES session(id),
  message_id bigint REFERENCES message(id), subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  stem_md text NOT NULL, solution_md text NOT NULL, final_answer text,
  method_md text, pitfalls_md text, error_cause_md text,
  error_cause_source varchar(20) NOT NULL DEFAULT 'SYSTEM_GUESS'
    CHECK (error_cause_source IN ('SYSTEM_GUESS','USER_EDIT')),
  knowledge_point_ids jsonb, gate_report jsonb,
  status varchar(16) NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','pending','confirmed')),
  confidence numeric(3,2) CHECK (confidence BETWEEN 0 AND 1), embedding vector(1024),
  version int NOT NULL DEFAULT 0, deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_sediment_user_question ON sediment (user_id, question_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_sediment_user_status ON sediment (user_id, status, created_at DESC);
CREATE INDEX ix_sediment_kp ON sediment USING gin (knowledge_point_ids jsonb_path_ops);
CREATE INDEX ix_sediment_embedding ON sediment USING hnsw (embedding vector_cosine_ops)
  WITH (m = 16, ef_construction = 64) WHERE embedding IS NOT NULL;

CREATE TABLE knowledge_point (id bigserial PRIMARY KEY, code varchar(60) NOT NULL UNIQUE,
  name varchar(120) NOT NULL, subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  parent_id bigint REFERENCES knowledge_point(id), level smallint NOT NULL CHECK (level BETWEEN 1 AND 3),
  description_md text, aliases jsonb, is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());

CREATE TABLE knowledge_point_edge (
  from_id bigint NOT NULL REFERENCES knowledge_point(id), to_id bigint NOT NULL REFERENCES knowledge_point(id),
  relation varchar(16) NOT NULL CHECK (relation IN ('PREREQ','RELATED')),
  weight numeric(3,2) DEFAULT 1.00 CHECK (weight BETWEEN 0 AND 1), PRIMARY KEY (from_id, to_id, relation));

CREATE TABLE public_question (id bigserial PRIMARY KEY,
  knowledge_point_id bigint NOT NULL REFERENCES knowledge_point(id),
  subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  stem_md text NOT NULL, solution_md text NOT NULL, answer text, method_md text, pitfalls_md text,
  difficulty smallint CHECK (difficulty BETWEEN 1 AND 5), provenance jsonb NOT NULL,
  embedding vector(1024), is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_pubq_kp ON public_question (knowledge_point_id) WHERE is_active;

CREATE TABLE card (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  title varchar(120) NOT NULL, knowledge_point_id bigint REFERENCES knowledge_point(id),
  summary_md text, sediment_count int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_card_user_title ON card (user_id, title);

CREATE TABLE card_sediment (card_id bigint NOT NULL REFERENCES card(id),
  sediment_id bigint NOT NULL REFERENCES sediment(id),
  role varchar(16) NOT NULL CHECK (role IN ('TYPICAL','DETAIL')), order_index int NOT NULL DEFAULT 0,
  PRIMARY KEY (card_id, sediment_id));
CREATE INDEX ix_card_sediment_sed ON card_sediment (sediment_id);

-- updated_at 触发器：绑定到 V3 新建的 4 张带 updated_at 的表
-- （V1 已给 app_user 建过 trg_app_user_updated_at，V4 的表留 V4；函数名沿用 V1 的 set_updated_at()）
CREATE TRIGGER trg_sediment_updated_at BEFORE UPDATE ON sediment FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_knowledge_point_updated_at BEFORE UPDATE ON knowledge_point FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_public_question_updated_at BEFORE UPDATE ON public_question FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_card_updated_at BEFORE UPDATE ON card FOR EACH ROW EXECUTE FUNCTION set_updated_at();