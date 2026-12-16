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
        LocalDateTime criadoEm,
        String cargoNome,
        String alertaQuorum) {

    /** Retrocompatibilidade com chamadas anteriores à V7. */
    public FeriasResponseDTO(Long id, Long usuarioId, String usuarioNome, Long setorId,
            LocalDate dataInicio, LocalDate dataFim, long dias, StatusFerias status,
            String motivoRejeicao, String decididoPorNome, LocalDateTime decididoEm, LocalDateTime criadoEm) {
        this(id, usuarioId, usuarioNome, setorId, dataInicio, dataFim, dias, status,
                motivoRejeicao, decididoPorNome, decididoEm, criadoEm, null, null);
    }
}