package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import api.system.feriaflow.dto.request.DelegacaoRequestDTO;
import api.system.feriaflow.dto.response.DelegacaoResponseDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Delegacao;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.AcaoAuditoria;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.DelegacaoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@ExtendWith(MockitoExtension.class)
class DelegacaoServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 11, 24);

    @Mock DelegacaoRepository repository;
    @Mock SetorRepository setorRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock AutorizacaoService autorizacao;
    @Mock AuditoriaService auditoria;

    private DelegacaoService service;
    private Usuario gestor;
    private Usuario substituto;
    private Setor setor;
    private final UsuarioPrincipal principalGestor = new UsuarioPrincipal(2L, "Gil", "g@x", "h", Perfil.GESTOR, 10L,
            true);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-24T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        service = new DelegacaoService(repository, setorRepository, usuarioRepository, autorizacao, auditoria,
                clock);
        gestor = Usuario.builder().id(2L).nome("Gil").ativo(true).perfil(Perfil.GESTOR).build();
        substituto = Usuario.builder().id(5L).nome("Sue").ativo(true).perfil(Perfil.COLABORADOR).build();
        setor = Setor.builder().id(10L).nome("TI").limiteSimultaneo(1).gestor(gestor).build();

        org.mockito.Mockito.lenient().when(setorRepository.findByIdComGestor(10L)).thenReturn(Optional.of(setor));
        org.mockito.Mockito.lenient().when(usuarioRepository.findById(5L)).thenReturn(Optional.of(substituto));
        org.mockito.Mockito.lenient().when(repository.save(any(Delegacao.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static DelegacaoRequestDTO dto(LocalDate ini, LocalDate fim) {
        return new DelegacaoRequestDTO(10L, 5L, ini, fim);
    }

    @Test
    void gestorDelegaAUmSubstitutoEFicaVigenteQuandoComecaHoje() {
        DelegacaoResponseDTO r = service.criar(principalGestor, dto(HOJE, HOJE.plusDays(10)));

        assertThat(r.substitutoNome()).isEqualTo("Sue");
        assertThat(r.gestorNome()).isEqualTo("Gil");
        assertThat(r.vigente()).isTrue();
        verify(autorizacao).exigirGestorOuAdmin(principalGestor, 10L);
        verify(auditoria).registrar(eq(principalGestor), eq(AcaoAuditoria.DELEGACAO_CRIADA), eq("Delegacao"), any(),
                eq(10L), any());
    }

    @Test
    void delegacaoFuturaNaoEhVigenteAindaMasEhAtiva() {
        DelegacaoResponseDTO r = service.criar(principalGestor, dto(HOJE.plusDays(5), HOJE.plusDays(15)));

        assertThat(r.ativa()).isTrue();
        assertThat(r.vigente()).isFalse();
    }

    @Test
    void quemNaoEhGestorNemAdminNaoDelega() {
        doThrow(new AccessDeniedException("só gestor")).when(autorizacao).exigirGestorOuAdmin(any(), eq(10L));

        assertThatThrownBy(() -> service.criar(principalGestor, dto(HOJE, HOJE.plusDays(3))))
                .isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void setorSemGestorNaoPodeDelegar() {
        setor.setGestor(null);

        assertThatThrownBy(() -> service.criar(principalGestor, dto(HOJE, HOJE.plusDays(3))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("gestor");
    }

    @Test
    void dataFinalAnteriorAInicialEhRecusada() {
        assertThatThrownBy(() -> service.criar(principalGestor, dto(HOJE.plusDays(5), HOJE.plusDays(1))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void delegacaoJaEncerradaEhRecusada() {
        assertThatThrownBy(() -> service.criar(principalGestor, dto(HOJE.minusDays(10), HOJE.minusDays(1))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("hoje ou no futuro");
    }

    @Test
    void substitutoInativoEhRecusado() {
        substituto.setAtivo(false);

        assertThatThrownBy(() -> service.criar(principalGestor, dto(HOJE, HOJE.plusDays(3))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("inativo");
    }

    @Test
    void gestorNaoPodeSerOProprioSubstituto() {
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(gestor));

        assertThatThrownBy(() -> service.criar(principalGestor, new DelegacaoRequestDTO(10L, 2L, HOJE,
                HOJE.plusDays(3)))).isInstanceOf(BusinessException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void revogarDesativaEAuditaUmaUnicaVez() {
        Delegacao d = Delegacao.builder().id(7L).setor(setor).gestor(gestor).substituto(substituto)
                .dataInicio(HOJE).dataFim(HOJE.plusDays(10)).build();
        when(repository.findDetalhadaById(7L)).thenReturn(Optional.of(d));

        service.revogar(principalGestor, 7L);
        service.revogar(principalGestor, 7L); // idempotente

        assertThat(d.getAtiva()).isFalse();
        verify(auditoria, times(1)).registrar(eq(principalGestor), eq(AcaoAuditoria.DELEGACAO_REVOGADA),
                eq("Delegacao"), eq(7L), eq(10L), any());
    }

    @Test
    void delegacaoDeUmGestorAntigoNaoEhMaisVigenteAposTrocaDeGestor() {
        Usuario novoGestor = Usuario.builder().id(9L).nome("Novo").ativo(true).perfil(Perfil.GESTOR).build();
        Delegacao antiga = Delegacao.builder().id(7L).setor(setor).gestor(gestor).substituto(substituto)
                .dataInicio(HOJE).dataFim(HOJE.plusDays(10)).build();
        setor.setGestor(novoGestor);
        when(repository.listarTodas()).thenReturn(java.util.List.of(antiga));
        UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "a@x", "h", Perfil.ADMIN, null, true);

        DelegacaoResponseDTO r = service.listar(admin).get(0);

        assertThat(r.ativa()).isTrue();
        assertThat(r.vigente()).isFalse();
    }
}