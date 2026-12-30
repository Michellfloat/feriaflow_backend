package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.request.SolicitarFeriasRequestDTO;
import api.system.feriaflow.dto.response.CalendarioSetorResponseDTO;
import api.system.feriaflow.dto.response.CalendarioSetorResponseDTO.OcupacaoDia;
import api.system.feriaflow.dto.response.DisponibilidadeResponseDTO;
import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.mapper.FeriasMapper;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.SubstituicaoRodizioRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.OcupacaoCalculator.Periodo;
import api.system.feriaflow.service.QuorumSetorService.AnaliseQuorum;
import jakarta.persistence.EntityManager;

@Service
public class FeriasService {

    private static final Logger log = LoggerFactory.getLogger(FeriasService.class);
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<StatusFerias> ATIVAS = EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);
    private static final Set<StatusFerias> SOMENTE_APROVADAS = EnumSet.of(StatusFerias.APROVADA);
    private static final long MAX_DIAS_CALENDARIO = 366;
    private static final int MIN_JUSTIFICATIVA_QUORUM = 10;
    private static final int MAX_JUSTIFICATIVA_QUORUM = 500;
    private static final int MIN_MOTIVO_CANCELAMENTO = 10;
    private static final int MAX_MOTIVO_CANCELAMENTO = 500;
    private static final String MOTIVO_RODIZIO_FERIAS_CANCELADAS = "Férias do titular canceladas pela gestão.";
    private static final String ENTIDADE = "SolicitacaoFerias";

    private final SolicitacaoFeriasRepository feriasRepository;
    private final SetorRepository setorRepository;
    private final UsuarioRepository usuarioRepository;
    private final AutorizacaoService autorizacao;
    private final AppProperties props;
    private final Clock clock;
    private final EntityManager entityManager;
    private final RegrasCltService regrasClt;
    private final FeriadoService feriados;
    private final AuditoriaService auditoria;
    private final ApplicationEventPublisher eventos;
    private final SubstituicaoRodizioRepository substituicaoRepository;
    private final QuorumSetorService quorumService;

    @Autowired
    public FeriasService(SolicitacaoFeriasRepository feriasRepository, SetorRepository setorRepository,
            UsuarioRepository usuarioRepository, AutorizacaoService autorizacao, AppProperties props, Clock clock,
            EntityManager entityManager, RegrasCltService regrasClt, FeriadoService feriados,
            AuditoriaService auditoria, ApplicationEventPublisher eventos,
            SubstituicaoRodizioRepository substituicaoRepository,
            QuorumSetorService quorumService) {
        this.feriasRepository = feriasRepository;
        this.setorRepository = setorRepository;
        this.usuarioRepository = usuarioRepository;
        this.autorizacao = autorizacao;
        this.props = props;
        this.clock = clock;
        this.entityManager = entityManager;
        this.regrasClt = regrasClt;
        this.feriados = feriados;
        this.auditoria = auditoria;
        this.eventos = eventos;
        this.substituicaoRepository = substituicaoRepository;
        this.quorumService = quorumService;
    }

    /** Retrocompatibilidade com testes unitários anteriores à V7. */
    public FeriasService(SolicitacaoFeriasRepository feriasRepository, SetorRepository setorRepository,
            UsuarioRepository usuarioRepository, AutorizacaoService autorizacao, AppProperties props, Clock clock,
            EntityManager entityManager, RegrasCltService regrasClt, FeriadoService feriados,
            AuditoriaService auditoria, ApplicationEventPublisher eventos,
            SubstituicaoRodizioRepository substituicaoRepository) {
        this(feriasRepository, setorRepository, usuarioRepository, autorizacao, props, clock, entityManager,
                regrasClt, feriados, auditoria, eventos, substituicaoRepository, null);
    }

    /** Retrocompatibilidade com testes unitários anteriores à V5. */
    public FeriasService(SolicitacaoFeriasRepository feriasRepository, SetorRepository setorRepository,
            UsuarioRepository usuarioRepository, AutorizacaoService autorizacao, AppProperties props, Clock clock,
            EntityManager entityManager, RegrasCltService regrasClt, FeriadoService feriados,
            AuditoriaService auditoria, ApplicationEventPublisher eventos) {
        this(feriasRepository, setorRepository, usuarioRepository, autorizacao, props, clock, entityManager,
                regrasClt, feriados, auditoria, eventos, null, null);
    }

    // ------------------------------------------------------------------ colaborador

    @Transactional
    public FeriasResponseDTO solicitar(UsuarioPrincipal principal, SolicitarFeriasRequestDTO dto) {
        Usuario usuario = carregarUsuario(principal.id());
        Long setorId = setorIdDe(usuario);
        validarPeriodo(dto.dataInicio(), dto.dataFim());

        Set<LocalDate> feriadosProximos = feriados.datasEntre(dto.dataInicio(), dto.dataInicio().plusDays(2));

        Setor setor = travarSetor(setorId);

        validarSobreposicaoDoUsuario(usuario.getId(), dto.dataInicio(), dto.dataFim());
        validarConflitoComRodizioAtivo(usuario.getId(), dto.dataInicio(), dto.dataFim());
        LocalDate periodoAquisitivo = regrasClt.validar(usuario, dto.dataInicio(), dto.dataFim(), feriadosProximos);
        validarLimiteDoSetor(setor, dto.dataInicio(), dto.dataFim(), null);

        Optional<String> avisoQuorum = quorumService != null
                ? quorumService.verificarViolacao(setor, usuario, dto.dataInicio(), dto.dataFim(), null)
                : Optional.empty();

        SolicitacaoFerias salva = feriasRepository.save(SolicitacaoFerias.builder()
                .usuario(usuario)
                .setor(setor)
                .dataInicio(dto.dataInicio())
                .dataFim(dto.dataFim())
                .periodoAquisitivoInicio(periodoAquisitivo)
                .build());

        String detalheAuditoria = descrever(salva)
                + avisoQuorum.map(msg -> " | [AVISO DE QUÓRUM: " + msg + "]").orElse("");
        auditoria.registrar(principal, AcaoAuditoria.FERIAS_SOLICITADA, ENTIDADE, salva.getId(), setorId,
                detalheAuditoria);

        List<Pessoa> responsaveis = autorizacao.responsaveis(setor).stream()
                .filter(u -> !u.getId().equals(usuario.getId()))
                .map(u -> new Pessoa(u.getNome(), u.getEmail())).toList();
        publicar(Tipo.NOVA_SOLICITACAO, salva, responsaveis, null, null);

        log.info("Férias {} solicitadas por usuário {} (setor {}): {} a {}", salva.getId(), usuario.getId(), setorId,
                dto.dataInicio(), dto.dataFim());
        return FeriasMapper.toResponse(salva, avisoQuorum.orElse(null));
    }

    public DisponibilidadeResponseDTO verificarDisponibilidade(UsuarioPrincipal principal, LocalDate inicio,
            LocalDate fim) {
        long dias = (inicio != null && fim != null) ? ChronoUnit.DAYS.between(inicio, fim) + 1 : 0;
        try {
            if (inicio == null || fim == null) {
                throw new BusinessException("Informe a data de início e a data de fim.");
            }
            Usuario usuario = carregarUsuario(principal.id());
            Long setorId = setorIdDe(usuario);
            validarPeriodo(inicio, fim);
            validarSobreposicaoDoUsuario(usuario.getId(), inicio, fim);
            validarConflitoComRodizioAtivo(usuario.getId(), inicio, fim);
            Set<LocalDate> feriadosProximos = feriados.datasEntre(inicio, inicio.plusDays(2));
            regrasClt.validar(usuario, inicio, fim, feriadosProximos);
            Setor setor = setorRepository.findById(setorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado."));
            validarLimiteDoSetor(setor, inicio, fim, null);
            AnaliseQuorum analise = quorumService != null
                    ? quorumService.analisarDisponibilidade(setor, usuario, inicio, fim, null, false)
                    : null;
            return new DisponibilidadeResponseDTO(
                    inicio,
                    fim,
                    dias,
                    true,
                    null,
                    null,
                    analise != null ? analise.alertaQuorum() : null,
                    analise != null ? analise.alertaConcorrencia() : null);
        } catch (BusinessException e) {
            return new DisponibilidadeResponseDTO(inicio, fim, dias, false, e.getCodigo(), e.getMessage(), null, null);
        }
    }

    @Transactional(readOnly = true)
    public SaldoFeriasResponseDTO saldo(UsuarioPrincipal principal, LocalDate referencia) {
        return saldoDe(principal.id(), referencia);
    }

    @Transactional(readOnly = true)
    public SaldoFeriasResponseDTO saldoDe(Long usuarioId, LocalDate referencia) {
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com ID: " + usuarioId));
        return regrasClt.saldo(usuario, referencia != null ? referencia : LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public List<FeriasResponseDTO> listarMinhas(UsuarioPrincipal principal, StatusFerias status) {
        List<SolicitacaoFerias> lista = status == null
                ? feriasRepository.findDoUsuario(principal.id())
                : feriasRepository.findDoUsuarioPorStatus(principal.id(), status);
        return lista.stream().map(FeriasMapper::toResponse).toList();
    }

    @Transactional
    public FeriasResponseDTO cancelar(UsuarioPrincipal principal, Long id) {
        if (!feriasRepository.existsByIdAndUsuarioId(id, principal.id())) {
            throw new ResourceNotFoundException("Solicitação não encontrada com ID: " + id);
        }
        Long setorId = setorIdDaSolicitacao(id);
        travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        ferias.cancelar();

        auditoria.registrar(principal, AcaoAuditoria.FERIAS_CANCELADA, ENTIDADE, id, setorId, descrever(ferias));
        log.info("Férias {} canceladas pelo colaborador {}", id, principal.id());
        return FeriasMapper.toResponse(ferias);
    }

    // ------------------------------------------------------------------ gestor / substituto / admin

    @Transactional(readOnly = true)
    public List<FeriasResponseDTO> listarPendentes(UsuarioPrincipal principal, Long setorId) {
        List<SolicitacaoFerias> pendentes;
        if (setorId != null) {
            autorizacao.exigirGestaoDoSetor(principal, setorId);
            pendentes = feriasRepository.findPendentesDosSetores(List.of(setorId));
        } else if (principal.isAdmin()) {
            pendentes = feriasRepository.findTodasPendentes();
        } else {
            Set<Long> setores = autorizacao.setoresGeridos(principal);
            pendentes = setores.isEmpty() ? List.of() : feriasRepository.findPendentesDosSetores(setores);
        }
        Map<Long, AnaliseQuorum> analisesPorId = quorumService != null
                ? quorumService.avaliarPendentesDetalhadoEmLote(pendentes)
                : Map.of();
        return pendentes.stream()
                .map(f -> {
                    AnaliseQuorum analise = analisesPorId.get(f.getId());
                    return FeriasMapper.toResponse(
                            f,
                            analise != null ? analise.alertaQuorum() : null,
                            analise != null ? analise.alertaConcorrencia() : null);
                })
                .toList();
    }

    @Transactional
    public FeriasResponseDTO aprovar(UsuarioPrincipal principal, Long id) {
        return aprovar(principal, id, false, null);
    }

    @Transactional
    public FeriasResponseDTO aprovar(UsuarioPrincipal principal, Long id, boolean forcarQuorum) {
        return aprovar(principal, id, forcarQuorum, null);
    }

    @Transactional
    public FeriasResponseDTO aprovar(UsuarioPrincipal principal, Long id, boolean forcarQuorum,
            String justificativaQuorum) {
        Long setorId = setorIdDaSolicitacao(id);
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        Setor setor = travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        impedirAutoAprovacao(principal, ferias);
        if (ferias.getStatus() != StatusFerias.PENDENTE) {
            throw BusinessException.conflito("FERIAS_STATUS_INVALIDO",
                    "Apenas solicitações pendentes podem ser alteradas (status atual: " + ferias.getStatus() + ").");
        }
        if (ferias.getDataInicio().isBefore(LocalDate.now(clock))) {
            throw BusinessException.conflito("PERIODO_JA_INICIADO",
                    "O período solicitado já começou e não pode mais ser aprovado. Rejeite a solicitação.");
        }
        validarConflitoComRodizioAtivo(ferias.getUsuario().getId(), ferias.getDataInicio(), ferias.getDataFim());
        validarLimiteDoSetor(setor, ferias.getDataInicio(), ferias.getDataFim(), ferias.getId());

        Optional<String> violacaoQuorum = quorumService != null
                ? quorumService.verificarViolacao(setor, ferias.getUsuario(), ferias.getDataInicio(),
                        ferias.getDataFim(), ferias.getId())
                : Optional.empty();

        String justificativaLimpa = null;
        if (violacaoQuorum.isPresent()) {
            if (!forcarQuorum) {
                throw BusinessException.conflito("QUORUM_MINIMO_VIOLADO", violacaoQuorum.get());
            }
            justificativaLimpa = justificativaQuorum != null ? justificativaQuorum.trim() : "";
            if (justificativaLimpa.length() < MIN_JUSTIFICATIVA_QUORUM) {
                throw BusinessException.conflito("JUSTIFICATIVA_QUORUM_OBRIGATORIA",
                        "Informe uma justificativa com pelo menos " + MIN_JUSTIFICATIVA_QUORUM
                                + " caracteres para aprovar com exceção de quórum.");
            }
            if (justificativaLimpa.length() > MAX_JUSTIFICATIVA_QUORUM) {
                throw new BusinessException("A justificativa de exceção de quórum deve ter no máximo "
                        + MAX_JUSTIFICATIVA_QUORUM + " caracteres.");
            }
        }

        Usuario decisor = carregarUsuario(principal.id());
        ferias.aprovar(decisor, LocalDateTime.now(clock));

        final String justFinal = justificativaLimpa;
        String detalheAuditoria = descrever(ferias)
                + violacaoQuorum.map(msg -> " | [EXCEÇÃO DE QUÓRUM: " + msg + " | justificativa: " + justFinal + "]")
                        .orElse("");
        auditoria.registrar(principal, AcaoAuditoria.FERIAS_APROVADA, ENTIDADE, id, setorId, detalheAuditoria);

        publicar(Tipo.APROVADA, ferias, List.of(pessoa(ferias.getUsuario())), decisor.getNome(), null);
        log.info("Férias {} APROVADAS por usuário {} (forcarQuorum={})", id, principal.id(), forcarQuorum);
        return FeriasMapper.toResponse(ferias);
    }

    @Transactional
    public FeriasResponseDTO rejeitar(UsuarioPrincipal principal, Long id, String motivo) {
        Long setorId = setorIdDaSolicitacao(id);
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        impedirAutoAprovacao(principal, ferias);
        Usuario decisor = carregarUsuario(principal.id());
        String motivoLimpo = motivo.trim();
        ferias.rejeitar(decisor, motivoLimpo, LocalDateTime.now(clock));

        auditoria.registrar(principal, AcaoAuditoria.FERIAS_REJEITADA, ENTIDADE, id, setorId,
                descrever(ferias) + " | motivo: " + motivoLimpo);
        publicar(Tipo.REJEITADA, ferias, List.of(pessoa(ferias.getUsuario())), decisor.getNome(), motivoLimpo);
        log.info("Férias {} REJEITADAS por usuário {}", id, principal.id());
        return FeriasMapper.toResponse(ferias);
    }

    /**
     * Cancela férias já aprovadas que ainda não começaram (exclusivo para gestor do setor ou admin).
     * Modelo de sigilo: o motivo completo é persistido apenas na solicitação, na auditoria FERIAS_CANCELADA
     * e no e-mail individual enviado ao titular. Substituição ativa é cancelada automaticamente sem expor o motivo.
     */
    @Transactional
    public FeriasResponseDTO cancelarAprovada(UsuarioPrincipal principal, Long id, String motivo) {
        Long setorId = setorIdDaSolicitacao(id);
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        impedirAutoCancelamento(principal, ferias);

        String motivoLimpo = motivo != null ? motivo.trim() : "";
        if (motivoLimpo.length() < MIN_MOTIVO_CANCELAMENTO) {
            throw BusinessException.conflito("MOTIVO_CANCELAMENTO_OBRIGATORIO",
                    "Informe um motivo com pelo menos " + MIN_MOTIVO_CANCELAMENTO
                            + " caracteres para cancelar férias aprovadas.");
        }
        if (motivoLimpo.length() > MAX_MOTIVO_CANCELAMENTO) {
            throw new BusinessException("O motivo do cancelamento deve ter no máximo "
                    + MAX_MOTIVO_CANCELAMENTO + " caracteres.");
        }

        Usuario cancelador = carregarUsuario(principal.id());
        LocalDateTime agora = LocalDateTime.now(clock);
        ferias.cancelarAprovada(cancelador, motivoLimpo, agora, LocalDate.now(clock));

        Optional<AvisoRodizioCancelado> avisoRodizio = cancelarRodizioAtivoSeExistir(
                principal, cancelador, ferias, setorId, agora);

        auditoria.registrar(principal, AcaoAuditoria.FERIAS_CANCELADA, ENTIDADE, id, setorId,
                descrever(ferias) + " | cancelada pela gestão | motivo: " + motivoLimpo);

        // E-mail sigiloso somente ao titular (com motivo completo)
        publicar(Tipo.CANCELADA, ferias, List.of(pessoa(ferias.getUsuario())), cancelador.getNome(), motivoLimpo);

        // E-mail sigiloso somente ao substituto (sem motivo interno do titular)
        avisoRodizio.ifPresent(aviso -> eventos.publishEvent(new FeriasNotificacaoEvento(
                Tipo.RODIZIO_CANCELADO_FERIAS,
                ferias.getId(),
                ferias.getUsuario().getNome(),
                ferias.getSetor().getNome(),
                aviso.inicio(),
                aviso.fim(),
                aviso.dias(),
                List.of(aviso.substituto()),
                cancelador.getNome(),
                null)));

        log.info("Férias aprovadas {} canceladas pela gestão (usuário {})", id, principal.id());
        return FeriasMapper.toResponse(ferias);
    }

    @Transactional
    public CalendarioSetorResponseDTO calendarioDoSetor(UsuarioPrincipal principal, Long setorId, LocalDate inicio,
            LocalDate fim) {
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final não pode ser anterior à data inicial.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) + 1 > MAX_DIAS_CALENDARIO) {
            throw new BusinessException("O intervalo do calendário deve ter no máximo " + MAX_DIAS_CALENDARIO
                    + " dias.");
        }
        Setor setor = setorRepository.findById(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));

        List<SolicitacaoFerias> ferias = feriasRepository.buscarPorSetorEPeriodo(setorId, ATIVAS, inicio, fim);

        List<Periodo> aprovadas = ferias.stream().filter(f -> f.getStatus() == StatusFerias.APROVADA)
                .map(f -> new Periodo(f.getDataInicio(), f.getDataFim())).toList();
        List<Periodo> pendentes = ferias.stream().filter(f -> f.getStatus() == StatusFerias.PENDENTE)
                .map(f -> new Periodo(f.getDataInicio(), f.getDataFim())).toList();
        int[] contAprovadas = OcupacaoCalculator.contagemPorDia(inicio, fim, aprovadas);
        int[] contPendentes = OcupacaoCalculator.contagemPorDia(inicio, fim, pendentes);

        int limite = setor.getLimiteSimultaneo();
        List<OcupacaoDia> ocupacao = new ArrayList<>();
        for (int i = 0; i < contAprovadas.length; i++) {
            if (contAprovadas[i] + contPendentes[i] > 0) {
                ocupacao.add(new OcupacaoDia(inicio.plusDays(i), contAprovadas[i], contPendentes[i],
                        contAprovadas[i] >= limite, contAprovadas[i] + contPendentes[i] > limite));
            }
        }
        return new CalendarioSetorResponseDTO(setorId, setor.getNome(), limite, inicio, fim,
                ferias.stream().map(FeriasMapper::toResponse).toList(), ocupacao, feriados.listarEntre(inicio, fim));
    }

    // ------------------------------------------------------------------ regras internas

    private record AvisoRodizioCancelado(Pessoa substituto, LocalDate inicio, LocalDate fim, long dias) {
    }

    private Optional<AvisoRodizioCancelado> cancelarRodizioAtivoSeExistir(UsuarioPrincipal principal,
            Usuario cancelador, SolicitacaoFerias ferias, Long setorId, LocalDateTime agora) {
        if (substituicaoRepository == null) {
            return Optional.empty();
        }
        return substituicaoRepository.findAtivaPorFeriasId(ferias.getId()).flatMap(sub -> {
            sub.setStatus(StatusSubstituicao.CANCELADA);
            sub.setCanceladoPor(cancelador);
            sub.setCanceladoEm(agora);
            // Sigilo: não copia o motivo interno do cancelamento das férias para a Escala Rodízio
            sub.setMotivoCancelamento(MOTIVO_RODIZIO_FERIAS_CANCELADAS);

            String nomeTitular = sub.getTitular() != null ? sub.getTitular().getNome() : ferias.getUsuario().getNome();
            Usuario substituto = sub.getSubstituto();
            String nomeSubstituto = substituto != null ? substituto.getNome() : "Substituto";
            LocalDate inicioSub = sub.getDataInicio() != null ? sub.getDataInicio() : ferias.getDataInicio();
            LocalDate fimSub = sub.getDataFim() != null ? sub.getDataFim() : ferias.getDataFim();

            auditoria.registrar(principal, AcaoAuditoria.RODIZIO_CANCELADO, "SubstituicaoRodizio", sub.getId(),
                    setorId,
                    String.format(
                            "Cancelamento automático: férias aprovadas do titular canceladas pela gestão (%s por %s, %s a %s)",
                            nomeTitular, nomeSubstituto, inicioSub.format(DATA_BR), fimSub.format(DATA_BR)));

            if (substituto == null || substituto.getEmail() == null || substituto.getEmail().isBlank()
                    || (ferias.getUsuario() != null && substituto.getId() != null
                            && substituto.getId().equals(ferias.getUsuario().getId()))) {
                return Optional.empty();
            }
            long diasSub = ChronoUnit.DAYS.between(inicioSub, fimSub) + 1;
            return Optional.of(new AvisoRodizioCancelado(pessoa(substituto), inicioSub, fimSub, diasSub));
        });
    }

    private void validarPeriodo(LocalDate inicio, LocalDate fim) {
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final não pode ser anterior à data inicial.");
        }
        if (inicio.isBefore(LocalDate.now(clock))) {
            throw new BusinessException("A data de início não pode estar no passado.");
        }
        long dias = ChronoUnit.DAYS.between(inicio, fim) + 1;
        int max = props.ferias().maxDiasPorSolicitacao();
        if (dias > max) {
            throw new BusinessException("Cada solicitação pode ter no máximo " + max + " dias (solicitado: " + dias
                    + ").");
        }
    }

    private void validarSobreposicaoDoUsuario(Long usuarioId, LocalDate inicio, LocalDate fim) {
        if (feriasRepository.existeSobreposicaoDoUsuario(usuarioId, ATIVAS, inicio, fim)) {
            throw BusinessException.conflito("PERIODO_SOBREPOSTO",
                    "Você já possui uma solicitação pendente ou aprovada que se sobrepõe a este período.");
        }
    }

    private void validarConflitoComRodizioAtivo(Long usuarioId, LocalDate inicio, LocalDate fim) {
        if (substituicaoRepository != null
                && substituicaoRepository.existeSubstituicaoAtivaSobreposta(usuarioId, inicio, fim)) {
            throw BusinessException.conflito("CONFLITO_ESCALA_RODIZIO",
                    "Você está designado como substituto na Escala Rodízio neste período. "
                            + "Não é possível usufruir férias e substituir outro cargo simultaneamente.");
        }
    }

    private void validarLimiteDoSetor(Setor setor, LocalDate inicio, LocalDate fim, Long ignorarSolicitacaoId) {
        List<Periodo> aprovadas = feriasRepository
                .buscarPorSetorEPeriodo(setor.getId(), SOMENTE_APROVADAS, inicio, fim).stream()
                .filter(f -> !f.getId().equals(ignorarSolicitacaoId))
                .map(f -> new Periodo(f.getDataInicio(), f.getDataFim()))
                .toList();

        OcupacaoCalculator.primeiroDiaSemVaga(inicio, fim, aprovadas, setor.getLimiteSimultaneo())
                .ifPresent(dia -> {
                    throw BusinessException.conflito("LIMITE_SETOR_ATINGIDO", String.format(
                            "O limite de %d pessoa(s) em férias simultâneas do setor %s foi atingido em %s.",
                            setor.getLimiteSimultaneo(), setor.getNome(), dia.format(DATA_BR)));
                });
    }

    private void impedirAutoAprovacao(UsuarioPrincipal principal, SolicitacaoFerias ferias) {
        if (ferias.getUsuario().getId().equals(principal.id())) {
            throw BusinessException.conflito("AUTO_APROVACAO",
                    "Você não pode decidir sobre a sua própria solicitação. Peça a outro responsável.");
        }
    }

    private void impedirAutoCancelamento(UsuarioPrincipal principal, SolicitacaoFerias ferias) {
        if (ferias.getUsuario().getId().equals(principal.id())) {
            throw BusinessException.conflito("AUTO_CANCELAMENTO",
                    "Você não pode cancelar as suas próprias férias aprovadas. Peça a outro responsável.");
        }
    }

    private Setor travarSetor(Long setorId) {
        Setor setor = setorRepository.findByIdWithLock(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));
        entityManager.refresh(setor);
        return setor;
    }

    private Long setorIdDe(Usuario usuario) {
        if (usuario.getSetor() == null) {
            throw new BusinessException("Você não está vinculado a nenhum setor. Procure o RH.");
        }
        return usuario.getSetor().getId();
    }

    private Long setorIdDaSolicitacao(Long id) {
        return feriasRepository.findSetorIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação não encontrada com ID: " + id));
    }

    private SolicitacaoFerias carregarSolicitacao(Long id) {
        return feriasRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação não encontrada com ID: " + id));
    }

    private Usuario carregarUsuario(Long id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com ID: " + id));
        if (!Boolean.TRUE.equals(usuario.getAtivo())) {
            throw new BusinessException("Usuário inativo.");
        }
        return usuario;
    }

    private String descrever(SolicitacaoFerias f) {
        return f.getUsuario().getNome() + ": " + f.getDataInicio().format(DATA_BR) + " a "
                + f.getDataFim().format(DATA_BR) + " (" + f.totalDias() + " dias)";
    }

    private Pessoa pessoa(Usuario u) {
        return new Pessoa(u.getNome(), u.getEmail());
    }

    private void publicar(Tipo tipo, SolicitacaoFerias f, List<Pessoa> destinatarios, String decididoPor,
            String motivo) {
        eventos.publishEvent(new FeriasNotificacaoEvento(tipo, f.getId(), f.getUsuario().getNome(),
                f.getSetor().getNome(), f.getDataInicio(), f.getDataFim(), f.totalDias(), destinatarios,
                decididoPor, motivo));
    }
}