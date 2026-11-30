CREATE TABLE llm_providers (
  id            UUID PRIMARY KEY,
  name          VARCHAR(80)  NOT NULL UNIQUE,
  kind          VARCHAR(30)  NOT NULL,
  base_url      VARCHAR(300) NOT NULL,
  model         VARCHAR(120) NOT NULL,
  api_key_enc   VARCHAR(1000),
  key_hint      VARCHAR(20),
  enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
  is_default    BOOLEAN      NOT NULL DEFAULT FALSE,
  temperature   DOUBLE PRECISION NOT NULL DEFAULT 0.2,
  max_tokens    INTEGER      NOT NULL DEFAULT 700,
  created_by    VARCHAR(120),
  created_at    TIMESTAMP    NOT NULL,
  updated_at    TIMESTAMP    NOT NULL,
  version       BIGINT       NOT NULL DEFAULT 0
);
CREATE TABLE assistant_audit (
  id           UUID PRIMARY KEY,
  username     VARCHAR(120) NOT NULL,
  provider     VARCHAR(80),
  at           TIMESTAMP    NOT NULL,
  latency_ms   BIGINT,
  status       VARCHAR(20)  NOT NULL,
  question_len INTEGER
);
CREATE INDEX idx_audit_at ON assistant_audit(at);
