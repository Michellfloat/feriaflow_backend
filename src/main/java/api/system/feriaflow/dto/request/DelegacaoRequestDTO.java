package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record DelegacaoRequestDTO(
        @NotNull(message = "O setor é obrigatório") Long setorId,
        @NotNull(message = "O substituto é obrigatório") Long substitutoId,
        @NotNull(message = "A data de início é obrigatória") LocalDate dataInicio,
        @NotNull(message = "A data de fim é obrigatória") LocalDate dataFim) {
}