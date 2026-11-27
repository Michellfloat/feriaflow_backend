package api.system.feriaflow.dto.response;

import java.time.LocalDate;

public record DelegacaoResponseDTO(
        Long id,
        Long setorId,
        String setorNome,
        Long gestorId,
        String gestorNome,
        Long substitutoId,
        String substitutoNome,
        LocalDate dataInicio,
        LocalDate dataFim,
        boolean ativa,
        /** Ativa, dentro das datas e concedida pelo gestor atual do setor. */
        boolean vigente) {
}