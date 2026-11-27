-- 1. Tabela de Setores
CREATE TABLE setores (
    id BIGSERIAL PRIMARY KEY,
    nome VARCHAR(100) NOT NULL UNIQUE,
    limite_simultaneo INT NOT NULL DEFAULT 1 CHECK (limite_simultaneo >= 1),
    gestor_id BIGINT,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Tabela de Usuários
CREATE TABLE usuarios (
    id BIGSERIAL PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    senha_hash VARCHAR(255) NOT NULL,
    perfil VARCHAR(20) NOT NULL CHECK (perfil IN ('ADMIN', 'GESTOR', 'COLABORADOR')),
    setor_id BIGINT REFERENCES setores(id) ON DELETE SET NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Vínculo circular: Gestor do Setor
ALTER TABLE setores
    ADD CONSTRAINT fk_setores_gestor
    FOREIGN KEY (gestor_id) REFERENCES usuarios(id) ON DELETE SET NULL;

-- 3. Tabela de Solicitações de Férias
CREATE TABLE solicitacoes_ferias (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    data_inicio DATE NOT NULL,
    data_fim DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDENTE'
        CHECK (status IN ('PENDENTE', 'APROVADA', 'REJEITADA', 'CANCELADA')),
    motivo_rejeicao TEXT,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_datas_validas CHECK (data_fim >= data_inicio)
);

-- Índices para acelerar a busca de sobreposição de datas e listagens por setor
CREATE INDEX idx_usuarios_setor ON usuarios(setor_id);
CREATE INDEX idx_ferias_usuario ON solicitacoes_ferias(usuario_id);
CREATE INDEX idx_ferias_periodo_status ON solicitacoes_ferias(data_inicio, data_fim, status);