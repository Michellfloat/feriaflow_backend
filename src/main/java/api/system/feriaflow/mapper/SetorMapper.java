package api.system.feriaflow.mapper;

import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.response.SetorResponseDTO;
import api.system.feriaflow.model.Setor;

public final class SetorMapper {
    
    private SetorMapper() {}

    public static Setor toEntity(SetorRequestDTO dto) {
        return Setor.builder()
                .nome(dto.nome().trim())
                .limiteSimultaneo(dto.limiteSimultaneo())
                .build();
    }

    public static SetorResponseDTO toResponse(Setor setor) {
        Long gestorId = setor.getGestor() != null ? setor.getGestor().getId() : null;
        String gestorNome = setor.getGestor() != null ? setor.getGestor().getNome() : null;

        return new SetorResponseDTO(
                setor.getId(),
                setor.getNome(),
                setor.getLimiteSimultaneo(),
                gestorId,
                gestorNome,
                setor.getCriadoEm()
        );
    }
    
}
