package api.system.feriaflow.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

/** Exporta férias APROVADAS como .ics para bloquear a agenda no Google Calendar, Outlook ou Apple Calendar. */
@Service
public class CalendarioIcsService {

    public record Arquivo(String nome, byte[] conteudo) {
    }

    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final SolicitacaoFeriasRepository feriasRepository;
    private final AutorizacaoService autorizacao;
    private final Clock clock;

    public CalendarioIcsService(SolicitacaoFeriasRepository feriasRepository, AutorizacaoService autorizacao,
            Clock clock) {
        this.feriasRepository = feriasRepository;
        this.autorizacao = autorizacao;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Arquivo deUmPedido(UsuarioPrincipal usuario, Long feriasId) {
        SolicitacaoFerias f = feriasRepository.findDetalhadaById(feriasId)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação não encontrada com ID: " + feriasId));
        boolean dono = f.getUsuario().getId().equals(usuario.id());
        if (!dono && !autorizacao.podeGerirSetor(usuario, f.getSetor().getId())) {
            throw new ResourceNotFoundException("Solicitação não encontrada com ID: " + feriasId);
        }
        if (f.getStatus() != StatusFerias.APROVADA) {
            throw BusinessException.conflito("FERIAS_NAO_APROVADA",
                    "Só é possível exportar para o calendário férias já aprovadas.");
        }
        return montar("ferias-" + feriasId + ".ics", "Férias - " + f.getUsuario().getNome(),
                List.of(f), !dono);
    }

    @Transactional(readOnly = true)
    public Arquivo minhasFerias(UsuarioPrincipal usuario) {
        return montar("minhas-ferias.ics", "Minhas férias",
                feriasRepository.aprovadasDoUsuario(usuario.id()), false);
    }

    @Transactional(readOnly = true)
    public Arquivo doSetor(UsuarioPrincipal usuario, Long setorId, LocalDate inicio, LocalDate fim) {
        autorizacao.exigirGestaoDoSetor(usuario, setorId);
        if (fim.isBefore(inicio)) {
            throw new BusinessException("A data final não pode ser anterior à data inicial.");
        }
        List<SolicitacaoFerias> lista = feriasRepository.aprovadasDoSetorNoPeriodo(setorId, inicio, fim);
        String setor = lista.isEmpty() ? "Setor " + setorId : lista.get(0).getSetor().getNome();
        return montar("ferias-setor-" + setorId + ".ics", "Férias da equipe - " + setor, lista, true);
    }

    private Arquivo montar(String nomeArquivo, String nomeCalendario, List<SolicitacaoFerias> lista,
            boolean comNomeNoResumo) {
        List<IcsBuilder.Evento> eventos = lista.stream().map(f -> new IcsBuilder.Evento(
                "ferias-" + f.getId() + "@feriaflow",
                comNomeNoResumo ? "Férias - " + f.getUsuario().getNome() : "Férias",
                "Setor: " + f.getSetor().getNome()
                        + (f.getDecididoPor() != null ? ". Aprovadas por " + f.getDecididoPor().getNome()
                                + (f.getDecididoEm() != null ? " em " + f.getDecididoEm().format(DATA_BR) : "")
                                : ""),
                f.getDataInicio(), f.getDataFim())).toList();
        String ics = IcsBuilder.construir(nomeCalendario, eventos, clock.instant());
        return new Arquivo(nomeArquivo, ics.getBytes(StandardCharsets.UTF_8));
    }
}