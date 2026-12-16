package api.system.feriaflow.dto.response;

import java.util.List;

public record PainelRodizioSetorDTO(
        Long setorId,
        String setorNome,
        boolean podeGerenciar,
        List<CargoResponseDTO> cargos,
        List<CicloTitularDTO> ciclosPorTitular,
        List<FeriasRodizioItemDTO> feriasElegiveis,
        List<SubstituicaoRodizioResponseDTO> historico) {
}