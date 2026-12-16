package api.system.feriaflow.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

import api.system.feriaflow.model.enums.Perfil;

/** {@code foto} só é preenchida em /auth/me e no login (nas listagens vem nula para não pesar a resposta). */
public record UsuarioResponseDTO(
        Long id,
        String nome,
        String email,
        Perfil perfil,
        Long setorId,
        String setorNome,
        Long cargoId,
        String cargoNome,
        Integer cargoNivel,
        Boolean ativo,
        LocalDate dataAdmissao,
        String foto,
        LocalDateTime criadoEm,
        Boolean deveTrocarSenha) {

    /** Retrocompatibilidade com chamadas anteriores à V6 (sem deveTrocarSenha). */
    public UsuarioResponseDTO(Long id, String nome, String email, Perfil perfil, Long setorId, String setorNome,
            Long cargoId, String cargoNome, Integer cargoNivel, Boolean ativo, LocalDate dataAdmissao,
            String foto, LocalDateTime criadoEm) {
        this(id, nome, email, perfil, setorId, setorNome, cargoId, cargoNome, cargoNivel, ativo, dataAdmissao,
                foto, criadoEm, false);
    }

    /** Retrocompatibilidade com chamadas anteriores à V5 (sem cargo). */
    public UsuarioResponseDTO(Long id, String nome, String email, Perfil perfil, Long setorId, String setorNome,
            Boolean ativo, LocalDate dataAdmissao, String foto, LocalDateTime criadoEm) {
        this(id, nome, email, perfil, setorId, setorNome, null, null, null, ativo, dataAdmissao, foto, criadoEm, false);
    }
}