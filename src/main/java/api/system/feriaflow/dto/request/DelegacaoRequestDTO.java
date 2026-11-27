package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record DelegacaoRequestDTO(
        @NotNull(message = "O setor Ã© obrigatÃ³rio") Long setorId,
        @NotNull(message = "O substituto Ã© obrigatÃ³rio") Long substitutoId,
        @NotNull(message = "A data de inÃ­cio Ã© obrigatÃ³ria") LocalDate dataInicio,
        @NotNull(message = "A data de fim Ã© obrigatÃ³ria") LocalDate dataFim) {
}