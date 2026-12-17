-- Quórum mínimo de colaboradores ativos por setor e classe hierárquica (cargo) na Escala Rodízio.

CREATE TABLE setor_cargo_quorum (
    id             BIGSERIAL PRIMARY KEY,
    setor_id       BIGINT    NOT NULL REFERENCES setores(id) ON DELETE CASCADE,
    cargo_id       BIGINT    NOT NULL REFERENCES cargos(id) ON DELETE CASCADE,
    quorum_minimo  INTEGER   NOT NULL DEFAULT 0 CHECK (quorum_minimo >= 0 AND quorum_minimo <= 1000),
    criado_em      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_setor_cargo_quorum UNIQUE (setor_id, cargo_id)
);

CREATE INDEX idx_setor_cargo_quorum_setor ON setor_cargo_quorum(setor_id);