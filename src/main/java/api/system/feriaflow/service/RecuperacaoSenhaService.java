package api.system.feriaflow.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.request.RecuperarSenhaConfirmarRequestDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.TokenRecuperacaoSenha;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.notificacao.EmailCanal;
import api.system.feriaflow.repository.TokenRecuperacaoSenhaRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.security.ValidadorSenha;

@Service
public class RecuperacaoSenhaService {

    private static final Logger log = LoggerFactory.getLogger(RecuperacaoSenhaService.class);
    private static final int VALIDADE_MINUTOS = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UsuarioRepository usuarioRepository;
    private final TokenRecuperacaoSenhaRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailCanal emailCanal;
    private final AppProperties props;
    private final AuditoriaService auditoria;
    private final Clock clock;

    public RecuperacaoSenhaService(UsuarioRepository usuarioRepository,
            TokenRecuperacaoSenhaRepository tokenRepository, PasswordEncoder passwordEncoder,
            EmailCanal emailCanal, AppProperties props, AuditoriaService auditoria, Clock clock) {
        this.usuarioRepository = usuarioRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailCanal = emailCanal;
        this.props = props;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    /**
     * Gera token de uso único (validade de 30 min) e envia link por e-mail quando o usuário existe e está ativo.
     * Sempre conclui silenciosamente para evitar enumeração de contas cadastradas.
     */
    @Transactional
    public void solicitar(String emailInformado) {
        String email = emailInformado.trim().toLowerCase();
        Usuario usuario = usuarioRepository.findByEmailComSetor(email).orElse(null);

        if (usuario == null || !Boolean.TRUE.equals(usuario.getAtivo())) {
            auditoria.registrarEventoSeguranca(null, email, AcaoAuditoria.RECUPERACAO_SENHA_SOLICITADA,
                    "Usuario", null, "Solicitação para e-mail inexistente ou inativo (ignorada)");
            return;
        }

        LocalDateTime agora = LocalDateTime.now(clock);
        tokenRepository.invalidarAbertosDoUsuario(usuario.getId(), agora);

        String tokenEmClaro = gerarTokenAleatorio();
        TokenRecuperacaoSenha registro = TokenRecuperacaoSenha.builder()
                .usuario(usuario)
                .tokenHash(sha256(tokenEmClaro))
                .expiraEm(agora.plusMinutes(VALIDADE_MINUTOS))
                .ipSolicitacao(AuditoriaService.obterIpAtual())
                .criadoEm(agora)
                .build();
        tokenRepository.save(registro);

        String baseUrl = props.frontendUrl().replaceAll("/+$", "");
        String link = baseUrl + "/redefinir-senha?token=" + tokenEmClaro;

        String corpo = "Recebemos uma solicitação para redefinir a sua senha no FeriaFlow.\n\n"
                + "Acesse o link abaixo nos próximos " + VALIDADE_MINUTOS + " minutos para cadastrar uma nova senha:\n"
                + link + "\n\n"
                + "Se você não solicitou esta alteração, ignore este e-mail — sua senha atual permanece inalterada.";

        boolean enviado = emailCanal.enviarDireto(usuario.getEmail(), usuario.getNome(),
                "FeriaFlow — Redefinição de senha", corpo);
        if (!enviado) {
            log.warn("SMTP não configurado ou indisponível: e-mail de recuperação não enviado para usuarioId={}",
                    usuario.getId());
        }

        auditoria.registrar(UsuarioPrincipal.de(usuario), AcaoAuditoria.RECUPERACAO_SENHA_SOLICITADA,
                "Usuario", usuario.getId(), usuario.getSetor() != null ? usuario.getSetor().getId() : null,
                "Solicitação de recuperação de senha (emailEnviado=" + enviado + ")");
    }

    /** Valida o token de uso único, atualiza a senha, libera o primeiro acesso e retorna o ID do usuário. */
    @Transactional
    public Long confirmar(RecuperarSenhaConfirmarRequestDTO dto) {
        if (!dto.novaSenha().equals(dto.confirmarSenha())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "SENHAS_DIFERENTES",
                    "A confirmação da senha não confere.");
        }
        ValidadorSenha.validar(dto.novaSenha());

        LocalDateTime agora = LocalDateTime.now(clock);
        TokenRecuperacaoSenha token = tokenRepository.findByTokenHashComUsuario(sha256(dto.token().trim()))
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "TOKEN_INVALIDO",
                        "O link de recuperação é inválido ou já expirou. Solicite um novo."));

        if (token.getUsadoEm() != null || !token.getExpiraEm().isAfter(agora)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "TOKEN_EXPIRADO",
                    "O link de recuperação já foi utilizado ou expirou. Solicite um novo.");
        }

        Usuario usuario = token.getUsuario();
        if (!Boolean.TRUE.equals(usuario.getAtivo())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "USUARIO_INATIVO",
                    "Usuário inativo. Procure o RH da sua empresa.");
        }

        token.setUsadoEm(agora);
        usuario.setSenhaHash(passwordEncoder.encode(dto.novaSenha()));
        usuario.setDeveTrocarSenha(false);

        auditoria.registrar(UsuarioPrincipal.de(usuario), AcaoAuditoria.RECUPERACAO_SENHA_CONCLUIDA,
                "Usuario", usuario.getId(), usuario.getSetor() != null ? usuario.getSetor().getId() : null,
                "Senha redefinida por meio do link de recuperação");

        return usuario.getId();
    }

    private static String gerarTokenAleatorio() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256(String valor) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(valor.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }
}