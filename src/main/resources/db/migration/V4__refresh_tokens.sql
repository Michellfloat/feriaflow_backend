-- ---------------------------------------------------------------------------
-- V4: refresh tokens (sessÃ£o renovÃ¡vel em cookie HttpOnly)
--   * guarda apenas o HASH (SHA-256) do token: um vazamento do banco nÃ£o entrega sessÃµes vÃ¡lidas
--   * "familia_id" liga todos os tokens emitidos por rotaÃ§Ã£o a partir de um mesmo login;
--     se um token jÃ¡ usado reaparece (possÃ­vel roubo), a famÃ­lia inteira Ã© revogada
-- ---------------------------------------------------------------------------
CREATE TABLE refresh_tokens (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL,
    familia_id VARCHAR(36) NOT NULL,
    persistente BOOLEAN NOT NULL DEFAULT FALSE,
    expira_em TIMESTAMP NOT NULL,
    usado_em TIMESTAMP,
    revogado_em TIMESTAMP,
    user_agent VARCHAR(200),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_refresh_token_hash UNIQUE (token_hash)
);
CREATE INDEX idx_refresh_usuario ON refresh_tokens (usuario_id);
CREATE INDEX idx_refresh_familia ON refresh_tokens (familia_id);
CREATE INDEX idx_refresh_expira ON refresh_tokens (expira_em);