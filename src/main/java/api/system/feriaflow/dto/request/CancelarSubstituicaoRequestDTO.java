package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelarSubstituicaoRequestDTO(
        @NotBlank(message = "O motivo do cancelamento é obrigatório")
        @Size(max = 300, message = "O motivo deve ter no máximo 300 caracteres")
        String motivo) {
}