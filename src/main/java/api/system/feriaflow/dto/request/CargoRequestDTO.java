package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CargoRequestDTO(
        @NotBlank(message = "O nome do cargo é obrigatório")
        @Size(max = 120, message = "O nome do cargo deve ter no máximo 120 caracteres")
        String nome,

        @NotBlank(message = "A sigla da classe/cargo é obrigatória")
        @Size(max = 20, message = "A sigla deve ter no máximo 20 caracteres")
        String sigla,

        @NotNull(message = "O nível hierárquico é obrigatório")
        @Min(value = 1, message = "O nível hierárquico deve ser maior ou igual a 1 (1 = mais alto)")
        Integer nivelHierarquico,

        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres")
        String descricao,

        Boolean ativo) {

    public CargoRequestDTO(String nome, String sigla, Integer nivelHierarquico, String descricao) {
        this(nome, sigla, nivelHierarquico, descricao, true);
    }
}