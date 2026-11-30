package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.repository.DelegacaoRepository;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.security.UsuarioPrincipal;

@ExtendWith(MockitoExtension.class)
class AutorizacaoServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 11, 24);
    private static final Long SETOR = 10L;

    @Mock SetorRepository setorRepository;
    @Mock DelegacaoRepository delegacaoRepository;

    private AutorizacaoService service;
    private final UsuarioPrincipal admin = new UsuarioPrincipal(1L, "Admin", "a@x", "h", Perfil.ADMIN, null, true);
    private final UsuarioPrincipal gestor = new UsuarioPrincipal(2L, "Gil", "g@x", "h", Perfil.GESTOR, SETOR, true);
    private final UsuarioPrincipal substituto = new UsuarioPrincipal(5L, "Sue", "s@x", "h", Perfil.COLABORADOR,
            SETOR, true);
    private final UsuarioPrincipal estranho = new UsuarioPrincipal(8L, "Eva", "e@x", "h", Perfil.COLABORADOR, 99L,
            true);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-24T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        service = new AutorizacaoService(setorRepository, delegacaoRepository, clock);
    }

    @Test
    void adminGereQualquerSetorSemConsultarOBanco() {
        assertThat(service.podeGerirSetor(admin, SETOR)).isTrue();
        verifyNoInteractions(setorRepository, delegacaoRepository);
    }

    @Test
    void gestorTitularGereOSeuSetor() {
        when(setorRepository.existsByIdAndGestorId(SETOR, 2L)).thenReturn(true);

        assertThat(service.podeGerirSetor(gestor, SETOR)).isTrue();
        assertThat(service.ehGestorOuAdmin(gestor, SETOR)).isTrue();
        verifyNoInteractions(delegacaoRepository);
    }

    @Test
    void substitutoComDelegacaoVigentePodeGerirMasNaoEhGestor() {
        when(setorRepository.existsByIdAndGestorId(SETOR, 5L)).thenReturn(false);
        when(delegacaoRepository.existeVigente(SETOR, 5L, HOJE)).thenReturn(true);

        assertThat(service.podeGerirSetor(substituto, SETOR)).isTrue();
        assertThat(service.ehGestorOuAdmin(substituto, SETOR)).isFalse();
        assertThatCode(() -> service.exigirGestaoDoSetor(substituto, SETOR)).doesNotThrowAnyException();
    }

    @Test
    void substitutoNaoPassaNaExigenciaEstritaDeGestorOuAdmin() {
        when(setorRepository.existsByIdAndGestorId(SETOR, 5L)).thenReturn(false);

        assertThatThrownBy(() -> service.exigirGestorOuAdmin(substituto, SETOR))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void quemNaoGereNemTemDelegacaoEhBarrado() {
        when(setorRepository.existsByIdAndGestorId(SETOR, 8L)).thenReturn(false);
        when(delegacaoRepository.existeVigente(SETOR, 8L, HOJE)).thenReturn(false);

        assertThat(service.podeGerirSetor(estranho, SETOR)).isFalse();
        assertThatThrownBy(() -> service.exigirGestaoDoSetor(estranho, SETOR))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void setoresGeridosReuneGestaoTitularEDelegacoesSemDuplicar() {
        when(setorRepository.findIdsByGestorId(2L)).thenReturn(List.of(10L, 11L));
        when(delegacaoRepository.setorIdsVigentesDoSubstituto(2L, HOJE)).thenReturn(List.of(11L, 12L));

        assertThat(service.setoresGeridos(gestor)).containsExactlyInAnyOrder(10L, 11L, 12L);
    }

    @Test
    void responsaveisSaoOGestorMaisOsSubstitutosVigentesSemRepeticao() {
        Usuario g = Usuario.builder().id(2L).nome("Gil").build();
        Usuario s = Usuario.builder().id(5L).nome("Sue").build();
        Setor setor = Setor.builder().id(SETOR).nome("TI").gestor(g).limiteSimultaneo(1).build();
        when(delegacaoRepository.substitutosVigentes(SETOR, HOJE)).thenReturn(List.of(g, s));

        assertThat(service.responsaveis(setor)).extracting(Usuario::getId).containsExactly(2L, 5L);
    }

    @Test
    void setorSemGestorSoTemOsSubstitutos() {
        Usuario s = Usuario.builder().id(5L).nome("Sue").build();
        Setor setor = Setor.builder().id(SETOR).nome("TI").limiteSimultaneo(1).build();
        when(delegacaoRepository.substitutosVigentes(SETOR, HOJE)).thenReturn(List.of(s));

        assertThat(service.responsaveis(setor)).extracting(Usuario::getId).containsExactly(5L);
        assertThat(Set.copyOf(service.responsaveis(setor))).hasSize(1);
    }
}