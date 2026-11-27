package api.system.feriaflow.mapper;

import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.model.Usuario;

public final class UsuarioMapper {

    private UsuarioMapper() {
    }

    /** Sem foto (listagens). Requer o setor jÃ¡ carregado (fetch join/entity graph) ou sessÃ£o aberta. */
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
                u.getAtivo(),
                u.getDataAdmissao(),
                comFoto ? u.getFoto() : null,
                u.getCriadoEm());
    }
}