package api.system.feriaflow.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Optional;

/**
 * Cálculo puro (sem banco) de quantas pessoas estão fora em cada dia.
 *
 * A checagem do limite é feita POR DIA, e não "por número de pedidos que se sobrepõem": com limite 2, os pedidos
 * A (1–5) e B (6–10) sobrepõem-se a um novo pedido (1–10), mas nunca há mais de 1 pessoa fora no mesmo dia,
 * então o novo pedido é válido.
 */
public final class OcupacaoCalculator {

    private static final long MAX_DIAS_JANELA = 3700; // ~10 anos: apenas proteção contra uso indevido

    public record Periodo(LocalDate inicio, LocalDate fim) {
    }

    private OcupacaoCalculator() {
    }

    /** Posição i = nº de períodos que cobrem o dia (inicio + i), considerando só a janela [inicio, fim]. */
    public static int[] contagemPorDia(LocalDate inicio, LocalDate fim, Collection<Periodo> periodos) {
        long total = ChronoUnit.DAYS.between(inicio, fim) + 1;
        if (total < 1 || total > MAX_DIAS_JANELA) {
            throw new IllegalArgumentException("Janela de datas inválida: " + inicio + " a " + fim);
        }
        int[] contagem = new int[(int) total];
        for (Periodo p : periodos) {
            LocalDate de = p.inicio().isAfter(inicio) ? p.inicio() : inicio;
            LocalDate ate = p.fim().isBefore(fim) ? p.fim() : fim;
            for (LocalDate d = de; !d.isAfter(ate); d = d.plusDays(1)) {
                contagem[(int) ChronoUnit.DAYS.between(inicio, d)]++;
            }
        }
        return contagem;
    }

    /**
     * Primeiro dia da janela em que não há vaga, isto é, onde já existem {@code limite} ou mais pessoas fora
     * (somar mais uma ultrapassaria o limite). Vazio quando há vaga em todos os dias.
     */
    public static Optional<LocalDate> primeiroDiaSemVaga(LocalDate inicio, LocalDate fim,
            Collection<Periodo> aprovados, int limite) {
        int[] contagem = contagemPorDia(inicio, fim, aprovados);
        for (int i = 0; i < contagem.length; i++) {
            if (contagem[i] >= limite) {
                return Optional.of(inicio.plusDays(i));
            }
        }
        return Optional.empty();
    }
}
