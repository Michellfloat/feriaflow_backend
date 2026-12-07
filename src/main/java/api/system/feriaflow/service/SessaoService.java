package api.system.feriaflow.service;

import org.springframework.stereotype.Service;

import api.system.feriaflow.dto.response.LoginResponseDTO;
import api.system.feriaflow.mapper.UsuarioMapper;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.security.JwtService;

/** Orquestra access token (curto, em memÃ³ria no front) + refresh token (cookie HttpOnly). */
@Service
public class SessaoService {

    /** {@code refresh} nulo = nÃ£o hÃ¡ cookie novo a enviar (corrida entre abas). */
    public record Resultado(LoginResponseDTO resposta, RefreshTokenService.Emitido refresh) {
    }

    private final RefreshTokenService tokens;
    private final JwtService jwtService;

    public SessaoService(RefreshTokenService tokens, JwtService jwtService) {
        this.tokens = tokens;
        this.jwtService = jwtService;
    }

    public RefreshTokenService.Emitido abrir(Long usuarioId, boolean lembrar, String userAgent) {
        return tokens.emitir(usuarioId, lembrar, userAgent);
    }

    // Sem @Transactional de propÃ³sito: rotacionar() tem a sua transaÃ§Ã£o (com noRollbackFor); uma transaÃ§Ã£o externa
    // marcaria rollback-only ao ver a exceÃ§Ã£o e desfaria a revogaÃ§Ã£o por reuso.
    public Resultado renovar(String refreshEmClaro) {
        RefreshTokenService.Rotacionado rot = tokens.rotacionar(refreshEmClaro);
        Usuario usuario = rot.usuario();
        JwtService.TokenEmitido acesso = jwtService.gerar(usuario);
        LoginResponseDTO resposta = new LoginResponseDTO(acesso.valor(), "Bearer", acesso.expiraEm(),
                UsuarioMapper.toResponseComFoto(usuario));
        return new Resultado(resposta, rot.novo());
    }

    public void encerrar(String refreshEmClaro) {
        tokens.revogarFamilia(refreshEmClaro);
    }

    public void revogarOutras(Long usuarioId, String refreshAtualEmClaro) {
        tokens.revogarOutras(usuarioId, refreshAtualEmClaro);
    }

    public void revogarTodas(Long usuarioId) {
        tokens.revogarTodas(usuarioId);
    }
}