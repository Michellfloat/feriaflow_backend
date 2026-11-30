package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Uma linha do relatório mensal de férias aprovadas (contabilidade/RH). */
public record LinhaRelatorioFeriasDTO(
        String colaborador,
        String email,
        String setor,
        LocalDate inicio,
        LocalDate fim,
        long diasTotais,
        long diasNoMes,
        String aprovadoPor,
        LocalDateTime aprovadoEm) {
}