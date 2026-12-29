package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO;
import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO.ItemQuorumRequestDTO;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO.CargoNoDia;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO.DiaQuorum;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO.ResumoCargoQuorum;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SetorCargoQuorum;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorCargoQuorumRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

@Service
public class QuorumSetorService {

    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<StatusFerias> SOMENTE_APROVADAS = EnumSet.of(StatusFerias.APROVADA);
    private static final Set<StatusFerias> ATIVAS = EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);
    private static final int MAX_NOMES_ALERTA = 3;
    private static final long MAX_DIAS_CALENDARIO = 366;

    public record AnaliseQuorum(String alertaQuorum, String alertaConcorrencia) {
        public static final AnaliseQuorum VAZIA = new AnaliseQuorum(null, null);

        public boolean possuiAlgumAlerta() {
            return alertaQuorum != null || alertaConcorrencia != null;
        }
    }

    private final SetorCargoQuorumRepository quorumRepository;
    private final SetorRepository setorRepository;
    private final CargoRepository cargoRepository;
    private final UsuarioRepository usuarioRepository;
    private final SolicitacaoFeriasRepository feriasRepository;
    private final AutorizacaoService autorizacao;
    private final AuditoriaService auditoria;
    private final EntityManager entityManager;
    private final Clock clock;

    public QuorumSetorService(SetorCargoQuorumRepository quorumRepository, SetorRepository setorRepository,
            CargoRepository cargoRepository, UsuarioRepository usuarioRepository,
            SolicitacaoFeriasRepository feriasRepository, AutorizacaoService autorizacao,
            AuditoriaService auditoria, EntityManager entityManager, Clock clock) {
        this.quorumRepository = quorumRepository;
        this.setorRepository = setorRepository;
        this.cargoRepository = cargoRepository;
        this.usuarioRepository = usuarioRepository;
        this.feriasRepository = feriasRepository;
        this.autorizacao = autorizacao;
        this.auditoria = auditoria;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<QuorumCargoDTO> listarDoSetor(Long setorId) {
        if (!setorRepository.existsById(setorId)) {
            throw new ResourceNotFoundException("Setor não encontrado com ID: " + setorId);
        }

        List<Cargo> cargosAtivos = cargoRepository.findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc();
        Map<Long, Integer> quorumPorCargo = new HashMap<>();
        for (SetorCargoQuorum q : quorumRepository.findBySetorIdComCargo(setorId)) {
            quorumPorCargo.put(q.getCargo().getId(), q.getQuorumMinimo());
        }

        Map<Long, Integer> totalAtivosPorCargo = contarAtivosPorCargo(
                usuarioRepository.findAtivosPorSetorComCargo(setorId));

        LocalDate hoje = LocalDate.now(clock);
        Map<Long, Integer> emFeriasHojePorCargo = new HashMap<>();
        for (SolicitacaoFerias f : feriasRepository.buscarPorSetorEPeriodo(setorId, SOMENTE_APROVADAS, hoje, hoje)) {
            if (f.getUsuario() != null && f.getUsuario().getCargo() != null
                    && Boolean.TRUE.equals(f.getUsuario().getCargo().getAtivo())) {
                emFeriasHojePorCargo.merge(f.getUsuario().getCargo().getId(), 1, Integer::sum);
            }
        }

        List<QuorumCargoDTO> resposta = new ArrayList<>();
        for (Cargo c : cargosAtivos) {
            int quorum = quorumPorCargo.getOrDefault(c.getId(), 0);
            int totalAtivos = totalAtivosPorCargo.getOrDefault(c.getId(), 0);
            int emFeriasHoje = emFeriasHojePorCargo.getOrDefault(c.getId(), 0);
            int ativosHoje = Math.max(0, totalAtivos - emFeriasHoje);
            boolean abaixoHoje = quorum > 0 && ativosHoje < quorum;

            resposta.add(new QuorumCargoDTO(
                    c.getId(),
                    c.getNome(),
                    c.getSigla(),
                    c.getNivelHierarquico(),
                    quorum,
                    totalAtivos,
                    emFeriasHoje,
                    ativosHoje,
                    abaixoHoje));
        }
        return resposta;
    }

    /**
     * Retorna a visão diária de quórum mínimo por classe ativa configurada no setor para o período [inicio, fim].
     * Faz no máximo 4 consultas (setor, quóruns, ativos e férias ativas do intervalo), evitando N+1.
     */
    @Transactional(readOnly = true)
    public CalendarioQuorumDTO calendarioQuorum(UsuarioPrincipal ator, Long setorId, LocalDate inicio, LocalDate fim) {
        autorizacao.exigirGestaoDoSetor(ator, setorId);
        if (inicio == null || fim == null) {
            throw new BusinessException("Informe a data inicial e a data final.");
        }
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final não pode ser anterior à data inicial.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) + 1 > MAX_DIAS_CALENDARIO) {
            throw new BusinessException("O intervalo do calendário deve ter no máximo " + MAX_DIAS_CALENDARIO
                    + " dias.");
        }

        Setor setor = setorRepository.findById(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));

        List<SetorCargoQuorum> configurados = quorumRepository.findBySetorIdComCargo(setorId).stream()
                .filter(q -> q.getCargo() != null
                        && Boolean.TRUE.equals(q.getCargo().getAtivo())
                        && q.getQuorumMinimo() != null
                        && q.getQuorumMinimo() > 0)
                .sorted(Comparator
                        .comparing((SetorCargoQuorum q) -> q.getCargo().getNivelHierarquico(),
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(q -> q.getCargo().getNome(),
                                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        if (configurados.isEmpty()) {
            return new CalendarioQuorumDTO(setorId, setor.getNome(), inicio, fim, List.of(), List.of());
        }

        Map<Long, Integer> totalAtivosPorCargo = contarAtivosPorCargo(
                usuarioRepository.findAtivosPorSetorComCargo(setorId));

        Map<Long, List<SolicitacaoFerias>> aprovadasPorCargo = new HashMap<>();
        Map<Long, List<SolicitacaoFerias>> pendentesPorCargo = new HashMap<>();
        for (SolicitacaoFerias f : feriasRepository.buscarPorSetorEPeriodo(setorId, ATIVAS, inicio, fim)) {
            if (f.getUsuario() == null || f.getUsuario().getCargo() == null
                    || f.getDataInicio() == null || f.getDataFim() == null) {
                continue;
            }
            Long cargoId = f.getUsuario().getCargo().getId();
            if (f.getStatus() == StatusFerias.APROVADA) {
                aprovadasPorCargo.computeIfAbsent(cargoId, ignored -> new ArrayList<>()).add(f);
            } else if (f.getStatus() == StatusFerias.PENDENTE) {
                pendentesPorCargo.computeIfAbsent(cargoId, ignored -> new ArrayList<>()).add(f);
            }
        }

        Map<Long, Integer> diasAbaixoPorCargo = new HashMap<>();
        Map<Long, Integer> diasRiscoPorCargo = new HashMap<>();
        List<DiaQuorum> dias = new ArrayList<>();

        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            final LocalDate dataRef = dia;
            boolean diaComViolacao = false;
            boolean diaComRisco = false;
            boolean diaComMovimento = false;
            List<CargoNoDia> cargosNoDia = new ArrayList<>();

            for (SetorCargoQuorum q : configurados) {
                Cargo cargo = q.getCargo();
                Long cargoId = cargo.getId();
                int quorumMinimo = q.getQuorumMinimo();
                int totalAtivos = totalAtivosPorCargo.getOrDefault(cargoId, 0);

                Map<Long, String> aprovadosNoDia = coletarUsuariosNoDia(
                        aprovadasPorCargo.getOrDefault(cargoId, List.of()), dataRef);
                Map<Long, String> pendentesNoDia = coletarUsuariosNoDia(
                        pendentesPorCargo.getOrDefault(cargoId, List.of()), dataRef);
                pendentesNoDia.keySet().removeAll(aprovadosNoDia.keySet());

                int emFeriasAprovadas = aprovadosNoDia.size();
                int qtdPendentes = pendentesNoDia.size();
                int ativosRestantes = Math.max(0, totalAtivos - emFeriasAprovadas);
                int ativosSeTodasAprovadas = Math.max(0, totalAtivos - emFeriasAprovadas - qtdPendentes);
                boolean abaixoQuorum = ativosRestantes < quorumMinimo;
                boolean riscoPendente = !abaixoQuorum && qtdPendentes > 0 && ativosSeTodasAprovadas < quorumMinimo;

                if (abaixoQuorum) {
                    diasAbaixoPorCargo.merge(cargoId, 1, Integer::sum);
                    diaComViolacao = true;
                } else if (riscoPendente) {
                    diasRiscoPorCargo.merge(cargoId, 1, Integer::sum);
                    diaComRisco = true;
                }

                if (emFeriasAprovadas > 0 || qtdPendentes > 0 || abaixoQuorum || riscoPendente) {
                    diaComMovimento = true;
                }

                cargosNoDia.add(new CargoNoDia(
                        cargoId,
                        cargo.getNome(),
                        cargo.getSigla(),
                        Objects.requireNonNullElse(cargo.getNivelHierarquico(), 0),
                        quorumMinimo,
                        totalAtivos,
                        emFeriasAprovadas,
                        qtdPendentes,
                        ativosRestantes,
                        ativosSeTodasAprovadas,
                        abaixoQuorum,
                        riscoPendente,
                        ordenarNomes(aprovadosNoDia),
                        ordenarNomes(pendentesNoDia)));
            }

            if (diaComMovimento) {
                dias.add(new DiaQuorum(dataRef, diaComViolacao, diaComRisco, cargosNoDia));
            }
        }

        List<ResumoCargoQuorum> resumoCargos = new ArrayList<>();
        for (SetorCargoQuorum q : configurados) {
            Cargo cargo = q.getCargo();
            Long cargoId = cargo.getId();
            resumoCargos.add(new ResumoCargoQuorum(
                    cargoId,
                    cargo.getNome(),
                    cargo.getSigla(),
                    Objects.requireNonNullElse(cargo.getNivelHierarquico(), 0),
                    q.getQuorumMinimo(),
                    totalAtivosPorCargo.getOrDefault(cargoId, 0),
                    diasAbaixoPorCargo.getOrDefault(cargoId, 0),
                    diasRiscoPorCargo.getOrDefault(cargoId, 0)));
        }

        return new CalendarioQuorumDTO(setorId, setor.getNome(), inicio, fim, resumoCargos, dias);
    }

    @Transactional
    public List<QuorumCargoDTO> atualizar(UsuarioPrincipal ator, Long setorId,
            AtualizarQuorumSetorRequestDTO dto) {
        autorizacao.exigirGestorOuAdmin(ator, setorId);
        Setor setor = setorRepository.findByIdWithLock(setorId)
                .orElseThrow(() -> new ResourceNotFoundException("Setor não encontrado com ID: " + setorId));
        entityManager.refresh(setor);

        List<String> alteracoes = new ArrayList<>();
        for (ItemQuorumRequestDTO item : dto.itens()) {
            Cargo cargo = cargoRepository.findById(item.cargoId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cargo não encontrado com ID: " + item.cargoId()));

            SetorCargoQuorum registro = quorumRepository.findBySetorIdAndCargoId(setorId, cargo.getId())
                    .orElseGet(() -> SetorCargoQuorum.builder()
                            .setor(setor)
                            .cargo(cargo)
                            .quorumMinimo(0)
                            .build());

            int anterior = registro.getQuorumMinimo();
            int novo = item.quorumMinimo();
            if (anterior != novo) {
                registro.setQuorumMinimo(novo);
                quorumRepository.save(registro);
                alteracoes.add(cargo.getSigla() + ": " + anterior + " -> " + novo);
            }
        }

        if (!alteracoes.isEmpty()) {
            auditoria.registrar(ator, AcaoAuditoria.LIMITE_ALTERADO, "Setor", setorId, setorId,
                    "Quórum mínimo atualizado em " + setor.getNome() + " (" + String.join(", ", alteracoes) + ")");
        }

        return listarDoSetor(setorId);
    }

    /**
     * Retrocompatível: retorna apenas o alerta rígido de violação contra férias aprovadas.
     */
    @Transactional(readOnly = true)
    public Map<Long, String> avaliarPendentesEmLote(List<SolicitacaoFerias> pendentes) {
        Map<Long, AnaliseQuorum> detalhado = avaliarPendentesDetalhadoEmLote(pendentes);
        Map<Long, String> violacoes = new HashMap<>();
        for (Map.Entry<Long, AnaliseQuorum> entry : detalhado.entrySet()) {
            if (entry.getValue().alertaQuorum() != null) {
                violacoes.put(entry.getKey(), entry.getValue().alertaQuorum());
            }
        }
        return violacoes;
    }

    /**
     * Avalia em lote (1 consulta de solicitações ativas por setor com quórum configurado) tanto
     * violações rígidas contra férias APROVADA quanto concorrência com outras solicitações PENDENTE.
     */
    @Transactional(readOnly = true)
    public Map<Long, AnaliseQuorum> avaliarPendentesDetalhadoEmLote(List<SolicitacaoFerias> pendentes) {
        if (pendentes == null || pendentes.isEmpty()) {
            return Map.of();
        }

        Map<Long, List<SolicitacaoFerias>> porSetor = new LinkedHashMap<>();
        for (SolicitacaoFerias f : pendentes) {
            if (f == null || f.getSetor() == null || f.getSetor().getId() == null
                    || f.getUsuario() == null || f.getUsuario().getCargo() == null
                    || !Boolean.TRUE.equals(f.getUsuario().getCargo().getAtivo())
                    || f.getDataInicio() == null || f.getDataFim() == null) {
                continue;
            }
            porSetor.computeIfAbsent(f.getSetor().getId(), ignored -> new ArrayList<>()).add(f);
        }

        Map<Long, AnaliseQuorum> resultados = new HashMap<>();
        for (Map.Entry<Long, List<SolicitacaoFerias>> entry : porSetor.entrySet()) {
            Long setorId = entry.getKey();
            Map<Long, Integer> quorumPorCargo = new HashMap<>();
            for (SetorCargoQuorum q : quorumRepository.findBySetorIdComCargo(setorId)) {
                if (q.getCargo() != null && q.getQuorumMinimo() != null && q.getQuorumMinimo() > 0) {
                    quorumPorCargo.put(q.getCargo().getId(), q.getQuorumMinimo());
                }
            }
            if (quorumPorCargo.isEmpty()) {
                continue;
            }

            List<SolicitacaoFerias> comQuorum = entry.getValue().stream()
                    .filter(f -> quorumPorCargo.containsKey(f.getUsuario().getCargo().getId()))
                    .toList();
            if (comQuorum.isEmpty()) {
                continue;
            }

            LocalDate minInicio = comQuorum.get(0).getDataInicio();
            LocalDate maxFim = comQuorum.get(0).getDataFim();
            for (SolicitacaoFerias f : comQuorum) {
                if (f.getDataInicio().isBefore(minInicio)) {
                    minInicio = f.getDataInicio();
                }
                if (f.getDataFim().isAfter(maxFim)) {
                    maxFim = f.getDataFim();
                }
            }

            Map<Long, Integer> totalAtivosPorCargo = contarAtivosPorCargo(
                    usuarioRepository.findAtivosPorSetorComCargo(setorId));

            Map<Long, List<SolicitacaoFerias>> aprovadasPorCargo = new HashMap<>();
            Map<Long, List<SolicitacaoFerias>> pendentesPorCargo = new HashMap<>();
            for (SolicitacaoFerias a : feriasRepository.buscarPorSetorEPeriodo(setorId, ATIVAS, minInicio, maxFim)) {
                if (a.getUsuario() == null || a.getUsuario().getCargo() == null) {
                    continue;
                }
                Long cargoId = a.getUsuario().getCargo().getId();
                if (a.getStatus() == StatusFerias.APROVADA) {
                    aprovadasPorCargo.computeIfAbsent(cargoId, ignored -> new ArrayList<>()).add(a);
                } else if (a.getStatus() == StatusFerias.PENDENTE) {
                    pendentesPorCargo.computeIfAbsent(cargoId, ignored -> new ArrayList<>()).add(a);
                }
            }

            for (SolicitacaoFerias f : comQuorum) {
                Long cargoId = f.getUsuario().getCargo().getId();
                AnaliseQuorum analise = analisarEmMemoria(
                        f.getSetor(),
                        f.getUsuario(),
                        f.getDataInicio(),
                        f.getDataFim(),
                        f.getId(),
                        quorumPorCargo.get(cargoId),
                        totalAtivosPorCargo.getOrDefault(cargoId, 0),
                        aprovadasPorCargo.getOrDefault(cargoId, List.of()),
                        pendentesPorCargo.getOrDefault(cargoId, List.of()),
                        true);
                if (analise.possuiAlgumAlerta()) {
                    resultados.put(f.getId(), analise);
                }
            }
        }

        return resultados;
    }

    /**
     * Analisa uma data candidata considerando férias APROVADA (violação rígida) e outras PENDENTE
     * (alerta de concorrência, sem bloqueio).
     */
    @Transactional(readOnly = true)
    public AnaliseQuorum analisarDisponibilidade(Setor setor, Usuario usuario, LocalDate inicio, LocalDate fim,
            Long ignorarFeriasId, boolean incluirNomes) {
        if (setor == null || usuario == null || inicio == null || fim == null) {
            return AnaliseQuorum.VAZIA;
        }
        Cargo cargo = usuario.getCargo();
        if (cargo == null || !Boolean.TRUE.equals(cargo.getAtivo())) {
            return AnaliseQuorum.VAZIA;
        }

        Optional<SetorCargoQuorum> optQuorum = quorumRepository.findBySetorIdAndCargoId(setor.getId(), cargo.getId());
        if (optQuorum.isEmpty() || optQuorum.get().getQuorumMinimo() <= 0) {
            return AnaliseQuorum.VAZIA;
        }

        int totalAtivosCargo = contarAtivosPorCargo(usuarioRepository.findAtivosPorSetorComCargo(setor.getId()))
                .getOrDefault(cargo.getId(), 0);
        List<SolicitacaoFerias> ativasSetor = feriasRepository
                .buscarPorSetorEPeriodo(setor.getId(), ATIVAS, inicio, fim);

        List<SolicitacaoFerias> aprovadasCargo = new ArrayList<>();
        List<SolicitacaoFerias> pendentesCargo = new ArrayList<>();
        for (SolicitacaoFerias f : ativasSetor) {
            if (f.getUsuario() == null || f.getUsuario().getCargo() == null
                    || !cargo.getId().equals(f.getUsuario().getCargo().getId())) {
                continue;
            }
            if (f.getStatus() == StatusFerias.APROVADA) {
                aprovadasCargo.add(f);
            } else if (f.getStatus() == StatusFerias.PENDENTE) {
                pendentesCargo.add(f);
            }
        }

        return analisarEmMemoria(setor, usuario, inicio, fim, ignorarFeriasId,
                optQuorum.get().getQuorumMinimo(), totalAtivosCargo, aprovadasCargo, pendentesCargo, incluirNomes);
    }

    /**
     * Verifica se a ausência aprovada do usuário no período [inicio, fim] deixaria o cargo
     * abaixo do quórum mínimo configurado para o setor em algum dia do intervalo.
     */
    @Transactional(readOnly = true)
    public Optional<String> verificarViolacao(Setor setor, Usuario usuario, LocalDate inicio, LocalDate fim,
            Long ignorarFeriasId) {
        if (setor == null || usuario == null || inicio == null || fim == null) {
            return Optional.empty();
        }
        Cargo cargo = usuario.getCargo();
        if (cargo == null || !Boolean.TRUE.equals(cargo.getAtivo())) {
            return Optional.empty();
        }

        Optional<SetorCargoQuorum> optQuorum = quorumRepository.findBySetorIdAndCargoId(setor.getId(), cargo.getId());
        if (optQuorum.isEmpty() || optQuorum.get().getQuorumMinimo() <= 0) {
            return Optional.empty();
        }

        int totalAtivosCargo = contarAtivosPorCargo(usuarioRepository.findAtivosPorSetorComCargo(setor.getId()))
                .getOrDefault(cargo.getId(), 0);
        List<SolicitacaoFerias> aprovadasCargo = feriasRepository
                .buscarAprovadasPorSetorCargoEPeriodo(setor.getId(), cargo.getId(), inicio, fim);

        return avaliarViolacaoEmMemoria(setor, usuario, inicio, fim, ignorarFeriasId,
                optQuorum.get().getQuorumMinimo(), totalAtivosCargo, aprovadasCargo);
    }

    private AnaliseQuorum analisarEmMemoria(Setor setor, Usuario usuario, LocalDate inicio, LocalDate fim,
            Long ignorarFeriasId, int quorumMinimo, int totalAtivosCargo,
            List<SolicitacaoFerias> aprovadasCargo, List<SolicitacaoFerias> pendentesCargo,
            boolean incluirNomes) {
        Optional<String> violacao = avaliarViolacaoEmMemoria(setor, usuario, inicio, fim, ignorarFeriasId,
                quorumMinimo, totalAtivosCargo, aprovadasCargo);
        if (violacao.isPresent()) {
            return new AnaliseQuorum(violacao.get(), null);
        }

        List<SolicitacaoFerias> outrasPendentes = pendentesCargo.stream()
                .filter(f -> ignorarFeriasId == null || !ignorarFeriasId.equals(f.getId()))
                .filter(f -> usuario.getId() == null || f.getUsuario() == null
                        || !usuario.getId().equals(f.getUsuario().getId()))
                .filter(f -> f.getDataInicio() != null && f.getDataFim() != null)
                .toList();
        if (outrasPendentes.isEmpty()) {
            return AnaliseQuorum.VAZIA;
        }

        List<SolicitacaoFerias> outrasAprovadas = aprovadasCargo.stream()
                .filter(f -> ignorarFeriasId == null || !ignorarFeriasId.equals(f.getId()))
                .filter(f -> f.getDataInicio() != null && f.getDataFim() != null)
                .toList();

        Cargo cargo = usuario.getCargo();
        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            final LocalDate dataRef = dia;
            int aprovadasNoDia = (int) outrasAprovadas.stream()
                    .filter(f -> !dataRef.isBefore(f.getDataInicio()) && !dataRef.isAfter(f.getDataFim()))
                    .count();
            List<SolicitacaoFerias> pendentesNoDia = outrasPendentes.stream()
                    .filter(f -> !dataRef.isBefore(f.getDataInicio()) && !dataRef.isAfter(f.getDataFim()))
                    .toList();
            if (pendentesNoDia.isEmpty()) {
                continue;
            }
            int ativosSeTodasAprovadas = totalAtivosCargo - (aprovadasNoDia + pendentesNoDia.size() + 1);
            if (ativosSeTodasAprovadas < quorumMinimo) {
                return new AnaliseQuorum(null, montarMensagemConcorrencia(
                        cargo, setor, dataRef, pendentesNoDia, Math.max(0, ativosSeTodasAprovadas),
                        totalAtivosCargo, quorumMinimo, incluirNomes));
            }
        }

        return AnaliseQuorum.VAZIA;
    }

    private String montarMensagemConcorrencia(Cargo cargo, Setor setor, LocalDate dataRef,
            List<SolicitacaoFerias> pendentesNoDia, int ativosRestantes, int totalAtivosCargo,
            int quorumMinimo, boolean incluirNomes) {
        int qtd = pendentesNoDia.size();
        if (!incluirNomes) {
            return String.format(
                    "Há mais %d solicitação(ões) pendente(s) da classe %s no setor %s em %s. "
                            + "Se todas forem aprovadas, restariam %d ativo(s) de %d (mínimo exigido: %d) "
                            + "e a aprovação poderá exigir exceção de quórum.",
                    qtd, cargo.getNome(), setor.getNome(), dataRef.format(DATA_BR),
                    ativosRestantes, totalAtivosCargo, quorumMinimo);
        }

        List<String> nomes = pendentesNoDia.stream()
                .map(f -> f.getUsuario() != null ? f.getUsuario().getNome() : null)
                .filter(n -> n != null && !n.isBlank())
                .distinct()
                .toList();
        String listaNomes;
        if (nomes.isEmpty()) {
            listaNomes = qtd + " colaborador(es)";
        } else if (nomes.size() <= MAX_NOMES_ALERTA) {
            listaNomes = String.join(", ", nomes);
        } else {
            listaNomes = String.join(", ", nomes.subList(0, MAX_NOMES_ALERTA))
                    + " e mais " + (nomes.size() - MAX_NOMES_ALERTA);
        }

        return String.format(
                "Concorrência pendente em %s (%s) no setor %s em %s: com mais %d solicitação(ões) pendente(s) (%s), "
                        + "restariam %d ativo(s) de %d (mínimo exigido: %d). Aprovar todas gerará exceção de quórum.",
                cargo.getNome(), cargo.getSigla(), setor.getNome(), dataRef.format(DATA_BR),
                qtd, listaNomes, ativosRestantes, totalAtivosCargo, quorumMinimo);
    }

    private Optional<String> avaliarViolacaoEmMemoria(Setor setor, Usuario usuario, LocalDate inicio, LocalDate fim,
            Long ignorarFeriasId, int quorumMinimo, int totalAtivosCargo, List<SolicitacaoFerias> aprovadasCargo) {
        Cargo cargo = usuario.getCargo();
        List<SolicitacaoFerias> outrasAprovadas = aprovadasCargo.stream()
                .filter(f -> ignorarFeriasId == null || !ignorarFeriasId.equals(f.getId()))
                .filter(f -> f.getDataInicio() != null && f.getDataFim() != null)
                .toList();

        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            final LocalDate dataRef = dia;
            int jaAusentesNoDia = (int) outrasAprovadas.stream()
                    .filter(f -> !dataRef.isBefore(f.getDataInicio()) && !dataRef.isAfter(f.getDataFim()))
                    .count();
            int ativosRestantes = totalAtivosCargo - (jaAusentesNoDia + 1);
            if (ativosRestantes < quorumMinimo) {
                return Optional.of(String.format(
                        "Quórum mínimo de %s (%s) no setor %s seria violado em %s: restariam %d ativo(s) de %d (mínimo exigido: %d).",
                        cargo.getNome(), cargo.getSigla(), setor.getNome(),
                        dataRef.format(DATA_BR), Math.max(0, ativosRestantes), totalAtivosCargo, quorumMinimo));
            }
        }

        return Optional.empty();
    }

    private Map<Long, String> coletarUsuariosNoDia(List<SolicitacaoFerias> lista, LocalDate dataRef) {
        Map<Long, String> usuarios = new LinkedHashMap<>();
        long anonSeq = -1L;
        for (SolicitacaoFerias f : lista) {
            if (dataRef.isBefore(f.getDataInicio()) || dataRef.isAfter(f.getDataFim())) {
                continue;
            }
            Usuario u = f.getUsuario();
            if (u == null) {
                continue;
            }
            Long chave = u.getId() != null ? u.getId() : anonSeq--;
            String nome = u.getNome() != null && !u.getNome().isBlank() ? u.getNome() : "Colaborador";
            usuarios.putIfAbsent(chave, nome);
        }
        return usuarios;
    }

    private List<String> ordenarNomes(Map<Long, String> usuarios) {
        List<String> nomes = new ArrayList<>(usuarios.values());
        nomes.sort(String.CASE_INSENSITIVE_ORDER);
        return nomes;
    }

    private Map<Long, Integer> contarAtivosPorCargo(List<Usuario> ativosSetor) {
        Map<Long, Integer> totalAtivosPorCargo = new HashMap<>();
        for (Usuario u : ativosSetor) {
            if (u.getCargo() != null && Boolean.TRUE.equals(u.getCargo().getAtivo())) {
                totalAtivosPorCargo.merge(u.getCargo().getId(), 1, Integer::sum);
            }
        }
        return totalAtivosPorCargo;
    }
}