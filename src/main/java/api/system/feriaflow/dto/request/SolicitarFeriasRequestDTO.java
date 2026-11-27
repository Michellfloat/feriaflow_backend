package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record SolicitarFeriasRequestDTO(
        @NotNull(message = "A data de início é obrigatória") LocalDate dataInicio,
        @NotNull(message = "A data de fim é obrigatória") LocalDate dataFim) {
}
