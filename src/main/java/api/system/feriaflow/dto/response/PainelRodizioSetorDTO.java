package api.system.feriaflow.dto.response;

import java.util.List;

public record PainelRodizioSetorDTO(
        Long setorId,
        String setorNome,
        boolean podeGerenciar,
        List<CargoResponseDTO> cargos,
        List<QuorumCargoDTO> quoruns,
        List<CicloTitularDTO> ciclosPorTitular,
        List<FeriasRodizioItemDTO> feriasElegiveis,
        List<SubstituicaoRodizioResponseDTO> historico) {

    /** Retrocompatibilidade com chamadas anteriores à V7. */
    public PainelRodizioSetorDTO(Long setorId, String setorNome, boolean podeGerenciar,
            List<CargoResponseDTO> cargos, List<CicloTitularDTO> ciclosPorTitular,
            List<FeriasRodizioItemDTO> feriasElegiveis, List<SubstituicaoRodizioResponseDTO> historico) {
        this(setorId, setorNome, podeGerenciar, cargos, List.of(), ciclosPorTitular, feriasElegiveis, historico);
    }
}