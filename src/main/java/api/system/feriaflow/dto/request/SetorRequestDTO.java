package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SetorRequestDTO(
        @NotBlank(message = "O nome do setor é obrigatório")
        @Size(max = 100, message = "O nome deve ter no máximo 100 caracteres")
        String nome,

        @NotNull(message = "O limite simultâneo é obrigatório")
        @Min(value = 1, message = "O limite simultâneo deve ser no mínimo 1")
        @Max(value = 1000, message = "O limite simultâneo deve ser no máximo 1000")
        Integer limiteSimultaneo) {
}
