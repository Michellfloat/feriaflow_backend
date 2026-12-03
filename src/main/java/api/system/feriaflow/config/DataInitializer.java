package api.system.feriaflow.config;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import api.system.feriaflow.dto.request.GestorSetorRequestDTO;
import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.request.UsuarioCreateRequestDTO;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.service.SetorService;
import api.system.feriaflow.service.UsuarioService;
import api.system.feriaflow.validation.SenhaForteValidator;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Cria dados de TESTE: 4 setores e 9 usuários (3 ADMIN, 3 GESTOR, 3 COLABORADOR) prontos para exercitar todas as
 * regras do sistema (perfis, limite do setor, CLT, delegação, auditoria, relatórios).
 *
 * <ul>
 *   <li><b>Desligado por padrão</b>: só roda com {@code app.seed.habilitado=true} (variável SEED_HABILITADO;
 *       o perfil {@code local} já liga). Recusa-se a rodar em perfil {@code prod}/{@code production}.</li>
 *   <li><b>Idempotente</b>: usuários e setores que já existem (por e-mail / nome) são reaproveitados.</li>
 *   <li><b>Mesmas regras do sistema</b>: tudo é criado pelos serviços de domínio (auditoria incluída) a partir
 *       dos mesmos DTOs da API, e cada DTO é validado com Bean Validation (senha forte, e-mail, admissão não
 *       futura...). Se um dado de seed violar uma regra, a aplicação não sobe: o erro aparece na hora.</li>
 *   <li>Senha de todos: {@code app.seed.senha} (padrão {@value #SENHA_PADRAO}).</li>
 * </ul>
 */
@Component
@Order(100) // depois do AdminBootstrapRunner (@Order(1))
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    static final String SENHA_PADRAO = "Ferias@2026";

    /** Setor de teste: limite de pessoas de férias ao mesmo tempo. */
    record SeedSetor(String nome, int limite) {
    }

    /**
     * Usuário de teste. {@code setor} é o nome do setor (ou nulo). {@code gestorDoSetor}: vira o gestor titular
     * do seu setor.
     */
    record SeedUsuario(String nome, String email, Perfil perfil, String setor, LocalDate admissao,
            boolean gestorDoSetor) {
    }

    static List<SeedSetor> setores() {
        return List.of(
                new SeedSetor("Tecnologia", 2),
                new SeedSetor("Financeiro", 1),
                new SeedSetor("Operações", 2),
                // Sem gestor de propósito: só um ADMIN decide os pedidos deste setor (e a admin dele precisa de outro ADMIN)
                new SeedSetor("Recursos Humanos", 1));
    }

    /**
     * 3 por perfil. Datas de admissão pensadas para exercitar a CLT:
     * Ana (vários períodos aquisitivos), Bruno (exatamente 1 período completo), Camila (menos de 12 meses:
     * ainda NãO pode pedir férias).
     */
    static List<SeedUsuario> usuarios(LocalDate hoje) {
        return List.of(
                // ---- ADMIN (RH / Diretoria)
                new SeedUsuario("Helena Duarte", "helena.admin@feriaflow.local", Perfil.ADMIN, "Recursos Humanos",
                        LocalDate.of(2019, 8, 12), false),
                new SeedUsuario("Ricardo Menezes", "ricardo.admin@feriaflow.local", Perfil.ADMIN, null,
                        LocalDate.of(2018, 2, 5), false),
                new SeedUsuario("Paula Siqueira", "paula.admin@feriaflow.local", Perfil.ADMIN, null,
                        LocalDate.of(2020, 11, 23), false),
                // ---- GESTOR (um por setor)
                new SeedUsuario("Gustavo Almeida", "gustavo.gestor@feriaflow.local", Perfil.GESTOR, "Tecnologia",
                        LocalDate.of(2019, 4, 1), true),
                new SeedUsuario("Marina Teixeira", "marina.gestor@feriaflow.local", Perfil.GESTOR, "Financeiro",
                        LocalDate.of(2020, 9, 14), true),
                new SeedUsuario("Carlos Eduardo Lima", "carlos.gestor@feriaflow.local", Perfil.GESTOR, "Operações",
                        LocalDate.of(2021, 1, 18), true),
                // ---- COLABORADOR
                new SeedUsuario("Ana Beatriz Souza", "ana.colaboradora@feriaflow.local", Perfil.COLABORADOR,
                        "Tecnologia", LocalDate.of(2020, 2, 3), false),
                new SeedUsuario("Bruno Henrique Costa", "bruno.colaborador@feriaflow.local", Perfil.COLABORADOR,
                        "Financeiro", hoje.minusMonths(18), false),
                new SeedUsuario("Camila Ferreira Rocha", "camila.colaboradora@feriaflow.local", Perfil.COLABORADOR,
                        "Operações", hoje.minusMonths(6), false));
    }

    private final boolean habilitado;
    private final String senha;
    private final UsuarioRepository usuarioRepository;
    private final SetorRepository setorRepository;
    private final UsuarioService usuarioService;
    private final SetorService setorService;
    private final Validator validator;
    private final Environment environment;
    private final Clock clock;

    public DataInitializer(@Value("${app.seed.habilitado:false}") boolean habilitado,
            @Value("${app.seed.senha:" + SENHA_PADRAO + "}") String senha,
            UsuarioRepository usuarioRepository, SetorRepository setorRepository, UsuarioService usuarioService,
            SetorService setorService, Validator validator, Environment environment, Clock clock) {
        this.habilitado = habilitado;
        this.senha = senha;
        this.usuarioRepository = usuarioRepository;
        this.setorRepository = setorRepository;
        this.usuarioService = usuarioService;
        this.setorService = setorService;
        this.validator = validator;
        this.environment = environment;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!habilitado) {
            return;
        }
        if (environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            throw new IllegalStateException(
                    "app.seed.habilitado=true não é permitido em produção: usuários de teste têm senha conhecida.");
        }
        if (!SenhaForteValidator.forte(senha)) {
            throw new IllegalStateException(
                    "app.seed.senha não atende à política de senha forte (8+ caracteres, maiúscula, minúscula, "
                            + "número, símbolo e sem espaços).");
        }

        LocalDate hoje = LocalDate.now(clock);

        Map<String, Long> setorIds = new HashMap<>();
        for (SeedSetor s : setores()) {
            setorIds.put(s.nome(), garantirSetor(s));
        }

        List<long[]> gestores = new ArrayList<>(); // {setorId, usuarioId}
        int criados = 0;
        for (SeedUsuario u : usuarios(hoje)) {
            Long setorId = u.setor() != null ? setorIds.get(u.setor()) : null;
            boolean existia = usuarioRepository.existsByEmailIgnoreCase(u.email());
            Long id = garantirUsuario(u, setorId);
            if (!existia) {
                criados++;
            }
            if (u.gestorDoSetor() && setorId != null) {
                gestores.add(new long[] { setorId, id });
            }
        }
        for (long[] par : gestores) {
            definirGestorSeAusente(par[0], par[1]);
        }

        if (criados == 0) {
            log.info("Seed de teste: nenhum usuário novo (todos já existiam).");
        } else {
            log.info("Seed de teste: {} usuário(s) criado(s). Senha de todos: valor de app.seed.senha "
                    + "(padrão do projeto: consulte o README).", criados);
            for (SeedUsuario u : usuarios(hoje)) {
                log.info("  {} | {} | setor: {}", String.format("%-11s", u.perfil()), u.email(),
                        u.setor() != null ? u.setor() : "-");
            }
        }
    }

    private Long garantirSetor(SeedSetor s) {
        return setorRepository.findByNomeIgnoreCase(s.nome()).map(Setor::getId).orElseGet(() -> {
            SetorRequestDTO dto = new SetorRequestDTO(s.nome(), s.limite());
            validar(dto);
            return setorService.criar(null, dto).id();
        });
    }

    private Long garantirUsuario(SeedUsuario u, Long setorId) {
        if (usuarioRepository.existsByEmailIgnoreCase(u.email())) {
            return usuarioRepository.findByEmailComSetor(u.email()).orElseThrow().getId();
        }
        UsuarioCreateRequestDTO dto = new UsuarioCreateRequestDTO(u.nome(), u.email(), senha, u.perfil(), setorId,
                u.admissao());
        validar(dto);
        return usuarioService.criar(null, dto).id();
    }

    private void definirGestorSeAusente(long setorId, long gestorId) {
        boolean semGestor = setorRepository.findByIdComGestor(setorId).map(s -> s.getGestor() == null).orElse(false);
        if (semGestor) {
            GestorSetorRequestDTO dto = new GestorSetorRequestDTO(gestorId);
            validar(dto);
            setorService.definirGestor(null, setorId, dto);
        }
    }

    /** Aplica ao dado de seed exatamente as mesmas validações que a API aplica às requisições. */
    private void validar(Object dto) {
        Set<ConstraintViolation<Object>> violacoes = validator.validate(dto);
        if (!violacoes.isEmpty()) {
            String detalhe = violacoes.stream().map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .collect(Collectors.joining("; "));
            throw new IllegalStateException("Dado de seed inválido (" + dto.getClass().getSimpleName() + "): "
                    + detalhe);
        }
    }
}