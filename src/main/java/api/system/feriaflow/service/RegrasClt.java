package api.system.feriaflow.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Regras da CLT (art. 130 a 134) em funÃ§Ãµes puras, sem banco nem Spring: fÃ¡ceis de testar.
 *
 * - Direito: 30 dias corridos a cada perÃ­odo aquisitivo de 12 meses completos (a partir da admissÃ£o).
 * - Fracionamento: atÃ© 3 perÃ­odos; um deles com no mÃ­nimo 14 dias e nenhum com menos de 5.
 * - Vedado iniciar as fÃ©rias nos 2 dias que antecedem feriado ou dia de repouso (aqui: sÃ¡bado/domingo).
 */
public final class RegrasClt {

    public static final int DIAS_POR_PERIODO = 30;
    public static final int MIN_DIAS_FRACAO = 5;
    public static final int MIN_DIAS_FRACAO_LONGA = 14;
    public static final int MAX_FRACOES = 3;

    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record PeriodoAquisitivo(LocalDate inicio, LocalDate fim) {
        /** Fim do perÃ­odo concessivo: as fÃ©rias devem ser concedidas atÃ© 12 meses apÃ³s o tÃ©rmino do aquisitivo. */
        public LocalDate concessivoFim() {
            return fim.plusYears(1);
        }
    }

    public record Violacao(String codigo, String mensagem) {
    }

    private RegrasClt() {
    }

    /**
     * PerÃ­odos aquisitivos jÃ¡ COMPLETOS antes de {@code referencia} (tÃ©rmino estritamente anterior Ã  data).
     * AdmissÃ£o em 10/03/2024 â†’ 1Âº perÃ­odo 10/03/2024â€“09/03/2025, completo para quem inicia fÃ©rias em 10/03/2025.
     */
    public static List<PeriodoAquisitivo> periodosCompletos(LocalDate admissao, LocalDate referencia) {
        List<PeriodoAquisitivo> periodos = new ArrayList<>();
        for (int n = 0; n < 80; n++) {
            LocalDate inicio = admissao.plusYears(n);
            LocalDate fim = admissao.plusYears(n + 1L).minusDays(1);
            if (!fim.isBefore(referencia)) {
                break;
            }
            periodos.add(new PeriodoAquisitivo(inicio, fim));
        }
        return periodos;
    }

    /** Primeira data em que o colaborador pode iniciar fÃ©rias (12 meses apÃ³s a admissÃ£o). */
    public static LocalDate primeiraDataPermitida(LocalDate admissao) {
        return admissao.plusYears(1);
    }

    /** Primeiro perÃ­odo, na ordem cronolÃ³gica, em que o pedido cabe no saldo restante. */
    public static Optional<PeriodoAquisitivo> primeiroComSaldo(List<PeriodoAquisitivo> completos,
            Map<LocalDate, Integer> usadoPorPeriodo, int dias) {
        for (PeriodoAquisitivo p : completos) {
            int usado = usadoPorPeriodo.getOrDefault(p.inicio(), 0);
            if (DIAS_POR_PERIODO - usado >= dias) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /**
     * Valida o novo perÃ­odo ({@code novoDias}) contra os jÃ¡ solicitados no mesmo perÃ­odo aquisitivo.
     * Garante tambÃ©m que ainda seja POSSÃVEL cumprir a regra do perÃ­odo de 14 dias com o saldo que restar.
     */
    public static Optional<Violacao> validarFracionamento(List<Integer> existentes, int novoDias) {
        if (novoDias < MIN_DIAS_FRACAO) {
            return Optional.of(new Violacao("FRACAO_MINIMA",
                    "Nenhum perÃ­odo de fÃ©rias pode ter menos de " + MIN_DIAS_FRACAO + " dias."));
        }
        int quantidade = existentes.size() + 1;
        if (quantidade > MAX_FRACOES) {
            return Optional.of(new Violacao("FRACOES_EXCEDIDAS",
                    "As fÃ©rias de um perÃ­odo aquisitivo podem ser divididas em no mÃ¡ximo " + MAX_FRACOES
                            + " perÃ­odos."));
        }
        int total = existentes.stream().mapToInt(Integer::intValue).sum() + novoDias;
        if (total > DIAS_POR_PERIODO) {
            return Optional.of(new Violacao("SALDO_INSUFICIENTE",
                    "O total de fÃ©rias do perÃ­odo aquisitivo nÃ£o pode passar de " + DIAS_POR_PERIODO + " dias."));
        }
        boolean temLonga = novoDias >= MIN_DIAS_FRACAO_LONGA
                || existentes.stream().anyMatch(d -> d >= MIN_DIAS_FRACAO_LONGA);
        int restante = DIAS_POR_PERIODO - total;
        if (!temLonga && (quantidade >= MAX_FRACOES || restante < MIN_DIAS_FRACAO_LONGA)) {
            return Optional.of(new Violacao("PERIODO_MINIMO_14",
                    "Um dos perÃ­odos precisa ter ao menos " + MIN_DIAS_FRACAO_LONGA
                            + " dias. Com este pedido, o saldo restante (" + restante
                            + " dias) nÃ£o permitiria cumprir essa regra."));
        }
        return Optional.empty();
    }

    /** Bloqueia inÃ­cio de fÃ©rias em sÃ¡bado/domingo/feriado ou nos 2 dias que os antecedem. */
    public static Optional<Violacao> validarInicio(LocalDate inicio, Set<LocalDate> feriados) {
        for (int k = 0; k <= 2; k++) {
            LocalDate d = inicio.plusDays(k);
            boolean feriado = feriados.contains(d);
            boolean fimDeSemana = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (feriado || fimDeSemana) {
                String motivo = feriado ? "feriado" : "fim de semana";
                String mensagem = k == 0
                        ? "As fÃ©rias nÃ£o podem comeÃ§ar em " + motivo + " (" + d.format(DATA_BR) + ")."
                        : "As fÃ©rias nÃ£o podem comeÃ§ar nos 2 dias que antecedem " + motivo + " ("
                                + d.format(DATA_BR) + "). Escolha outra data de inÃ­cio.";
                return Optional.of(new Violacao("INICIO_VEDADO", mensagem));
            }
        }
        return Optional.empty();
    }
}