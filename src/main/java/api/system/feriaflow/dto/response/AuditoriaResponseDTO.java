package api.system.feriaflow.dto.response;

import java.time.LocalDateTime;

import api.system.feriaflow.model.enums.AcaoAuditoria;

public record AuditoriaResponseDTO(
        Long id,
        LocalDateTime ocorridoEm,
        Long atorId,
        String atorNome,
        AcaoAuditoria acao,
        String entidade,
        Long entidadeId,
        Long setorId,
        String detalhes,
        String ipOrigem) {

    /** Retrocompatibilidade com chamadas anteriores à V6. */
    public AuditoriaResponseDTO(Long id, LocalDateTime ocorridoEm, Long atorId, String atorNome,
            AcaoAuditoria acao, String entidade, Long entidadeId, Long setorId, String detalhes) {
        this(id, ocorridoEm, atorId, atorNome, acao, entidade, entidadeId, setorId, detalhes, null);
    }
}