package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Cargo;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.SubstituicaoRodizioRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

class FeriasQuorumAuditoriaTest {

    private SolicitacaoFeriasRepository feriasRepository;
    private SetorRepository setorRepository;
    private UsuarioRepository usuarioRepository;
    private AutorizacaoService autorizacao;
    private AuditoriaService auditoria;
    private SubstituicaoRodizioRepository substituicaoRepository;
    private QuorumSetorService quorumService;
    private FeriasService service;

    private Setor setor;
    private Usuario ana;
    private Usuario gestor;
    private UsuarioPrincipal gestorPrincipal;
    private UsuarioPrincipal anaPrincipal;

    @BeforeEach
    void setUp() {
        feriasRepository = mock(SolicitacaoFeriasRepository.class);
        setorRepository = mock(SetorRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        autorizacao = mock(AutorizacaoService.class);
        AppProperties props = mock(AppProperties.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);
        EntityManager entityManager = mock(EntityManager.class);
        RegrasCltService regrasClt = mock(RegrasCltService.class);
        FeriadoService feriados = mock(FeriadoService.class);
        auditoria = mock(AuditoriaService.class);
        ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
        substituicaoRepository = mock(SubstituicaoRodizioRepository.class);
        quorumService = mock(QuorumSetorService.class);

        service = new FeriasService(feriasRepository, setorRepository, usuarioRepository, autorizacao, props, clock,
                entityManager, regrasClt, feriados, auditoria, eventos, substituicaoRepository, quorumService);

        setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        Cargo classe1 = comId(Cargo.builder().nome("Classe I").sigla("CLASSE_I").nivelHierarquico(1).ativo(true).build(), 1L);
        ana = comId(Usuario.builder().nome("Ana").email("ana@empresa.com").cargo(classe1).setor(setor).ativo(true).build(), 101L);
        gestor = comId(Usuario.builder().nome("Gestor").email("gestor@empresa.com").setor(setor).ativo(true).build(), 1L);

        gestorPrincipal = new UsuarioPrincipal(1L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);
        anaPrincipal = new UsuarioPrincipal(101L, "Ana", "ana@empresa.com", "hash", Perfil.COLABORADOR, 10L, true);
    }

    @Test
    void aprovarSemForcarQuandoViolaQuorumRetornaConflito() {
        SolicitacaoFerias ferias = prepararSolicitacaoPendente();
        when(quorumService.verificarViolacao(setor, ana, ferias.getDataInicio(), ferias.getDataFim(), 500L))
                .thenReturn(Optional.of("Quórum mínimo violado em 20/01/2027."));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.aprovar(gestorPrincipal, 500L, false, null));

        assertEquals("QUORUM_MINIMO_VIOLADO", ex.getCodigo());
    }

    @Test
    void aprovarComExcecaoSemJustificativaOuCurtaRejeita() {
        SolicitacaoFerias ferias = prepararSolicitacaoPendente();
        when(quorumService.verificarViolacao(setor, ana, ferias.getDataInicio(), ferias.getDataFim(), 500L))
                .thenReturn(Optional.of("Quórum mínimo violado em 20/01/2027."));

        BusinessException exCurta = assertThrows(BusinessException.class,
                () -> service.aprovar(gestorPrincipal, 500L, true, "curta"));

        assertEquals("JUSTIFICATIVA_QUORUM_OBRIGATORIA", exCurta.getCodigo());
    }

    @Test
    void aprovarComExcecaoEJustificativaGravaNaAuditoria() {
        SolicitacaoFerias ferias = prepararSolicitacaoPendente();
        when(quorumService.verificarViolacao(setor, ana, ferias.getDataInicio(), ferias.getDataFim(), 500L))
                .thenReturn(Optional.of("Quórum mínimo violado em 20/01/2027."));
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(gestor));

        service.aprovar(gestorPrincipal, 500L, true, "Cobertura garantida pela equipe vizinha");

        assertEquals(StatusFerias.APROVADA, ferias.getStatus());
        verify(auditoria).registrar(
                eq(gestorPrincipal),
                eq(AcaoAuditoria.FERIAS_APROVADA),
                eq("SolicitacaoFerias"),
                eq(500L),
                eq(10L),
                contains("Cobertura garantida pela equipe vizinha"));
    }

    @Test
    void cancelarFeriasComRodizioAtivoRegistraAuditoriaECancelador() {
        Usuario bruno = comId(Usuario.builder().nome("Bruno").email("bruno@empresa.com").setor(setor).ativo(true).build(), 102L);
        SolicitacaoFerias ferias = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 20))
                .dataFim(LocalDate.of(2027, 1, 30))
                .status(StatusFerias.PENDENTE)
                .build(), 500L);
        SubstituicaoRodizio sub = comId(SubstituicaoRodizio.builder()
                .setor(setor)
                .ferias(ferias)
                .titular(ana)
                .substituto(bruno)
                .dataInicio(LocalDate.of(2027, 1, 20))
                .dataFim(LocalDate.of(2027, 1, 30))
                .status(StatusSubstituicao.ATIVA)
                .build(), 900L);

        when(feriasRepository.existsByIdAndUsuarioId(500L, 101L)).thenReturn(true);
        when(feriasRepository.findSetorIdById(500L)).thenReturn(Optional.of(10L));
        when(setorRepository.findByIdWithLock(10L)).thenReturn(Optional.of(setor));
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(ferias));
        when(substituicaoRepository.findAtivaPorFeriasId(500L)).thenReturn(Optional.of(sub));
        when(usuarioRepository.findById(101L)).thenReturn(Optional.of(ana));

        service.cancelar(anaPrincipal, 500L);

        assertEquals(StatusSubstituicao.CANCELADA, sub.getStatus());
        assertEquals(ana, sub.getCanceladoPor());
        verify(auditoria).registrar(
                eq(anaPrincipal),
                eq(AcaoAuditoria.RODIZIO_CANCELADO),
                eq("SubstituicaoRodizio"),
                eq(900L),
                eq(10L),
                contains("Cancelamento automático"));
        verify(auditoria).registrar(
                eq(anaPrincipal),
                eq(AcaoAuditoria.FERIAS_CANCELADA),
                eq("SolicitacaoFerias"),
                eq(500L),
                eq(10L),
                anyString());
    }

    private SolicitacaoFerias prepararSolicitacaoPendente() {
        SolicitacaoFerias ferias = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 1, 20))
                .dataFim(LocalDate.of(2027, 1, 30))
                .status(StatusFerias.PENDENTE)
                .build(), 500L);

        when(feriasRepository.findSetorIdById(500L)).thenReturn(Optional.of(10L));
        when(setorRepository.findByIdWithLock(10L)).thenReturn(Optional.of(setor));
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(ferias));
        return ferias;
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