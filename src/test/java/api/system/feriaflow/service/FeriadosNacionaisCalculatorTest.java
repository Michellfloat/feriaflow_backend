package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import api.system.feriaflow.service.FeriadosNacionaisCalculator.FeriadoNacional;

class FeriadosNacionaisCalculatorTest {

    @Test
    void pascoaEmAnosConhecidos() {
        assertThat(FeriadosNacionaisCalculator.pascoa(2024)).isEqualTo(LocalDate.of(2024, 3, 31));
        assertThat(FeriadosNacionaisCalculator.pascoa(2025)).isEqualTo(LocalDate.of(2025, 4, 20));
        assertThat(FeriadosNacionaisCalculator.pascoa(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(FeriadosNacionaisCalculator.pascoa(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
    }

    @Test
    void feriadosMoveisDe2026() {
        assertThat(FeriadosNacionaisCalculator.doAno(2026))
                .contains(new FeriadoNacional(LocalDate.of(2026, 2, 17), "Carnaval"),
                        new FeriadoNacional(LocalDate.of(2026, 4, 3), "Sexta-feira Santa"),
                        new FeriadoNacional(LocalDate.of(2026, 6, 4), "Corpus Christi"));
    }

    @Test
    void feriadosFixosEstaoPresentesEOrdenados() {
        var lista = FeriadosNacionaisCalculator.doAno(2026);
        assertThat(lista).extracting(FeriadoNacional::data).contains(
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 21), LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 9, 7), LocalDate.of(2026, 10, 12), LocalDate.of(2026, 11, 2),
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 12, 25));
        assertThat(lista).extracting(FeriadoNacional::data).isSorted();
    }

    @Test
    void consciÃªnciaNegraSoEFeriadoNacionalAPartirDe2024() {
        assertThat(FeriadosNacionaisCalculator.doAno(2023)).hasSize(12);
        assertThat(FeriadosNacionaisCalculator.doAno(2024)).hasSize(13);
    }
}