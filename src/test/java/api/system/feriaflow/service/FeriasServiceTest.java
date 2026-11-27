package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.request.SolicitarFeriasRequestDTO;
import api.system.feriaflow.dto.response.DisponibilidadeResponseDTO;
import api.system.feriaflow.dto.response.FeriasResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.exception.ResourceNotFoundException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import jakarta.persistence.EntityManager;

@ExtendWith(MockitoExtension.class)
class FeriasServiceTest {

    private static final Long SETOR_ID = 10L;

    @Mock SolicitacaoFeriasRepository feriasRepository;
    @Mock SetorRepository setorRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock AutorizacaoService autorizacao;
    @Mock EntityManager entityManager;
    @Mock RegrasCltService regrasClt;
    @Mock FeriadoService feriados;
    @Mock AuditoriaService auditoria;
    @Mock ApplicationEventPublisher eventos;

    // "Hoje" = 24/11/2026
    //TODO:MudanÃ§a feita no sistema, com a MudanÃ§a do Record, foi efetuado alteraÃ§Ã£o no AppProperties para chamar o modelo padrÃ£o criado.
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-24T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    private final AppProperties props = AppProperties.padrao();

    private FeriasService service;
    private Setor setor;
    private Usuario ana;     // colaboradora (id 1)
    private Usuario gestor;  // gestor do setor (id 3)
    private UsuarioPrincipal principalAna;
    private UsuarioPrincipal principalGestor;

    @BeforeEach
    void setUp() {
        service = new FeriasService(feriasRepository, setorRepository, usuarioRepository, autorizacao, props, clock,
                entityManager, regrasClt, feriados, auditoria, eventos);

        setor = Setor.builder().id(SETOR_ID).nome("TI").limiteSimultaneo(1).build();
        ana = Usuario.builder().id(1L).nome("Ana").email("ana@x.com").perfil(Perfil.COLABORADOR).setor(setor)
                .ativo(true).build();
        gestor = Usuario.builder().id(3L).nome("Gil").email("gil@x.com").perfil(Perfil.GESTOR).setor(setor)
                .ativo(true).build();
        principalAna = new UsuarioPrincipal(1L, "Ana", "ana@x.com", "h", Perfil.COLABORADOR, SETOR_ID, true);
        principalGestor = new UsuarioPrincipal(3L, "Gil", "gil@x.com", "h", Perfil.GESTOR, SETOR_ID, true);

        lenient().when(usuarioRepository.findById(1L)).thenReturn(Optional.of(ana));
        lenient().when(usuarioRepository.findById(3L)).thenReturn(Optional.of(gestor));
        lenient().when(setorRepository.findByIdWithLock(SETOR_ID)).thenReturn(Optional.of(setor));
        lenient().when(feriasRepository.buscarPorSetorEPeriodo(eq(SETOR_ID), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(feriasRepository.save(any(SolicitacaoFerias.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(autorizacao.responsaveis(setor)).thenReturn(List.of(gestor, ana));
    }

    private static LocalDate d(int mes, int dia) {
        return LocalDate.of(2026, mes, dia);
    }

    private SolicitacaoFerias ferias(long id, Usuario dono, StatusFerias status, LocalDate ini, LocalDate fim) {
        return SolicitacaoFerias.builder().id(id).usuario(dono).setor(setor).status(status).dataInicio(ini)
                .dataFim(fim).build();
    }

    private void pendenteDaAna(long id) {
        SolicitacaoFerias f = ferias(id, ana, StatusFerias.PENDENTE, d(12, 1), d(12, 10));
        when(feriasRepository.findSetorIdById(id)).thenReturn(Optional.of(SETOR_ID));
        when(feriasRepository.findById(id)).thenReturn(Optional.of(f));
    }

    // ---------------------------------------------------------------- solicitar

    @Test
    void solicitar_comSucessoCriaPendenteNoSetorDoUsuario() {
        FeriasResponseDTO r = service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 5)));

        assertThat(r.status()).isEqualTo(StatusFerias.PENDENTE);
        assertThat(r.dias()).isEqualTo(5);
        assertThat(r.setorId()).isEqualTo(SETOR_ID);
        verify(setorRepository).findByIdWithLock(SETOR_ID);
    }

    @Test
    void solicitar_debitaDoPeriodoAquisitivoDevolvidoPelaRegraClt() {
        when(regrasClt.validar(eq(ana), eq(d(12, 1)), eq(d(12, 10)), any())).thenReturn(LocalDate.of(2024, 3, 10));

        service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 10)));

        ArgumentCaptor<SolicitacaoFerias> captor = ArgumentCaptor.forClass(SolicitacaoFerias.class);
        verify(feriasRepository).save(captor.capture());
        assertThat(captor.getValue().getPeriodoAquisitivoInicio()).isEqualTo(LocalDate.of(2024, 3, 10));
    }

    @Test
    void solicitar_violacaoDaCltNaoGravaNemAuditaNemNotifica() {
        when(regrasClt.validar(any(), any(), any(), any())).thenThrow(
                BusinessException.conflito("INICIO_VEDADO", "inÃ­cio vedado"));

        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 3), d(12, 12))))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("INICIO_VEDADO"));
        verify(feriasRepository, never()).save(any());
        verify(auditoria, never()).registrar(any(), any(), any(), any(), any(), any());
        verify(eventos, never()).publishEvent(any(Object.class));
    }

    @Test
    void solicitar_naoFazChamadaDeRedeComOLockDoSetorEmMaos() {
        service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 5)));

        // os feriados (que podem ir Ã  BrasilAPI) tÃªm de ser consultados ANTES de travar o setor
        InOrder ordem = inOrder(feriados, setorRepository);
        ordem.verify(feriados).datasEntre(d(12, 1), d(12, 3));
        ordem.verify(setorRepository).findByIdWithLock(SETOR_ID);
    }

    @Test
    void solicitar_registraAuditoriaENotificaGestoresSemIncluirOProprioSolicitante() {
        service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 5)));

        verify(auditoria).registrar(eq(principalAna), eq(AcaoAuditoria.FERIAS_SOLICITADA), eq("SolicitacaoFerias"),
                any(), eq(SETOR_ID), any());
        ArgumentCaptor<FeriasNotificacaoEvento> captor = ArgumentCaptor.forClass(FeriasNotificacaoEvento.class);
        verify(eventos).publishEvent(captor.capture());
        FeriasNotificacaoEvento evento = captor.getValue();
        assertThat(evento.tipo()).isEqualTo(Tipo.NOVA_SOLICITACAO);
        assertThat(evento.destinatarios()).extracting("email").containsExactly("gil@x.com");
    }

    @Test
    void solicitar_periodoNoPassadoEhRecusado() {
        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(11, 20), d(11, 28))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("passado");
        verify(feriasRepository, never()).save(any());
    }

    @Test
    void solicitar_dataFimAnteriorAoInicioEhRecusada() {
        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 10), d(12, 5))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void solicitar_acimaDoMaximoDeDiasEhRecusado() {
        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 31))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("30");
    }

    @Test
    void solicitar_usuarioSemSetorEhRecusado() {
        ana.setSetor(null);
        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 5))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("setor");
    }

    @Test
    void solicitar_sobrepostoAoProprioPedidoEhConflito() {
        when(feriasRepository.existeSobreposicaoDoUsuario(eq(1L), any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 1), d(12, 5))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCodigo()).isEqualTo("PERIODO_SOBREPOSTO");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
    }

    @Test
    void solicitar_limiteDoSetorAtingidoEhConflitoComMensagemClara() {
        Usuario outro = Usuario.builder().id(2L).nome("Beto").build();
        when(feriasRepository.buscarPorSetorEPeriodo(eq(SETOR_ID), any(), any(), any()))
                .thenReturn(List.of(ferias(100L, outro, StatusFerias.APROVADA, d(12, 1), d(12, 10))));

        assertThatThrownBy(() -> service.solicitar(principalAna, new SolicitarFeriasRequestDTO(d(12, 5), d(12, 15))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCodigo()).isEqualTo("LIMITE_SETOR_ATINGIDO");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getMessage()).contains("05/12/2026");
                });
        verify(feriasRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- verificar

    @Test
    void verificar_indisponivelNaoLancaExcecaoEDevolveCodigo() {
        Usuario outro = Usuario.builder().id(2L).nome("Beto").build();
        when(setorRepository.findById(SETOR_ID)).thenReturn(Optional.of(setor));
        when(feriasRepository.buscarPorSetorEPeriodo(eq(SETOR_ID), any(), any(), any()))
                .thenReturn(List.of(ferias(100L, outro, StatusFerias.APROVADA, d(12, 1), d(12, 10))));

        DisponibilidadeResponseDTO r = service.verificarDisponibilidade(principalAna, d(12, 5), d(12, 8));

        assertThat(r.disponivel()).isFalse();
        assertThat(r.dias()).isEqualTo(4);
        assertThat(r.codigo()).isEqualTo("LIMITE_SETOR_ATINGIDO");
        verify(setorRepository, never()).findByIdWithLock(any());
    }

    @Test
    void verificar_incluiAsRegrasDaClt() {
        when(regrasClt.validar(any(), any(), any(), any())).thenThrow(
                BusinessException.conflito("PERIODO_AQUISITIVO_INCOMPLETO", "ainda sem 12 meses"));

        DisponibilidadeResponseDTO r = service.verificarDisponibilidade(principalAna, d(12, 1), d(12, 14));

        assertThat(r.disponivel()).isFalse();
        assertThat(r.codigo()).isEqualTo("PERIODO_AQUISITIVO_INCOMPLETO");
    }

    @Test
    void verificar_disponivelDevolveQuantidadeDeDias() {
        when(setorRepository.findById(SETOR_ID)).thenReturn(Optional.of(setor));

        DisponibilidadeResponseDTO r = service.verificarDisponibilidade(principalAna, d(12, 1), d(12, 14));

        assertThat(r.disponivel()).isTrue();
        assertThat(r.dias()).isEqualTo(14);
    }

    // ---------------------------------------------------------------- aprovar

    @Test
    void aprovar_comSucessoRegistraQuemDecidiuAuditaENotificaOColaborador() {
        pendenteDaAna(50L);

        FeriasResponseDTO r = service.aprovar(principalGestor, 50L);

        assertThat(r.status()).isEqualTo(StatusFerias.APROVADA);
        assertThat(r.decididoPorNome()).isEqualTo("Gil");
        assertThat(r.decididoEm()).isNotNull();
        verify(autorizacao).exigirGestaoDoSetor(principalGestor, SETOR_ID);
        verify(auditoria).registrar(eq(principalGestor), eq(AcaoAuditoria.FERIAS_APROVADA), eq("SolicitacaoFerias"),
                eq(50L), eq(SETOR_ID), any());
        ArgumentCaptor<FeriasNotificacaoEvento> captor = ArgumentCaptor.forClass(FeriasNotificacaoEvento.class);
        verify(eventos).publishEvent(captor.capture());
        assertThat(captor.getValue().tipo()).isEqualTo(Tipo.APROVADA);
        assertThat(captor.getValue().destinatarios()).extracting("email").containsExactly("ana@x.com");
    }

    @Test
    void aprovar_usuarioSemPermissaoNoSetorNemChegaATravarOSetor() {
        when(feriasRepository.findSetorIdById(50L)).thenReturn(Optional.of(SETOR_ID));
        doThrow(new AccessDeniedException("nÃ£o gere")).when(autorizacao).exigirGestaoDoSetor(any(), eq(SETOR_ID));

        assertThatThrownBy(() -> service.aprovar(principalGestor, 50L)).isInstanceOf(AccessDeniedException.class);
        verify(setorRepository, never()).findByIdWithLock(any());
    }

    @Test
    void aprovar_limiteAtingidoNaAprovacaoMantemPendenteENaoAudita() {
        pendenteDaAna(50L);
        Usuario outro = Usuario.builder().id(2L).nome("Beto").build();
        when(feriasRepository.buscarPorSetorEPeriodo(eq(SETOR_ID), any(), any(), any()))
                .thenReturn(List.of(ferias(100L, outro, StatusFerias.APROVADA, d(12, 5), d(12, 20))));

        assertThatThrownBy(() -> service.aprovar(principalGestor, 50L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("LIMITE_SETOR_ATINGIDO"));
        verify(auditoria, never()).registrar(any(), any(), any(), any(), any(), any());
        verify(eventos, never()).publishEvent(any(Object.class));
    }

    @Test
    void aprovar_ninguemAprovaASiMesmo() {
        pendenteDaAna(50L);
        UsuarioPrincipal anaComoGestora = new UsuarioPrincipal(1L, "Ana", "ana@x.com", "h", Perfil.GESTOR, SETOR_ID,
                true);

        assertThatThrownBy(() -> service.aprovar(anaComoGestora, 50L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("AUTO_APROVACAO"));
    }

    @Test
    void aprovar_solicitacaoJaDecididaEhConflito() {
        SolicitacaoFerias f = ferias(50L, ana, StatusFerias.REJEITADA, d(12, 1), d(12, 10));
        when(feriasRepository.findSetorIdById(50L)).thenReturn(Optional.of(SETOR_ID));
        when(feriasRepository.findById(50L)).thenReturn(Optional.of(f));

        assertThatThrownBy(() -> service.aprovar(principalGestor, 50L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("FERIAS_STATUS_INVALIDO"));
    }

    @Test
    void aprovar_periodoJaIniciadoEhRecusado() {
        SolicitacaoFerias f = ferias(50L, ana, StatusFerias.PENDENTE, d(11, 20), d(11, 30));
        when(feriasRepository.findSetorIdById(50L)).thenReturn(Optional.of(SETOR_ID));
        when(feriasRepository.findById(50L)).thenReturn(Optional.of(f));

        assertThatThrownBy(() -> service.aprovar(principalGestor, 50L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("PERIODO_JA_INICIADO"));
    }

    // ---------------------------------------------------------------- rejeitar

    @Test
    void rejeitar_gravaMotivoSemEspacosAuditaENotifica() {
        pendenteDaAna(50L);

        FeriasResponseDTO r = service.rejeitar(principalGestor, 50L, "  Pico de demanda  ");

        assertThat(r.status()).isEqualTo(StatusFerias.REJEITADA);
        assertThat(r.motivoRejeicao()).isEqualTo("Pico de demanda");
        verify(auditoria).registrar(eq(principalGestor), eq(AcaoAuditoria.FERIAS_REJEITADA), eq("SolicitacaoFerias"),
                eq(50L), eq(SETOR_ID), any());
        ArgumentCaptor<FeriasNotificacaoEvento> captor = ArgumentCaptor.forClass(FeriasNotificacaoEvento.class);
        verify(eventos).publishEvent(captor.capture());
        assertThat(captor.getValue().tipo()).isEqualTo(Tipo.REJEITADA);
        assertThat(captor.getValue().motivo()).isEqualTo("Pico de demanda");
    }

    // ---------------------------------------------------------------- cancelar

    @Test
    void cancelar_pedidoDeOutroUsuarioRetorna404SemTravarOSetor() {
        // existsByIdAndUsuarioId devolve false por padrÃ£o
        assertThatThrownBy(() -> service.cancelar(principalAna, 50L)).isInstanceOf(ResourceNotFoundException.class);
        verify(setorRepository, never()).findByIdWithLock(any());
    }

    @Test
    void cancelar_pendenteDoProprioUsuarioEAudita() {
        pendenteDaAna(50L);
        when(feriasRepository.existsByIdAndUsuarioId(50L, 1L)).thenReturn(true);

        assertThat(service.cancelar(principalAna, 50L).status()).isEqualTo(StatusFerias.CANCELADA);
        verify(auditoria).registrar(eq(principalAna), eq(AcaoAuditoria.FERIAS_CANCELADA), eq("SolicitacaoFerias"),
                eq(50L), eq(SETOR_ID), any());
    }

    @Test
    void cancelar_jaAprovadaEhConflito() {
        SolicitacaoFerias f = ferias(50L, ana, StatusFerias.APROVADA, d(12, 1), d(12, 10));
        when(feriasRepository.existsByIdAndUsuarioId(50L, 1L)).thenReturn(true);
        when(feriasRepository.findSetorIdById(50L)).thenReturn(Optional.of(SETOR_ID));
        when(feriasRepository.findById(50L)).thenReturn(Optional.of(f));

        assertThatThrownBy(() -> service.cancelar(principalAna, 50L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("FERIAS_STATUS_INVALIDO"));
    }

    // ---------------------------------------------------------------- pendentes (delegaÃ§Ã£o)

    @Test
    void listarPendentes_substitutoVeOsSetoresDelegados() {
        when(autorizacao.setoresGeridos(principalGestor)).thenReturn(java.util.Set.of(SETOR_ID));
        when(feriasRepository.findPendentesDosSetores(any())).thenReturn(
                List.of(ferias(50L, ana, StatusFerias.PENDENTE, d(12, 1), d(12, 10))));

        assertThat(service.listarPendentes(principalGestor, null)).hasSize(1);
    }

    @Test
    void listarPendentes_semSetoresGeridosNemConsultaORepositorio() {
        when(autorizacao.setoresGeridos(principalAna)).thenReturn(java.util.Set.of());

        assertThat(service.listarPendentes(principalAna, null)).isEmpty();
        verify(feriasRepository, never()).findPendentesDosSetores(any());
    }
}