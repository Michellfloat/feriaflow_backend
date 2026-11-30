package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FeriadoRequestDTO(
        @NotNull(message = "A data é obrigatória") LocalDate data,

        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 150, message = "O nome deve ter no máximo 150 caracteres")
        String nome,

        /** Repete todo ano no mesmo dia/mês (ex.: aniversário da cidade). */
        boolean recorrente) {
}