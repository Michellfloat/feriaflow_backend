package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import api.system.feriaflow.service.RegrasClt.PeriodoAquisitivo;
import api.system.feriaflow.service.RegrasClt.Violacao;

class RegrasCltTest {

    private static LocalDate d(int ano, int mes, int dia) {
        return LocalDate.of(ano, mes, dia);
    }

    private static String codigo(Optional<Violacao> v) {
        return v.map(Violacao::codigo).orElse("OK");
    }

    // ------------------------------------------------------------ perÃ­odo aquisitivo

    @Test
    void antesDeDozeMesesNaoHaPeriodoCompleto() {
        assertThat(RegrasClt.periodosCompletos(d(2024, 3, 10), d(2025, 3, 9))).isEmpty();
    }

    @Test
    void noDiaSeguinteAoFimDoPeriodoOPrimeiroFicaCompleto() {
        List<PeriodoAquisitivo> p = RegrasClt.periodosCompletos(d(2024, 3, 10), d(2025, 3, 10));
        assertThat(p).hasSize(1);
        assertThat(p.get(0).inicio()).isEqualTo(d(2024, 3, 10));
        assertThat(p.get(0).fim()).isEqualTo(d(2025, 3, 9));
    }

    @Test
    void periodosSeAcumulamAnoAAno() {
        List<PeriodoAquisitivo> p = RegrasClt.periodosCompletos(d(2024, 3, 10), d(2026, 6, 1));
        assertThat(p).hasSize(2);
        assertThat(p.get(1).fim()).isEqualTo(d(2026, 3, 9));
    }

    @Test
    void periodoConcessivoVaiAteDozeMesesDepoisDoFimDoAquisitivo() {
        PeriodoAquisitivo p = RegrasClt.periodosCompletos(d(2024, 3, 10), d(2025, 6, 1)).get(0);
        assertThat(p.concessivoFim()).isEqualTo(d(2026, 3, 9));
    }

    @Test
    void primeiraDataPermitidaEhDozeMesesAposAAdmissao() {
        assertThat(RegrasClt.primeiraDataPermitida(d(2024, 3, 10))).isEqualTo(d(2025, 3, 10));
    }

    @Test
    void admissaoEm29DeFevereiroNaoQuebra() {
        assertThat(RegrasClt.periodosCompletos(d(2024, 2, 29), d(2026, 12, 1))).hasSize(2);
    }

    // ------------------------------------------------------------ escolha do perÃ­odo

    @Test
    void pedidoQueNaoCabeNoPeriodoMaisAntigoVaiParaOProximoComSaldo() {
        List<PeriodoAquisitivo> p = RegrasClt.periodosCompletos(d(2024, 3, 10), d(2026, 6, 1));
        Map<LocalDate, Integer> usado = new HashMap<>();
        usado.put(d(2024, 3, 10), 27); // sobram 3 dias no 1Âº perÃ­odo

        assertThat(RegrasClt.primeiroComSaldo(p, usado, 10).map(PeriodoAquisitivo::inicio))
                .contains(d(2025, 3, 10));
        assertThat(RegrasClt.primeiroComSaldo(p, usado, 3).map(PeriodoAquisitivo::inicio))
                .contains(d(2024, 3, 10));
    }

    @Test
    void semSaldoEmNenhumPeriodoNaoHaEscolha() {
        List<PeriodoAquisitivo> p = RegrasClt.periodosCompletos(d(2024, 3, 10), d(2026, 6, 1));
        Map<LocalDate, Integer> usado = Map.of(d(2024, 3, 10), 30, d(2025, 3, 10), 30);
        assertThat(RegrasClt.primeiroComSaldo(p, usado, 5)).isEmpty();
    }

    // ------------------------------------------------------------ fracionamento

    @Test
    void trintaDiasDeUmaVezEhValido() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(), 30))).isEqualTo("OK");
    }

    @Test
    void nenhumPeriodoPodeTerMenosDeCincoDias() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(), 4))).isEqualTo("FRACAO_MINIMA");
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(), 5))).isEqualTo("OK");
    }

    @Test
    void catorzeMaisOitoMaisOitoFechaTrintaDiasEmTresPeriodos() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(14, 8), 8))).isEqualTo("OK");
    }

    @Test
    void dezMaisDezImpossibilitaOPeriodoDeCatorzeDias() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(10), 10))).isEqualTo("PERIODO_MINIMO_14");
    }

    @Test
    void dezMaisSeisDeixaExatamenteCatorzeParaOPeriodoLongo() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(10), 6))).isEqualTo("OK");
    }

    @Test
    void tresPeriodosCurtosSemNenhumDeCatorzeSaoRecusados() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(5, 5), 5))).isEqualTo("PERIODO_MINIMO_14");
    }

    @Test
    void quartoPeriodoExcedeOLimiteDeFracoes() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(14, 5, 5), 5))).isEqualTo("FRACOES_EXCEDIDAS");
    }

    @Test
    void totalAcimaDeTrintaDiasEhSaldoInsuficiente() {
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(14), 17))).isEqualTo("SALDO_INSUFICIENTE");
        assertThat(codigo(RegrasClt.validarFracionamento(List.of(20), 10))).isEqualTo("OK");
    }

    // ------------------------------------------------------------ inÃ­cio vedado
    // 01/12/2026 Ã© uma terÃ§a-feira

    @Test
    void inicioEmTercaEQuartaEhPermitido() {
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 1), Set.of()))).isEqualTo("OK");
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 2), Set.of()))).isEqualTo("OK");
    }

    @Test
    void inicioNosDoisDiasQueAntecedemOFimDeSemanaEhVedado() {
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 3), Set.of()))).isEqualTo("INICIO_VEDADO"); // quinta
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 4), Set.of()))).isEqualTo("INICIO_VEDADO"); // sexta
    }

    @Test
    void inicioEmFimDeSemanaEhVedado() {
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 5), Set.of()))).isEqualTo("INICIO_VEDADO"); // sÃ¡bado
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 6), Set.of()))).isEqualTo("INICIO_VEDADO"); // domingo
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 7), Set.of()))).isEqualTo("OK"); // segunda
    }

    @Test
    void inicioNosDoisDiasQueAntecedemFeriadoEhVedado() {
        Set<LocalDate> natal = Set.of(d(2026, 12, 25)); // sexta-feira
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 22), natal))).isEqualTo("OK"); // terÃ§a: Natal em 3 dias
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 23), natal))).isEqualTo("INICIO_VEDADO");
        assertThat(codigo(RegrasClt.validarInicio(d(2026, 12, 24), natal))).isEqualTo("INICIO_VEDADO");
        assertThat(RegrasClt.validarInicio(d(2026, 12, 23), natal).orElseThrow().mensagem()).contains("feriado");
    }
}