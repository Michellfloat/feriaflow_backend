package api.system.feriaflow.service;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.request.AlterarSenhaRequestDTO;
import api.system.feriaflow.dto.request.LoginRequestDTO;
import api.system.feriaflow.dto.request.PerfilUpdateRequestDTO;
import api.system.feriaflow.dto.request.RegistroRequestDTO;
import api.system.feriaflow.dto.response.AuthConfigResponseDTO;
import api.system.feriaflow.dto.response.LoginResponseDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.mapper.UsuarioMapper;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.JwtService;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /** Data URI de imagem aceita como foto de perfil. */
    private static final Pattern FOTO = Pattern.compile("^data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/]+={0,2}$");
    private static final int FOTO_MAX_CARACTERES = 300_000; // ~220 KB de imagem; o front reduz para ~256 px

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties props;
    private final AuditoriaService auditoria;
    /** Usado para gastar o mesmo tempo de BCrypt quando o e-mail nÃ£o existe (evita enumeraÃ§Ã£o por timing). */
    private final String hashFalso;

    public AuthService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
            AppProperties props, AuditoriaService auditoria) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.props = props;
        this.auditoria = auditoria;
        this.hashFalso = passwordEncoder.encode("senha-inexistente-para-timing");
    }

    public AuthConfigResponseDTO config() {
        return new AuthConfigResponseDTO(props.registroPublico().habilitado());
    }

    @Transactional(readOnly = true)
    public LoginResponseDTO login(LoginRequestDTO dto) {
        Usuario usuario = usuarioRepository.findByEmailComSetor(dto.email().trim()).orElse(null);

        String hash = usuario != null ? usuario.getSenhaHash() : hashFalso;
        boolean senhaConfere = passwordEncoder.matches(dto.senha(), hash);

        // Mesma mensagem para e-mail inexistente, senha errada e usuÃ¡rio inativo.
        if (usuario == null || !senhaConfere || !Boolean.TRUE.equals(usuario.getAtivo())) {
            log.warn("Falha de login para o e-mail informado");
            throw new BadCredentialsException("E-mail ou senha invÃ¡lidos.");
        }
        return respostaDeLogin(usuario);
    }

    /**
     * Cadastro pÃºblico. Cria SEMPRE um COLABORADOR sem setor e sem data de admissÃ£o: nÃ£o consegue solicitar fÃ©rias
     * atÃ© o RH vinculÃ¡-lo a um setor, de modo que o auto-cadastro nÃ£o concede nenhum acesso a dados de terceiros.
     */
    @Transactional
    public LoginResponseDTO registrar(RegistroRequestDTO dto) {
        if (!props.registroPublico().habilitado()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "REGISTRO_DESABILITADO",
                    "O cadastro pÃºblico estÃ¡ desabilitado. Solicite o seu acesso ao RH.");
        }
        if (!dto.senha().equals(dto.confirmarSenha())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "SENHAS_DIFERENTES",
                    "A confirmaÃ§Ã£o da senha nÃ£o confere.");
        }
        String email = dto.email().trim().toLowerCase();
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw BusinessException.conflito("EMAIL_DUPLICADO", "JÃ¡ existe um usuÃ¡rio com o e-mail: " + email);
        }
        Usuario salvo = usuarioRepository.save(Usuario.builder()
                .nome(dto.nome().trim())
                .email(email)
                .senhaHash(passwordEncoder.encode(dto.senha()))
                .perfil(Perfil.COLABORADOR)
                .build());
        auditoria.registrar(null, AcaoAuditoria.USUARIO_REGISTRADO, "Usuario", salvo.getId(), null,
                salvo.getNome() + " <" + salvo.getEmail() + "> (cadastro pÃºblico)");
        return respostaDeLogin(salvo);
    }

    @Transactional(readOnly = true)
    public UsuarioResponseDTO me(Long usuarioId) {
        return UsuarioMapper.toResponseComFoto(carregar(usuarioId));
    }

    @Transactional
    public UsuarioResponseDTO atualizarPerfil(Long usuarioId, PerfilUpdateRequestDTO dto) {
        Usuario usuario = carregar(usuarioId);
        usuario.setNome(dto.nome().trim());
        return UsuarioMapper.toResponseComFoto(usuario);
    }

    @Transactional
    public UsuarioResponseDTO definirFoto(Long usuarioId, String foto) {
        if (foto.length() > FOTO_MAX_CARACTERES || !FOTO.matcher(foto).matches()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "FOTO_INVALIDA",
                    "Envie uma imagem PNG, JPEG ou WebP de atÃ© ~200 KB.");
        }
        Usuario usuario = carregar(usuarioId);
        usuario.setFoto(foto);
        return UsuarioMapper.toResponseComFoto(usuario);
    }

    @Transactional
    public UsuarioResponseDTO removerFoto(Long usuarioId) {
        Usuario usuario = carregar(usuarioId);
        usuario.setFoto(null);
        return UsuarioMapper.toResponseComFoto(usuario);
    }

    @Transactional
    public void alterarSenha(Long usuarioId, AlterarSenhaRequestDTO dto) {
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("UsuÃ¡rio nÃ£o encontrado."));
        if (!passwordEncoder.matches(dto.senhaAtual(), usuario.getSenhaHash())) {
            throw new BusinessException("A senha atual estÃ¡ incorreta.");
        }
        usuario.setSenhaHash(passwordEncoder.encode(dto.novaSenha()));
    }

    private LoginResponseDTO respostaDeLogin(Usuario usuario) {
        JwtService.TokenEmitido token = jwtService.gerar(usuario);
        return new LoginResponseDTO(token.valor(), "Bearer", token.expiraEm(),
                UsuarioMapper.toResponseComFoto(usuario));
    }

    private Usuario carregar(Long usuarioId) {
        return usuarioRepository.findByIdComSetor(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("UsuÃ¡rio nÃ£o encontrado."));
    }
}