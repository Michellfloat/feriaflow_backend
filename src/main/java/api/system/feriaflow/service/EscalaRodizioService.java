package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.CancelarSubstituicaoRequestDTO;
import api.system.feriaflow.dto.request.DesignarSubstitutoRequestDTO;
import api.system.feriaflow.dto.response.CargoResponseDTO;
import api.system.feriaflow.dto.response.CicloTitularDTO;
import api.system.feriaflow.dto.response.ElegivelRodizioDTO;
import api.system.feriaflow.dto.response.FeriasRodizioItemDTO;
import api.system.feriaflow.dto.response.PainelRodizioSetorDTO;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.dto.response.SetorResumoDTO;
import api.system.feriaflow.dto.response.SubstituicaoRodizioResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.SubstituicaoRodizioRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

@Service
public class EscalaRodizioService {

    private static final String ENTIDADE = "SubstituicaoRodizio";
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<StatusFerias> FERIAS_ATIVAS = EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);

    private final SubstituicaoRodizioRepository substituicaoRepository;
    private final SolicitacaoFeriasRepository feriasRepository;
    private final UsuarioRepository usuarioRepository;
    private final SetorRepository setorRepository;
    private final CargoRepository cargoRepository;
    private final AutorizacaoService autorizacao;
    private final AuditoriaService auditoria;
    private final EntityManager entityManager;
    private final Clock clock;
    private final QuorumSetorService quorumService;

    @Autowired
    public EscalaRodizioService(SubstituicaoRodizioRepository substituicaoRepository,
            SolicitacaoFeriasRepository feriasRepository, UsuarioRepository usuarioRepository,
            SetorRepository setorRepository, CargoRepository cargoRepository, AutorizacaoService autorizacao,
            AuditoriaService auditoria, EntityManager entityManager, Clock clock,
            QuorumSetorService quorumService) {
        this.substituicaoRepository = substituicaoRepository;
        this.feriasRepository = feriasRepository;
        this.usuarioRepository = usuarioRepository;
        this.setorRepository = setorRepository;
        this.cargoRepository = cargoRepository;
        this.autorizacao = autorizacao;
        this.auditoria = auditoria;
        this.entityManager = entityManager;
        this.clock = clock;
        this.quorumService = quorumService;
    }

    /** Retrocompatibilidade com testes anteriores à V7. */
    public EscalaRodizioService(SubstituicaoRodizioRepository substituicaoRepository,
            SolicitacaoFeriasRepository feriasRepository, UsuarioRepository usuarioRepository,
            SetorRepository setorRepository, CargoRepository cargoRepository, AutorizacaoService autorizacao,
            AuditoriaService auditoria, EntityManager entityManager, Clock clock) {
        this(substituicaoRepository, feriasRepository, usuarioRepository, setorRepository, cargoRepository,
                autorizacao, auditoria, entityManager, clock, null);
    }

    @Transactional(readOnly = true)
    public List<SetorResumoDTO> listarSetoresDisponiveis(UsuarioPrincipal principal) {
        List<Setor> todos = setorRepository.findAllByOrderByNomeAsc();
        if (principal.isAdmin()) {
            return todos.stream()
                    .map(s -> new SetorResumoDTO(s.getId(), s.getNome(), s.getLimiteSimultaneo(), true))
                    .toList();
        }
        Set<Long> geridos = autorizacao.setoresGeridos(principal);
        Long setorProprioId = usuarioRepository.findByIdComSetor(principal.id())
                .map(u -> u.getSetor() != null ? u.getSetor().getId() : null)
                .orElse(null);

        List<SetorResumoDTO> visiveis = new ArrayList<>();
        for (Setor s : todos) {
            boolean podeGerir = geridos.contains(s.getId());
            boolean ehProprio = s.getId().equals(setorProprioId);
            if (podeGerir || ehProprio) {
                visiveis.add(new SetorResumoDTO(s.getId(), s.getNome(), s.getLimiteSimultaneo(), podeGerir));
            }
        }
        return visiveis;
    }

    @Transactional(readOnly = true)
    public PainelRodizioSetorDTO painelDoSetor(UsuarioPrincipal principal, Long setorId) {
        Setor setor = setorRepository.findById(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));
        exigirVisualizacaoDoSetor(principal, setorId);

        boolean podeGerenciar = autorizacao.podeGerirSetor(principal, setorId);
        LocalDate hoje = LocalDate.now(clock);

        List<CargoResponseDTO> cargos = cargoRepository.findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc().stream()
                .map(CargoResponseDTO::de)
                .toList();

        List<QuorumCargoDTO> quoruns = quorumService != null ? quorumService.listarDoSetor(setorId) : List.of();

        List<Usuario> membros = usuarioRepository.findAtivosPorSetorComCargo(setorId);
        List<Usuario> comCargo = membros.stream()
                .filter(u -> u.getCargo() != null && Boolean.TRUE.equals(u.getCargo().getAtivo()))
                .sorted(Comparator.comparing((Usuario u) -> u.getCargo().getNivelHierarquico())
                        .thenComparing(Usuario::getNome))
                .toList();

        Map<Long, EstadoCiclo> estadoPorTitular = new LinkedHashMap<>();
        List<CicloTitularDTO> ciclosPorTitular = new ArrayList<>();

        for (Usuario titular : comCargo) {
            List<Usuario> subordinados = comCargo.stream()
                    .filter(cand -> !cand.getId().equals(titular.getId()))
                    .filter(cand -> cand.getCargo().getNivelHierarquico() > titular.getCargo().getNivelHierarquico())
                    .toList();
            if (subordinados.isEmpty()) {
                continue;
            }
            EstadoCiclo estado = calcularEstadoCiclo(titular.getId(), subordinados);
            estadoPorTitular.put(titular.getId(), estado);

            List<ElegivelRodizioDTO> elegiveisCiclo = subordinados.stream()
                    .map(sub -> new ElegivelRodizioDTO(
                            sub.getId(),
                            sub.getNome(),
                            sub.getEmail(),
                            sub.getCargo().getNome(),
                            sub.getCargo().getSigla(),
                            sub.getCargo().getNivelHierarquico(),
                            estado.assumiramNoCiclo().contains(sub.getId()),
                            true,
                            null))
                    .toList();

            ciclosPorTitular.add(new CicloTitularDTO(
                    titular.getId(),
                    titular.getNome(),
                    titular.getCargo().getNome(),
                    titular.getCargo().getSigla(),
                    titular.getCargo().getNivelHierarquico(),
                    estado.cicloEfetivo(),
                    subordinados.size(),
                    estado.assumiramNoCiclo().size(),
                    elegiveisCiclo));
        }

        List<SubstituicaoRodizio> historicoEntidades = substituicaoRepository.findBySetorIdComDetalhes(setorId);
        Map<Long, SubstituicaoRodizioResponseDTO> ativaPorFerias = new HashMap<>();
        List<SubstituicaoRodizioResponseDTO> historico = new ArrayList<>();
        for (SubstituicaoRodizio s : historicoEntidades) {
            SubstituicaoRodizioResponseDTO dto = SubstituicaoRodizioResponseDTO.de(s);
            historico.add(dto);
            if (s.getStatus() == StatusSubstituicao.ATIVA) {
                ativaPorFerias.put(s.getFerias().getId(), dto);
            }
        }

        List<SolicitacaoFerias> aprovadas = feriasRepository.findAprovadasDoSetorAPartirDe(setorId, hoje);
        List<FeriasRodizioItemDTO> feriasElegiveis = new ArrayList<>();

        for (SolicitacaoFerias f : aprovadas) {
            Usuario titular = f.getUsuario();
            Cargo cargoTitular = titular.getCargo();
            if (cargoTitular == null || !Boolean.TRUE.equals(cargoTitular.getAtivo())) {
                continue;
            }
            EstadoCiclo estado = estadoPorTitular.get(titular.getId());
            if (estado == null) {
                continue;
            }

            List<ElegivelRodizioDTO> candidatos = new ArrayList<>();
            for (Usuario cand : comCargo) {
                if (cand.getId().equals(titular.getId())) {
                    continue;
                }
                if (cand.getCargo().getNivelHierarquico() <= cargoTitular.getNivelHierarquico()) {
                    continue;
                }
                boolean jaAssumiu = estado.assumiramNoCiclo().contains(cand.getId());
                String motivoIndisp = verificarIndisponibilidadeNoPeriodo(cand.getId(), f.getDataInicio(),
                        f.getDataFim());
                boolean disponivel = !jaAssumiu && motivoIndisp == null;
                String motivoFinal = jaAssumiu
                        ? "Já assumiu por " + titular.getNome() + " no ciclo " + estado.cicloEfetivo()
                        : motivoIndisp;

                candidatos.add(new ElegivelRodizioDTO(
                        cand.getId(),
                        cand.getNome(),
                        cand.getEmail(),
                        cand.getCargo().getNome(),
                        cand.getCargo().getSigla(),
                        cand.getCargo().getNivelHierarquico(),
                        jaAssumiu,
                        disponivel,
                        motivoFinal));
            }

            feriasElegiveis.add(new FeriasRodizioItemDTO(
                    f.getId(),
                    titular.getId(),
                    titular.getNome(),
                    cargoTitular.getNome(),
                    cargoTitular.getSigla(),
                    cargoTitular.getNivelHierarquico(),
                    f.getDataInicio(),
                    f.getDataFim(),
                    (int) f.totalDias(),
                    estado.cicloEfetivo(),
                    ativaPorFerias.get(f.getId()),
                    candidatos));
        }

        return new PainelRodizioSetorDTO(
                setor.getId(),
                setor.getNome(),
                podeGerenciar,
                cargos,
                quoruns,
                ciclosPorTitular,
                feriasElegiveis,
                historico);
    }

    @Transactional
    public SubstituicaoRodizioResponseDTO designar(UsuarioPrincipal ator, Long setorId,
            DesignarSubstitutoRequestDTO dto) {
        autorizacao.exigirGestaoDoSetor(ator, setorId);
        Setor setor = travarSetor(setorId);

        SolicitacaoFerias ferias = feriasRepository.findDetalhadaById(dto.feriasId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Solicitação de férias não encontrada com ID: " + dto.feriasId()));

        if (!ferias.getSetor().getId().equals(setorId)) {
            throw BusinessException.conflito("SETORES_DIFERENTES",
                    "As férias informadas não pertencem ao setor selecionado.");
        }
        if (ferias.getStatus() != StatusFerias.APROVADA) {
            throw BusinessException.conflito("FERIAS_NAO_APROVADA",
                    "Apenas períodos de férias APROVADOS podem receber substituto na Escala Rodízio.");
        }
        if (ferias.getDataFim().isBefore(LocalDate.now(clock))) {
            throw BusinessException.conflito("FERIAS_JA_ENCERRADA",
                    "Este período de férias já foi encerrado.");
        }
        if (substituicaoRepository.existsByFeriasIdAndStatus(ferias.getId(), StatusSubstituicao.ATIVA)) {
            throw BusinessException.conflito("FERIAS_JA_POSSUI_SUBSTITUTO",
                    "Já existe um servidor substituto ativo designado para este período de férias.");
        }

        Usuario titular = usuarioRepository.findByIdComSetor(ferias.getUsuario().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Titular não encontrado."));
        Usuario substituto = usuarioRepository.findByIdComSetor(dto.substitutoId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Servidor substituto não encontrado com ID: " + dto.substitutoId()));

        if (titular.getId().equals(substituto.getId())) {
            throw new BusinessException("O servidor titular não pode substituir a si mesmo.");
        }
        if (!Boolean.TRUE.equals(substituto.getAtivo())) {
            throw BusinessException.conflito("SUBSTITUTO_INATIVO", "O servidor substituto está inativo.");
        }
        if (substituto.getSetor() == null || !substituto.getSetor().getId().equals(setorId)) {
            throw BusinessException.conflito("SETORES_DIFERENTES",
                    "O servidor substituto precisa pertencer ao mesmo setor do titular.");
        }

        Cargo cargoTitular = titular.getCargo();
        Cargo cargoSubstituto = substituto.getCargo();
        if (cargoTitular == null || !Boolean.TRUE.equals(cargoTitular.getAtivo())) {
            throw BusinessException.conflito("TITULAR_SEM_CARGO",
                    "O titular não possui cargo hierárquico ativo configurado.");
        }
        if (cargoSubstituto == null || !Boolean.TRUE.equals(cargoSubstituto.getAtivo())) {
            throw BusinessException.conflito("SUBSTITUTO_SEM_CARGO",
                    "O servidor substituto não possui cargo hierárquico ativo configurado.");
        }

        if (cargoSubstituto.getNivelHierarquico() <= cargoTitular.getNivelHierarquico()) {
            throw BusinessException.conflito("HIERARQUIA_INVALIDA", String.format(
                    "Hierarquia inválida: %s (%s) não pode substituir %s (%s). Apenas cargos de classe inferior "
                            + "podem assumir pelo titular.",
                    substituto.getNome(), cargoSubstituto.getNome(), titular.getNome(), cargoTitular.getNome()));
        }

        if (feriasRepository.existeSobreposicaoDoUsuario(substituto.getId(), FERIAS_ATIVAS, ferias.getDataInicio(),
                ferias.getDataFim())) {
            throw BusinessException.conflito("SUBSTITUTO_EM_FERIAS", String.format(
                    "%s possui férias aprovadas ou pendentes entre %s e %s. O servidor deve refazer/cancelar "
                            + "suas férias antes de assumir este cargo.",
                    substituto.getNome(), ferias.getDataInicio().format(DATA_BR),
                    ferias.getDataFim().format(DATA_BR)));
        }

        if (substituicaoRepository.existeSubstituicaoAtivaSobreposta(substituto.getId(), ferias.getDataInicio(),
                ferias.getDataFim())) {
            throw BusinessException.conflito("SUBSTITUTO_INDISPONIVEL_NO_PERIODO",
                    substituto.getNome() + " já está substituindo outro titular neste mesmo período.");
        }

        List<Usuario> subordinadosDoSetor = usuarioRepository.findAtivosPorSetorComCargo(setorId).stream()
                .filter(u -> !u.getId().equals(titular.getId()))
                .filter(u -> u.getCargo() != null && Boolean.TRUE.equals(u.getCargo().getAtivo()))
                .filter(u -> u.getCargo().getNivelHierarquico() > cargoTitular.getNivelHierarquico())
                .toList();

        EstadoCiclo estado = calcularEstadoCiclo(titular.getId(), subordinadosDoSetor);
        if (estado.assumiramNoCiclo().contains(substituto.getId())) {
            throw BusinessException.conflito("SUBSTITUTO_JA_ASSUMIU_NO_CICLO", String.format(
                    "%s já assumiu por %s no ciclo %d. Aguarde todos os demais servidores elegíveis do setor "
                            + "assumirem para reiniciar o rodízio.",
                    substituto.getNome(), titular.getNome(), estado.cicloEfetivo()));
        }

        Usuario designador = usuarioRepository.findById(ator.id()).orElse(null);
        SubstituicaoRodizio salva = substituicaoRepository.save(SubstituicaoRodizio.builder()
                .setor(setor)
                .ferias(ferias)
                .titular(titular)
                .substituto(substituto)
                .cargoTitular(cargoTitular)
                .cargoSubstituto(cargoSubstituto)
                .dataInicio(ferias.getDataInicio())
                .dataFim(ferias.getDataFim())
                .ciclo(estado.cicloEfetivo())
                .status(StatusSubstituicao.ATIVA)
                .observacao(dto.observacao() != null && !dto.observacao().isBlank() ? dto.observacao().trim() : null)
                .designadoPor(designador)
                .build());

        auditoria.registrar(ator, AcaoAuditoria.RODIZIO_DESIGNADO, ENTIDADE, salva.getId(), setorId,
                String.format("%s (%s) assumiu por %s (%s) de %s a %s [ciclo %d]",
                        substituto.getNome(), cargoSubstituto.getSigla(),
                        titular.getNome(), cargoTitular.getSigla(),
                        ferias.getDataInicio().format(DATA_BR), ferias.getDataFim().format(DATA_BR),
                        estado.cicloEfetivo()));

        return SubstituicaoRodizioResponseDTO.de(salva);
    }

    @Transactional
    public SubstituicaoRodizioResponseDTO cancelar(UsuarioPrincipal ator, Long substituicaoId,
            CancelarSubstituicaoRequestDTO dto) {
        SubstituicaoRodizio sub = substituicaoRepository.findByIdComDetalhes(substituicaoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Substituição de rodízio não encontrada com ID: " + substituicaoId));

        Long setorId = sub.getSetor().getId();
        autorizacao.exigirGestaoDoSetor(ator, setorId);
        travarSetor(setorId);

        if (sub.getStatus() != StatusSubstituicao.ATIVA) {
            throw BusinessException.conflito("SUBSTITUICAO_NAO_ATIVA",
                    "Apenas substituições ativas podem ser canceladas (status atual: " + sub.getStatus() + ").");
        }

        Usuario cancelador = usuarioRepository.findById(ator.id()).orElse(null);
        String motivoLimpo = dto.motivo().trim();
        sub.setStatus(StatusSubstituicao.CANCELADA);
        sub.setCanceladoPor(cancelador);
        sub.setCanceladoEm(LocalDateTime.now(clock));
        sub.setMotivoCancelamento(motivoLimpo);

        auditoria.registrar(ator, AcaoAuditoria.RODIZIO_CANCELADO, ENTIDADE, sub.getId(), setorId,
                String.format("Cancelada substituição de %s por %s (%s a %s) | motivo: %s",
                        sub.getTitular().getNome(), sub.getSubstituto().getNome(),
                        sub.getDataInicio().format(DATA_BR), sub.getDataFim().format(DATA_BR), motivoLimpo));

        return SubstituicaoRodizioResponseDTO.de(sub);
    }

    public void exigirVisualizacaoDoSetor(UsuarioPrincipal principal, Long setorId) {
        if (autorizacao.podeGerirSetor(principal, setorId)) {
            return;
        }
        boolean pertenceAoSetor = usuarioRepository.findByIdComSetor(principal.id())
                .map(u -> u.getSetor() != null && u.getSetor().getId().equals(setorId))
                .orElse(false);
        if (!pertenceAoSetor) {
            throw new AccessDeniedException("Usuário não tem acesso à Escala Rodízio do setor " + setorId);
        }
    }

    private record EstadoCiclo(int cicloEfetivo, Set<Long> assumiramNoCiclo) {
    }

    private EstadoCiclo calcularEstadoCiclo(Long titularId, List<Usuario> subordinadosElegiveis) {
        Integer maxCiclo = substituicaoRepository.findCicloAtualPorTitular(titularId);
        int cicloAtual = (maxCiclo != null && maxCiclo >= 1) ? maxCiclo : 1;

        Set<Long> jaAssumiram = new HashSet<>(
                substituicaoRepository.findSubstitutosQueAssumiramNoCiclo(titularId, cicloAtual));

        Set<Long> idsElegiveis = new HashSet<>();
        for (Usuario u : subordinadosElegiveis) {
            idsElegiveis.add(u.getId());
        }

        if (!idsElegiveis.isEmpty() && jaAssumiram.containsAll(idsElegiveis)) {
            return new EstadoCiclo(cicloAtual + 1, Set.of());
        }
        return new EstadoCiclo(cicloAtual, jaAssumiram);
    }

    private String verificarIndisponibilidadeNoPeriodo(Long usuarioId, LocalDate inicio, LocalDate fim) {
        if (feriasRepository.existeSobreposicaoDoUsuario(usuarioId, FERIAS_ATIVAS, inicio, fim)) {
            return "Possui férias aprovadas ou pendentes no período";
        }
        if (substituicaoRepository.existeSubstituicaoAtivaSobreposta(usuarioId, inicio, fim)) {
            return "Já está substituindo outro titular neste período";
        }
        return null;
    }

    private Setor travarSetor(Long setorId) {
        Setor setor = setorRepository.findByIdWithLock(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));
        entityManager.refresh(setor);
        return setor;
    }
}