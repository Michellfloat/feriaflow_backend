package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.OcupacaoCalculator.Periodo;
import jakarta.persistence.EntityManager;

/**
 * Regras de fÃ©rias.
 *
 * ConcorrÃªncia: toda operaÃ§Ã£o que muda o estado das fÃ©rias de um setor (solicitar, cancelar, aprovar, rejeitar)
 * adquire primeiro o lock pessimista da linha do setor (SELECT ... FOR UPDATE) e sÃ³ entÃ£o lÃª o estado que vai
 * decidir (solicitaÃ§Ã£o, saldo CLT, ocupaÃ§Ã£o). Assim, duas operaÃ§Ãµes simultÃ¢neas no mesmo setor sÃ£o serializadas e
 * a segunda enxerga a primeira jÃ¡ confirmada.
 *
 * Nenhuma chamada de rede acontece com o lock em mÃ£os: os feriados sÃ£o consultados ANTES de travar o setor.
 *
 * Antes do lock, evite carregar o Setor e a solicitaÃ§Ã£o como entidades gerenciadas (use projeÃ§Ãµes de id): o
 * contexto de persistÃªncia devolveria o estado de antes do lock. O refresh em travarSetor() Ã© a rede de seguranÃ§a.
 */
@Service
public class FeriasService {

    private static final Logger log = LoggerFactory.getLogger(FeriasService.class);
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<StatusFerias> ATIVAS = EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);
    private static final Set<StatusFerias> SOMENTE_APROVADAS = EnumSet.of(StatusFerias.APROVADA);
    private static final long MAX_DIAS_CALENDARIO = 366;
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

    public FeriasService(SolicitacaoFeriasRepository feriasRepository, SetorRepository setorRepository,
            UsuarioRepository usuarioRepository, AutorizacaoService autorizacao, AppProperties props, Clock clock,
            EntityManager entityManager, RegrasCltService regrasClt, FeriadoService feriados,
            AuditoriaService auditoria, ApplicationEventPublisher eventos) {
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
    }

    // ------------------------------------------------------------------ colaborador

    @Transactional
    public FeriasResponseDTO solicitar(UsuarioPrincipal principal, SolicitarFeriasRequestDTO dto) {
        Usuario usuario = carregarUsuario(principal.id());
        Long setorId = setorIdDe(usuario);
        validarPeriodo(dto.dataInicio(), dto.dataFim());

        // Rede (BrasilAPI) sÃ³ ANTES do lock.
        Set<LocalDate> feriadosProximos = feriados.datasEntre(dto.dataInicio(), dto.dataInicio().plusDays(2));

        Setor setor = travarSetor(setorId);

        validarSobreposicaoDoUsuario(usuario.getId(), dto.dataInicio(), dto.dataFim());
        LocalDate periodoAquisitivo = regrasClt.validar(usuario, dto.dataInicio(), dto.dataFim(), feriadosProximos);
        validarLimiteDoSetor(setor, dto.dataInicio(), dto.dataFim(), null);

        SolicitacaoFerias salva = feriasRepository.save(SolicitacaoFerias.builder()
                .usuario(usuario)
                .setor(setor)
                .dataInicio(dto.dataInicio())
                .dataFim(dto.dataFim())
                .periodoAquisitivoInicio(periodoAquisitivo)
                .build());

        auditoria.registrar(principal, AcaoAuditoria.FERIAS_SOLICITADA, ENTIDADE, salva.getId(), setorId,
                descrever(salva));
        List<Pessoa> responsaveis = autorizacao.responsaveis(setor).stream()
                .filter(u -> !u.getId().equals(usuario.getId()))
                .map(u -> new Pessoa(u.getNome(), u.getEmail())).toList();
        publicar(Tipo.NOVA_SOLICITACAO, salva, responsaveis, null, null);

        log.info("FÃ©rias {} solicitadas por usuÃ¡rio {} (setor {}): {} a {}", salva.getId(), usuario.getId(), setorId,
                dto.dataInicio(), dto.dataFim());
        return FeriasMapper.toResponse(salva);
    }

    /** PrÃ©-validaÃ§Ã£o sem efeitos colaterais, para o feedback imediato da tela de solicitaÃ§Ã£o. */
    @Transactional(readOnly = true)
    public DisponibilidadeResponseDTO verificarDisponibilidade(UsuarioPrincipal principal, LocalDate inicio,
            LocalDate fim) {
        long dias = (inicio != null && fim != null) ? ChronoUnit.DAYS.between(inicio, fim) + 1 : 0;
        try {
            if (inicio == null || fim == null) {
                throw new BusinessException("Informe a data de inÃ­cio e a data de fim.");
            }
            Usuario usuario = carregarUsuario(principal.id());
            Long setorId = setorIdDe(usuario);
            validarPeriodo(inicio, fim);
            validarSobreposicaoDoUsuario(usuario.getId(), inicio, fim);
            Set<LocalDate> feriadosProximos = feriados.datasEntre(inicio, inicio.plusDays(2));
            regrasClt.validar(usuario, inicio, fim, feriadosProximos);
            Setor setor = setorRepository.findById(setorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado."));
            validarLimiteDoSetor(setor, inicio, fim, null);
            return new DisponibilidadeResponseDTO(inicio, fim, dias, true, null, null);
        } catch (BusinessException e) {
            return new DisponibilidadeResponseDTO(inicio, fim, dias, false, e.getCodigo(), e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public SaldoFeriasResponseDTO saldo(UsuarioPrincipal principal, LocalDate referencia) {
        return saldoDe(principal.id(), referencia);
    }

    /** Saldo de qualquer usuÃ¡rio (a autorizaÃ§Ã£o â€” ADMIN â€” Ã© feita no controller). */
    @Transactional(readOnly = true)
    public SaldoFeriasResponseDTO saldoDe(Long usuarioId, LocalDate referencia) {
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("UsuÃ¡rio nÃ£o encontrado com ID: " + usuarioId));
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
        // VerificaÃ§Ã£o barata antes de travar o setor; 404 (e nÃ£o 403) para nÃ£o revelar a existÃªncia de pedidos alheios.
        if (!feriasRepository.existsByIdAndUsuarioId(id, principal.id())) {
            throw new ResourceNotFoundException("SolicitaÃ§Ã£o nÃ£o encontrada com ID: " + id);
        }
        Long setorId = setorIdDaSolicitacao(id);
        travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        ferias.cancelar();
        auditoria.registrar(principal, AcaoAuditoria.FERIAS_CANCELADA, ENTIDADE, id, setorId, descrever(ferias));
        log.info("FÃ©rias {} canceladas pelo colaborador {}", id, principal.id());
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
        return pendentes.stream().map(FeriasMapper::toResponse).toList();
    }

    @Transactional
    public FeriasResponseDTO aprovar(UsuarioPrincipal principal, Long id) {
        Long setorId = setorIdDaSolicitacao(id);
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        Setor setor = travarSetor(setorId);

        SolicitacaoFerias ferias = carregarSolicitacao(id);
        impedirAutoAprovacao(principal, ferias);
        if (ferias.getStatus() != StatusFerias.PENDENTE) {
            throw BusinessException.conflito("FERIAS_STATUS_INVALIDO",
                    "Apenas solicitaÃ§Ãµes pendentes podem ser alteradas (status atual: " + ferias.getStatus() + ").");
        }
        if (ferias.getDataInicio().isBefore(LocalDate.now(clock))) {
            throw BusinessException.conflito("PERIODO_JA_INICIADO",
                    "O perÃ­odo solicitado jÃ¡ comeÃ§ou e nÃ£o pode mais ser aprovado. Rejeite a solicitaÃ§Ã£o.");
        }
        validarLimiteDoSetor(setor, ferias.getDataInicio(), ferias.getDataFim(), ferias.getId());

        Usuario decisor = carregarUsuario(principal.id());
        ferias.aprovar(decisor, LocalDateTime.now(clock));

        auditoria.registrar(principal, AcaoAuditoria.FERIAS_APROVADA, ENTIDADE, id, setorId, descrever(ferias));
        publicar(Tipo.APROVADA, ferias, List.of(pessoa(ferias.getUsuario())), decisor.getNome(), null);
        log.info("FÃ©rias {} APROVADAS por usuÃ¡rio {}", id, principal.id());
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
        log.info("FÃ©rias {} REJEITADAS por usuÃ¡rio {}", id, principal.id());
        return FeriasMapper.toResponse(ferias);
    }

    @Transactional
    public CalendarioSetorResponseDTO calendarioDoSetor(UsuarioPrincipal principal, Long setorId, LocalDate inicio,
            LocalDate fim) {
        autorizacao.exigirGestaoDoSetor(principal, setorId);
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final nÃ£o pode ser anterior Ã  data inicial.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) + 1 > MAX_DIAS_CALENDARIO) {
            throw new BusinessException("O intervalo do calendÃ¡rio deve ter no mÃ¡ximo " + MAX_DIAS_CALENDARIO
                    + " dias.");
        }
        Setor setor = setorRepository.findById(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + setorId));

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

    private void validarPeriodo(LocalDate inicio, LocalDate fim) {
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final nÃ£o pode ser anterior Ã  data inicial.");
        }
        if (inicio.isBefore(LocalDate.now(clock))) {
            throw new BusinessException("A data de inÃ­cio nÃ£o pode estar no passado.");
        }
        long dias = ChronoUnit.DAYS.between(inicio, fim) + 1;
        int max = props.ferias().maxDiasPorSolicitacao();
        if (dias > max) {
            throw new BusinessException("Cada solicitaÃ§Ã£o pode ter no mÃ¡ximo " + max + " dias (solicitado: " + dias
                    + ").");
        }
    }

    private void validarSobreposicaoDoUsuario(Long usuarioId, LocalDate inicio, LocalDate fim) {
        if (feriasRepository.existeSobreposicaoDoUsuario(usuarioId, ATIVAS, inicio, fim)) {
            throw BusinessException.conflito("PERIODO_SOBREPOSTO",
                    "VocÃª jÃ¡ possui uma solicitaÃ§Ã£o pendente ou aprovada que se sobrepÃµe a este perÃ­odo.");
        }
    }

    /**
     * Garante que o limite simultÃ¢neo do setor nÃ£o Ã© excedido em nenhum dia do perÃ­odo.
     * SÃ³ fÃ©rias APROVADAS ocupam vaga; pendentes disputam a vaga no momento da aprovaÃ§Ã£o.
     * Deve ser chamado com o lock do setor jÃ¡ adquirido.
     */
    private void validarLimiteDoSetor(Setor setor, LocalDate inicio, LocalDate fim, Long ignorarSolicitacaoId) {
        List<Periodo> aprovadas = feriasRepository
                .buscarPorSetorEPeriodo(setor.getId(), SOMENTE_APROVADAS, inicio, fim).stream()
                .filter(f -> !f.getId().equals(ignorarSolicitacaoId))
                .map(f -> new Periodo(f.getDataInicio(), f.getDataFim()))
                .toList();

        OcupacaoCalculator.primeiroDiaSemVaga(inicio, fim, aprovadas, setor.getLimiteSimultaneo())
                .ifPresent(dia -> {
                    throw BusinessException.conflito("LIMITE_SETOR_ATINGIDO", String.format(
                            "O limite de %d pessoa(s) em fÃ©rias simultÃ¢neas do setor %s foi atingido em %s.",
                            setor.getLimiteSimultaneo(), setor.getNome(), dia.format(DATA_BR)));
                });
    }

    private void impedirAutoAprovacao(UsuarioPrincipal principal, SolicitacaoFerias ferias) {
        if (ferias.getUsuario().getId().equals(principal.id())) {
            throw BusinessException.conflito("AUTO_APROVACAO",
                    "VocÃª nÃ£o pode decidir sobre a sua prÃ³pria solicitaÃ§Ã£o. PeÃ§a a outro responsÃ¡vel.");
        }
    }

    private Setor travarSetor(Long setorId) {
        Setor setor = setorRepository.findByIdWithLock(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor nÃ£o encontrado com ID: " + setorId));
        // Com o lock jÃ¡ em mÃ£os, relÃª a linha: se o setor tivesse entrado no contexto de persistÃªncia antes do
        // lock, o limite poderia estar desatualizado. Custa um SELECT por PK e elimina essa classe de bug.
        entityManager.refresh(setor);
        return setor;
    }

    private Long setorIdDe(Usuario usuario) {
        if (usuario.getSetor() == null) {
            throw new BusinessException("VocÃª nÃ£o estÃ¡ vinculado a nenhum setor. Procure o RH.");
        }
        return usuario.getSetor().getId(); // id do proxy lazy: nÃ£o inicializa (nem carrega) o Setor
    }

    private Long setorIdDaSolicitacao(Long id) {
        return feriasRepository.findSetorIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SolicitaÃ§Ã£o nÃ£o encontrada com ID: " + id));
    }

    private SolicitacaoFerias carregarSolicitacao(Long id) {
        return feriasRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SolicitaÃ§Ã£o nÃ£o encontrada com ID: " + id));
    }

    private Usuario carregarUsuario(Long id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("UsuÃ¡rio nÃ£o encontrado com ID: " + id));
        if (!Boolean.TRUE.equals(usuario.getAtivo())) {
            throw new BusinessException("UsuÃ¡rio inativo.");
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