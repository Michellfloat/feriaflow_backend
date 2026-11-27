package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

import api.system.feriaflow.model.enums.Perfil;

/** {@code foto} sÃ³ Ã© preenchida em /auth/me e no login (nas listagens vem nula para nÃ£o pesar a resposta). */
public record UsuarioResponseDTO(
        Long id,
        String nome,
        String email,
        Perfil perfil,
        Long setorId,
        String setorNome,
        Boolean ativo,
        LocalDate dataAdmissao,
        String foto,
        LocalDateTime criadoEm) {
}