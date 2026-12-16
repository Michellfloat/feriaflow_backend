-- ---------------------------------------------------------------------------
-- V6: Primeiro acesso (troca obrigatória de senha), recuperação de senha e
--     enriquecimento da trilha de auditoria (IP de origem e User-Agent).
-- ---------------------------------------------------------------------------

-- 1. Flag de troca obrigatória de senha no primeiro acesso / após reset administrativo
ALTER TABLE usuarios ADD COLUMN deve_trocar_senha BOOLEAN NOT NULL DEFAULT FALSE;

-- 2. Tokens de recuperação de senha (armazena apenas o hash SHA-256, validade curta, uso único)
CREATE TABLE tokens_recuperacao_senha (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expira_em TIMESTAMP NOT NULL,
    usado_em TIMESTAMP,
    ip_solicitacao VARCHAR(64),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_tokens_rec_usuario ON tokens_recuperacao_senha (usuario_id, usado_em);
CREATE INDEX idx_tokens_rec_expira ON tokens_recuperacao_senha (expira_em);

-- 3. Contexto de rede/dispositivo na trilha de auditoria
ALTER TABLE auditoria ADD COLUMN ip_origem VARCHAR(64);
ALTER TABLE auditoria ADD COLUMN user_agent VARCHAR(300);
CREATE INDEX idx_auditoria_ator ON auditoria (ator_id, ocorrido_em DESC);