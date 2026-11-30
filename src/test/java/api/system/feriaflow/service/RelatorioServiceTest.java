package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import api.system.feriaflow.dto.response.LinhaRelatorioFeriasDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.RelatorioService.Arquivo;
import api.system.feriaflow.service.RelatorioService.Formato;

@ExtendWith(MockitoExtension.class)
class RelatorioServiceTest {

    @Mock SolicitacaoFeriasRepository feriasRepository;
    @Mock AutorizacaoService autorizacao;

    private RelatorioService service;
    private final UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "a@x", "h", Perfil.ADMIN, null, true);
    private final UsuarioPrincipal gestor = new UsuarioPrincipal(2L, "Gil", "g@x", "h", Perfil.GESTOR, 10L, true);
    private SolicitacaoFerias ferias;

    @BeforeEach
    void setUp() {
        service = new RelatorioService(feriasRepository, autorizacao);
        Setor setor = Setor.builder().id(10L).nome("TI").limiteSimultaneo(1).build();
        Usuario ana = Usuario.builder().id(3L).nome("Ana").email("ana@x.com").build();
        Usuario gil = Usuario.builder().id(2L).nome("Gil").build();
        // 25/11 a 05/12 = 11 dias, dos quais 5 em dezembro
        ferias = SolicitacaoFerias.builder().id(50L).usuario(ana).setor(setor).status(StatusFerias.APROVADA)
                .dataInicio(LocalDate.of(2026, 11, 25)).dataFim(LocalDate.of(2026, 12, 5)).decididoPor(gil)
                .decididoEm(LocalDateTime.of(2026, 11, 1, 9, 0)).build();
    }

    @Test
    void adminGeraRelatorioGeralEContaOsDiasQueCaemNoMes() {
        when(feriasRepository.aprovadasNoPeriodo(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(ferias));

        List<LinhaRelatorioFeriasDTO> linhas = service.linhas(admin, 2026, 12, null);

        assertThat(linhas).hasSize(1);
        assertThat(linhas.get(0).diasTotais()).isEqualTo(11);
        assertThat(linhas.get(0).diasNoMes()).isEqualTo(5);
        assertThat(linhas.get(0).aprovadoPor()).isEqualTo("Gil");
    }

    @Test
    void periodoQueCobreOMesInteiroContaTodosOsDiasDoMes() {
        ferias.setDataInicio(LocalDate.of(2026, 11, 20));
        ferias.setDataFim(LocalDate.of(2027, 1, 10));
        when(feriasRepository.aprovadasNoPeriodo(any(), any())).thenReturn(List.of(ferias));

        assertThat(service.linhas(admin, 2026, 12, null).get(0).diasNoMes()).isEqualTo(31);
    }

    @Test
    void relatorioGeralEhExclusivoDoAdmin() {
        assertThatThrownBy(() -> service.linhas(gestor, 2026, 12, null)).isInstanceOf(AccessDeniedException.class);
        verify(feriasRepository, never()).aprovadasNoPeriodo(any(), any());
    }

    @Test
    void relatorioDoSetorExigeGestaoDoSetor() {
        doThrow(new AccessDeniedException("x")).when(autorizacao).exigirGestaoDoSetor(gestor, 99L);

        assertThatThrownBy(() -> service.linhas(gestor, 2026, 12, 99L)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void gestorGeraRelatorioDoProprioSetor() {
        when(feriasRepository.aprovadasDoSetorNoPeriodo(10L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(ferias));

        assertThat(service.linhas(gestor, 2026, 12, 10L)).hasSize(1);
        verify(autorizacao).exigirGestaoDoSetor(gestor, 10L);
    }

    @Test
    void mesOuAnoInvalidosSaoRecusados() {
        assertThatThrownBy(() -> service.linhas(admin, 2026, 13, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.linhas(admin, 2026, 0, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.linhas(admin, 1999, 5, null)).isInstanceOf(BusinessException.class);
    }

    @Test
    void geraArquivoComNomeETipoCorretosParaCadaFormato() {
        when(feriasRepository.aprovadasNoPeriodo(any(), any())).thenReturn(List.of(ferias));

        Arquivo xlsx = service.gerar(admin, 2026, 12, null, Formato.XLSX);
        Arquivo pdf = service.gerar(admin, 2026, 12, null, Formato.PDF);

        assertThat(xlsx.nome()).isEqualTo("ferias-2026-12.xlsx");
        assertThat(xlsx.contentType()).contains("spreadsheetml");
        assertThat(pdf.nome()).isEqualTo("ferias-2026-12.pdf");
        assertThat(pdf.contentType()).isEqualTo("application/pdf");
        assertThat(xlsx.conteudo()).isNotEmpty();
        assertThat(pdf.conteudo()).isNotEmpty();
    }
}