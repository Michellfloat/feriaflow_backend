-- ---------------------------------------------------------------------------
-- V2: snapshot do setor na solicitação, dados da decisão e integridade
-- ---------------------------------------------------------------------------

-- 1. Setor da solicitação (snapshot no momento do pedido).
--    A contagem de simultaneidade e a permissão do gestor usam este campo, assim
--    uma troca de setor do colaborador não "move" férias já registradas.
ALTER TABLE solicitacoes_ferias ADD COLUMN setor_id BIGINT;

UPDATE solicitacoes_ferias f
   SET setor_id = u.setor_id
  FROM usuarios u
 WHERE u.id = f.usuario_id;

ALTER TABLE solicitacoes_ferias ALTER COLUMN setor_id SET NOT NULL;
ALTER TABLE solicitacoes_ferias
    ADD CONSTRAINT fk_ferias_setor FOREIGN KEY (setor_id) REFERENCES setores(id);

-- 2. Quem decidiu e quando (base para a futura auditoria completa)
ALTER TABLE solicitacoes_ferias ADD COLUMN decidido_por_id BIGINT;
ALTER TABLE solicitacoes_ferias ADD COLUMN decidido_em TIMESTAMP;
ALTER TABLE solicitacoes_ferias
    ADD CONSTRAINT fk_ferias_decidido_por FOREIGN KEY (decidido_por_id)
    REFERENCES usuarios(id) ON DELETE SET NULL;

-- 3. Nunca apagar o histórico de férias por causa da exclusão de um usuário
--    (usuários são desativados, não removidos).
ALTER TABLE solicitacoes_ferias DROP CONSTRAINT solicitacoes_ferias_usuario_id_fkey;
ALTER TABLE solicitacoes_ferias
    ADD CONSTRAINT fk_ferias_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id);

-- 4. E-mail único sem diferenciar maiúsculas/minúsculas
CREATE UNIQUE INDEX uk_usuarios_email_lower ON usuarios (LOWER(email));

-- 5. Índice orientado às consultas reais (setor + status + sobreposição de datas)
DROP INDEX idx_ferias_periodo_status;
CREATE INDEX idx_ferias_setor_status_periodo
    ON solicitacoes_ferias (setor_id, status, data_inicio, data_fim);
CREATE INDEX idx_setores_gestor ON setores(gestor_id);
