package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.util.List;

/** Período de férias aprovadas de um titular elegível a substituição no rodízio do setor. */
public record FeriasRodizioItemDTO(
        Long feriasId,
        Long titularId,
        String titularNome,
        String cargoTitularNome,
        String cargoTitularSigla,
        Integer cargoTitularNivel,
        LocalDate dataInicio,
        LocalDate dataFim,
        Integer dias,
        Integer cicloAtualTitular,
        SubstituicaoRodizioResponseDTO substituicaoAtiva,
        List<ElegivelRodizioDTO> candidatos) {
}