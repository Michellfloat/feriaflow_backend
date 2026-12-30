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
        String alertaQuorum,
        String alertaConcorrencia,
        String motivoCancelamento,
        String canceladoPorNome,
        LocalDateTime canceladoEm) {

    /** Retrocompatibilidade com chamadas da P1–P4. */
    public FeriasResponseDTO(Long id, Long usuarioId, String usuarioNome, Long setorId,
            LocalDate dataInicio, LocalDate dataFim, long dias, StatusFerias status,
            String motivoRejeicao, String decididoPorNome, LocalDateTime decididoEm, LocalDateTime criadoEm,
            String cargoNome, String alertaQuorum, String alertaConcorrencia) {
        this(id, usuarioId, usuarioNome, setorId, dataInicio, dataFim, dias, status,
                motivoRejeicao, decididoPorNome, decididoEm, criadoEm, cargoNome, alertaQuorum, alertaConcorrencia,
                null, null, null);
    }

    /** Retrocompatibilidade com chamadas da V7/P1. */
    public FeriasResponseDTO(Long id, Long usuarioId, String usuarioNome, Long setorId,
            LocalDate dataInicio, LocalDate dataFim, long dias, StatusFerias status,
            String motivoRejeicao, String decididoPorNome, LocalDateTime decididoEm, LocalDateTime criadoEm,
            String cargoNome, String alertaQuorum) {
        this(id, usuarioId, usuarioNome, setorId, dataInicio, dataFim, dias, status,
                motivoRejeicao, decididoPorNome, decididoEm, criadoEm, cargoNome, alertaQuorum, null,
                null, null, null);
    }

    /** Retrocompatibilidade com chamadas anteriores à V7. */
    public FeriasResponseDTO(Long id, Long usuarioId, String usuarioNome, Long setorId,
            LocalDate dataInicio, LocalDate dataFim, long dias, StatusFerias status,
            String motivoRejeicao, String decididoPorNome, LocalDateTime decididoEm, LocalDateTime criadoEm) {
        this(id, usuarioId, usuarioNome, setorId, dataInicio, dataFim, dias, status,
                motivoRejeicao, decididoPorNome, decididoEm, criadoEm, null, null, null,
                null, null, null);
    }
}