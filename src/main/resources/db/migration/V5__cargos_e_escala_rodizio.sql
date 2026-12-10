-- Cargos hierárquicos (Classe I = 1, Classe II = 2, Classe III = 3, ...) e Escala Rodízio por setor.

CREATE TABLE cargos (
    id                 BIGSERIAL PRIMARY KEY,
    nome               VARCHAR(120) NOT NULL,
    sigla              VARCHAR(20)  NOT NULL,
    nivel_hierarquico  INTEGER      NOT NULL CHECK (nivel_hierarquico >= 1),
    descricao          VARCHAR(255),
    ativo              BOOLEAN      NOT NULL DEFAULT TRUE,
    criado_em          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_cargos_nome  UNIQUE (nome),
    CONSTRAINT uk_cargos_sigla UNIQUE (sigla)
);

ALTER TABLE usuarios
    ADD COLUMN IF NOT EXISTS cargo_id BIGINT REFERENCES cargos(id);

CREATE INDEX IF NOT EXISTS idx_usuarios_cargo ON usuarios(cargo_id);

CREATE TABLE substituicoes_rodizio (
    id                   BIGSERIAL PRIMARY KEY,
    setor_id             BIGINT      NOT NULL REFERENCES setores(id),
    ferias_id            BIGINT      NOT NULL REFERENCES solicitacoes_ferias(id),
    titular_id           BIGINT      NOT NULL REFERENCES usuarios(id),
    substituto_id        BIGINT      NOT NULL REFERENCES usuarios(id),
    cargo_titular_id     BIGINT      NOT NULL REFERENCES cargos(id),
    cargo_substituto_id  BIGINT      NOT NULL REFERENCES cargos(id),
    data_inicio          DATE        NOT NULL,
    data_fim             DATE        NOT NULL,
    ciclo                INTEGER     NOT NULL DEFAULT 1 CHECK (ciclo >= 1),
    status               VARCHAR(20) NOT NULL DEFAULT 'ATIVA',
    observacao           VARCHAR(300),
    designado_por_id     BIGINT      REFERENCES usuarios(id),
    cancelado_por_id     BIGINT      REFERENCES usuarios(id),
    cancelado_em         TIMESTAMP,
    motivo_cancelamento  VARCHAR(300),
    criado_em            TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em        TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_rodizio_datas   CHECK (data_fim >= data_inicio),
    CONSTRAINT ck_rodizio_pessoas CHECK (titular_id <> substituto_id),
    CONSTRAINT ck_rodizio_status  CHECK (status IN ('ATIVA', 'CONCLUIDA', 'CANCELADA'))
);

-- Garante no banco que cada período de férias possua no máximo 1 substituto ativo por vez.
CREATE UNIQUE INDEX uk_rodizio_ferias_ativa
    ON substituicoes_rodizio(ferias_id)
    WHERE status = 'ATIVA';

CREATE INDEX idx_rodizio_titular_ciclo
    ON substituicoes_rodizio(titular_id, ciclo, status);

CREATE INDEX idx_rodizio_substituto_datas
    ON substituicoes_rodizio(substituto_id, status, data_inicio, data_fim);

CREATE INDEX idx_rodizio_setor_datas
    ON substituicoes_rodizio(setor_id, data_inicio, data_fim);

-- Classes hierárquicas padrão do sistema (1 = mais alto; apenas níveis maiores podem assumir níveis menores).
INSERT INTO cargos (nome, sigla, nivel_hierarquico, descricao)
VALUES
    ('Classe I - Coordenação', 'CLASSE_I', 1, 'Cargos superiores de coordenação e chefia (topo da escala)'),
    ('Classe II - Supervisão', 'CLASSE_II', 2, 'Cargos intermediários de supervisão (podem assumir Classe I)'),
    ('Classe III - Analista / Técnico', 'CLASSE_III', 3, 'Cargos técnicos e analistas (podem assumir Classes I e II)')
ON CONFLICT DO NOTHING;