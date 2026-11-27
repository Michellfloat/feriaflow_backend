package api.system.feriaflow.mapper;

import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.model.SolicitacaoFerias;

public final class FeriasMapper {

    private FeriasMapper() {
    }

    public static FeriasResponseDTO toResponse(SolicitacaoFerias f) {
        return new FeriasResponseDTO(
                f.getId(),
                f.getUsuario().getId(),
                f.getUsuario().getNome(),
                f.getSetor().getId(),
                f.getDataInicio(),
                f.getDataFim(),
                f.totalDias(),
                f.getStatus(),
                f.getMotivoRejeicao(),
                f.getDecididoPor() != null ? f.getDecididoPor().getNome() : null,
                f.getDecididoEm(),
                f.getCriadoEm());
    }
}
