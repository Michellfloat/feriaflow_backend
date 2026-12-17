package api.system.feriaflow.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO;
import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO.ItemQuorumRequestDTO;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SetorCargoQuorum;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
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

        List<Usuario> ativosSetor = usuarioRepository.findAtivosPorSetorComCargo(setorId);
        Map<Long, Integer> totalAtivosPorCargo = new HashMap<>();
        for (Usuario u : ativosSetor) {
            if (u.getCargo() != null && Boolean.TRUE.equals(u.getCargo().getAtivo())) {
                totalAtivosPorCargo.merge(u.getCargo().getId(), 1, Integer::sum);
            }
        }

        LocalDate hoje = LocalDate.now(clock);
        List<QuorumCargoDTO> resposta = new ArrayList<>();
        for (Cargo c : cargosAtivos) {
            int quorum = quorumPorCargo.getOrDefault(c.getId(), 0);
            int totalAtivos = totalAtivosPorCargo.getOrDefault(c.getId(), 0);
            int emFeriasHoje = feriasRepository
                    .buscarAprovadasPorSetorCargoEPeriodo(setorId, c.getId(), hoje, hoje)
                    .size();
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

        int quorumMinimo = optQuorum.get().getQuorumMinimo();
        int totalAtivosCargo = (int) usuarioRepository.findAtivosPorSetorComCargo(setor.getId()).stream()
                .filter(u -> u.getCargo() != null && u.getCargo().getId().equals(cargo.getId()))
                .count();

        List<SolicitacaoFerias> aprovadasCargo = feriasRepository
                .buscarAprovadasPorSetorCargoEPeriodo(setor.getId(), cargo.getId(), inicio, fim).stream()
                .filter(f -> !f.getId().equals(ignorarFeriasId))
                .toList();

        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            final LocalDate dataRef = dia;
            int jaAusentesNoDia = (int) aprovadasCargo.stream()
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
}