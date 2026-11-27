package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PerfilUpdateRequestDTO(
        @NotBlank(message = "O nome Ã© obrigatÃ³rio")
        @Size(min = 2, max = 150, message = "O nome deve ter entre 2 e 150 caracteres")
        String nome) {
}