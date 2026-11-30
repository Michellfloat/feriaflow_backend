package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import api.system.feriaflow.PropsTeste;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;

@ExtendWith(MockitoExtension.class)
class RegrasCltServiceTest {

    private static final LocalDate PERIODO_1 = LocalDate.of(2024, 3, 10);
    private static final LocalDate PERIODO_2 = LocalDate.of(2025, 3, 10);

    @Mock SolicitacaoFeriasRepository feriasRepository;

    private RegrasCltService service;
    private Usuario ana;
    private final List<SolicitacaoFerias> existentes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new RegrasCltService(feriasRepository, PropsTeste.comClt(true));
        ana = Usuario.builder().id(1L).nome("Ana").dataAdmissao(PERIODO_1).build();
        org.mockito.Mockito.lenient().when(feriasRepository.findAtivasComPeriodo(eq(1L), any()))
                .thenAnswer(i -> existentes);
    }

    private static LocalDate d(int mes, int dia) {
        return LocalDate.of(2026, mes, dia);
    }

    /** Pedido já existente de {@code dias} dias debitado de {@code periodo}. */
    private void jaSolicitado(LocalDate periodo, int dias, StatusFerias status) {
        LocalDate ini = d(1, 5).plusDays(existentes.size() * 40L);
        existentes.add(SolicitacaoFerias.builder().usuario(ana).status(status).periodoAquisitivoInicio(periodo)
                .dataInicio(ini).dataFim(ini.plusDays(dias - 1L)).build());
    }

    private static String codigoDe(Throwable e) {
        return ((BusinessException) e).getCodigo();
    }

    @Test
    void comCltDesligadaNaoValidaNemConsultaOBanco() {
        service = new RegrasCltService(feriasRepository, PropsTeste.comClt(false));

        assertThat(service.validar(ana, d(12, 3), d(12, 12), Set.of())).isNull();
        verifyNoInteractions(feriasRepository);
    }

    @Test
    void semDataDeAdmissaoEhConflito() {
        ana.setDataAdmissao(null);

        assertThatThrownBy(() -> service.validar(ana, d(12, 1), d(12, 10), Set.of()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("DATA_ADMISSAO_AUSENTE"));
    }

    @Test
    void antesDeDozeMesesInformaAPrimeiraDataPermitida() {
        ana.setDataAdmissao(LocalDate.of(2026, 3, 10));

        assertThatThrownBy(() -> service.validar(ana, d(12, 1), d(12, 10), Set.of()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("10/03/2027")
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("PERIODO_AQUISITIVO_INCOMPLETO"));
    }

    @Test
    void pedidoValidoEhDebitadoDoPeriodoAquisitivoMaisAntigo() {
        assertThat(service.validar(ana, d(12, 1), d(12, 10), Set.of())).isEqualTo(PERIODO_1);
    }

    @Test
    void pedidoQueNaoCabeNoSaldoDoPrimeiroPeriodoVaiParaOSegundo() {
        jaSolicitado(PERIODO_1, 27, StatusFerias.APROVADA); // sobram 3 dias no 1º período

        assertThat(service.validar(ana, d(12, 1), d(12, 10), Set.of())).isEqualTo(PERIODO_2);
    }

    @Test
    void semSaldoEmNenhumPeriodoEhSaldoInsuficienteComOMaiorSaldoNaMensagem() {
        jaSolicitado(PERIODO_1, 30, StatusFerias.APROVADA);
        jaSolicitado(PERIODO_2, 26, StatusFerias.PENDENTE);

        assertThatThrownBy(() -> service.validar(ana, d(12, 1), d(12, 10), Set.of()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("4 dia(s)")
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("SALDO_INSUFICIENTE"));
    }

    @Test
    void fracionamentoQueImpossibilitaOPeriodoDeCatorzeDiasEhRecusado() {
        jaSolicitado(PERIODO_1, 10, StatusFerias.APROVADA);

        // 10 + 10: nenhum pedaço de 14 dias seria possível com os 10 dias restantes
        assertThatThrownBy(() -> service.validar(ana, d(12, 1), d(12, 10), Set.of()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("PERIODO_MINIMO_14"));
    }

    @Test
    void pedidoCancelado_ouRejeitadoNaoConsomeSaldo() {
        // o repositório só devolve PENDENTE/APROVADA; garantimos que a consulta pede exatamente esses status
        service.validar(ana, d(12, 1), d(12, 10), Set.of());

        org.mockito.Mockito.verify(feriasRepository).findAtivasComPeriodo(eq(1L), eq(
                java.util.EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA)));
    }

    @Test
    void inicioNosDoisDiasQueAntecedemFimDeSemanaEhVedado() {
        // 03/12/2026 é quinta-feira
        assertThatThrownBy(() -> service.validar(ana, d(12, 3), d(12, 12), Set.of()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("INICIO_VEDADO"));
    }

    @Test
    void inicioAntesDeFeriadoInformadoEhVedado() {
        // terça 22/12 com feriado local na quinta 24/12
        assertThatThrownBy(() -> service.validar(ana, d(12, 22), d(12, 31), Set.of(d(12, 24))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("feriado")
                .satisfies(e -> assertThat(codigoDe(e)).isEqualTo("INICIO_VEDADO"));
    }

    // ------------------------------------------------------------ saldo

    @Test
    void saldoSeparaAprovadosDePendentesEMarcaPeriodoConcessivoVencido() {
        jaSolicitado(PERIODO_1, 10, StatusFerias.APROVADA);
        jaSolicitado(PERIODO_1, 5, StatusFerias.PENDENTE);

        SaldoFeriasResponseDTO saldo = service.saldo(ana, LocalDate.of(2026, 6, 1));

        assertThat(saldo.cltHabilitada()).isTrue();
        assertThat(saldo.periodos()).hasSize(2);
        SaldoFeriasResponseDTO.PeriodoSaldo p1 = saldo.periodos().get(0);
        assertThat(p1.aprovados()).isEqualTo(10);
        assertThat(p1.pendentes()).isEqualTo(5);
        assertThat(p1.saldo()).isEqualTo(15);
        assertThat(p1.fracoes()).isEqualTo(2);
        assertThat(p1.vencido()).isTrue(); // concessivo terminou em 09/03/2026 e ainda há saldo
        SaldoFeriasResponseDTO.PeriodoSaldo p2 = saldo.periodos().get(1);
        assertThat(p2.saldo()).isEqualTo(30);
        assertThat(p2.vencido()).isFalse();
    }

    @Test
    void saldoSemAdmissaoNaoTemPeriodos() {
        ana.setDataAdmissao(null);
        SaldoFeriasResponseDTO saldo = service.saldo(ana, LocalDate.of(2026, 6, 1));
        assertThat(saldo.periodos()).isEmpty();
        assertThat(saldo.dataAdmissao()).isNull();
    }

    @Test
    void saldoComCltDesligadaInformaQueEstaDesligada() {
        service = new RegrasCltService(feriasRepository, PropsTeste.comClt(false));
        assertThat(service.saldo(ana, LocalDate.of(2026, 6, 1)).cltHabilitada()).isFalse();
    }
}