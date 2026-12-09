package api.system.feriaflow.config;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.service.FeriadosNacionaisCalculator;
import api.system.feriaflow.service.FeriadosNacionaisCalculator.FeriadoNacional;
import api.system.feriaflow.service.SetorService;
import api.system.feriaflow.service.UsuarioService;
import api.system.feriaflow.validation.SenhaForteValidator;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Cria dados de TESTE:
 * <ul>
 *   <li>4 setores padrão e 9 usuários (3 ADMIN, 3 GESTOR, 3 COLABORADOR) para regras gerais;</li>
 *   <li>Setor dedicado {@code Coordenação Operacional} com os 8 servidores da Escala Rodízio
 *       (Classe I: O, ANC; Classe II: R, BAT; Classe III: PR, I, ANL, ALE) e férias aprovadas prontas para
 *       designação de substitutos.</li>
 * </ul>
 */
@Component
@Order(100) // depois do AdminBootstrapRunner (@Order(1))
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    static final String SENHA_PADRAO = "Ferias@2026";
    static final String SETOR_RODIZIO = "Coordenação Operacional";

    record SeedSetor(String nome, int limite) {
    }

    record SeedUsuario(String nome, String email, Perfil perfil, String setor, LocalDate admissao,
            boolean gestorDoSetor) {
    }

    record SeedUsuarioRodizio(String nome, String email, Perfil perfil, String siglaCargo, LocalDate admissao,
            boolean gestorDoSetor) {
    }

    static List<SeedSetor> setores() {
        return List.of(
                new SeedSetor("Tecnologia", 2),
                new SeedSetor("Financeiro", 1),
                new SeedSetor("Operações", 2),
                // Sem gestor de propósito: só um ADMIN decide os pedidos deste setor
                new SeedSetor("Recursos Humanos", 1));
    }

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

    static List<SeedUsuarioRodizio> usuariosRodizio() {
        return List.of(
                // Classe I (Nível 1 - Topo da escala: Coordenadores)
                new SeedUsuarioRodizio("Otávio Nogueira (O)", "o.classe1@feriaflow.local", Perfil.GESTOR,
                        "CLASSE_I", LocalDate.of(2019, 3, 10), true),
                new SeedUsuarioRodizio("André Nascimento Costa (ANC)", "anc.classe1@feriaflow.local",
                        Perfil.COLABORADOR, "CLASSE_I", LocalDate.of(2019, 6, 15), false),
                // Classe II (Nível 2 - Supervisores: podem assumir Classe I)
                new SeedUsuarioRodizio("Renata Martins (R)", "r.classe2@feriaflow.local", Perfil.COLABORADOR,
                        "CLASSE_II", LocalDate.of(2020, 4, 20), false),
                new SeedUsuarioRodizio("Bruno Augusto Torres (BAT)", "bat.classe2@feriaflow.local",
                        Perfil.COLABORADOR, "CLASSE_II", LocalDate.of(2020, 8, 11), false),
                // Classe III (Nível 3 - Analistas: podem assumir Classes I e II)
                new SeedUsuarioRodizio("Paulo Roberto Silva (PR)", "pr.classe3@feriaflow.local", Perfil.COLABORADOR,
                        "CLASSE_III", LocalDate.of(2021, 2, 1), false),
                new SeedUsuarioRodizio("Isabela Fernandes (I)", "i.classe3@feriaflow.local", Perfil.COLABORADOR,
                        "CLASSE_III", LocalDate.of(2021, 5, 17), false),
                new SeedUsuarioRodizio("Andréia Nobre Lima (ANL)", "anl.classe3@feriaflow.local", Perfil.COLABORADOR,
                        "CLASSE_III", LocalDate.of(2022, 1, 10), false),
                new SeedUsuarioRodizio("Alexandre Lopes Esteves (ALE)", "ale.classe3@feriaflow.local",
                        Perfil.COLABORADOR, "CLASSE_III", LocalDate.of(2022, 7, 4), false));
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
    private final CargoRepository cargoRepository;
    private final SolicitacaoFeriasRepository feriasRepository;

    @Autowired
    public DataInitializer(@Value("${app.seed.habilitado:false}") boolean habilitado,
            @Value("${app.seed.senha:" + SENHA_PADRAO + "}") String senha,
            UsuarioRepository usuarioRepository, SetorRepository setorRepository, UsuarioService usuarioService,
            SetorService setorService, Validator validator, Environment environment, Clock clock,
            CargoRepository cargoRepository, SolicitacaoFeriasRepository feriasRepository) {
        this.habilitado = habilitado;
        this.senha = senha;
        this.usuarioRepository = usuarioRepository;
        this.setorRepository = setorRepository;
        this.usuarioService = usuarioService;
        this.setorService = setorService;
        this.validator = validator;
        this.environment = environment;
        this.clock = clock;
        this.cargoRepository = cargoRepository;
        this.feriasRepository = feriasRepository;
    }

    /** Retrocompatibilidade com testes unitários anteriores à V5. */
    public DataInitializer(boolean habilitado, String senha, UsuarioRepository usuarioRepository,
            SetorRepository setorRepository, UsuarioService usuarioService, SetorService setorService,
            Validator validator, Environment environment, Clock clock) {
        this(habilitado, senha, usuarioRepository, setorRepository, usuarioService, setorService, validator,
                environment, clock, null, null);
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
            Long id = garantirUsuario(u.nome(), u.email(), u.perfil(), setorId, null, u.admissao());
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

        criados += garantirCenarioRodizio(hoje);

        if (criados == 0) {
            log.info("Seed de teste: nenhum usuário novo (todos já existiam).");
        } else {
            log.info("Seed de teste: {} usuário(s) criado(s). Senha de todos: valor de app.seed.senha "
                    + "(padrão do projeto: consulte o README).", criados);
            for (SeedUsuario u : usuarios(hoje)) {
                log.info("  {} | {} | setor: {}", String.format("%-11s", u.perfil()), u.email(),
                        u.setor() != null ? u.setor() : "-");
            }
            for (SeedUsuarioRodizio u : usuariosRodizio()) {
                log.info("  {} | {} | setor: {} ({})", String.format("%-11s", u.perfil()), u.email(),
                        SETOR_RODIZIO, u.siglaCargo());
            }
        }
    }

    private int garantirCenarioRodizio(LocalDate hoje) {
        if (cargoRepository == null) {
            return 0;
        }
        Long setorRodizioId = garantirSetor(new SeedSetor(SETOR_RODIZIO, 3));
        Map<String, Long> usuarioIds = new HashMap<>();
        int criados = 0;

        for (SeedUsuarioRodizio u : usuariosRodizio()) {
            Long cargoId = cargoRepository.findBySiglaIgnoreCase(u.siglaCargo()).map(Cargo::getId).orElse(null);
            boolean existia = usuarioRepository.existsByEmailIgnoreCase(u.email());
            Long id = garantirUsuario(u.nome(), u.email(), u.perfil(), setorRodizioId, cargoId, u.admissao());
            usuarioIds.put(u.email(), id);
            if (!existia) {
                criados++;
            }
            if (u.gestorDoSetor()) {
                definirGestorSeAusente(setorRodizioId, id);
            }
        }

        if (feriasRepository != null) {
            Setor setor = setorRepository.findById(setorRodizioId).orElse(null);
            Usuario aprovador = usuarioRepository.findByEmailComSetor("helena.admin@feriaflow.local").orElse(null);
            if (setor != null && aprovador != null) {
                LocalDate inicioBase = proximaSegundaUtil(hoje.plusDays(14));
                garantirFeriasAprovadasSeed(usuarioIds.get("o.classe1@feriaflow.local"), setor, aprovador,
                        inicioBase, inicioBase.plusDays(13));
                garantirFeriasAprovadasSeed(usuarioIds.get("anc.classe1@feriaflow.local"), setor, aprovador,
                        inicioBase.plusDays(21), inicioBase.plusDays(34));
                garantirFeriasAprovadasSeed(usuarioIds.get("r.classe2@feriaflow.local"), setor, aprovador,
                        inicioBase.plusDays(42), inicioBase.plusDays(55));
            }
        }
        return criados;
    }

    private void garantirFeriasAprovadasSeed(Long usuarioId, Setor setor, Usuario aprovador, LocalDate inicio,
            LocalDate fim) {
        if (usuarioId == null) {
            return;
        }
        if (feriasRepository.existeAtivaAPartirDe(usuarioId, EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA),
                LocalDate.now(clock))) {
            return;
        }
        Usuario titular = usuarioRepository.findById(usuarioId).orElse(null);
        if (titular == null) {
            return;
        }
        SolicitacaoFerias f = SolicitacaoFerias.builder()
                .usuario(titular)
                .setor(setor)
                .dataInicio(inicio)
                .dataFim(fim)
                .periodoAquisitivoInicio(titular.getDataAdmissao())
                .build();
        f.aprovar(aprovador, LocalDateTime.now(clock));
        feriasRepository.save(f);
    }

    private static LocalDate proximaSegundaUtil(LocalDate referencia) {
        LocalDate d = referencia;
        while (d.getDayOfWeek() != DayOfWeek.MONDAY) {
            d = d.plusDays(1);
        }
        Set<LocalDate> feriados = new HashSet<>();
        feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear()).stream().map(FeriadoNacional::data).toList());
        feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear() + 1).stream().map(FeriadoNacional::data).toList());
        while (feriados.contains(d) || feriados.contains(d.plusDays(1)) || feriados.contains(d.plusDays(2))) {
            d = d.plusWeeks(1);
        }
        return d;
    }

    private Long garantirSetor(SeedSetor s) {
        return setorRepository.findByNomeIgnoreCase(s.nome()).map(Setor::getId).orElseGet(() -> {
            SetorRequestDTO dto = new SetorRequestDTO(s.nome(), s.limite());
            validar(dto);
            return setorService.criar(null, dto).id();
        });
    }

    private Long garantirUsuario(String nome, String email, Perfil perfil, Long setorId, Long cargoId,
            LocalDate admissao) {
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            return usuarioRepository.findByEmailComSetor(email).orElseThrow().getId();
        }
        UsuarioCreateRequestDTO dto = new UsuarioCreateRequestDTO(nome, email, senha, perfil, setorId, cargoId,
                admissao);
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