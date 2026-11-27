package api.system.feriaflow.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.dto.response.LinhaRelatorioFeriasDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@Service
public class RelatorioService {

    public enum Formato {
        PDF("application/pdf", "pdf"),
        XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");

        public final String contentType;
        public final String extensao;

        Formato(String contentType, String extensao) {
            this.contentType = contentType;
            this.extensao = extensao;
        }
    }

    public record Arquivo(String nome, String contentType, byte[] conteudo) {
    }

    private final SolicitacaoFeriasRepository feriasRepository;
    private final AutorizacaoService autorizacao;

    public RelatorioService(SolicitacaoFeriasRepository feriasRepository, AutorizacaoService autorizacao) {
        this.feriasRepository = feriasRepository;
        this.autorizacao = autorizacao;
    }

    /** Sem setorId: todos os setores (somente ADMIN). Com setorId: quem gere o setor. */
    @Transactional(readOnly = true)
    public List<LinhaRelatorioFeriasDTO> linhas(UsuarioPrincipal usuario, int ano, int mes, Long setorId) {
        YearMonth ym = validarMes(ano, mes);
        if (setorId == null && !usuario.isAdmin()) {
            throw new AccessDeniedException("RelatÃ³rio geral Ã© restrito ao ADMIN");
        }
        if (setorId != null) {
            autorizacao.exigirGestaoDoSetor(usuario, setorId);
        }
        LocalDate inicio = ym.atDay(1);
        LocalDate fim = ym.atEndOfMonth();
        List<SolicitacaoFerias> ferias = setorId == null
                ? feriasRepository.aprovadasNoPeriodo(inicio, fim)
                : feriasRepository.aprovadasDoSetorNoPeriodo(setorId, inicio, fim);
        return ferias.stream().map(f -> paraLinha(f, inicio, fim)).toList();
    }

    @Transactional(readOnly = true)
    public Arquivo gerar(UsuarioPrincipal usuario, int ano, int mes, Long setorId, Formato formato) {
        List<LinhaRelatorioFeriasDTO> linhas = linhas(usuario, ano, mes, setorId);
        String periodo = String.format(Locale.ROOT, "%02d/%d", mes, ano);
        String titulo = "FeriaFlow - FÃ©rias aprovadas em " + periodo
                + (setorId != null && !linhas.isEmpty() ? " - " + linhas.get(0).setor() : "");
        byte[] bytes = formato == Formato.PDF ? RelatorioExporter.pdf(titulo, linhas)
                : RelatorioExporter.xlsx(titulo, linhas);
        return new Arquivo(String.format(Locale.ROOT, "ferias-%d-%02d.%s", ano, mes, formato.extensao),
                formato.contentType, bytes);
    }

    private YearMonth validarMes(int ano, int mes) {
        if (mes < 1 || mes > 12 || ano < 2000 || ano > 2100) {
            throw new BusinessException("Informe um mÃªs (1-12) e um ano (2000-2100) vÃ¡lidos.");
        }
        return YearMonth.of(ano, mes);
    }

    private LinhaRelatorioFeriasDTO paraLinha(SolicitacaoFerias f, LocalDate inicioMes, LocalDate fimMes) {
        LocalDate de = f.getDataInicio().isAfter(inicioMes) ? f.getDataInicio() : inicioMes;
        LocalDate ate = f.getDataFim().isBefore(fimMes) ? f.getDataFim() : fimMes;
        return new LinhaRelatorioFeriasDTO(f.getUsuario().getNome(), f.getUsuario().getEmail(),
                f.getSetor().getNome(), f.getDataInicio(), f.getDataFim(), f.totalDias(),
                ChronoUnit.DAYS.between(de, ate) + 1,
                f.getDecididoPor() != null ? f.getDecididoPor().getNome() : null, f.getDecididoEm());
    }
}