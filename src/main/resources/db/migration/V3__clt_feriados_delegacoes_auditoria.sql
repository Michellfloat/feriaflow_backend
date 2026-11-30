-- ---------------------------------------------------------------------------
-- V3: CLT (período aquisitivo), feriados, delegação de aprovação, auditoria,
--     foto de perfil.
-- ---------------------------------------------------------------------------

-- 1. Usuário: data de admissão (base do período aquisitivo) e foto opcional
ALTER TABLE usuarios ADD COLUMN data_admissao DATE;
ALTER TABLE usuarios ADD COLUMN foto TEXT;

-- 2. Solicitação: a qual período aquisitivo o pedido foi debitado (data de início do período).
--    NULL em solicitações anteriores à V3 ou quando a validação CLT está desligada.
ALTER TABLE solicitacoes_ferias ADD COLUMN periodo_aquisitivo_inicio DATE;
CREATE INDEX idx_ferias_usuario_periodo
    ON solicitacoes_ferias (usuario_id, periodo_aquisitivo_inicio);

-- 3. Feriados: NACIONAL (cache da BrasilAPI) e LOCAL (municipais/estaduais cadastrados pelo ADMIN)
CREATE TABLE feriados (
    id BIGSERIAL PRIMARY KEY,
    data DATE NOT NULL,
    nome VARCHAR(150) NOT NULL,
    origem VARCHAR(20) NOT NULL CHECK (origem IN ('NACIONAL', 'LOCAL')),
    recorrente BOOLEAN NOT NULL DEFAULT FALSE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_feriados UNIQUE (data, nome, origem)
);
CREATE INDEX idx_feriados_origem_data ON feriados (origem, data);

-- 4. Delegação do poder de aprovação a um substituto, por setor e período
CREATE TABLE delegacoes (
    id BIGSERIAL PRIMARY KEY,
    setor_id BIGINT NOT NULL REFERENCES setores(id),
    gestor_id BIGINT NOT NULL REFERENCES usuarios(id),
    substituto_id BIGINT NOT NULL REFERENCES usuarios(id),
    data_inicio DATE NOT NULL,
    data_fim DATE NOT NULL,
    ativa BOOLEAN NOT NULL DEFAULT TRUE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_delegacao_datas CHECK (data_fim >= data_inicio),
    CONSTRAINT chk_delegacao_pessoas CHECK (gestor_id <> substituto_id)
);
CREATE INDEX idx_delegacoes_substituto ON delegacoes (substituto_id, ativa, data_inicio, data_fim);
CREATE INDEX idx_delegacoes_setor ON delegacoes (setor_id);

-- 5. Auditoria: quem fez o quê e quando (nome do ator denormalizado: sobrevive a renomeações)
CREATE TABLE auditoria (
    id BIGSERIAL PRIMARY KEY,
    ocorrido_em TIMESTAMP NOT NULL,
    ator_id BIGINT REFERENCES usuarios(id) ON DELETE SET NULL,
    ator_nome VARCHAR(150) NOT NULL,
    acao VARCHAR(40) NOT NULL,
    entidade VARCHAR(40) NOT NULL,
    entidade_id BIGINT,
    setor_id BIGINT,
    detalhes TEXT
);
CREATE INDEX idx_auditoria_ocorrido ON auditoria (ocorrido_em DESC);
CREATE INDEX idx_auditoria_acao ON auditoria (acao, ocorrido_em DESC);
CREATE INDEX idx_auditoria_setor ON auditoria (setor_id, ocorrido_em DESC);