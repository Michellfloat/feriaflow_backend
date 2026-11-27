package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import api.system.feriaflow.service.OcupacaoCalculator.Periodo;

class OcupacaoCalculatorTest {

    private static LocalDate d(int dia) {
        return LocalDate.of(2026, 12, dia);
    }

    @Test
    void semPeriodosNaoHaOcupacao() {
        assertThat(OcupacaoCalculator.contagemPorDia(d(1), d(5), List.of())).containsExactly(0, 0, 0, 0, 0);
        assertThat(OcupacaoCalculator.primeiroDiaSemVaga(d(1), d(5), List.of(), 1)).isEmpty();
    }

    @Test
    void contaApenasADentroDaJanelaRecortandoOsPeriodos() {
        // período 28/11..03/12 cobre só 01..03 da janela 01..05
        List<Periodo> periodos = List.of(new Periodo(LocalDate.of(2026, 11, 28), d(3)));
        assertThat(OcupacaoCalculator.contagemPorDia(d(1), d(5), periodos)).containsExactly(1, 1, 1, 0, 0);
    }

    @Test
    void checaPorDiaENaoPorQuantidadeDePedidosSobrepostos() {
        // limite 2: A (1-5) e B (6-10) tocam o novo pedido (1-10), mas nunca há 2 pessoas no mesmo dia.
        List<Periodo> aprovados = List.of(new Periodo(d(1), d(5)), new Periodo(d(6), d(10)));
        assertThat(OcupacaoCalculator.primeiroDiaSemVaga(d(1), d(10), aprovados, 2)).isEmpty();
    }

    @Test
    void apontaOPrimeiroDiaEmQueOLimiteJaFoiAtingido() {
        // limite 2: dias 5 e 6 têm 2 pessoas fora -> novo pedido não cabe a partir do dia 5
        List<Periodo> aprovados = List.of(new Periodo(d(1), d(6)), new Periodo(d(5), d(8)));
        Optional<LocalDate> dia = OcupacaoCalculator.primeiroDiaSemVaga(d(1), d(10), aprovados, 2);
        assertThat(dia).contains(d(5));
    }

    @Test
    void limiteUmBloqueiaQualquerSobreposicao() {
        List<Periodo> aprovados = List.of(new Periodo(d(10), d(12)));
        assertThat(OcupacaoCalculator.primeiroDiaSemVaga(d(12), d(15), aprovados, 1)).contains(d(12));
        assertThat(OcupacaoCalculator.primeiroDiaSemVaga(d(13), d(15), aprovados, 1)).isEmpty();
    }

    @Test
    void rejeitaJanelaInvalida() {
        assertThatThrownBy(() -> OcupacaoCalculator.contagemPorDia(d(5), d(1), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
