package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/** Saldo de férias por período aquisitivo (CLT), na data de referência informada. */
public record SaldoFeriasResponseDTO(
        boolean cltHabilitada,
        LocalDate dataAdmissao,
        LocalDate referencia,
        /** Primeira data em que será possível iniciar férias (12 meses após a admissão). */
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
            /** Prazo concessivo vencido com saldo ainda não solicitado. */
            boolean vencido) {
    }
}