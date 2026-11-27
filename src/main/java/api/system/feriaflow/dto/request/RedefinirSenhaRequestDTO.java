package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import api.system.feriaflow.validation.SenhaForte;
import jakarta.validation.constraints.Size;

public record RedefinirSenhaRequestDTO(
        @NotBlank(message = "A nova senha é obrigatória")
        @Size(min = 8, max = 72, message = "A nova senha deve ter entre 8 e 72 caracteres")
        @SenhaForte
        String novaSenha) {
}
