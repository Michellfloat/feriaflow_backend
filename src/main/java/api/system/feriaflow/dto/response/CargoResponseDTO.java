package api.system.feriaflow.dto.response;

import api.system.feriaflow.model.Cargo;

public record CargoResponseDTO(
        Long id,
        String nome,
        String sigla,
        Integer nivelHierarquico,
        String descricao,
        Boolean ativo) {

    public static CargoResponseDTO de(Cargo c) {
        if (c == null) {
            return null;
        }
        return new CargoResponseDTO(
                c.getId(),
                c.getNome(),
                c.getSigla(),
                c.getNivelHierarquico(),
                c.getDescricao(),
                c.getAtivo());
    }
}