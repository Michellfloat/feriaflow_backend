package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RecuperarSenhaConfirmarRequestDTO(
        @NotBlank(message = "Token de recuperação obrigatório.")
        @Size(max = 200)
        String token,

        @NotBlank(message = "Informe a nova senha.")
        @Size(min = 8, max = 128, message = "A senha deve ter entre 8 e 128 caracteres.")
        String novaSenha,

        @NotBlank(message = "Confirme a nova senha.")
        String confirmarSenha) {
}