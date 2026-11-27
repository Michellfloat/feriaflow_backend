package api.system.feriaflow.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FeriadoRequestDTO(
        @NotNull(message = "A data Ã© obrigatÃ³ria") LocalDate data,

        @NotBlank(message = "O nome Ã© obrigatÃ³rio")
        @Size(max = 150, message = "O nome deve ter no mÃ¡ximo 150 caracteres")
        String nome,

        /** Repete todo ano no mesmo dia/mÃªs (ex.: aniversÃ¡rio da cidade). */
        boolean recorrente) {
}