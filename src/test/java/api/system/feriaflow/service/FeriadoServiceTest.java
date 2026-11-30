package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import api.system.feriaflow.PropsTeste;
import api.system.feriaflow.dto.request.FeriadoRequestDTO;
import api.system.feriaflow.dto.response.FeriadoResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Feriado;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.OrigemFeriado;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.FeriadoRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.FeriadosApiClient.FeriadoExterno;

@ExtendWith(MockitoExtension.class)
class FeriadoServiceTest {

    @Mock FeriadoRepository repository;
    @Mock FeriadosApiClient apiClient;
    @Mock FeriadoPersistencia persistencia;
    @Mock AuditoriaService auditoria;

    private final UsuarioPrincipal admin = new UsuarioPrincipal(99L, "Admin", "a@x.com", "h", Perfil.ADMIN, null,
            true);
    private FeriadoService service;

    @BeforeEach
    void setUp() {
        service = novoServico(true);
    }

    private FeriadoService novoServico(boolean consultarApi) {
        return new FeriadoService(repository, apiClient, persistencia, auditoria,
                PropsTeste.comConsultaDeFeriados(consultarApi));
    }

    private static Feriado nacional(LocalDate data, String nome) {
        return Feriado.builder().id(1L).data(data).nome(nome).origem(OrigemFeriado.NACIONAL).build();
    }

    @Test
    void anoJaSincronizadoVemDoBancoSemChamarAApi() {
        when(repository.existsByOrigemAndDataBetween(eq(OrigemFeriado.NACIONAL), any(), any())).thenReturn(true);
        when(repository.findByOrigemAndDataBetweenOrderByData(eq(OrigemFeriado.NACIONAL), any(), any()))
                .thenReturn(List.of(nacional(LocalDate.of(2026, 1, 1), "Confraternização")));

        List<FeriadoResponseDTO> lista = service.listarAno(2026);

        assertThat(lista).hasSize(1);
        verify(apiClient, never()).buscar(2026);
    }

    @Test
    void anoNovoEhBuscadoNaApiEPersistidoUmaVez() {
        when(repository.existsByOrigemAndDataBetween(eq(OrigemFeriado.NACIONAL), any(), any())).thenReturn(false);
        when(apiClient.buscar(2026)).thenReturn(List.of(new FeriadoExterno(LocalDate.of(2026, 1, 1), "Ano Novo")));
        when(repository.findByOrigemAndDataBetweenOrderByData(eq(OrigemFeriado.NACIONAL), any(), any()))
                .thenReturn(List.of(nacional(LocalDate.of(2026, 1, 1), "Ano Novo")));

        List<FeriadoResponseDTO> lista = service.listarAno(2026);

        assertThat(lista).extracting(FeriadoResponseDTO::nome).containsExactly("Ano Novo");
        verify(persistencia).salvarNacionais(any());
    }

    @Test
    void comAApiForaDoArUsaOCalculoLocalSemPersistir() {
        when(repository.existsByOrigemAndDataBetween(eq(OrigemFeriado.NACIONAL), any(), any())).thenReturn(false);
        when(apiClient.buscar(2026)).thenThrow(new IllegalStateException("timeout"));

        List<FeriadoResponseDTO> lista = service.listarAno(2026);

        assertThat(lista).hasSize(13);
        assertThat(lista).allSatisfy(f -> {
            assertThat(f.id()).isNull();
            assertThat(f.origem()).isEqualTo(OrigemFeriado.NACIONAL);
        });
        assertThat(lista).extracting(FeriadoResponseDTO::data).contains(LocalDate.of(2026, 4, 3)); // Sexta Santa
        verify(persistencia, never()).salvarNacionais(any());
    }

    @Test
    void comAConsultaDesligadaNuncaChamaAApi() {
        service = novoServico(false);

        assertThat(service.listarAno(2026)).hasSize(13);
        verify(apiClient, never()).buscar(2026);
    }

    @Test
    void feriadoLocalRecorrenteSeRepeteEmTodosOsAnos() {
        service = novoServico(false);
        when(repository.locaisDoAno(any(), any())).thenReturn(List.of(Feriado.builder().id(7L)
                .data(LocalDate.of(2020, 7, 2)).nome("Independência da Bahia").origem(OrigemFeriado.LOCAL)
                .recorrente(true).build()));

        List<FeriadoResponseDTO> lista = service.listarAno(2026);

        assertThat(lista).anySatisfy(f -> {
            assertThat(f.data()).isEqualTo(LocalDate.of(2026, 7, 2));
            assertThat(f.origem()).isEqualTo(OrigemFeriado.LOCAL);
            assertThat(f.recorrente()).isTrue();
        });
    }

    @Test
    void datasEntreAtravessaAVirada_doAnoEFiltraAJanela() {
        service = novoServico(false);

        Set<LocalDate> datas = service.datasEntre(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2));

        assertThat(datas).containsExactly(LocalDate.of(2027, 1, 1));
    }

    @Test
    void feriadoLocalDuplicadoEhConflito() {
        when(repository.existsByDataAndNomeIgnoreCaseAndOrigem(any(), eq("Aniversário"), eq(OrigemFeriado.LOCAL)))
                .thenReturn(true);

        assertThatThrownBy(() -> service.criarLocal(admin,
                new FeriadoRequestDTO(LocalDate.of(2026, 3, 29), "Aniversário", true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("FERIADO_DUPLICADO"));
        verify(repository, never()).save(any());
    }

    @Test
    void criarFeriadoLocalGravaEAudita() {
        when(repository.save(any(Feriado.class))).thenAnswer(i -> i.getArgument(0));

        FeriadoResponseDTO criado = service.criarLocal(admin,
                new FeriadoRequestDTO(LocalDate.of(2026, 3, 29), "  Aniversário de Salvador ", true));

        assertThat(criado.nome()).isEqualTo("Aniversário de Salvador");
        assertThat(criado.origem()).isEqualTo(OrigemFeriado.LOCAL);
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.FERIADO_CRIADO), eq("Feriado"), any(), any(), any());
    }

    @Test
    void feriadoNacionalNaoPodeSerRemovido() {
        when(repository.findById(1L)).thenReturn(Optional.of(nacional(LocalDate.of(2026, 1, 1), "Ano Novo")));

        assertThatThrownBy(() -> service.removerLocal(admin, 1L)).isInstanceOf(BusinessException.class);
        verify(repository, never()).delete(any(Feriado.class));
    }

    @Test
    void removerFeriadoLocalApagaEAudita() {
        Feriado local = Feriado.builder().id(5L).data(LocalDate.of(2026, 3, 29)).nome("Aniversário")
                .origem(OrigemFeriado.LOCAL).build();
        when(repository.findById(5L)).thenReturn(Optional.of(local));

        service.removerLocal(admin, 5L);

        verify(repository).delete(local);
        verify(auditoria).registrar(eq(admin), eq(AcaoAuditoria.FERIADO_REMOVIDO), eq("Feriado"), eq(5L), any(),
                any());
    }
}