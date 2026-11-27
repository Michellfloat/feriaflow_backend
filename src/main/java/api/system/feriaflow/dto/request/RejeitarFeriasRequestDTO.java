package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejeitarFeriasRequestDTO(
        @NotBlank(message = "A justificativa da rejeição é obrigatória")
        @Size(max = 500, message = "A justificativa deve ter no máximo 500 caracteres")
        String motivo) {
}
