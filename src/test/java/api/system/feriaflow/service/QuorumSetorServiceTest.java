package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO;
import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO.ItemQuorumRequestDTO;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SetorCargoQuorum;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.CargoRepository;
import api.system.feriaflow.repository.SetorCargoQuorumRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

class QuorumSetorServiceTest {

    private SetorCargoQuorumRepository quorumRepository;
    private SetorRepository setorRepository;
    private CargoRepository cargoRepository;
    private UsuarioRepository usuarioRepository;
    private SolicitacaoFeriasRepository feriasRepository;
    private AutorizacaoService autorizacao;
    private AuditoriaService auditoria;
    private EntityManager entityManager;
    private Clock clock;
    private QuorumSetorService service;

    @BeforeEach
    void setUp() {
        quorumRepository = mock(SetorCargoQuorumRepository.class);
        setorRepository = mock(SetorRepository.class);
        cargoRepository = mock(CargoRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        feriasRepository = mock(SolicitacaoFeriasRepository.class);
        autorizacao = mock(AutorizacaoService.class);
        auditoria = mock(AuditoriaService.class);
        entityManager = mock(EntityManager.class);
        clock = Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"), ZoneOffset.UTC);

        service = new QuorumSetorService(quorumRepository, setorRepository, cargoRepository,
                usuarioRepository, feriasRepository, autorizacao, auditoria, entityManager, clock);
    }

    @Test
    void detectaViolacaoDeQuorumQuandoAprovacaoDeixaCargoAbaixoDoMinimo() {
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario u1 = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario u2 = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor).ativo(true).build(), 102L);

        SetorCargoQuorum q = SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(1).build();
        when(quorumRepository.findBySetorIdAndCargoId(10L, 1L)).thenReturn(Optional.of(q));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(u1, u2));

        SolicitacaoFerias feriasBruno = comId(SolicitacaoFerias.builder()
                .usuario(u2)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 10))
                .dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.buscarAprovadasPorSetorCargoEPeriodo(10L, 1L,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25)))
                .thenReturn(List.of(feriasBruno));

        Optional<String> violacao = service.verificarViolacao(
                setor, u1, LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25), null);

        assertTrue(violacao.isPresent());
        assertTrue(violacao.get().contains("15/01/2027"));
        assertTrue(violacao.get().contains("mínimo exigido: 1"));
    }

    @Test
    void permiteQuandoAtivosRestantesAtendemAoQuorumMinimo() {
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario u1 = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario u2 = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor).ativo(true).build(), 102L);
        Usuario u3 = comId(Usuario.builder().nome("Carla").cargo(classe1).setor(setor).ativo(true).build(), 103L);

        SetorCargoQuorum q = SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(1).build();
        when(quorumRepository.findBySetorIdAndCargoId(10L, 1L)).thenReturn(Optional.of(q));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(u1, u2, u3));

        SolicitacaoFerias feriasBruno = comId(SolicitacaoFerias.builder()
                .usuario(u2)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 10))
                .dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.buscarAprovadasPorSetorCargoEPeriodo(10L, 1L,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25)))
                .thenReturn(List.of(feriasBruno));

        Optional<String> violacao = service.verificarViolacao(
                setor, u1, LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25), null);

        assertFalse(violacao.isPresent());
    }

    @Test
    void atualizaQuorumMinimoDoSetor() {
        UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "admin@empresa.com", "hash", Perfil.ADMIN, null, true);
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(2).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        when(setorRepository.findByIdWithLock(10L)).thenReturn(Optional.of(setor));
        when(setorRepository.existsById(10L)).thenReturn(true);
        when(cargoRepository.findById(1L)).thenReturn(Optional.of(classe1));
        when(cargoRepository.findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc()).thenReturn(List.of(classe1));
        when(quorumRepository.findBySetorIdAndCargoId(10L, 1L)).thenReturn(Optional.empty());
        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of(
                SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(2).build()));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of());

        List<QuorumCargoDTO> resultado = service.atualizar(admin, 10L,
                new AtualizarQuorumSetorRequestDTO(List.of(new ItemQuorumRequestDTO(1L, 2))));

        verify(autorizacao).exigirGestorOuAdmin(admin, 10L);
        assertEquals(1, resultado.size());
        assertEquals(2, resultado.get(0).quorumMinimo());
    }

    private static <T> T comId(T entidade, Long id) {
        for (Class<?> c = entidade.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entidade, id);
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return entidade;
    }
}