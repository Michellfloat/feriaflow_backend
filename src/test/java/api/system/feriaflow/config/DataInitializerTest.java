package api.system.feriaflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;

import api.system.feriaflow.config.DataInitializer.SeedSetor;
import api.system.feriaflow.config.DataInitializer.SeedUsuario;
import api.system.feriaflow.dto.request.GestorSetorRequestDTO;
import api.system.feriaflow.dto.request.SetorRequestDTO;
import api.system.feriaflow.dto.request.UsuarioCreateRequestDTO;
import api.system.feriaflow.dto.response.SetorResponseDTO;
import api.system.feriaflow.dto.response.UsuarioResponseDTO;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.service.RegrasClt;
import api.system.feriaflow.service.SetorService;
import api.system.feriaflow.service.UsuarioService;
import api.system.feriaflow.validation.SenhaForteValidator;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

@ExtendWith(MockitoExtension.class)
class DataInitializerTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 12, 2);

    @Mock UsuarioRepository usuarioRepository;
    @Mock SetorRepository setorRepository;
    @Mock UsuarioService usuarioService;
    @Mock SetorService setorService;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-02T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    private final AtomicLong sequencia = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        lenient().when(setorService.criar(isNull(), any(SetorRequestDTO.class))).thenAnswer(i -> {
            SetorRequestDTO dto = i.getArgument(1);
            return new SetorResponseDTO(sequencia.incrementAndGet(), dto.nome(), dto.limiteSimultaneo(), null, null,
                    null);
        });
        lenient().when(usuarioService.criar(isNull(), any(UsuarioCreateRequestDTO.class))).thenAnswer(i -> {
            UsuarioCreateRequestDTO dto = i.getArgument(1);
            return new UsuarioResponseDTO(sequencia.incrementAndGet(), dto.nome(), dto.email(), dto.perfil(),
                    dto.setorId(), null, true, dto.dataAdmissao(), null, null);
        });
        // setor recém-criado: ainda sem gestor
        lenient().when(setorRepository.findByIdComGestor(anyLong())).thenAnswer(i -> Optional
                .of(Setor.builder().id(i.getArgument(0)).nome("x").limiteSimultaneo(1).build()));
    }

    private DataInitializer novo(boolean habilitado, String senha, MockEnvironment ambiente) {
        return new DataInitializer(habilitado, senha, usuarioRepository, setorRepository, usuarioService,
                setorService, validator, ambiente, clock);
    }

    private DataInitializer padrao() {
        return novo(true, "Ferias@2026", new MockEnvironment());
    }

    // ------------------------------------------------------------ definição dos dados de teste

    @Test
    void sao3UsuariosParaCadaPerfil() {
        Map<Perfil, Long> porPerfil = DataInitializer.usuarios(HOJE).stream()
                .collect(Collectors.groupingBy(SeedUsuario::perfil, Collectors.counting()));

        assertThat(porPerfil).containsEntry(Perfil.ADMIN, 3L).containsEntry(Perfil.GESTOR, 3L)
                .containsEntry(Perfil.COLABORADOR, 3L).hasSize(3);
    }

    @Test
    void emailsSaoUnicosValidosEFicamForaDeDominioReal() {
        List<String> emails = DataInitializer.usuarios(HOJE).stream().map(SeedUsuario::email).toList();

        assertThat(emails).doesNotHaveDuplicates().allMatch(e -> e.endsWith("@feriaflow.local"));
    }

    @Test
    void cadaGestorGereUmSetorDiferenteETodoSetorDeUsuarioExiste() {
        List<String> nomesDosSetores = DataInitializer.setores().stream().map(SeedSetor::nome).toList();
        List<SeedUsuario> usuarios = DataInitializer.usuarios(HOJE);

        assertThat(nomesDosSetores).doesNotHaveDuplicates();
        assertThat(usuarios).filteredOn(u -> u.setor() != null).allMatch(u -> nomesDosSetores.contains(u.setor()));
        List<SeedUsuario> gestores = usuarios.stream().filter(SeedUsuario::gestorDoSetor).toList();
        assertThat(gestores).hasSize(3).allMatch(g -> g.perfil() == Perfil.GESTOR);
        assertThat(gestores.stream().map(SeedUsuario::setor)).doesNotHaveDuplicates();
    }

    @Test
    void admissoesCobremOsCenariosDaClt() {
        Map<String, LocalDate> admissao = DataInitializer.usuarios(HOJE).stream()
                .collect(Collectors.toMap(SeedUsuario::email, SeedUsuario::admissao));

        LocalDate inicioFuturo = HOJE.plusDays(60);
        // Ana: vários períodos aquisitivos completos
        assertThat(RegrasClt.periodosCompletos(admissao.get("ana.colaboradora@feriaflow.local"), inicioFuturo))
                .hasSizeGreaterThan(3);
        // Bruno: exatamente 1 período completo
        assertThat(RegrasClt.periodosCompletos(admissao.get("bruno.colaborador@feriaflow.local"), HOJE)).hasSize(1);
        // Camila: ainda sem 12 meses -> não pode pedir férias
        assertThat(RegrasClt.periodosCompletos(admissao.get("camila.colaboradora@feriaflow.local"), HOJE)).isEmpty();
        // e nenhuma admissão é futura (regra @PastOrPresent do DTO)
        assertThat(admissao.values()).allMatch(d -> !d.isAfter(HOJE));
    }

    @Test
    void senhaPadraoAtendeAPoliticaDeSenhaForte() {
        assertThat(SenhaForteValidator.forte(DataInitializer.SENHA_PADRAO)).isTrue();
    }

    // ------------------------------------------------------------ execução

    @Test
    void desabilitadoNaoFazNada() {
        novo(false, "Ferias@2026", new MockEnvironment()).run(null);

        verifyNoInteractions(usuarioRepository, setorRepository, usuarioService, setorService);
    }

    @Test
    void criaSetoresUsuariosEGestoresPeloMesmoCaminhoDaApi() {
        padrao().run(null);

        verify(setorService, times(4)).criar(isNull(), any(SetorRequestDTO.class));
        ArgumentCaptor<UsuarioCreateRequestDTO> usuarios = ArgumentCaptor.forClass(UsuarioCreateRequestDTO.class);
        verify(usuarioService, times(9)).criar(isNull(), usuarios.capture());
        verify(setorService, times(3)).definirGestor(isNull(), anyLong(), any(GestorSetorRequestDTO.class));

        assertThat(usuarios.getAllValues()).allMatch(u -> "Ferias@2026".equals(u.senha()));
        assertThat(usuarios.getAllValues().stream().collect(Collectors.groupingBy(UsuarioCreateRequestDTO::perfil,
                Collectors.counting()))).containsEntry(Perfil.ADMIN, 3L).containsEntry(Perfil.GESTOR, 3L)
                .containsEntry(Perfil.COLABORADOR, 3L);
        // todos os não-ADMIN-sem-setor foram vinculados a um setor
        assertThat(usuarios.getAllValues().stream().filter(u -> u.perfil() != Perfil.ADMIN))
                .allMatch(u -> u.setorId() != null);
    }

    @Test
    void ehIdempotenteQuandoTudoJaExiste() {
        Usuario existente = Usuario.builder().id(7L).build();
        Usuario gestor = Usuario.builder().id(8L).build();
        lenient().when(usuarioRepository.existsByEmailIgnoreCase(any())).thenReturn(true);
        lenient().when(usuarioRepository.findByEmailComSetor(any())).thenReturn(Optional.of(existente));
        lenient().when(setorRepository.findByNomeIgnoreCase(any())).thenAnswer(i -> Optional
                .of(Setor.builder().id(1L).nome(i.getArgument(0)).limiteSimultaneo(1).gestor(gestor).build()));
        lenient().when(setorRepository.findByIdComGestor(anyLong())).thenReturn(
                Optional.of(Setor.builder().id(1L).nome("x").limiteSimultaneo(1).gestor(gestor).build()));

        padrao().run(null);

        verify(setorService, never()).criar(any(), any());
        verify(usuarioService, never()).criar(any(), any());
        verify(setorService, never()).definirGestor(any(), anyLong(), any());
    }

    @Test
    void recusaRodarEmProducao() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> novo(true, "Ferias@2026", prod).run(null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("produção");
        verifyNoInteractions(usuarioService, setorService);
    }

    @Test
    void recusaSenhaFracaConfigurada() {
        assertThatThrownBy(() -> novo(true, "12345678", new MockEnvironment()).run(null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("senha forte");
        verifyNoInteractions(usuarioService, setorService);
    }
}