package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.enums.StatusSubstituicao;

public record SubstituicaoRodizioResponseDTO(
        Long id,
        Long setorId,
        String setorNome,
        Long feriasId,
        Long titularId,
        String titularNome,
        String cargoTitularNome,
        String cargoTitularSigla,
        Integer cargoTitularNivel,
        Long substitutoId,
        String substitutoNome,
        String cargoSubstitutoNome,
        String cargoSubstitutoSigla,
        Integer cargoSubstitutoNivel,
        LocalDate dataInicio,
        LocalDate dataFim,
        Integer ciclo,
        StatusSubstituicao status,
        String observacao,
        String motivoCancelamento,
        LocalDateTime criadoEm) {

    public static SubstituicaoRodizioResponseDTO de(SubstituicaoRodizio s) {
        return new SubstituicaoRodizioResponseDTO(
                s.getId(),
                s.getSetor().getId(),
                s.getSetor().getNome(),
                s.getFerias().getId(),
                s.getTitular().getId(),
                s.getTitular().getNome(),
                s.getCargoTitular().getNome(),
                s.getCargoTitular().getSigla(),
                s.getCargoTitular().getNivelHierarquico(),
                s.getSubstituto().getId(),
                s.getSubstituto().getNome(),
                s.getCargoSubstituto().getNome(),
                s.getCargoSubstituto().getSigla(),
                s.getCargoSubstituto().getNivelHierarquico(),
                s.getDataInicio(),
                s.getDataFim(),
                s.getCiclo(),
                s.getStatus(),
                s.getObservacao(),
                s.getMotivoCancelamento(),
                s.getCriadoEm());
    }
}