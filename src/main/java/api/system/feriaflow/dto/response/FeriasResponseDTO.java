package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

import api.system.feriaflow.model.enums.StatusFerias;

public record FeriasResponseDTO(
        Long id,
        Long usuarioId,
        String usuarioNome,
        Long setorId,
        LocalDate dataInicio,
        LocalDate dataFim,
        long dias,
        StatusFerias status,
        String motivoRejeicao,
        String decididoPorNome,
        LocalDateTime decididoEm,
        LocalDateTime criadoEm) {
}
