package api.system.feriaflow.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.UsuarioRepository;

/**
 * Cria o primeiro ADMIN quando o banco está vazio, a partir de variáveis de ambiente.
 * Em produção (seed desabilitado), exige troca de senha no primeiro acesso.
 */
@Order(1)
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final boolean seedHabilitado;

    @Autowired
    public AdminBootstrapRunner(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
            AppProperties props, @Value("${app.seed.habilitado:false}") boolean seedHabilitado) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
        this.seedHabilitado = seedHabilitado;
    }

    /** Retrocompatibilidade com testes que instanciam o runner sem o parâmetro seedHabilitado. */
    public AdminBootstrapRunner(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
            AppProperties props) {
        this(usuarioRepository, passwordEncoder, props, false);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (usuarioRepository.count() > 0) {
            return;
        }
        AppProperties.BootstrapAdmin cfg = props.bootstrapAdmin();
        if (cfg.email().isBlank() || cfg.senha().isBlank()) {
            log.warn("Nenhum usuário cadastrado e BOOTSTRAP_ADMIN_EMAIL/BOOTSTRAP_ADMIN_SENHA não definidos: "
                    + "não será possível fazer login até que um ADMIN exista.");
            return;
        }
        if (cfg.senha().length() < 8) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_SENHA deve ter ao menos 8 caracteres.");
        }
        boolean exigirTroca = !seedHabilitado;
        Usuario admin = Usuario.builder()
                .nome(cfg.nome())
                .email(cfg.email().trim().toLowerCase())
                .senhaHash(passwordEncoder.encode(cfg.senha()))
                .perfil(Perfil.ADMIN)
                .deveTrocarSenha(exigirTroca)
                .build();
        usuarioRepository.save(admin);
        log.info("ADMIN inicial criado: {} (primeiroAcessoPendente={})", admin.getEmail(), exigirTroca);
    }
}