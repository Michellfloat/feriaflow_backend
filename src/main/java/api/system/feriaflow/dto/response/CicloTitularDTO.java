package api.system.feriaflow.dto.response;

import java.util.List;

/** Estado atual da fila de rodízio para cada titular com cargo hierárquico no setor. */
public record CicloTitularDTO(
        Long titularId,
        String titularNome,
        String cargoNome,
        String cargoSigla,
        Integer cargoNivel,
        Integer cicloAtual,
        int totalElegiveis,
        int assumiramNoCiclo,
        List<ElegivelRodizioDTO> elegiveis) {
}