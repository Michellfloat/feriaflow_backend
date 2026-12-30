-- ---------------------------------------------------------------------------
-- V8: metadados de cancelamento de férias aprovadas pela gestão (sigilo)
-- ---------------------------------------------------------------------------

ALTER TABLE solicitacoes_ferias ADD COLUMN cancelado_por_id BIGINT;
ALTER TABLE solicitacoes_ferias ADD COLUMN cancelado_em TIMESTAMP;
ALTER TABLE solicitacoes_ferias ADD COLUMN motivo_cancelamento TEXT;

ALTER TABLE solicitacoes_ferias
    ADD CONSTRAINT fk_ferias_cancelado_por FOREIGN KEY (cancelado_por_id)
    REFERENCES usuarios(id) ON DELETE SET NULL;