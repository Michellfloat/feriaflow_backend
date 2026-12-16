package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EsqueciSenhaRequestDTO(
        @NotBlank(message = "Informe o e-mail cadastrado.")
        @Email(message = "Informe um e-mail válido.")
        @Size(max = 150)
        String email) {
}