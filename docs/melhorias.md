# Registro de Melhorias — Back-End

## P1 — Integridade, Auditoria e Performance do Quórum/Rodízio (28/12/2026)

- **Auditoria no cancelamento com rodízio ativo (`FeriasService.cancelar`):** preenche `canceladoPor` e registra `AcaoAuditoria.RODIZIO_CANCELADO` em `SubstituicaoRodizio`.
- **Justificativa obrigatória na exceção de quórum (`FeriasService.aprovar` e `FeriasController`):** exige `justificativaQuorum` (10 a 500 caracteres) quando `forcarQuorum=true` com violação ativa (`JUSTIFICATIVA_QUORUM_OBRIGATORIA`) e grava o texto junto de `[EXCEÇÃO DE QUÓRUM]` na auditoria.
- **Fim do N+1 (`QuorumSetorService`):** `listarDoSetor` agora consulta férias aprovadas uma única vez por setor; `avaliarPendentesEmLote` avalia toda a fila pendente agrupada por setor (ignorando setores sem quórum).
- **Testes:** `QuorumSetorServiceTest` ampliado (sem N+1 e lote) e novo `FeriasQuorumAuditoriaTest`.
- **Pendente para servidor:** deploy e execução da migration `V7` no PostgreSQL remoto.

## P2 — Concorrência de Solicitações PENDENTE + Ciclo de Vida Automático CONCLUIDA (29/12/2026)

- **DTOs e mapper (`DisponibilidadeResponseDTO`, `FeriasResponseDTO`, `FeriasMapper`):** adicionado campo opcional `alertaConcorrencia`, mantendo construtores retrocompatíveis.
- **Análise em lote sem N+1 (`QuorumSetorService`):** criado `AnaliseQuorum` e `avaliarPendentesDetalhadoEmLote(...)` consultando `ATIVAS` (`PENDENTE` + `APROVADA`) em uma única query por setor; `analisarDisponibilidade(..., incluirNomes)` expõe nomes apenas para gestão/aprovações e oculta nomes na pré-validação do colaborador.
- **`FeriasService`:** `verificarDisponibilidade` e `listarPendentes` agora retornam `alertaConcorrencia` sem bloquear nem disparar `QUORUM_MINIMO_VIOLADO`.
- **Ciclo de vida automático (`EncerramentoRodizioService`, `EncerramentoRodizioScheduler`, `RodizioSchedulingConfig`):** criado somente se `StatusSubstituicao.CONCLUIDA` estiver disponível, sem `CHECK` bloqueante em migrations e sem filtro exclusivo `ATIVA` nas queries de ciclo (execução diária às 00:15 America/Sao_Paulo, desativável via `app.rodizio.encerramento-automatico.habilitado=false`).
- **Testes:** `QuorumSetorServiceTest` ampliado (concorrência pendente e ocultação de nomes) e `EncerramentoRodizioServiceTest` adicionado quando o ciclo de vida foi criado.

## P3 — Quórum Visível no Calendário do Setor (29/12/2026)

- **`CalendarioQuorumDTO`:** resumo por classe (`diasAbaixoQuorum`, `diasRiscoPendente`) e detalhamento diário com listas de ausentes aprovados e pendentes.
- **`QuorumSetorService.calendarioQuorum`:** calcula o intervalo de até 366 dias em lote (no máximo 4 consultas, sem N+1), validando permissão via `autorizacao.exigirGestaoDoSetor`.
- **`QuorumCalendarioController`:** novo endpoint `GET /api/setores/{setorId}/calendario/quorum?inicio&fim`, mantendo `CalendarioSetorResponseDTO` retrocompatível.
- **Testes:** `QuorumSetorServiceTest` ampliado com cenários de setor sem quórum, dias críticos/risco em lote e intervalo inválido.

## P4 — Painel de Risco de Férias / Período Concessivo (29/12/2026)

- **`RiscoFeriasDTO`:** consolida contadores por severidade (`VENCIDO`, `CRITICO`, `ALERTA`, `ATENCAO`), `totalSemDataAdmissao`, `totalComPendente` e lista de itens com `diasParaVencer` e `coberturaPendente`.
- **`RiscoFeriasService`:** reaproveita `RegrasCltService.saldo(...)` com `LEFT JOIN FETCH u.cargo` (incluindo colaboradores sem cargo), respeita permissões por setor/gestor/admin e ordena por urgência.
- **`RiscoFeriasController`:** novo endpoint `GET /api/ferias/risco-vencimento?setorId&diasLimite=90&referencia`.
- **Testes:** novo `RiscoFeriasServiceTest` cobrindo classificação, ordenação, `dataAdmissao` nula, CLT desabilitada e janela inválida.

## P5 — Sigilo e E-mails no Cancelamento de Férias Aprovadas (30/12/2026)

- **`V8__cancelamento_ferias_aprovadas.sql` e `SolicitacaoFerias`:** novas colunas `cancelado_por_id` (`ON DELETE SET NULL`), `cancelado_em` e `motivo_cancelamento`.
- **`FeriasResponseDTO` e `FeriasMapper`:** exposição dos metadados de cancelamento (com construtores de retrocompatibilidade).
- **`FeriasService`:** removido vazamento do motivo de cancelamento em `SubstituicaoRodizio.motivoCancelamento` e na auditoria `RODIZIO_CANCELADO`; motivo completo permanece restrito a `solicitacoes_ferias`, à auditoria `FERIAS_CANCELADA` e ao e-mail individual do titular.
- **`FeriasNotificacaoEvento` e `NotificacaoService`:** novos eventos `CANCELADA` (titular, com motivo) e `RODIZIO_CANCELADO_FERIAS` (substituto, sem motivo), ambos bloqueados no `WebhookCanal` para manter sigilo fora de e-mail.
- **Testes:** `FeriasCancelamentoGestaoTest` atualizado e novo `NotificacaoCancelamentoSigiloTest`.