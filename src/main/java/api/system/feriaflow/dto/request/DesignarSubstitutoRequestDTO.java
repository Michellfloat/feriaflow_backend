package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DesignarSubstitutoRequestDTO(
        @NotNull(message = "O período de férias do titular é obrigatório")
        Long feriasId,

        @NotNull(message = "O servidor substituto é obrigatório")
        Long substitutoId,

        @Size(max = 300, message = "A observação deve ter no máximo 300 caracteres")
        String observacao) {
}