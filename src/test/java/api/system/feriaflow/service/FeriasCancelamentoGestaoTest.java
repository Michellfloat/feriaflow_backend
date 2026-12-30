package api.system.feriaflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.model.enums.StatusSubstituicao;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.SubstituicaoRodizioRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

class FeriasCancelamentoGestaoTest {

    private SolicitacaoFeriasRepository feriasRepository;
    private SetorRepository setorRepository;
    private UsuarioRepository usuarioRepository;
    private AutorizacaoService autorizacao;
    private AuditoriaService auditoria;
    private ApplicationEventPublisher eventos;
    private SubstituicaoRodizioRepository substituicaoRepository;
    private FeriasService service;

    private Setor setor;
    private Usuario ana;
    private Usuario bruno;
    private Usuario gestor;
    private UsuarioPrincipal gestorPrincipal;

    @BeforeEach
    void setUp() {
        feriasRepository = mock(SolicitacaoFeriasRepository.class);
        setorRepository = mock(SetorRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        autorizacao = mock(AutorizacaoService.class);
        auditoria = mock(AuditoriaService.class);
        eventos = mock(ApplicationEventPublisher.class);
        substituicaoRepository = mock(SubstituicaoRodizioRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

        service = new FeriasService(
                feriasRepository,
                setorRepository,
                usuarioRepository,
                autorizacao,
                mock(AppProperties.class),
                clock,
                mock(EntityManager.class),
                mock(RegrasCltService.class),
                mock(FeriadoService.class),
                auditoria,
                eventos,
                substituicaoRepository,
                mock(QuorumSetorService.class));

        setor = comId(Setor.builder().nome("Operações").limiteSimultaneo(3).build(), 10L);
        ana = comId(Usuario.builder().nome("Ana").email("ana@empresa.com").setor(setor).ativo(true).build(), 101L);
        bruno = comId(Usuario.builder().nome("Bruno").email("bruno@empresa.com").setor(setor).ativo(true).build(), 102L);
        gestor = comId(Usuario.builder().nome("Gestor").email("gestor@empresa.com").setor(setor).ativo(true).build(), 200L);
        gestorPrincipal = new UsuarioPrincipal(200L, "Gestor", "gestor@empresa.com", "hash", Perfil.GESTOR, 10L, true);

        when(feriasRepository.findSetorIdById(500L)).thenReturn(Optional.of(10L));
        when(setorRepository.findByIdWithLock(10L)).thenReturn(Optional.of(setor));
        when(usuarioRepository.findById(200L)).thenReturn(Optional.of(gestor));
    }

    @Test
    void gestorCancelaFeriasAprovadaPersisteSigiloENotificaTitularESubstitutoSeparadamente() {
        String motivoSigiloso = "Readequação confidencial de escala médica";
        SolicitacaoFerias ferias = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 15))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        SubstituicaoRodizio sub = comId(SubstituicaoRodizio.builder()
                .setor(setor)
                .ferias(ferias)
                .titular(ana)
                .substituto(bruno)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusSubstituicao.ATIVA)
                .build(), 700L);

        when(feriasRepository.findById(500L)).thenReturn(Optional.of(ferias));
        when(substituicaoRepository.findAtivaPorFeriasId(500L)).thenReturn(Optional.of(sub));

        FeriasResponseDTO resp = service.cancelarAprovada(gestorPrincipal, 500L, motivoSigiloso);

        verify(autorizacao).exigirGestaoDoSetor(gestorPrincipal, 10L);
        assertEquals(StatusFerias.CANCELADA, resp.status());
        assertEquals(motivoSigiloso, resp.motivoCancelamento());
        assertEquals("Gestor", resp.canceladoPorNome());
        assertEquals(LocalDateTime.of(2026, 12, 29, 12, 0), resp.canceladoEm());

        // Rodízio cancelado sem vazar o motivo sigiloso
        assertEquals(StatusSubstituicao.CANCELADA, sub.getStatus());
        assertEquals(gestor, sub.getCanceladoPor());
        assertEquals(LocalDateTime.of(2026, 12, 29, 12, 0), sub.getCanceladoEm());
        assertEquals("Férias do titular canceladas pela gestão.", sub.getMotivoCancelamento());
        assertFalse(sub.getMotivoCancelamento().contains(motivoSigiloso));

        // Auditoria: motivo somente em FERIAS_CANCELADA, nunca em RODIZIO_CANCELADO
        verify(auditoria).registrar(eq(gestorPrincipal), eq(AcaoAuditoria.RODIZIO_CANCELADO),
                eq("SubstituicaoRodizio"), eq(700L), eq(10L),
                argThat(msg -> !msg.contains(motivoSigiloso)));
        verify(auditoria).registrar(eq(gestorPrincipal), eq(AcaoAuditoria.FERIAS_CANCELADA),
                eq("SolicitacaoFerias"), eq(500L), eq(10L), contains(motivoSigiloso));

        // E-mails separados: titular (com motivo) e substituto (sem motivo), nunca gestor
        ArgumentCaptor<FeriasNotificacaoEvento> captor = ArgumentCaptor.forClass(FeriasNotificacaoEvento.class);
        verify(eventos, times(2)).publishEvent(captor.capture());
        List<FeriasNotificacaoEvento> publicados = captor.getAllValues();

        FeriasNotificacaoEvento evTitular = publicados.get(0);
        assertEquals(Tipo.CANCELADA, evTitular.tipo());
        assertEquals(1, evTitular.destinatarios().size());
        assertEquals("ana@empresa.com", evTitular.destinatarios().get(0).email());
        assertEquals(motivoSigiloso, evTitular.motivo());

        FeriasNotificacaoEvento evSubstituto = publicados.get(1);
        assertEquals(Tipo.RODIZIO_CANCELADO_FERIAS, evSubstituto.tipo());
        assertEquals(1, evSubstituto.destinatarios().size());
        assertEquals("bruno@empresa.com", evSubstituto.destinatarios().get(0).email());
        assertEquals(LocalDate.of(2027, 2, 1), evSubstituto.inicio());
        assertEquals(LocalDate.of(2027, 2, 10), evSubstituto.fim());
        assertEquals(10L, evSubstituto.dias());
        assertNull(evSubstituto.motivo());
    }

    @Test
    void semRodizioAtivoEnviaEmailApenasParaTitular() {
        SolicitacaoFerias ferias = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(ferias));
        when(substituicaoRepository.findAtivaPorFeriasId(500L)).thenReturn(Optional.empty());

        service.cancelarAprovada(gestorPrincipal, 500L, "Alteração operacional acordada");

        ArgumentCaptor<FeriasNotificacaoEvento> captor = ArgumentCaptor.forClass(FeriasNotificacaoEvento.class);
        verify(eventos, times(1)).publishEvent(captor.capture());
        assertEquals(Tipo.CANCELADA, captor.getValue().tipo());
        assertEquals("ana@empresa.com", captor.getValue().destinatarios().get(0).email());
    }

    @Test
    void bloqueiaCancelamentoDeFeriasJaIniciadasOuIniciandoHoje() {
        SolicitacaoFerias hoje = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2026, 12, 29))
                .dataFim(LocalDate.of(2027, 1, 10))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(hoje));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancelarAprovada(gestorPrincipal, 500L, "Cancelamento fora do prazo"));

        assertEquals("PERIODO_JA_INICIADO", ex.getCodigo());
        verify(substituicaoRepository, never()).findAtivaPorFeriasId(any());
        verify(eventos, never()).publishEvent(any());
    }

    @Test
    void bloqueiaCancelamentoDePendentePorEsteEndpoint() {
        SolicitacaoFerias pendente = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusFerias.PENDENTE)
                .build(), 500L);
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(pendente));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancelarAprovada(gestorPrincipal, 500L, "Tentativa em pedido pendente"));

        assertEquals("FERIAS_STATUS_INVALIDO", ex.getCodigo());
        verify(eventos, never()).publishEvent(any());
    }

    @Test
    void impedeAutoCancelamentoPeloProprioGestor() {
        SolicitacaoFerias propria = comId(SolicitacaoFerias.builder()
                .usuario(gestor)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(propria));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancelarAprovada(gestorPrincipal, 500L, "Quero cancelar minhas próprias férias"));

        assertEquals("AUTO_CANCELAMENTO", ex.getCodigo());
        verify(eventos, never()).publishEvent(any());
    }

    @Test
    void exigeMotivoMinimoDeDezCaracteres() {
        SolicitacaoFerias ferias = comId(SolicitacaoFerias.builder()
                .usuario(ana)
                .setor(setor)
                .dataInicio(LocalDate.of(2027, 2, 1))
                .dataFim(LocalDate.of(2027, 2, 10))
                .status(StatusFerias.APROVADA)
                .build(), 500L);
        when(feriasRepository.findById(500L)).thenReturn(Optional.of(ferias));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancelarAprovada(gestorPrincipal, 500L, "Curto"));

        assertEquals("MOTIVO_CANCELAMENTO_OBRIGATORIO", ex.getCodigo());
        verify(eventos, never()).publishEvent(any());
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