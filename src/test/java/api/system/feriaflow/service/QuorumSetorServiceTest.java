package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO;
import api.system.feriaflow.dto.request.AtualizarQuorumSetorRequestDTO.ItemQuorumRequestDTO;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO.CargoNoDia;
import api.system.feriaflow.dto.response.CalendarioQuorumDTO.DiaQuorum;
import api.system.feriaflow.dto.response.QuorumCargoDTO;
import api.system.feriaflow.exception.BusinessException;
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
import api.system.feriaflow.service.QuorumSetorService.AnaliseQuorum;
import jakarta.persistence.EntityManager;

class QuorumSetorServiceTest {

    private static final Set<StatusFerias> ATIVAS = Set.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);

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
        clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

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

    @Test
    void listaQuorumDoSetorComConsultaUnicaSemNPlusOne() {
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);
        Cargo classe2 = comId(Cargo.builder().nome("Classe II").sigla("CLASSE_II").nivelHierarquico(2).ativo(true).build(), 2L);

        Usuario u1 = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario u2 = comId(Usuario.builder().nome("Bruno").cargo(classe2).setor(setor).ativo(true).build(), 102L);
        LocalDate hoje = LocalDate.of(2026, 12, 29);

        SolicitacaoFerias feriasHoje = comId(SolicitacaoFerias.builder()
                .usuario(u1)
                .setor(setor)
                .dataInicio(hoje)
                .dataFim(hoje.plusDays(5))
                .status(StatusFerias.APROVADA)
                .build(), 700L);

        when(setorRepository.existsById(10L)).thenReturn(true);
        when(cargoRepository.findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc()).thenReturn(List.of(classe1, classe2));
        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of(
                SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(1).build()));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(u1, u2));
        when(feriasRepository.buscarPorSetorEPeriodo(10L, Set.of(StatusFerias.APROVADA), hoje, hoje))
                .thenReturn(List.of(feriasHoje));

        List<QuorumCargoDTO> resposta = service.listarDoSetor(10L);

        assertEquals(2, resposta.size());
        assertEquals(1, resposta.get(0).emFeriasHoje());
        assertEquals(0, resposta.get(0).ativosHoje());
        assertTrue(resposta.get(0).abaixoDoQuorumHoje());
        assertEquals(0, resposta.get(1).emFeriasHoje());
        assertFalse(resposta.get(1).abaixoDoQuorumHoje());
        verify(feriasRepository, times(1)).buscarPorSetorEPeriodo(10L, Set.of(StatusFerias.APROVADA), hoje, hoje);
        verify(feriasRepository, never()).buscarAprovadasPorSetorCargoEPeriodo(10L, 1L, hoje, hoje);
    }

    @Test
    void avaliaPendentesEmLoteComUmaConsultaPorSetor() {
        Setor setor1 = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Setor setor2 = comId(Setor.builder().nome("Financeiro").limiteSimultaneo(2).build(), 20L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario ana = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor1).ativo(true).build(), 101L);
        Usuario bruno = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor1).ativo(true).build(), 102L);
        Usuario carla = comId(Usuario.builder().nome("Carla").cargo(classe1).setor(setor1).ativo(true).build(), 103L);
        Usuario diego = comId(Usuario.builder().nome("Diego").cargo(classe1).setor(setor2).ativo(true).build(), 201L);

        SolicitacaoFerias pendenteAna = comId(SolicitacaoFerias.builder()
                .usuario(ana).setor(setor1)
                .dataInicio(LocalDate.of(2027, 1, 15)).dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.PENDENTE).build(), 601L);
        SolicitacaoFerias pendenteCarla = comId(SolicitacaoFerias.builder()
                .usuario(carla).setor(setor1)
                .dataInicio(LocalDate.of(2027, 1, 18)).dataFim(LocalDate.of(2027, 1, 25))
                .status(StatusFerias.PENDENTE).build(), 602L);
        SolicitacaoFerias pendenteDiego = comId(SolicitacaoFerias.builder()
                .usuario(diego).setor(setor2)
                .dataInicio(LocalDate.of(2027, 2, 1)).dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusFerias.PENDENTE).build(), 603L);
        SolicitacaoFerias aprovadaBruno = comId(SolicitacaoFerias.builder()
                .usuario(bruno).setor(setor1)
                .dataInicio(LocalDate.of(2027, 1, 10)).dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.APROVADA).build(), 500L);

        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of(
                SetorCargoQuorum.builder().setor(setor1).cargo(classe1).quorumMinimo(2).build()));
        when(quorumRepository.findBySetorIdComCargo(20L)).thenReturn(List.of());
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(ana, bruno, carla));
        when(feriasRepository.buscarPorSetorEPeriodo(10L, ATIVAS,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25)))
                .thenReturn(List.of(aprovadaBruno, pendenteAna, pendenteCarla));

        Map<Long, String> alertas = service.avaliarPendentesEmLote(List.of(pendenteAna, pendenteCarla, pendenteDiego));

        assertTrue(alertas.containsKey(601L));
        assertTrue(alertas.containsKey(602L));
        assertFalse(alertas.containsKey(603L));
        verify(quorumRepository, times(1)).findBySetorIdComCargo(10L);
        verify(usuarioRepository, times(1)).findAtivosPorSetorComCargo(10L);
        verify(feriasRepository, times(1)).buscarPorSetorEPeriodo(10L, ATIVAS,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25));
        verify(usuarioRepository, never()).findAtivosPorSetorComCargo(20L);
    }

    @Test
    void detectaConcorrenciaPendenteQuandoIndividualmenteRespeitaQuorum() {
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario ana = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario bruno = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor).ativo(true).build(), 102L);
        Usuario carla = comId(Usuario.builder().nome("Carla").cargo(classe1).setor(setor).ativo(true).build(), 103L);

        SolicitacaoFerias aprovadaBruno = comId(SolicitacaoFerias.builder()
                .usuario(bruno).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 10)).dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.APROVADA).build(), 500L);
        SolicitacaoFerias pendenteAna = comId(SolicitacaoFerias.builder()
                .usuario(ana).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 15)).dataFim(LocalDate.of(2027, 1, 25))
                .status(StatusFerias.PENDENTE).build(), 601L);
        SolicitacaoFerias pendenteCarla = comId(SolicitacaoFerias.builder()
                .usuario(carla).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 18)).dataFim(LocalDate.of(2027, 1, 25))
                .status(StatusFerias.PENDENTE).build(), 602L);

        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of(
                SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(1).build()));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(ana, bruno, carla));
        when(feriasRepository.buscarPorSetorEPeriodo(10L, ATIVAS,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25)))
                .thenReturn(List.of(aprovadaBruno, pendenteAna, pendenteCarla));

        Map<Long, AnaliseQuorum> analises = service.avaliarPendentesDetalhadoEmLote(
                List.of(pendenteAna, pendenteCarla));

        AnaliseQuorum analiseAna = analises.get(601L);
        assertNotNull(analiseAna);
        assertNull(analiseAna.alertaQuorum());
        assertNotNull(analiseAna.alertaConcorrencia());
        assertTrue(analiseAna.alertaConcorrencia().contains("18/01/2027"));
        assertTrue(analiseAna.alertaConcorrencia().contains("Carla"));

        AnaliseQuorum analiseCarla = analises.get(602L);
        assertNotNull(analiseCarla);
        assertNull(analiseCarla.alertaQuorum());
        assertNotNull(analiseCarla.alertaConcorrencia());
        assertTrue(analiseCarla.alertaConcorrencia().contains("Ana"));
    }

    @Test
    void analisarDisponibilidadeOcultaNomesDeColegasParaColaborador() {
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);

        Usuario ana = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario bruno = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor).ativo(true).build(), 102L);
        Usuario carla = comId(Usuario.builder().nome("Carla").cargo(classe1).setor(setor).ativo(true).build(), 103L);

        SolicitacaoFerias aprovadaBruno = comId(SolicitacaoFerias.builder()
                .usuario(bruno).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 10)).dataFim(LocalDate.of(2027, 1, 20))
                .status(StatusFerias.APROVADA).build(), 500L);
        SolicitacaoFerias pendenteCarla = comId(SolicitacaoFerias.builder()
                .usuario(carla).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 18)).dataFim(LocalDate.of(2027, 1, 25))
                .status(StatusFerias.PENDENTE).build(), 602L);

        when(quorumRepository.findBySetorIdAndCargoId(10L, 1L)).thenReturn(Optional.of(
                SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(1).build()));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(ana, bruno, carla));
        when(feriasRepository.buscarPorSetorEPeriodo(10L, ATIVAS,
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25)))
                .thenReturn(List.of(aprovadaBruno, pendenteCarla));

        AnaliseQuorum analise = service.analisarDisponibilidade(
                setor, ana, LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 25), null, false);

        assertNull(analise.alertaQuorum());
        assertNotNull(analise.alertaConcorrencia());
        assertTrue(analise.alertaConcorrencia().contains("1 solicitação"));
        assertFalse(analise.alertaConcorrencia().contains("Carla"));
    }

    @Test
    void calendarioQuorumRetornaVazioQuandoNaoHaQuorumConfigurado() {
        UsuarioPrincipal gestor = new UsuarioPrincipal(1L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        LocalDate inicio = LocalDate.of(2027, 1, 1);
        LocalDate fim = LocalDate.of(2027, 1, 31);

        when(setorRepository.findById(10L)).thenReturn(Optional.of(setor));
        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of());

        CalendarioQuorumDTO dto = service.calendarioQuorum(gestor, 10L, inicio, fim);

        verify(autorizacao).exigirGestaoDoSetor(gestor, 10L);
        assertEquals(10L, dto.setorId());
        assertTrue(dto.cargos().isEmpty());
        assertTrue(dto.dias().isEmpty());
        verify(usuarioRepository, never()).findAtivosPorSetorComCargo(10L);
        verify(feriasRepository, never()).buscarPorSetorEPeriodo(10L, ATIVAS, inicio, fim);
    }

    @Test
    void calendarioQuorumCalculaDiasAbaixoERiscoPendenteComUmaConsulta() {
        UsuarioPrincipal gestor = new UsuarioPrincipal(1L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);
        Setor setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(4).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);
        Cargo classe2 = comId(Cargo.builder().nome("Classe II").sigla("CLASSE_II").nivelHierarquico(2).ativo(true).build(), 2L);

        Usuario ana = comId(Usuario.builder().nome("Ana").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        Usuario bruno = comId(Usuario.builder().nome("Bruno").cargo(classe1).setor(setor).ativo(true).build(), 102L);
        Usuario carla = comId(Usuario.builder().nome("Carla").cargo(classe1).setor(setor).ativo(true).build(), 103L);
        Usuario diego = comId(Usuario.builder().nome("Diego").cargo(classe2).setor(setor).ativo(true).build(), 201L);

        LocalDate inicio = LocalDate.of(2027, 1, 15);
        LocalDate fim = LocalDate.of(2027, 1, 18);

        // 15/01 e 16/01: Bruno + Carla aprovados -> Classe I fica com 1 ativo (< 2 -> violação)
        // 17/01 e 18/01: Bruno aprovado + Ana pendente -> Classe I fica com 2 ativos (risco pendente se Ana for aprovada)
        SolicitacaoFerias aprovadaBruno = comId(SolicitacaoFerias.builder()
                .usuario(bruno).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 15)).dataFim(LocalDate.of(2027, 1, 18))
                .status(StatusFerias.APROVADA).build(), 500L);
        SolicitacaoFerias aprovadaCarla = comId(SolicitacaoFerias.builder()
                .usuario(carla).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 15)).dataFim(LocalDate.of(2027, 1, 16))
                .status(StatusFerias.APROVADA).build(), 501L);
        SolicitacaoFerias pendenteAna = comId(SolicitacaoFerias.builder()
                .usuario(ana).setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 17)).dataFim(LocalDate.of(2027, 1, 18))
                .status(StatusFerias.PENDENTE).build(), 601L);

        when(setorRepository.findById(10L)).thenReturn(Optional.of(setor));
        when(quorumRepository.findBySetorIdComCargo(10L)).thenReturn(List.of(
                SetorCargoQuorum.builder().setor(setor).cargo(classe2).quorumMinimo(1).build(),
                SetorCargoQuorum.builder().setor(setor).cargo(classe1).quorumMinimo(2).build()));
        when(usuarioRepository.findAtivosPorSetorComCargo(10L)).thenReturn(List.of(ana, bruno, carla, diego));
        when(feriasRepository.buscarPorSetorEPeriodo(10L, ATIVAS, inicio, fim))
                .thenReturn(List.of(aprovadaBruno, aprovadaCarla, pendenteAna));

        CalendarioQuorumDTO dto = service.calendarioQuorum(gestor, 10L, inicio, fim);

        assertEquals(2, dto.cargos().size());
        assertEquals(1L, dto.cargos().get(0).cargoId()); // ordenado por nível hierárquico
        assertEquals(2, dto.cargos().get(0).diasAbaixoQuorum());
        assertEquals(2, dto.cargos().get(0).diasRiscoPendente());
        assertEquals(0, dto.cargos().get(1).diasAbaixoQuorum());
        assertEquals(4, dto.dias().size());

        DiaQuorum dia15 = dto.dias().get(0);
        assertEquals(LocalDate.of(2027, 1, 15), dia15.data());
        assertTrue(dia15.possuiViolacao());
        assertFalse(dia15.possuiRiscoPendente());
        CargoNoDia c1Dia15 = dia15.cargos().get(0);
        assertEquals(List.of("Bruno", "Carla"), c1Dia15.ausentesAprovados());
        assertEquals(1, c1Dia15.ativosRestantes());
        assertTrue(c1Dia15.abaixoQuorum());

        DiaQuorum dia17 = dto.dias().get(2);
        assertEquals(LocalDate.of(2027, 1, 17), dia17.data());
        assertFalse(dia17.possuiViolacao());
        assertTrue(dia17.possuiRiscoPendente());
        CargoNoDia c1Dia17 = dia17.cargos().get(0);
        assertEquals(List.of("Bruno"), c1Dia17.ausentesAprovados());
        assertEquals(List.of("Ana"), c1Dia17.ausentesPendentes());
        assertEquals(2, c1Dia17.ativosRestantes());
        assertEquals(1, c1Dia17.ativosSeTodasAprovadas());
        assertTrue(c1Dia17.riscoPendente());

        verify(autorizacao).exigirGestaoDoSetor(gestor, 10L);
        verify(usuarioRepository, times(1)).findAtivosPorSetorComCargo(10L);
        verify(feriasRepository, times(1)).buscarPorSetorEPeriodo(10L, ATIVAS, inicio, fim);
    }

    @Test
    void calendarioQuorumRejeitaIntervaloInvalidoOuAcimaDoLimite() {
        UsuarioPrincipal gestor = new UsuarioPrincipal(1L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);

        assertThrows(BusinessException.class, () -> service.calendarioQuorum(
                gestor, 10L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 1)));
        assertThrows(BusinessException.class, () -> service.calendarioQuorum(
                gestor, 10L, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 5)));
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