package api.system.feriaflow.dto.request;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record AtualizarQuorumSetorRequestDTO(
        @NotEmpty(message = "Informe ao menos um cargo para configurar o quórum")
        @Valid
        List<ItemQuorumRequestDTO> itens) {

    public record ItemQuorumRequestDTO(
            @NotNull(message = "O cargo é obrigatório")
            Long cargoId,

            @NotNull(message = "O quórum mínimo é obrigatório")
            @Min(value = 0, message = "O quórum mínimo deve ser maior ou igual a 0")
            @Max(value = 1000, message = "O quórum mínimo deve ser no máximo 1000")
            Integer quorumMinimo) {
    }
}