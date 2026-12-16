package api.system.feriaflow.mapper;

import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.model.Usuario;

public final class UsuarioMapper {

    private UsuarioMapper() {
    }

    /** Sem foto (listagens). Requer o setor/cargo já carregados (fetch join) ou sessão aberta. */
    public static UsuarioResponseDTO toResponse(Usuario u) {
        return montar(u, false);
    }

    public static UsuarioResponseDTO toResponseComFoto(Usuario u) {
        return montar(u, true);
    }

    private static UsuarioResponseDTO montar(Usuario u, boolean comFoto) {
        return new UsuarioResponseDTO(
                u.getId(),
                u.getNome(),
                u.getEmail(),
                u.getPerfil(),
                u.getSetor() != null ? u.getSetor().getId() : null,
                u.getSetor() != null ? u.getSetor().getNome() : null,
                u.getCargo() != null ? u.getCargo().getId() : null,
                u.getCargo() != null ? u.getCargo().getNome() : null,
                u.getCargo() != null ? u.getCargo().getNivelHierarquico() : null,
                u.getAtivo(),
                u.getDataAdmissao(),
                comFoto ? u.getFoto() : null,
                u.getCriadoEm(),
                Boolean.TRUE.equals(u.getDeveTrocarSenha()));
    }
}