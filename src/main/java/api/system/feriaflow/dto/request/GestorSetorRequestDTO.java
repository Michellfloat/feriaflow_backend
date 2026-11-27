package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotNull;

public record GestorSetorRequestDTO(
        @NotNull(message = "O gestor é obrigatório") Long gestorId) {
}
