package api.system.feriaflow.mapper;

import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.model.SolicitacaoFerias;

public final class FeriasMapper {

    private FeriasMapper() {
    }

    public static FeriasResponseDTO toResponse(SolicitacaoFerias f) {
        return toResponse(f, null, null);
    }

    public static FeriasResponseDTO toResponse(SolicitacaoFerias f, String alertaQuorum) {
        return toResponse(f, alertaQuorum, null);
    }

    public static FeriasResponseDTO toResponse(SolicitacaoFerias f, String alertaQuorum, String alertaConcorrencia) {
        String cargoNome = (f.getUsuario() != null && f.getUsuario().getCargo() != null)
                ? f.getUsuario().getCargo().getNome()
                : null;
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
                f.getCriadoEm(),
                cargoNome,
                alertaQuorum,
                alertaConcorrencia,
                f.getMotivoCancelamento(),
                f.getCanceladoPor() != null ? f.getCanceladoPor().getNome() : null,
                f.getCanceladoEm());
    }
}