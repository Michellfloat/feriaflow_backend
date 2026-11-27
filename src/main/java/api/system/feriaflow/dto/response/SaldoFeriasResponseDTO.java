package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/** Saldo de fÃ©rias por perÃ­odo aquisitivo (CLT), na data de referÃªncia informada. */
public record SaldoFeriasResponseDTO(
        boolean cltHabilitada,
        LocalDate dataAdmissao,
        LocalDate referencia,
        /** Primeira data em que serÃ¡ possÃ­vel iniciar fÃ©rias (12 meses apÃ³s a admissÃ£o). */
        LocalDate primeiraDataPermitida,
        List<PeriodoSaldo> periodos) {

    public record PeriodoSaldo(
            LocalDate inicio,
            LocalDate fim,
            LocalDate concessivoFim,
            int direitoDias,
            int aprovados,
            int pendentes,
            int saldo,
            int fracoes,
            /** Prazo concessivo vencido com saldo ainda nÃ£o solicitado. */
            boolean vencido) {
    }
}