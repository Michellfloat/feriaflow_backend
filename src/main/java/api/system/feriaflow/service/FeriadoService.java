package api.system.feriaflow.service;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.request.FeriadoRequestDTO;
import api.system.feriaflow.dto.response.FeriadoResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Feriado;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.OrigemFeriado;
import api.system.feriaflow.repository.FeriadoRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

/**
 * Feriados = nacionais (BrasilAPI, com cache no banco; plano B calculado localmente) + locais cadastrados pelo ADMIN.
 *
 * A consulta externa Ã© feita sob demanda, por ano, e sÃ³ uma vez (depois fica no banco). Chame {@code datasEntre}
 * ANTES de adquirir o lock do setor, para nÃ£o segurar lock durante uma chamada de rede.
 */
@Service
public class FeriadoService {

    private static final Logger log = LoggerFactory.getLogger(FeriadoService.class);

    private final FeriadoRepository repository;
    private final FeriadosApiClient apiClient;
    private final FeriadoPersistencia persistencia;
    private final AuditoriaService auditoria;
    private final AppProperties props;

    public FeriadoService(FeriadoRepository repository, FeriadosApiClient apiClient,
            FeriadoPersistencia persistencia, AuditoriaService auditoria, AppProperties props) {
        this.repository = repository;
        this.apiClient = apiClient;
        this.persistencia = persistencia;
        this.auditoria = auditoria;
        this.props = props;
    }

    @Transactional
    public List<FeriadoResponseDTO> listarAno(int ano) {
        return doAno(ano);
    }

    @Transactional
    public List<FeriadoResponseDTO> listarEntre(LocalDate de, LocalDate ate) {
        List<FeriadoResponseDTO> todos = new ArrayList<>();
        for (int ano = de.getYear(); ano <= ate.getYear(); ano++) {
            todos.addAll(doAno(ano));
        }
        return todos.stream().filter(f -> !f.data().isBefore(de) && !f.data().isAfter(ate))
                .sorted(Comparator.comparing(FeriadoResponseDTO::data)).toList();
    }

    @Transactional
    public Set<LocalDate> datasEntre(LocalDate de, LocalDate ate) {
        return listarEntre(de, ate).stream().map(FeriadoResponseDTO::data).collect(Collectors.toSet());
    }

    @Transactional
    public FeriadoResponseDTO criarLocal(UsuarioPrincipal ator, FeriadoRequestDTO dto) {
        String nome = dto.nome().trim();
        if (repository.existsByDataAndNomeIgnoreCaseAndOrigem(dto.data(), nome, OrigemFeriado.LOCAL)) {
            throw BusinessException.conflito("FERIADO_DUPLICADO", "Este feriado jÃ¡ estÃ¡ cadastrado.");
        }
        Feriado salvo = repository.save(Feriado.builder().data(dto.data()).nome(nome)
                .origem(OrigemFeriado.LOCAL).recorrente(dto.recorrente()).build());
        auditoria.registrar(ator, AcaoAuditoria.FERIADO_CRIADO, "Feriado", salvo.getId(), null,
                nome + " em " + dto.data() + (dto.recorrente() ? " (recorrente)" : ""));
        return paraDto(salvo, dto.data());
    }

    @Transactional
    public void removerLocal(UsuarioPrincipal ator, Long id) {
        Feriado feriado = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feriado nÃ£o encontrado com ID: " + id));
        if (feriado.getOrigem() != OrigemFeriado.LOCAL) {
            throw new BusinessException("Feriados nacionais nÃ£o podem ser removidos.");
        }
        repository.delete(feriado);
        auditoria.registrar(ator, AcaoAuditoria.FERIADO_REMOVIDO, "Feriado", id, null,
                feriado.getNome() + " em " + feriado.getData());
    }

    // ------------------------------------------------------------------ internos

    private List<FeriadoResponseDTO> doAno(int ano) {
        List<FeriadoResponseDTO> lista = new ArrayList<>(nacionaisDoAno(ano));
        LocalDate ini = LocalDate.of(ano, 1, 1);
        LocalDate fim = LocalDate.of(ano, 12, 31);
        for (Feriado local : repository.locaisDoAno(ini, fim)) {
            LocalDate data = Boolean.TRUE.equals(local.getRecorrente())
                    ? MonthDay.from(local.getData()).atYear(ano)
                    : local.getData();
            lista.add(paraDto(local, data));
        }
        lista.sort(Comparator.comparing(FeriadoResponseDTO::data));
        return lista;
    }

    private List<FeriadoResponseDTO> nacionaisDoAno(int ano) {
        LocalDate ini = LocalDate.of(ano, 1, 1);
        LocalDate fim = LocalDate.of(ano, 12, 31);

        if (!repository.existsByOrigemAndDataBetween(OrigemFeriado.NACIONAL, ini, fim)) {
            sincronizar(ano);
        }
        List<Feriado> salvos = repository.findByOrigemAndDataBetweenOrderByData(OrigemFeriado.NACIONAL, ini, fim);
        if (!salvos.isEmpty()) {
            return salvos.stream().map(f -> paraDto(f, f.getData())).toList();
        }
        // Plano B: API desligada/fora do ar. NÃ£o persiste, para tentar a API de novo na prÃ³xima vez.
        return FeriadosNacionaisCalculator.doAno(ano).stream()
                .map(f -> new FeriadoResponseDTO(null, f.data(), f.nome(), OrigemFeriado.NACIONAL, false))
                .toList();
    }

    private void sincronizar(int ano) {
        if (!props.feriados().consultarApi()) {
            return;
        }
        try {
            List<FeriadosApiClient.FeriadoExterno> externos = apiClient.buscar(ano);
            if (!externos.isEmpty()) {
                persistencia.salvarNacionais(externos);
            }
        } catch (Exception e) {
            log.warn("NÃ£o foi possÃ­vel obter os feriados de {} na BrasilAPI ({}). Usando cÃ¡lculo local.", ano,
                    e.getMessage());
        }
    }

    private FeriadoResponseDTO paraDto(Feriado f, LocalDate data) {
        return new FeriadoResponseDTO(f.getId(), data, f.getNome(), f.getOrigem(),
                Boolean.TRUE.equals(f.getRecorrente()));
    }
}